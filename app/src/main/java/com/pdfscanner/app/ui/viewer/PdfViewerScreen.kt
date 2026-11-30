package com.pdfscanner.app.ui.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfscanner.app.data.DocumentStore
import com.pdfscanner.app.data.ScanDocument
import com.pdfscanner.app.util.openDocumentIntent
import com.pdfscanner.app.util.shareDocumentIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private const val MAX_PAGE_WIDTH = 1600

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(docId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val doc = remember(docId) {
        DocumentStore.list().firstOrNull { it.id == docId }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        doc?.name ?: "PDF",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (doc != null) {
                        val file = DocumentStore.fileFor(doc)
                        IconButton(onClick = {
                            runCatching { context.startActivity(openDocumentIntent(context, doc, file)) }
                                .onFailure {
                                    android.widget.Toast.makeText(
                                        context, "No PDF viewer found", android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                        }) {
                            Icon(Icons.Default.OpenInNew, "Open in another app")
                        }
                        IconButton(onClick = {
                            val send = shareDocumentIntent(context, doc, file)
                            runCatching {
                                context.startActivity(
                                    android.content.Intent.createChooser(send, "Share PDF")
                                )
                            }
                        }) {
                            Icon(Icons.Default.Share, "Share")
                        }
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        if (doc == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Document not found")
            }
        } else {
            PdfPages(
                file = DocumentStore.fileFor(doc),
                modifier = Modifier.padding(padding).navigationBarsPadding(),
            )
        }
    }
}

/** Keeps the PdfRenderer + its fd alive while pages render lazily on demand. */
private class PdfHandle(val renderer: PdfRenderer, val pfd: ParcelFileDescriptor) {
    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

@Composable
private fun PdfPages(file: File, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val pageWidthPx = with(density) {
        LocalConfiguration.current.screenWidthDp.dp.toPx().roundToInt()
    }

    // null = loading, -1 = failed, >=0 = page count.
    val pageCount by produceState<Int?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                activeHandle = PdfHandle(renderer, pfd)
                renderer.pageCount
            }.getOrDefault(-1)
        }
    }

    DisposableEffect(file) {
        onDispose {
            activeHandle?.close()
            activeHandle = null
        }
    }

    when {
        pageCount == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        pageCount!! <= 0 -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Couldn't read this PDF")
            }
        }
        else -> LazyColumn(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(8.dp),
        ) {
            items(pageCount!!, key = { it }) { pageIndex ->
                PdfPage(pageIndex, pageWidthPx)
            }
        }
    }
}

private var activeHandle: PdfHandle? = null

// PdfRenderer is not thread-safe — serialize page renders.
private val renderMutex = Mutex()

@Composable
private fun PdfPage(index: Int, targetWidthPx: Int) {
    val bmp by produceState<Bitmap?>(null, index) {
        value = withContext(Dispatchers.Default) {
            renderMutex.withLock {
                val handle = activeHandle ?: return@withLock null
                runCatching {
                    val page = handle.renderer.openPage(index)
                    try {
                        val scale = minOf(
                            targetWidthPx.toFloat() / page.width,
                            MAX_PAGE_WIDTH.toFloat() / page.width,
                        ).coerceAtLeast(0.5f)
                        val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                        val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        out.eraseColor(Color.WHITE)
                        page.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        out
                    } finally {
                        page.close()
                    }
                }.getOrNull()
            }
        }
    }

    if (bmp != null) {
        Image(
            bitmap = bmp!!.asImageBitmap(),
            contentDescription = "Page ${index + 1}",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
    }
}
