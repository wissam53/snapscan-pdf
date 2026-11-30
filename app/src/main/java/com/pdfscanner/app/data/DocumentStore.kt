package com.pdfscanner.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ScanDocument(
    val id: String,
    val name: String,
    val fileName: String,
    val createdAt: Long,
    val sizeBytes: Long,
    val pageCount: Int,
    val thumbnailFile: String?,
)

/**
 * Stores exported PDFs in app-private storage (filesDir/documents) with a
 * JSON index. App-private means no storage permissions and FileProvider
 * handles sharing/opening.
 */
object DocumentStore {
    private lateinit var appContext: Context
    private val dir get() = File(appContext.filesDir, "documents")
    private val indexFile get() = File(dir, "index.json")

    fun init(context: Context) {
        appContext = context.applicationContext
        dir.mkdirs()
    }

    fun fileFor(doc: ScanDocument): File = File(dir, doc.fileName)
    fun thumbFor(doc: ScanDocument): File? =
        doc.thumbnailFile?.let { File(dir, it) }

    // ---------- index ----------

    private fun load(): MutableList<ScanDocument> {
        if (!indexFile.exists()) return mutableListOf()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ScanDocument(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    fileName = o.getString("fileName"),
                    createdAt = o.getLong("createdAt"),
                    sizeBytes = o.getLong("sizeBytes"),
                    pageCount = o.getInt("pageCount"),
                    thumbnailFile = o.optString("thumbnailFile").ifEmpty { null },
                )
            }.toMutableList()
        }.getOrDefault(mutableListOf())
    }

    private fun save(index: List<ScanDocument>) {
        val arr = JSONArray()
        index.forEach { d ->
            arr.put(JSONObject().apply {
                put("id", d.id)
                put("name", d.name)
                put("fileName", d.fileName)
                put("createdAt", d.createdAt)
                put("sizeBytes", d.sizeBytes)
                put("pageCount", d.pageCount)
                put("thumbnailFile", d.thumbnailFile ?: "")
            })
        }
        indexFile.writeText(arr.toString())
    }

    fun list(): List<ScanDocument> =
        load().sortedByDescending { it.createdAt }

    // ---------- write ----------

    /** Rasterized PDF — image pages only, no selectable text layer. */
    fun savePdf(name: String, bitmaps: List<Bitmap>): ScanDocument {
        dir.mkdirs()
        val fileName = uniqueFileName(name, exclude = null)
        val file = File(dir, fileName)
        writePdf(file, bitmaps)
        return register(doc = null, name = name, fileName = fileName, file = file,
            pageCount = bitmaps.size, bitmaps = bitmaps)
    }

    /** Overwrite an existing document's PDF; renames the file if the name changed. */
    fun updatePdf(doc: ScanDocument, name: String, bitmaps: List<Bitmap>) {
        val newFileName = uniqueFileName(name, exclude = doc.id)
        val target = if (newFileName != doc.fileName) {
            val renamed = File(dir, newFileName)
            fileFor(doc).renameTo(renamed)
            renamed
        } else fileFor(doc)
        writePdf(target, bitmaps)
        register(doc = doc, name = name, fileName = target.name, file = target,
            pageCount = bitmaps.size, bitmaps = bitmaps)
    }

    /** "My Doc.pdf", "My Doc_2.pdf", … — first name not owned by another doc wins. */
    private fun uniqueFileName(name: String, exclude: String?): String {
        val base = sanitize(name)
        var candidate = "$base.pdf"
        var i = 2
        while (load().any { it.fileName == candidate && it.id != exclude }) {
            candidate = "${base}_$i.pdf"
            i++
        }
        return candidate
    }

    private fun writePdf(file: File, bitmaps: List<Bitmap>) {
        val pdf = PdfDocument()
        try {
            bitmaps.forEachIndexed { i, bmp ->
                val maxDim = 1654 // ~150dpi A4-ish
                val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height))
                val w = (bmp.width * scale).toInt().coerceAtLeast(1)
                val h = (bmp.height * scale).toInt().coerceAtLeast(1)
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                page.canvas.drawColor(android.graphics.Color.WHITE)
                val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
                page.canvas.drawBitmap(scaled, 0f, 0f, null)
                if (scaled != bmp) scaled.recycle()
                pdf.finishPage(page)
            }
            FileOutputStream(file).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    }

    private fun register(
        doc: ScanDocument?,
        name: String,
        fileName: String,
        file: File,
        pageCount: Int,
        bitmaps: List<Bitmap>,
    ): ScanDocument {
        dir.mkdirs()
        val id = doc?.id ?: UUID.randomUUID().toString().take(8)

        // Thumbnail from first page.
        var thumbName: String? = doc?.thumbnailFile
        bitmaps.firstOrNull()?.let { first ->
            thumbName = "$id.jpg"
            val thumb = Bitmap.createScaledBitmap(
                first, 240, (240f * first.height / first.width).toInt(), true,
            )
            FileOutputStream(File(dir, thumbName)).use {
                thumb.compress(Bitmap.CompressFormat.JPEG, 85, it)
            }
            thumb.recycle()
        }

        val entry = ScanDocument(
            id = id,
            name = name.trim().ifEmpty { "Scan" },
            fileName = fileName,
            createdAt = doc?.createdAt ?: System.currentTimeMillis(),
            sizeBytes = file.length(),
            pageCount = pageCount,
            thumbnailFile = thumbName,
        )
        val index = load().filter { it.id != id }.toMutableList()
        index.add(0, entry)
        save(index)
        return entry
    }

    // ---------- delete ----------

    fun delete(ids: Set<String>) {
        val index = load()
        val removed = index.filter { it.id in ids }
        removed.forEach { d ->
            fileFor(d).delete()
            thumbFor(d)?.delete()
        }
        save(index.filter { it.id !in ids })
    }

    fun rename(id: String, newName: String) {
        val index = load()
        save(index.map {
            if (it.id == id) it.copy(name = newName.trim().ifEmpty { it.name }) else it
        })
    }

    private fun sanitize(name: String): String {
        val clean = name.trim().replace(Regex("[^\\w\\s-]"), "").replace(Regex("\\s+"), "_")
        return clean.ifEmpty { "scan" }
    }

    fun formatDate(ts: Long): String =
        SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(Date(ts))

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    }
}
