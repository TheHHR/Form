package com.thehhr.form.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File
import java.io.IOException

/**
 * The user-picked vault folder (Storage Access Framework).
 * Uses the same SharedPreferences ("saf_vault"/"tree_uri") as the web app's SafVaultPlugin, so an
 * in-place upgrade keeps the folder grant and nothing needs re-picking.
 */
class SafVault(private val context: Context) {
    companion object { const val LOCAL_TAKEN = "local_taken"; const val PHOTOS = "photos" }

    private val prefs = context.getSharedPreferences("saf_vault", Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver

    val treeUri: Uri? get() = prefs.getString("tree_uri", null)?.takeIf { it.isNotEmpty() }?.let(Uri::parse)

    /**
     * No folder picked: the vault lives in Documents/Form, written through MediaStore, which needs no storage permission
     * for files the app created itself. shortcut: after a reinstall those files belong to the old install and can't be
     * read back, so the user re-picks the folder (Settings > Vault folder > Change) to get them.
     */
    val local: Boolean get() = prefs.getBoolean("local", false)

    fun useLocal() { prefs.edit().putBoolean("local", true).apply() }

    fun hasGrant(uri: Uri? = treeUri): Boolean = (uri == treeUri && local) || uri != null && resolver.persistedUriPermissions.any {
        it.uri == uri && it.isReadPermission && it.isWritePermission
    }

    fun folderName(uri: Uri? = treeUri): String = if (uri == treeUri && local) "Documents/Form" else uri?.let {
        query(rootDoc(it), DocumentsContract.Document.COLUMN_DISPLAY_NAME)
    } ?: ""

    /** Called with the OpenDocumentTree result. Releases the previous grant (the OS caps persisted grants). */
    fun adopt(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(uri, flags)
        val old = treeUri
        prefs.edit().putString("tree_uri", uri.toString()).putBoolean("local", false).apply()
        if (old != null && old != uri) runCatching { resolver.releasePersistableUriPermission(old, flags) }
    }

    private fun rootDoc(tree: Uri) = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun query(doc: Uri, column: String): String? = runCatching {
        resolver.query(doc, arrayOf(column), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    /** fix: "not found" (null) and "couldn't list" (throws) are different; the web plugin treated both as missing and forked files. */
    private fun findChild(tree: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val cursor = resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?: throw IOException("Can't list vault folder")
        cursor.use { c ->
            while (c.moveToNext()) if (c.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
        }
        return null
    }

    private fun requireTree(): Uri {
        val tree = treeUri ?: throw IOException("No vault folder selected")
        if (!hasGrant(tree)) throw IOException("permission_lost")
        return tree
    }

    private val localFiles get() = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val localDir = "Documents/Form/"

    private fun findLocal(name: String): Uri? {
        val cursor = resolver.query(localFiles, arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?", arrayOf(localDir, name), null)
            ?: throw IOException("Can't list vault folder")
        return cursor.use { c -> if (c.moveToFirst()) ContentUris.withAppendedId(localFiles, c.getLong(0)) else null }
    }

    /** File text, or null when the file doesn't exist. */
    fun read(name: String): String? {
        if (local) {
            val doc = findLocal(name) ?: return null
            return (resolver.openInputStream(doc) ?: throw IOException("Can't open $name")).use { it.readBytes().toString(Charsets.UTF_8) }
        }
        val tree = requireTree()
        val doc = findChild(tree, name) ?: return null
        val stream = resolver.openInputStream(doc) ?: throw IOException("Can't open $name")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /**
     * Creates [name] in Documents/Form. If Android renames it ("config (1).md"), a file of that name is already there
     * but belongs to an earlier install (cleared data or reinstall) and is invisible to us: undo, leave local mode, and
     * throw [LOCAL_TAKEN] so the user opens the folder with the picker instead of getting a second vault beside it.
     */
    private fun createLocal(name: String): Uri {
        val uri = resolver.insert(localFiles, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/markdown")
            put(MediaStore.MediaColumns.RELATIVE_PATH, localDir)
        }) ?: throw IOException("Can't create $name")
        val actual = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        if (actual != null && actual != name) {
            runCatching { resolver.delete(uri, null, null) }
            prefs.edit().putBoolean("local", false).apply()
            throw IOException(LOCAL_TAKEN)
        }
        return uri
    }

    /** Before a new local vault is written: claim config.md, failing with [LOCAL_TAKEN] if an older install's files are there. */
    fun claimLocal() { if (local && findLocal("config.md") == null) createLocal("config.md") }

    fun write(name: String, text: String) {
        val doc = if (local) findLocal(name) ?: createLocal(name) else {
            val tree = requireTree()
            findChild(tree, name)
                ?: DocumentsContract.createDocument(resolver, rootDoc(tree), "text/markdown", name)
                ?: throw IOException("Can't create $name")
        }
        val out = resolver.openOutputStream(doc, "wt") ?: throw IOException("Can't write $name")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)); it.flush() }
    }

    // ---------------------------------------------------------------- progress photos

    /**
     * Progress photos, newest first: (file name, uri) in the vault's "photos" folder. In a picked folder they're JPEGs
     * beside a ".nomedia", so galleries and photo backups skip them; in the default Documents/Form they're stored as
     * ".formphoto" (not an image type), since MediaStore would otherwise list them as photos.
     */
    fun photos(): List<Pair<String, Uri>> {
        val all = if (local) {
            val cursor = resolver.query(localFiles, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf("$localDir$PHOTOS/"), null) ?: throw IOException("Can't list photos")
            cursor.use { c -> buildList { while (c.moveToNext()) add(c.getString(1) to ContentUris.withAppendedId(localFiles, c.getLong(0))) } }
        } else {
            val tree = requireTree()
            val dir = findChild(tree, PHOTOS) ?: return emptyList()
            children(tree, dir)
        }
        return all.filter { (name, _) -> name.endsWith(".jpg") || name.endsWith(".formphoto") }.sortedByDescending { it.first }
    }

    fun addPhoto(name: String, jpeg: ByteArray) {
        val doc = if (local) {
            resolver.insert(localFiles, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.formphoto")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$localDir$PHOTOS/")
            }) ?: throw IOException("Can't save the photo")
        } else {
            val tree = requireTree()
            val dir = findChild(tree, PHOTOS)
                ?: DocumentsContract.createDocument(resolver, rootDoc(tree), DocumentsContract.Document.MIME_TYPE_DIR, PHOTOS)
                ?: throw IOException("Can't create the photos folder")
            if (children(tree, dir).none { it.first == ".nomedia" }) runCatching { DocumentsContract.createDocument(resolver, dir, "application/octet-stream", ".nomedia") }
            DocumentsContract.createDocument(resolver, dir, "image/jpeg", "$name.jpg") ?: throw IOException("Can't save the photo")
        }
        (resolver.openOutputStream(doc, "w") ?: throw IOException("Can't save the photo")).use { it.write(jpeg); it.flush() }
    }

    fun deletePhoto(uri: Uri) {
        if (local) resolver.delete(uri, null, null) else DocumentsContract.deleteDocument(resolver, uri)
    }

    /** (name, uri) of everything in [dir], a folder inside [tree]. */
    private fun children(tree: Uri, dir: Uri): List<Pair<String, Uri>> {
        val list = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir))
        val cursor = resolver.query(list, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?: throw IOException("Can't list $PHOTOS")
        return cursor.use { c -> buildList { while (c.moveToNext()) add(c.getString(1) to DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))) } }
    }

    /** Copy of a file's previous content in app storage before the first overwrite of a session. */
    fun backup(name: String, text: String) {
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        File(dir, "${System.currentTimeMillis()}-$name").writeText(text)
        // keep the newest 10 per file
        dir.listFiles { f -> f.name.endsWith("-$name") }?.sortedByDescending { it.name }?.drop(10)?.forEach { it.delete() }
    }
}
