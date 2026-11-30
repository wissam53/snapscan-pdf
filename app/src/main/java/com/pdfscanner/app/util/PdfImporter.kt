package com.pdfscanner.app.util

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File

/** Total page count of a PDF file (cheap — does not render anything). */
fun pdfPageCount(file: File): Int {
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = PdfRenderer(pfd)
    return try {
        renderer.pageCount
    } finally {
        renderer.close()
        pfd.close()
    }
}

/** Render PDF pages to bitmaps (for re-editing). Caps at maxPages to bound memory. */
fun pdfToBitmaps(file: File, maxPages: Int = Int.MAX_VALUE): List<Bitmap> {
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = PdfRenderer(pfd)
    return try {
        val count = minOf(renderer.pageCount, maxPages)
        (0 until count).map { i ->
            val page = renderer.openPage(i)
            // Render at ~2x the 72dpi page size for decent quality.
            val scale = 2f
            val bmp = Bitmap.createBitmap(
                (page.width * scale).toInt(),
                (page.height * scale).toInt(),
                Bitmap.Config.ARGB_8888,
            )
            // PDF pages have no background fill — without this the bitmap
            // stays transparent and looks blank after cropping.
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            bmp
        }
    } finally {
        renderer.close()
        pfd.close()
    }
}
