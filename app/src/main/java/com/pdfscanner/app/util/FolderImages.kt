package com.pdfscanner.app.util

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

private const val MAX_IMAGES = 60
private const val MAX_DEPTH = 3
private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif")

/** Recursively collect image URIs under a tree URI (folder picked via Storage Access Framework). */
fun imagesInTree(context: Context, treeUri: Uri): List<Uri> {
    val out = mutableListOf<Uri>()
    val rootId = DocumentsContract.getTreeDocumentId(treeUri)
    walk(context, treeUri, rootId, depth = 0, out = out)
    return out.take(MAX_IMAGES)
}

private fun walk(
    context: Context,
    treeUri: Uri,
    parentDocumentId: String,
    depth: Int,
    out: MutableList<Uri>,
) {
    if (depth > MAX_DEPTH || out.size >= MAX_IMAGES) return
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
    )
    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
        while (c.moveToNext() && out.size < MAX_IMAGES) {
            val id = c.getString(0)
            val mime = c.getString(1) ?: ""
            val name = c.getString(2) ?: ""
            val isImage = mime.startsWith("image/") ||
                name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS
            when {
                isImage ->
                    out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, id))
                mime == DocumentsContract.Document.MIME_TYPE_DIR && depth < MAX_DEPTH ->
                    walk(context, treeUri, id, depth + 1, out)
            }
        }
    }
}
