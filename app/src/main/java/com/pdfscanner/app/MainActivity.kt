package com.pdfscanner.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.pdfscanner.app.data.DocumentStore
import com.pdfscanner.app.data.ScanDocument
import com.pdfscanner.app.data.ScanSession
import com.pdfscanner.app.ui.convert.ConvertScreen
import com.pdfscanner.app.ui.crop.CropScreen
import com.pdfscanner.app.ui.home.HomeScreen
import com.pdfscanner.app.ui.review.ReviewScreen
import com.pdfscanner.app.ui.scanner.ScannerScreen
import com.pdfscanner.app.ui.viewer.PdfViewerScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DocumentStore.init(this)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme(
                    primary = Color(0xFF81C784),
                    onPrimary = Color(0xFF00390A),
                    primaryContainer = Color(0xFF1B5E20),
                    onPrimaryContainer = Color(0xFFC8EFC4),
                    secondary = Color(0xFFBECAB6),
                    secondaryContainer = Color(0xFF3F4A3C),
                    onSecondaryContainer = Color(0xFFDEE4DA),
                    surface = Color(0xFF101410),
                    surfaceVariant = Color(0xFF2A2F28),
                    background = Color(0xFF101410),
                ) else lightColorScheme(
                    primary = Color(0xFF2E7D32),
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFC8E6C9),
                    onPrimaryContainer = Color(0xFF0B3D0F),
                    secondary = Color(0xFF56624B),
                    secondaryContainer = Color(0xFFDAE5D5),
                    onSecondaryContainer = Color(0xFF131F11),
                    surface = Color(0xFFF7FBF4),
                    surfaceVariant = Color(0xFFE1E5DC),
                ),
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val nav = rememberNavController()
                    NavHost(navController = nav, startDestination = "home") {
                        composable("home") {
                            HomeScreen(
                                onScan = { nav.navigate("scanner") },
                                onOpen = { doc -> nav.navigate("view/${doc.id}") },
                                onConvert = { nav.navigate("convert") },
                                onEdit = { doc, bitmaps ->
                                    ScanSession.clear()
                                    ScanSession.addAll(bitmaps)
                                    // startEdit after addAll so the loaded pages
                                    // don't count as unsaved changes.
                                    ScanSession.startEdit(doc)
                                    nav.navigate("review")
                                },
                            )
                        }
                        composable("convert") {
                            ConvertScreen(
                                onBack = { nav.popBackStack() },
                                onReady = { bitmaps ->
                                    ScanSession.clear()
                                    ScanSession.addAll(bitmaps)
                                    nav.navigate("review") {
                                        popUpTo("convert") { inclusive = true }
                                    }
                                },
                            )
                        }
                        composable("scanner") {
                            ScannerScreen(
                                onCancel = {
                                    ScanSession.appendMode = false
                                    nav.popBackStack()
                                },
                                onScanned = { bitmaps ->
                                    if (ScanSession.appendMode) {
                                        ScanSession.appendMode = false
                                        ScanSession.addAll(bitmaps)
                                    } else {
                                        ScanSession.clear()
                                        ScanSession.addAll(bitmaps)
                                    }
                                    if (ScanSession.pages.isNotEmpty()) {
                                        nav.navigate("review") {
                                            popUpTo("scanner") { inclusive = true }
                                        }
                                    } else {
                                        nav.popBackStack()
                                    }
                                },
                            )
                        }
                        composable("review") {
                            ReviewScreen(
                                onBack = { nav.popBackStack() },
                                onCrop = { index -> nav.navigate("crop/$index") },
                                onAddPages = {
                                    ScanSession.appendMode = true
                                    nav.navigate("scanner")
                                },
                            )
                        }
                        composable("view/{id}") { entry ->
                            val id = entry.arguments?.getString("id") ?: ""
                            PdfViewerScreen(docId = id, onBack = { nav.popBackStack() })
                        }
                        composable("crop/{index}") { entry ->
                            val index = entry.arguments?.getString("index")?.toIntOrNull() ?: 0
                            val page = ScanSession.pages.getOrNull(index)
                            if (page != null) {
                                CropScreen(
                                    bitmap = page.bitmap,
                                    onDone = { cropped ->
                                        ScanSession.pages[index] = page.withBitmap(cropped)
                                        ScanSession.dirty = true
                                        nav.popBackStack()
                                    },
                                    onCancel = { nav.popBackStack() },
                                )
                            } else {
                                nav.popBackStack()
                            }
                        }
                    }
                }
            }
        }
    }
}
