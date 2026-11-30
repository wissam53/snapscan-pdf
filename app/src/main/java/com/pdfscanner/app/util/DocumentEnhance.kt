package com.pdfscanner.app.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.roundToInt

private const val A4_PORTRAIT = 210f / 297f   // ≈ 0.7071
private const val A4_LANDSCAPE = 297f / 210f  // ≈ 1.4142

/**
 * Flatten illumination: estimate the lighting/shadow field as a heavily
 * blurred *luminance* plane, then apply one shared gain per pixel.
 * Paper goes white and shadows lift, but colored objects (stamps, seals,
 * highlights) keep their hue because R/G/B are scaled identically.
 */
fun flattenLighting(src: Bitmap): Bitmap {
    // Work on a small copy for the illumination estimate.
    val maxDim = 480
    val s = minOf(1f, maxDim.toFloat() / maxOf(src.width, src.height))
    val sw = (src.width * s).roundToInt().coerceAtLeast(1)
    val sh = (src.height * s).roundToInt().coerceAtLeast(1)
    val small = Bitmap.createScaledBitmap(src, sw, sh, true)

    // Luminance plane — color is intentionally discarded here so tinted
    // objects don't skew the lighting estimate.
    val spx = IntArray(sw * sh)
    small.getPixels(spx, 0, sw, 0, 0, sw, sh)
    small.recycle()
    val lum = IntArray(sw * sh) { i ->
        val p = spx[i]
        ((p shr 16 and 0xFF) * 77 + (p shr 8 and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
    }

    // Blur hard so text/edges average out; large radius captures page-size shadows.
    val blurred = boxBlurArray(
        lum, sw, sh,
        radius = (minOf(sw, sh) / 5).coerceIn(24, 120),
    )
    val grayPx = IntArray(sw * sh) { i ->
        val v = blurred[i]
        Color.rgb(v, v, v)
    }
    val illumSmall = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
    illumSmall.setPixels(grayPx, 0, sw, 0, 0, sw, sh)

    // Upscale illumination back to full res.
    val illum = Bitmap.createScaledBitmap(illumSmall, src.width, src.height, true)
    illumSmall.recycle()

    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val srcPx = IntArray(src.width * src.height)
    val illumPx = IntArray(src.width * src.height)
    src.getPixels(srcPx, 0, src.width, 0, 0, src.width, src.height)
    illum.getPixels(illumPx, 0, src.width, 0, 0, src.width, src.height)
    illum.recycle()

    // Gain LUT: full luminance flatten — paper reaches white, shadows lift
    // completely. Color is preserved because R/G/B share one gain.
    val gain = FloatArray(256) { i ->
        val v = i.coerceIn(30, 255)
        (255.0 / v).toFloat()
    }

    for (i in srcPx.indices) {
        val g = gain[illumPx[i] and 0xFF]
        val sp = srcPx[i]
        val r = ((sp shr 16 and 0xFF) * g).toInt()
        val gg = ((sp shr 8 and 0xFF) * g).toInt()
        val b = ((sp and 0xFF) * g).toInt()
        srcPx[i] = Color.rgb(r.coerceIn(0, 255), gg.coerceIn(0, 255), b.coerceIn(0, 255))
    }
    out.setPixels(srcPx, 0, src.width, 0, 0, src.width, src.height)
    return out
}

/** Letterbox to the nearest A4 aspect ratio with white padding. */
fun padToA4(src: Bitmap): Bitmap {
    val ratio = src.width.toFloat() / src.height
    val target = if (kotlin.math.abs(ratio - A4_PORTRAIT) < kotlin.math.abs(ratio - A4_LANDSCAPE))
        A4_PORTRAIT else A4_LANDSCAPE

    val targetW: Int
    val targetH: Int
    if (ratio > target) {
        // Too wide → pad top/bottom.
        targetW = src.width
        targetH = (src.width / target).roundToInt()
    } else {
        // Too tall → pad left/right.
        targetH = src.height
        targetW = (src.height * target).roundToInt()
    }
    if (targetW == src.width && targetH == src.height) return src

    val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    out.eraseColor(Color.WHITE)
    Canvas(out).drawBitmap(
        src, ((targetW - src.width) / 2f), ((targetH - src.height) / 2f),
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
    )
    return out
}

/** Longest side kept after enhancement — bounds per-page memory in the session. */
private const val MAX_OUTPUT_DIM = 2400

/** Full scan post-processing: remove shadows, normalize to A4. */
fun enhanceForScan(src: Bitmap): Bitmap {
    val flattened = flattenLighting(src)
    if (flattened != src) src.recycle()
    val padded = padToA4(flattened)
    if (padded != flattened) flattened.recycle()
    val maxDim = maxOf(padded.width, padded.height)
    if (maxDim <= MAX_OUTPUT_DIM) return padded
    val s = MAX_OUTPUT_DIM.toFloat() / maxDim
    val scaled = Bitmap.createScaledBitmap(
        padded,
        (padded.width * s).roundToInt(),
        (padded.height * s).roundToInt(),
        true,
    )
    padded.recycle()
    return scaled
}

/** Separable box blur on a single-channel int array, two passes. */
private fun boxBlurArray(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
    fun pass(srcArr: IntArray, horizontal: Boolean): IntArray {
        val out = IntArray(srcArr.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0
                for (k in -radius..radius) {
                    val xx = if (horizontal) (x + k).coerceIn(0, w - 1) else x
                    val yy = if (horizontal) y else (y + k).coerceIn(0, h - 1)
                    sum += srcArr[yy * w + xx]
                }
                out[y * w + x] = sum / (radius * 2 + 1)
            }
        }
        return out
    }

    val tmp = pass(src, horizontal = true)
    return pass(tmp, horizontal = false)
}
