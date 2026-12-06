package com.leixiaoli.gamehall

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns

/**
 * SAF-backed browser-download folder scanner. Android scoped-storage does not
 * grant blanket access to other apps' Download files; the user explicitly
 * grants a folder tree and the permission is persisted by the caller.
 */
object ExternalDownloadScanner {
    fun listCandidateFiles(context: Context, treeUri: Uri): List<Uri> {
        val resolver = context.contentResolver
        val found = LinkedHashMap<String, Uri>()
        val visited = HashSet<String>()

        fun walk(documentId: String, depth: Int) {
            if (depth > 4 || !visited.add(documentId)) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            runCatching {
                resolver.query(children, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    var count = 0
                    while (cursor.moveToNext() && count++ < 2000) {
                        val id = cursor.getString(idCol) ?: continue
                        val name = cursor.getString(nameCol).orEmpty()
                        val mime = cursor.getString(mimeCol).orEmpty()
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(id, depth + 1)
                        } else if (name.endsWith(".nes", true) || name.endsWith(".zip", true)) {
                            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                            found[uri.toString()] = uri
                        }
                    }
                }
            }
        }

        runCatching { walk(DocumentsContract.getTreeDocumentId(treeUri), 0) }
        return found.values.toList()
    }

    fun fileSize(context: Context, uri: Uri): Long =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else -1L } ?: -1L

    fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
}
