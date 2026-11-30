package com.pdfscanner.app.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.pdfscanner.app.data.ScanDocument
import java.io.File

fun documentUri(context: Context, doc: ScanDocument, file: File) =
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

fun openDocumentIntent(context: Context, doc: ScanDocument, file: File): Intent =
    Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(documentUri(context, doc, file), "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

fun shareDocumentIntent(context: Context, doc: ScanDocument, file: File): Intent =
    Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, documentUri(context, doc, file))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
