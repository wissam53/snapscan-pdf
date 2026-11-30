package com.pdfscanner.app.ui.convert

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pdfscanner.app.data.ScanSession
import com.pdfscanner.app.util.decodeImageUri
import com.pdfscanner.app.util.enhanceForScan
import com.pdfscanner.app.util.imagesInTree
import com.pdfscanner.app.util.pdfPageCount
import com.pdfscanner.app.util.pdfToBitmaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_IMPORT_PAGES = 50
private const val MAX_IMAGES = 40
private const val IMPORT_MAX_DIM = 1800

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConvertScreen(onBack: () -> Unit, onReady: (List<Bitmap>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    fun deliver(bitmaps: List<Bitmap>) {
        if (bitmaps.isEmpty()) {
            status = "No images found"
            return
        }
        onReady(bitmaps)
    }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        status = "Loading ${uris.size} image(s)…"
        scope.launch {
            val capped = uris.take(MAX_IMAGES)
            if (capped.size < uris.size) {
                ScanSession.notice = "Loaded first ${capped.size} of ${uris.size} images"
            }
            val bitmaps = withContext(Dispatchers.Default) {
                capped.mapNotNull { decodeImageUri(context, it, IMPORT_MAX_DIM) }
                    .map { enhanceForScan(it) }
            }
            busy = false
            deliver(bitmaps)
        }
    }

    val pickPdf = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        status = "Loading PDF…"
        scope.launch {
            val bitmaps = withContext(Dispatchers.Default) {
                val file = java.io.File(context.cacheDir, "import.pdf")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { input.copyTo(it) }
                }
                val total = runCatching { pdfPageCount(file) }.getOrDefault(0)
                if (total > MAX_IMPORT_PAGES) {
                    ScanSession.notice = "Showing first $MAX_IMPORT_PAGES of $total pages"
                }
                pdfToBitmaps(file, maxPages = MAX_IMPORT_PAGES)
            }
            busy = false
            deliver(bitmaps)
        }
    }

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        // Keep read access only for this session's conversion.
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        busy = true
        status = "Scanning folder…"
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    val uris = imagesInTree(context, treeUri)
                    // Folder imports decode smaller + fewer to bound memory.
                    val capped = uris.take(MAX_IMAGES)
                    if (capped.size < uris.size) {
                        ScanSession.notice = "Loaded first ${capped.size} of ${uris.size} images"
                    }
                    status = "Loading ${capped.size} image(s)…"
                    capped.mapNotNull { decodeImageUri(context, it, IMPORT_MAX_DIM) }
                        .map { enhanceForScan(it) }
                }
            }
            busy = false
            result.fold(
                onSuccess = { deliver(it) },
                onFailure = { status = "Couldn't read that folder: ${it.message}" },
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Convert to PDF") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Turn existing images into a PDF — reorder, crop, and filter them first.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))

            if (busy) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text(status ?: "Working…")
            } else {
                ImportCard(
                    icon = Icons.Default.AddPhotoAlternate,
                    title = "Choose images",
                    subtitle = "Pick one or more photos from your gallery",
                    onClick = { pickImages.launch("image/*") },
                )
                Spacer(Modifier.height(16.dp))
                ImportCard(
                    icon = Icons.Default.PictureAsPdf,
                    title = "Import a PDF",
                    subtitle = "Edit pages of an existing PDF file",
                    onClick = { pickPdf.launch(arrayOf("application/pdf")) },
                )
                Spacer(Modifier.height(16.dp))
                ImportCard(
                    icon = Icons.Default.CreateNewFolder,
                    title = "Choose a folder",
                    subtitle = "Convert images in a folder (up to $MAX_IMAGES)",
                    onClick = { pickFolder.launch(null) },
                )
                status?.let {
                    Spacer(Modifier.height(16.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ImportCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Column(modifier = Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
