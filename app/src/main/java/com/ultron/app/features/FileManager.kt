package com.ultron.app.features

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.ultron.app.diag.DiagLog

/**
 * Feature 10: works ONLY inside the one folder you picked (Android's folder picker, Storage Access Framework).
 * No storage permission. Never deletes; never overwrites (Android gives a new name if one exists); moves/renames ask first.
 */
class FileManager(private val ctx: Context, private val tree: Uri) {
    data class Entry(val docId: String, val name: String, val mime: String, val parentId: String, val size: Long) {
        val isDir get() = mime == Document.MIME_TYPE_DIR
    }

    private val cr = ctx.contentResolver
    private val rootId: String = DocumentsContract.getTreeDocumentId(tree)
    private fun docUri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    fun children(parentId: String = rootId): List<Entry> {
        val out = mutableListOf<Entry>()
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        cr.query(uri, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE), null, null, null)?.use { c ->
            while (c.moveToNext()) out += Entry(c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "", parentId, if (c.isNull(3)) 0 else c.getLong(3))
        }
        return out
    }

    /** Every file below the folder (max depth 4, max 800 entries). */
    fun all(): List<Entry> {
        val out = mutableListOf<Entry>()
        fun walk(id: String, depth: Int) {
            if (depth > 4 || out.size > 800) return
            children(id).forEach { e -> if (e.isDir) walk(e.docId, depth + 1) else out += e }
        }
        walk(rootId, 0)
        return out
    }

    fun find(query: String): List<Entry> {
        val files = all()
        val names = FileRules.match(query, files.map { it.name })
        return names.mapNotNull { n -> files.firstOrNull { it.name == n } }
    }

    private fun mimeFor(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
        "md" -> "text/markdown"; "csv" -> "text/csv"; else -> "text/plain"
    }

    /** Creates a new text file and reads it back. Returns the real name, or null. */
    fun create(rawName: String, text: String, parentId: String = rootId): String? {
        val name = FileRules.safeName(rawName) ?: return null
        val uri = DocumentsContract.createDocument(cr, docUri(parentId), mimeFor(name), name) ?: return null
        cr.openOutputStream(uri, "w")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: return null
        val back = cr.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        if (back != text) { DiagLog.add(DiagLog.Cat.SYSTEM, "File create: read-back mismatch"); return null }
        return cr.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else name } ?: name
    }

    fun read(e: Entry, maxBytes: Int = 200_000): String? =
        cr.openInputStream(docUri(e.docId))?.use { s -> s.readNBytesCompat(maxBytes).toString(Charsets.UTF_8) }

    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray {
        val buf = java.io.ByteArrayOutputStream(); val b = ByteArray(8192); var total = 0
        while (total < n) { val r = read(b, 0, minOf(b.size, n - total)); if (r < 0) break; buf.write(b, 0, r); total += r }
        return buf.toByteArray()
    }

    /** Renames and checks the new name. */
    fun rename(e: Entry, newRaw: String): String? {
        val keepExt = e.name.substringAfterLast('.', "")
        val n = FileRules.safeName(if ('.' !in newRaw && keepExt.isNotEmpty()) "$newRaw.$keepExt" else newRaw) ?: return null
        val uri = DocumentsContract.renameDocument(cr, docUri(e.docId), n) ?: docUri(e.docId)
        return cr.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    data class Organized(val moved: Int, val skipped: Int, val failed: Int)

    /** Moves top-level files into type folders. Skips name clashes. Never deletes. */
    fun organize(): Organized {
        var moved = 0; var skipped = 0; var failed = 0
        val top = children()
        val folders = mutableMapOf<FileRules.Kind, String>()
        for (e in top.filter { !it.isDir }) {
            val kind = FileRules.kind(e.name, e.mime)
            val folderId = folders[kind] ?: top.firstOrNull { it.isDir && it.name == kind.folder }?.docId
                ?: DocumentsContract.createDocument(cr, docUri(rootId), Document.MIME_TYPE_DIR, kind.folder)?.let { DocumentsContract.getDocumentId(it) }
            if (folderId == null) { failed++; continue }
            folders[kind] = folderId
            if (children(folderId).any { it.name == e.name }) { skipped++; continue }
            try {
                if (DocumentsContract.moveDocument(cr, docUri(e.docId), docUri(rootId), docUri(folderId)) != null) moved++ else failed++
            } catch (_: Exception) { failed++ }
        }
        DiagLog.add(DiagLog.Cat.SYSTEM, "Organize: moved $moved, skipped $skipped, failed $failed")
        return Organized(moved, skipped, failed)
    }

    companion object {
        /** The folder you picked, if Android still lets ULTRON use it. */
        fun open(ctx: Context, saved: String?): FileManager? {
            if (saved.isNullOrBlank()) return null
            val uri = Uri.parse(saved)
            val granted = ctx.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission }
            return if (granted) FileManager(ctx, uri) else null
        }
    }
}
