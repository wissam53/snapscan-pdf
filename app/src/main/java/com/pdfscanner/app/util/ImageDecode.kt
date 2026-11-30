package com.pdfscanner.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns

/** Decode an image URI, downscaled so the longest side is at most maxDim px. */
fun decodeImageUri(context: Context, uri: Uri, maxDim: Int = 2200): Bitmap? {
    return runCatching {
        // First pass: bounds only.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream1 = context.contentResolver.openInputStream(uri)
            ?: return null
        stream1.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) > maxDim) {
            sample *= 2
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val stream2 = context.contentResolver.openInputStream(uri)
        val bmp = stream2?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
        bmp
    }.getOrNull()
}

fun displayName(context: Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "image"
