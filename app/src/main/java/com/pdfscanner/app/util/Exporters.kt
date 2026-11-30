package com.pdfscanner.app.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun timestamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

/** Save page bitmaps as individual JPGs to Downloads, named `<baseName>_1.jpg` etc. */
fun exportJpegs(context: Context, bitmaps: List<Bitmap>, baseName: String? = null): List<String> {
    val stamp = timestamp()
    val prefix = baseName?.takeIf { it.isNotBlank() } ?: "scan_$stamp"
    return bitmaps.mapIndexed { i, bmp ->
        val name = "${prefix}_${i + 1}.jpg"
        writeToDownloads(context, name, "image/jpeg") { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        name
    }
}

private inline fun writeToDownloads(
    context: Context,
    fileName: String,
    mimeType: String,
    write: (java.io.OutputStream) -> Unit,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = context.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
        ) ?: throw IllegalStateException("Cannot create file in Downloads")
        context.contentResolver.openOutputStream(uri)!!.use(write)
    } else {
        @Suppress("DEPRECATION")
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        dir.mkdirs()
        FileOutputStream(File(dir, fileName)).use(write)
    }
}
