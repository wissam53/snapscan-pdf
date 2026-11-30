package com.pdfscanner.app.ui.review

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.pdfscanner.app.data.DocumentStore
import com.pdfscanner.app.data.ScanPage
import com.pdfscanner.app.data.ScanSession
import com.pdfscanner.app.util.exportJpegs
import com.pdfscanner.app.util.withAdjustments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    onBack: () -> Unit,
    onCrop: (Int) -> Unit,
    onAddPages: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }
    val editingDoc = ScanSession.editingDoc
    var exporting by remember { mutableStateOf(false) }
    var exportMsg by remember { mutableStateOf<String?>(null) }
    var filterIndex by remember { mutableIntStateOf(-1) }
    var showNameDialog by remember { mutableStateOf(false) }
    var selectMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingDeleteIndex by remember { mutableStateOf<Int?>(null) }
    var showDiscard by remember { mutableStateOf(false) }
    var exportAsPdf by remember { mutableStateOf<Boolean?>(null) }

    // Drag-reorder state
    var dragIndex by remember { mutableStateOf<Int?>(null) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    fun defaultName() = editingDoc?.name
        ?: ("Scan_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()))

    fun filteredBitmaps(): List<Bitmap> = ScanSession.pages.map { page ->
        page.bitmap.withAdjustments(page.grayscale, page.brightness, page.contrast)
    }

    fun doExport(asPdf: Boolean, name: String? = null) {
        if (exporting || ScanSession.pages.isEmpty()) return
        exporting = true
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    if (asPdf) {
                        val bitmaps = filteredBitmaps()
                        val doc = editingDoc
                        if (doc != null) {
                            DocumentStore.updatePdf(doc, name ?: doc.name, bitmaps)
                            "PDF updated"
                        } else {
                            DocumentStore.savePdf(name ?: defaultName(), bitmaps)
                            "PDF saved"
                        }
                    } else {
                        val names = exportJpegs(context, filteredBitmaps(), name)
                        "${names.size} JPGs saved to Downloads"
                    }
                }
            }
            exporting = false
            exportMsg = result.fold(
                onSuccess = { it },
                onFailure = { "Export failed: ${it.message}" },
            )
            if (asPdf && result.isSuccess) onBack()
        }
    }

    exportMsg?.let { msg ->
        LaunchedEffect(msg) {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            exportMsg = null
        }
    }

    // One-shot notice set by the importer (e.g. page cap hit).
    LaunchedEffect(Unit) {
        ScanSession.notice?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            ScanSession.notice = null
        }
    }

    fun requestBack() {
        if (ScanSession.dirty) showDiscard = true else onBack()
    }

    BackHandler { requestBack() }

    // Grid metrics for drag-reorder thresholds.
    val density = LocalDensity.current
    val screenWidthPx = with(density) {
        LocalConfiguration.current.screenWidthDp.dp.toPx()
    }
    val spacingPx = with(density) { 12.dp.toPx() }
    val hPadPx = with(density) { 24.dp.toPx() }
    val cellWidthPx = (screenWidthPx - hPadPx - spacingPx) / 2f
    val cellHeightPx = cellWidthPx / 0.707f
    val itemPitchPx = cellHeightPx + with(density) { 56.dp.toPx() } + spacingPx

    fun canMove(from: Int, delta: Int): Boolean {
        val to = from + delta
        if (to !in ScanSession.pages.indices) return false
        return when {
            delta == 2 || delta == -2 -> true                 // same column, other row
            delta == 1 -> from % 2 == 0 && to < ScanSession.pages.size  // right
            delta == -1 -> from % 2 == 1                     // left
            else -> false
        }
    }

    fun dragMove(dragIdx: Int, delta: Int) {
        val to = dragIdx + delta
        if (!canMove(dragIdx, delta)) return
        ScanSession.move(dragIdx, to)
    }

    // Pages removed but still undoable until the snackbar window closes.
    val trashPages = remember { mutableListOf<Pair<Int, com.pdfscanner.app.data.ScanPage>>() }

    fun deletePageAt(index: Int) {
        val page = ScanSession.pages.getOrNull(index) ?: return
        ScanSession.removeAt(index)
        selected = selected.filter { it != index }
            .map { if (it > index) it - 1 else it }.toSet()
        val removed = trashPages + (index to page)
        trashPages.clear()
        trashPages.addAll(removed)
        scope.launch {
            val res = snackbarHost.showSnackbar(
                message = "Page deleted",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long,
            )
            if (res == SnackbarResult.ActionPerformed) {
                removed.sortedByDescending { it.first }.forEach { (i, p) ->
                    ScanSession.pages.add(i.coerceAtMost(ScanSession.pages.size), p)
                }
            }
            trashPages.clear()
        }
    }

    fun onPageDrag(dx: Float, dy: Float) {
        dragAccumX += dx
        dragAccumY += dy
        var cur = dragIndex ?: return
        while (dragAccumY > itemPitchPx / 2 && canMove(cur, 2)) {
            dragMove(cur, 2); cur += 2; dragAccumY -= itemPitchPx
        }
        while (dragAccumY < -itemPitchPx / 2 && canMove(cur, -2)) {
            dragMove(cur, -2); cur -= 2; dragAccumY += itemPitchPx
        }
        while (dragAccumX > cellWidthPx / 2 && canMove(cur, 1)) {
            dragMove(cur, 1); cur += 1; dragAccumX -= cellWidthPx
        }
        while (dragAccumX < -cellWidthPx / 2 && canMove(cur, -1)) {
            dragMove(cur, -1); cur -= 1; dragAccumX += cellWidthPx
        }
        dragIndex = cur
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            selectMode -> "${selected.size} selected"
                            editingDoc != null -> "Edit PDF"
                            else -> "Review (${ScanSession.pages.size} pages)"
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectMode) {
                            selectMode = false
                            selected = emptySet()
                        } else requestBack()
                    }) {
                        Icon(
                            if (selectMode) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                            "Back",
                        )
                    }
                },
                actions = {
                    if (selectMode) {
                        TextButton(onClick = {
                            selected = if (selected.size == ScanSession.pages.size) emptySet()
                            else ScanSession.pages.indices.toSet()
                        }) {
                            Text(if (selected.size == ScanSession.pages.size) "None" else "All")
                        }
                        IconButton(
                            onClick = { confirmDelete = true },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Icon(Icons.Default.Delete, "Delete selected")
                        }
                    } else {
                        IconButton(onClick = onAddPages) {
                            Icon(Icons.Default.AddPhotoAlternate, "Add pages")
                        }
                        TextButton(onClick = { selectMode = true },
                            enabled = ScanSession.pages.isNotEmpty()) {
                            Text("Select")
                        }
                    }
                },
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = { exportAsPdf = true; showNameDialog = true },
                    enabled = !exporting && ScanSession.pages.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    if (exporting && exportAsPdf == true) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(if (editingDoc != null) "Save changes" else "Save PDF")
                    }
                }
                OutlinedButton(
                    onClick = { exportAsPdf = false; showNameDialog = true },
                    enabled = !exporting && ScanSession.pages.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    if (exporting && exportAsPdf == false) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Save JPGs")
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            // Freeze scrolling while a page is being drag-reordered so the
            // list doesn't jump out from under the user's finger.
            userScrollEnabled = dragIndex == null,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(ScanSession.pages, key = { _, p -> p.id }) { index, page ->
                PageCard(
                    index = index,
                    page = page,
                    pageCount = ScanSession.pages.size,
                    selected = index in selected,
                    selectMode = selectMode,
                    isDragging = dragIndex == index,
                    dragOffsetX = if (dragIndex == index) dragAccumX else 0f,
                    dragOffsetY = if (dragIndex == index) dragAccumY else 0f,
                    onClick = {
                        if (selectMode) {
                            selected = if (index in selected) selected - index
                            else selected + index
                        }
                    },
                    onDragStart = { i ->
                        dragIndex = i
                        dragAccumX = 0f
                        dragAccumY = 0f
                    },
                    onDrag = { dx, dy -> onPageDrag(dx, dy) },
                    onDragEnd = {
                        dragIndex = null
                        dragAccumX = 0f
                        dragAccumY = 0f
                    },
                    onCrop = { if (!selectMode) onCrop(index) },
                    onDelete = { pendingDeleteIndex = index },
                    onFilters = { if (!selectMode) filterIndex = index },
                )
            }
        }
    }

    if (showNameDialog) {
        var name by remember { mutableStateOf(defaultName()) }
        val asPdf = exportAsPdf != false
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = {
                Text(
                    when {
                        !asPdf -> "Name these JPGs"
                        editingDoc != null -> "Rename PDF"
                        else -> "Name this PDF"
                    }
                )
            },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(if (asPdf) "File name" else "File name prefix") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showNameDialog = false
                    doExport(asPdf, name)
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your edits won't be saved.") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscard = false
                    ScanSession.clear()
                    onBack()
                }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) { Text("Keep editing") }
            },
        )
    }

    pendingDeleteIndex?.let { index ->
        AlertDialog(
            onDismissRequest = { pendingDeleteIndex = null },
            title = { Text("Delete page ${index + 1}?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    deletePageAt(index)
                    pendingDeleteIndex = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteIndex = null }) { Text("Cancel") }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${selected.size} page(s)?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    selected.sortedDescending().forEach { ScanSession.removeAt(it) }
                    selected = emptySet()
                    selectMode = false
                    confirmDelete = false
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    if (filterIndex in ScanSession.pages.indices) {
        FilterDialog(
            page = ScanSession.pages[filterIndex],
            onRotate = { ScanSession.rotateAt(filterIndex) },
            onDuplicate = { ScanSession.duplicateAt(filterIndex) },
            onChanged = { ScanSession.dirty = true },
            onDismiss = { filterIndex = -1 },
        )
    }
}

@Composable
private fun PageCard(
    index: Int,
    page: ScanPage,
    pageCount: Int,
    selected: Boolean,
    selectMode: Boolean,
    isDragging: Boolean,
    dragOffsetX: Float,
    dragOffsetY: Float,
    onClick: () -> Unit,
    onDragStart: (Int) -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onCrop: () -> Unit,
    onDelete: () -> Unit,
    onFilters: () -> Unit,
) {
    val currentIndex by rememberUpdatedState(index)
    Card(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer {
                translationX = dragOffsetX
                translationY = dragOffsetY
            }
            .clickable(onClick = onClick),
    ) {
        Column {
            Box {
                Image(
                    bitmap = previewBitmap(page),
                    contentDescription = "Page ${index + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.707f)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                )
                // Page number badge
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        "${index + 1}",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (selectMode) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { onClick() },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(28.dp),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Drag handle — press and drag immediately to reorder.
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .pointerInput(page.id) {
                            detectDragGestures(
                                onDragStart = { onDragStart(currentIndex) },
                                onDragEnd = { onDragEnd() },
                                onDragCancel = { onDragEnd() },
                            ) { change, dragAmount ->
                                change.consume()
                                onDrag(dragAmount.x, dragAmount.y)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.DragHandle,
                        "Drag to reorder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("${index + 1}", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                if (!selectMode) {
                    IconButton(onClick = onCrop) {
                        Icon(Icons.Default.Crop, "Re-crop")
                    }
                    IconButton(onClick = onFilters) {
                        Icon(Icons.Default.Tune, "Filters")
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, "Delete")
                }
            }
        }
    }
}

/** Downscaled, filter-applied preview so sliders update live without full-res recompute. */
@Composable
private fun previewBitmap(page: ScanPage): ImageBitmap {
    val bmp by produceState(page.bitmap.asImageBitmap(), page.bitmap, page.grayscale, page.brightness, page.contrast) {
        value = withContext(Dispatchers.Default) {
            val maxDim = 1000
            val scale = minOf(1f, maxDim.toFloat() / maxOf(page.bitmap.width, page.bitmap.height))
            val src = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    page.bitmap,
                    (page.bitmap.width * scale).toInt(),
                    (page.bitmap.height * scale).toInt(),
                    true,
                )
            } else page.bitmap
            src.withAdjustments(page.grayscale, page.brightness, page.contrast).asImageBitmap()
        }
    }
    return bmp
}

@Composable
private fun FilterDialog(
    page: ScanPage,
    onRotate: () -> Unit,
    onDuplicate: () -> Unit,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Page tools") },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Grayscale")
                    Switch(
                        checked = page.grayscale,
                        onCheckedChange = { page.grayscale = it; onChanged() },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Brightness")
                    Text(
                        page.brightness.roundToInt().toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Slider(
                    value = page.brightness,
                    onValueChange = { page.brightness = it; onChanged() },
                    valueRange = -100f..100f,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Contrast")
                    Text(
                        page.contrast.roundToInt().toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Slider(
                    value = page.contrast,
                    onValueChange = { page.contrast = it; onChanged() },
                    valueRange = -100f..100f,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRotate) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Rotate 90°")
                    }
                    OutlinedButton(onClick = onDuplicate) {
                        Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Duplicate")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
