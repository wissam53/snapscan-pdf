package com.pdfscanner.app.ui.crop

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pdfscanner.app.util.cropTo
import kotlin.math.min
import kotlin.math.roundToInt

/** Crop rectangle in bitmap pixel coordinates. Fields are snapshot state so drags recompose. */
class CropRect(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
) {
    var left by mutableFloatStateOf(left)
    var top by mutableFloatStateOf(top)
    var right by mutableFloatStateOf(right)
    var bottom by mutableFloatStateOf(bottom)

    fun toRect() = Rect(
        left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt()
    )

    fun constrain(w: Int, h: Int, minSize: Float) {
        left = left.coerceIn(0f, w - minSize)
        top = top.coerceIn(0f, h - minSize)
        right = right.coerceIn(left + minSize, w.toFloat())
        bottom = bottom.coerceIn(top + minSize, h.toFloat())
    }
}

enum class Handle { TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT }

@Composable
fun CropScreen(bitmap: Bitmap, onDone: (Bitmap) -> Unit, onCancel: () -> Unit) {
    val density = LocalDensity.current
    // Inset the initial crop so edge handles don't sit inside the system
    // back-gesture zone; users can still drag outward if they want full bleed.
    val rect = remember {
        val m = min(bitmap.width, bitmap.height) * 0.04f
        mutableStateOf(CropRect(m, m, bitmap.width - m, bitmap.height - m))
    }
    val initialRect = remember {
        CropRect(rect.value.left, rect.value.top, rect.value.right, rect.value.bottom)
    }
    val r = rect.value
    val modified = kotlin.math.abs(r.left - initialRect.left) > 1f ||
        kotlin.math.abs(r.top - initialRect.top) > 1f ||
        kotlin.math.abs(r.right - initialRect.right) > 1f ||
        kotlin.math.abs(r.bottom - initialRect.bottom) > 1f
    var showDiscard by remember { mutableStateOf(false) }

    fun requestClose() {
        if (modified) showDiscard = true else onCancel()
    }

    BackHandler { requestClose() }
    // Minimum crop size as ~4% of the smaller image dimension (bitmap px).
    val minSize = min(bitmap.width, bitmap.height) * 0.04f
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    // Keep the OS back gesture from stealing drags that start on a crop handle.
    val view = LocalView.current
    val handleBounds = remember { mutableStateMapOf<Handle, androidx.compose.ui.geometry.Rect>() }
    fun updateGestureExclusions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            view.systemGestureExclusionRects = handleBounds.values.map { b ->
                // Inflate a little; bounds are window coords, view coords are close enough.
                android.graphics.Rect(
                    (b.left - 12f).toInt(), (b.top - 12f).toInt(),
                    (b.right + 12f).toInt(), (b.bottom + 12f).toInt(),
                )
            }
        }
    }
    val reportBounds: (Handle, androidx.compose.ui.geometry.Rect) -> Unit = { h, b ->
        handleBounds[h] = b
        updateGestureExclusions()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val availW = constraints.maxWidth.toFloat()
        val availH = constraints.maxHeight.toFloat()
        val scale = min(availW / bitmap.width, availH / bitmap.height)
        val dispW = bitmap.width * scale
        val dispH = bitmap.height * scale

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { requestClose() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Text("Adjust crop", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Button(onClick = {
                    r.constrain(bitmap.width, bitmap.height, minSize)
                    onDone(bitmap.cropTo(r.toRect()))
                }) { Text("Apply") }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    // Pan/zoom on the backdrop; drags inside the crop rect or on
                    // handles are consumed by those children first.
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            val newZoom = (zoom * zoomChange).coerceIn(1f, 5f)
                            var nx = panX + pan.x
                            var ny = panY + pan.y
                            val maxX = (dispW * newZoom - availW).coerceAtLeast(0f) / 2f + 80f
                            val maxY = (dispH * newZoom - availH).coerceAtLeast(0f) / 2f + 80f
                            nx = nx.coerceIn(-maxX, maxX)
                            ny = ny.coerceIn(-maxY, maxY)
                            if (newZoom <= 1f) { nx = 0f; ny = 0f }
                            zoom = newZoom
                            panX = nx
                            panY = ny
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(
                            with(density) { dispW.toDp() },
                            with(density) { dispH.toDp() },
                        )
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = panX
                            translationY = panY
                        }
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Dimmed surround (4 strips) + crop border.
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val l = r.left * scale
                        val t = r.top * scale
                        val rr = r.right * scale
                        val b = r.bottom * scale
                        val dim = Color.Black.copy(alpha = 0.55f)
                        val w = size.width
                        val h = size.height
                        drawRect(dim, topLeft = Offset.Zero, size = Size(w, t))
                        drawRect(dim, topLeft = Offset(0f, b), size = Size(w, h - b))
                        drawRect(dim, topLeft = Offset(0f, t), size = Size(l, b - t))
                        drawRect(dim, topLeft = Offset(rr, t), size = Size(w - rr, b - t))
                        drawRect(
                            Color(0xFF4FC3F7),
                            topLeft = Offset(l, t),
                            size = Size(rr - l, b - t),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }

                    // Drag inside the rect to move it.
                    Box(
                        modifier = Modifier
                            .offset { IntOffset((r.left * scale).roundToInt(), (r.top * scale).roundToInt()) }
                            .size(
                                with(density) { ((r.right - r.left) * scale).toDp() },
                                with(density) { ((r.bottom - r.top) * scale).toDp() },
                            )
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / scale
                                    val dy = dragAmount.y / scale
                                    val w = r.right - r.left
                                    val h = r.bottom - r.top
                                    r.left = (r.left + dx).coerceIn(0f, bitmap.width - w)
                                    r.top = (r.top + dy).coerceIn(0f, bitmap.height - h)
                                    r.right = r.left + w
                                    r.bottom = r.top + h
                                }
                            }
                    )

                    CropHandle(Handle.TOP_LEFT, r, scale, density, reportBounds) { dx, dy ->
                        r.left = (r.left + dx).coerceIn(0f, r.right - minSize)
                        r.top = (r.top + dy).coerceIn(0f, r.bottom - minSize)
                    }
                    CropHandle(Handle.TOP, r, scale, density, reportBounds) { _, dy ->
                        r.top = (r.top + dy).coerceIn(0f, r.bottom - minSize)
                    }
                    CropHandle(Handle.TOP_RIGHT, r, scale, density, reportBounds) { dx, dy ->
                        r.right = (r.right + dx).coerceIn(r.left + minSize, bitmap.width.toFloat())
                        r.top = (r.top + dy).coerceIn(0f, r.bottom - minSize)
                    }
                    CropHandle(Handle.RIGHT, r, scale, density, reportBounds) { dx, _ ->
                        r.right = (r.right + dx).coerceIn(r.left + minSize, bitmap.width.toFloat())
                    }
                    CropHandle(Handle.BOTTOM_RIGHT, r, scale, density, reportBounds) { dx, dy ->
                        r.right = (r.right + dx).coerceIn(r.left + minSize, bitmap.width.toFloat())
                        r.bottom = (r.bottom + dy).coerceIn(r.top + minSize, bitmap.height.toFloat())
                    }
                    CropHandle(Handle.BOTTOM, r, scale, density, reportBounds) { _, dy ->
                        r.bottom = (r.bottom + dy).coerceIn(r.top + minSize, bitmap.height.toFloat())
                    }
                    CropHandle(Handle.BOTTOM_LEFT, r, scale, density, reportBounds) { dx, dy ->
                        r.left = (r.left + dx).coerceIn(0f, r.right - minSize)
                        r.bottom = (r.bottom + dy).coerceIn(r.top + minSize, bitmap.height.toFloat())
                    }
                    CropHandle(Handle.LEFT, r, scale, density, reportBounds) { dx, _ ->
                        r.left = (r.left + dx).coerceIn(0f, r.right - minSize)
                    }
                }
            }
        }
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard crop?") },
            text = { Text("Your crop adjustments won't be applied.") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscard = false
                    onCancel()
                }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) { Text("Keep editing") }
            },
        )
    }
}

@Composable
private fun CropHandle(
    handle: Handle,
    rect: CropRect,
    scale: Float,
    density: androidx.compose.ui.unit.Density,
    onBounds: (Handle, androidx.compose.ui.geometry.Rect) -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    val sizePx = 28.dp
    val half = with(density) { sizePx.toPx() } / 2f
    val (cx, cy) = when (handle) {
        Handle.TOP_LEFT -> rect.left * scale to rect.top * scale
        Handle.TOP -> (rect.left + rect.right) / 2f * scale to rect.top * scale
        Handle.TOP_RIGHT -> rect.right * scale to rect.top * scale
        Handle.RIGHT -> rect.right * scale to (rect.top + rect.bottom) / 2f * scale
        Handle.BOTTOM_RIGHT -> rect.right * scale to rect.bottom * scale
        Handle.BOTTOM -> (rect.left + rect.right) / 2f * scale to rect.bottom * scale
        Handle.BOTTOM_LEFT -> rect.left * scale to rect.bottom * scale
        Handle.LEFT -> rect.left * scale to (rect.top + rect.bottom) / 2f * scale
    }
    Box(
        modifier = Modifier
            .offset { IntOffset((cx - half).roundToInt(), (cy - half).roundToInt()) }
            .size(sizePx)
            .onGloballyPositioned { onBounds(handle, it.boundsInWindow()) }
            .background(Color(0xFF4FC3F7), RoundedCornerShape(4.dp))
            .pointerInput(handle) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x / scale, dragAmount.y / scale)
                }
            }
    )
}
