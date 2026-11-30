package com.pdfscanner.app.util

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.roundToInt

/** Apply brightness/contrast/grayscale. Returns a new bitmap; caller recycles the old one if desired. */
fun Bitmap.withAdjustments(
    grayscale: Boolean = false,
    brightness: Float = 0f, // -100..100
    contrast: Float = 0f,   // -100..100
): Bitmap {
    if (!grayscale && brightness == 0f && contrast == 0f) return this

    val cm = ColorMatrix()

    if (grayscale) {
        cm.setSaturation(0f)
    }

    // Contrast: scale around 0.5 pivot, then brightness offset.
    if (contrast != 0f) {
        val c = (contrast / 100f * 1.5f + 1f).coerceIn(0f, 2.5f)
        cm.postConcat(ColorMatrix(floatArrayOf(
            c, 0f, 0f, 0f, (1f - c) * 0.5f * 255f,
            0f, c, 0f, 0f, (1f - c) * 0.5f * 255f,
            0f, 0f, c, 0f, (1f - c) * 0.5f * 255f,
            0f, 0f, 0f, 1f, 0f,
        )))
    }

    if (brightness != 0f) {
        val b = brightness / 100f * 80f
        cm.postConcat(ColorMatrix(floatArrayOf(
            1f, 0f, 0f, 0f, b,
            0f, 1f, 0f, 0f, b,
            0f, 0f, 1f, 0f, b,
            0f, 0f, 0f, 1f, 0f,
        )))
    }

    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvasPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(cm)
    }
    android.graphics.Canvas(out).drawBitmap(this, 0f, 0f, canvasPaint)
    return out
}

fun Bitmap.cropTo(rect: android.graphics.Rect): Bitmap {
    val l = rect.left.coerceIn(0, width - 1)
    val t = rect.top.coerceIn(0, height - 1)
    val r = rect.right.coerceIn(l + 1, width)
    val b = rect.bottom.coerceIn(t + 1, height)
    return Bitmap.createBitmap(this, l, t, r - l, b - t)
}
