package com.pdfscanner.app.data

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList

class ScanPage(
    val id: Long,
    initialBitmap: Bitmap,
) {
    // Observable so rotate/crop swaps invalidate the review preview.
    var bitmap by mutableStateOf(initialBitmap)

    var grayscale by mutableStateOf(false)
    var brightness by mutableFloatStateOf(0f)   // -100..100
    var contrast by mutableFloatStateOf(0f)     // -100..100

    fun withBitmap(newBitmap: Bitmap): ScanPage {
        val p = ScanPage(id, newBitmap)
        p.grayscale = grayscale
        p.brightness = brightness
        p.contrast = contrast
        return p
    }

    companion object {
        private var nextId = 0L
        fun create(bitmap: Bitmap) = ScanPage(id = nextId++, initialBitmap = bitmap)
    }
}

/** In-memory scan session — single-activity app, pages live for the session. */
object ScanSession {
    val pages: SnapshotStateList<ScanPage> = mutableStateListOf()

    /** Set when the review screen is editing an existing saved document. */
    var editingDoc: com.pdfscanner.app.data.ScanDocument? = null
        private set

    /** When true, the next scanner result appends instead of replacing. */
    var appendMode = false

    /** True once pages differ from the loaded/saved state — gates the discard-changes prompt. */
    var dirty = false

    /** One-shot message surfaced on the review screen (e.g. "first 50 of 230 pages"). */
    var notice: String? = null

    fun startEdit(doc: ScanDocument) {
        editingDoc = doc
        appendMode = false
        dirty = false
    }

    fun startNew() {
        editingDoc = null
        appendMode = false
        dirty = false
    }

    fun addAll(bitmaps: List<Bitmap>) {
        bitmaps.forEach { pages.add(ScanPage.create(it)) }
        dirty = true
    }

    fun removeAt(index: Int) {
        pages.removeAt(index)
        dirty = true
    }

    fun move(from: Int, to: Int) {
        if (from == to || from !in pages.indices || to !in pages.indices) return
        pages.add(to, pages.removeAt(from))
        dirty = true
    }

    fun rotateAt(index: Int) {
        val page = pages.getOrNull(index) ?: return
        val m = Matrix().apply { postRotate(90f) }
        page.bitmap = Bitmap.createBitmap(
            page.bitmap, 0, 0, page.bitmap.width, page.bitmap.height, m, true,
        )
        dirty = true
    }

    fun duplicateAt(index: Int) {
        val page = pages.getOrNull(index) ?: return
        val copy = ScanPage.create(page.bitmap)
        copy.grayscale = page.grayscale
        copy.brightness = page.brightness
        copy.contrast = page.contrast
        pages.add(index + 1, copy)
        dirty = true
    }

    fun clear() {
        pages.clear()
        editingDoc = null
        appendMode = false
        dirty = false
        notice = null
    }
}
