package com.pdfscanner.app.ui.home

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfscanner.app.data.DocumentStore
import com.pdfscanner.app.data.ScanDocument
import com.pdfscanner.app.data.ScanSession
import com.pdfscanner.app.util.pdfPageCount
import com.pdfscanner.app.util.pdfToBitmaps
import com.pdfscanner.app.util.shareDocumentIntent
import androidx.compose.material3.OutlinedTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_EDIT_PAGES = 50

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onScan: () -> Unit,
    onOpen: (ScanDocument) -> Unit,
    onEdit: (ScanDocument, List<android.graphics.Bitmap>) -> Unit,
    onConvert: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }
    var docs by remember { mutableStateOf(DocumentStore.list()) }
    var selection by remember { mutableStateOf(setOf<String>()) }
    var selectMode by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ScanDocument?>(null) }
    var openingDoc by remember { mutableStateOf<ScanDocument?>(null) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var sortExpanded by remember { mutableStateOf(false) }
    var sortMode by remember { mutableIntStateOf(0) } // 0 = newest, 1 = name, 2 = size

    fun openForEdit(doc: ScanDocument) {
        if (openingDoc != null) return
        openingDoc = doc
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    val file = DocumentStore.fileFor(doc)
                    val total = runCatching { pdfPageCount(file) }.getOrDefault(0)
                    if (total > MAX_EDIT_PAGES) {
                        ScanSession.notice = "Showing first $MAX_EDIT_PAGES of $total pages"
                    }
                    pdfToBitmaps(file, maxPages = MAX_EDIT_PAGES)
                }
            }
            openingDoc = null
            result.fold(
                onSuccess = { bitmaps ->
                    if (bitmaps.isEmpty()) {
                        Toast.makeText(context, "Couldn't read this PDF", Toast.LENGTH_SHORT).show()
                    } else {
                        onEdit(doc, bitmaps)
                    }
                },
                onFailure = {
                    Toast.makeText(context, "Couldn't open PDF: ${it.message}", Toast.LENGTH_LONG).show()
                },
            )
        }
    }

    // Deferred delete: hide immediately, really delete after the snackbar
    // window so Undo can restore without touching the store.
    fun deleteDocs(ids: Set<String>) {
        val removed = docs.filter { it.id in ids }
        if (removed.isEmpty()) return
        docs = docs.filterNot { it.id in ids }
        selection = emptySet()
        selectMode = false
        scope.launch {
            val msg = if (removed.size == 1) {
                "Deleted \"${removed.first().name}\""
            } else "Deleted ${removed.size} documents"
            val res = snackbarHost.showSnackbar(
                message = msg,
                actionLabel = "Undo",
                duration = SnackbarDuration.Long,
            )
            if (res != SnackbarResult.ActionPerformed) {
                DocumentStore.delete(ids)
            }
            docs = DocumentStore.list()
        }
    }

    val visibleDocs = docs
        .filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
        .sortedWith(
            when (sortMode) {
                1 -> compareBy<ScanDocument> { it.name.lowercase() }
                2 -> compareByDescending<ScanDocument> { it.sizeBytes }
                else -> compareByDescending { it.createdAt }
            }
        )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search documents") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Column {
                            Text(if (selectMode) "${selection.size} selected" else "Documents")
                            if (!selectMode && docs.isNotEmpty()) {
                                Text(
                                    "${docs.size} PDF${if (docs.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                actions = {
                    if (selectMode) {
                        TextButton(onClick = {
                            selection = if (selection.size == docs.size) emptySet()
                            else docs.map { it.id }.toSet()
                        }) {
                            Text(if (selection.size == docs.size) "None" else "All")
                        }
                        IconButton(onClick = { confirmDelete = true }, enabled = selection.isNotEmpty()) {
                            Icon(Icons.Default.Delete, "Delete selected")
                        }
                        IconButton(onClick = {
                            selectMode = false
                            selection = emptySet()
                        }) {
                            Icon(Icons.Default.Close, "Cancel selection")
                        }
                    } else {
                        IconButton(onClick = {
                            sortExpanded = true
                        }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, "Sort")
                        }
                        DropdownMenu(
                            expanded = sortExpanded,
                            onDismissRequest = { sortExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Newest first") },
                                onClick = { sortMode = 0; sortExpanded = false },
                            )
                            DropdownMenuItem(
                                text = { Text("Name A–Z") },
                                onClick = { sortMode = 1; sortExpanded = false },
                            )
                            DropdownMenuItem(
                                text = { Text("Largest first") },
                                onClick = { sortMode = 2; sortExpanded = false },
                            )
                        }
                        IconButton(onClick = {
                            searching = !searching
                            if (!searching) query = ""
                        }) {
                            Icon(Icons.Default.Search, "Search")
                        }
                        IconButton(onClick = onConvert) {
                            Icon(Icons.Default.PhotoLibrary, "Convert images to PDF")
                        }
                        TextButton(
                            onClick = { selectMode = true },
                            enabled = docs.isNotEmpty(),
                        ) { Text("Select") }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onScan,
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Scan") },
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        if (docs.isEmpty()) {
            EmptyState(modifier = Modifier.padding(padding))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (visibleDocs.isEmpty()) {
                    item {
                        Text(
                            "No documents match \"$query\"",
                            modifier = Modifier.padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(visibleDocs, key = { it.id }) { doc ->
                    DocumentCard(
                        doc = doc,
                        selected = doc.id in selection,
                        selectMode = selectMode,
                        onClick = {
                            if (selectMode) {
                                selection = if (doc.id in selection) selection - doc.id
                                else selection + doc.id
                            } else {
                                onOpen(doc)
                            }
                        },
                        onLongClick = {
                            selectMode = true
                            selection = setOf(doc.id)
                        },
                        onShare = { shareDoc(context, doc) },
                        onEdit = { openForEdit(doc) },
                        onDelete = { pendingDelete = doc },
                    )
                }
            }
        }
    }

    openingDoc?.let { doc ->
        androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                    Text("Opening \"${doc.name}\"…")
                }
            }
        }
    }

    pendingDelete?.let { doc ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete \"${doc.name}\"?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    deleteDocs(setOf(doc.id))
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${selection.size} document(s)?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    deleteDocs(selection)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(44.dp),
            )
        }
        androidx.compose.foundation.layout.Spacer(Modifier.size(20.dp))
        Text("No documents yet", style = MaterialTheme.typography.titleMedium)
        androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        Text(
            "Scan a document and it will appear here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentCard(
    doc: ScanDocument,
    selected: Boolean,
    selectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectMode) {
                Checkbox(checked = selected, onCheckedChange = { onClick() })
            }

            val thumb = remember(doc.id) { DocumentStore.thumbFor(doc) }
            val thumbBmp by produceState<android.graphics.Bitmap?>(null, thumb) {
                value = withContext(Dispatchers.IO) {
                    thumb?.takeIf { it.exists() }?.let {
                        BitmapFactory.decodeFile(it.absolutePath)
                    }
                }
            }
            val thumbImage = thumbBmp?.asImageBitmap()
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbImage != null) {
                    Image(
                        bitmap = thumbImage,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        Icons.Default.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp),
            ) {
                Text(
                    doc.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${DocumentStore.formatDate(doc.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${doc.pageCount} page${if (doc.pageCount == 1) "" else "s"} · ${DocumentStore.formatSize(doc.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!selectMode) {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        "Edit",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(
                        Icons.Default.Share,
                        "Share",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        "Delete",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun shareDoc(context: Context, doc: ScanDocument) {
    val file = DocumentStore.fileFor(doc)
    if (!file.exists()) {
        Toast.makeText(context, "File missing", Toast.LENGTH_SHORT).show()
        return
    }
    val send = shareDocumentIntent(context, doc, file)
    runCatching { context.startActivity(Intent.createChooser(send, "Share PDF")) }
        .onFailure { Toast.makeText(context, "Cannot share", Toast.LENGTH_SHORT).show() }
}
