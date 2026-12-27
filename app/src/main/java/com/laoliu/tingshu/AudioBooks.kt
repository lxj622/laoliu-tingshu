package com.laoliu.tingshu

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地有声书：用户自己手机里的音频文件（MP3/M4A 等）。
 * 一本 = 一个文件夹（或一次选的几个文件），按文件名顺序当作一集一集。
 * 只记录文件地址和听到的位置，不复制文件。
 */
object AudioBooks {

    data class Track(val uri: String, val name: String)

    data class Book(
        val id: String,
        val name: String,
        val tracks: List<Track>,
        var index: Int = 0,
        var posMs: Int = 0
    )

    private val AUDIO_EXT = setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "wav", "flac", "amr", "wma")

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("audiobooks", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<Book> {
        val arr = try { JSONArray(prefs(ctx).getString("books", "[]")) } catch (e: Exception) { JSONArray() }
        val out = ArrayList<Book>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val ta = o.getJSONArray("tracks")
            val tracks = (0 until ta.length()).map {
                val t = ta.getJSONObject(it); Track(t.getString("u"), t.getString("n"))
            }
            out.add(Book(o.getString("id"), o.getString("name"), tracks, o.optInt("index"), o.optInt("pos")))
        }
        return out
    }

    private fun saveAll(ctx: Context, books: List<Book>) {
        val arr = JSONArray()
        for (b in books) {
            val ta = JSONArray()
            b.tracks.forEach { ta.put(JSONObject().put("u", it.uri).put("n", it.name)) }
            arr.put(JSONObject().put("id", b.id).put("name", b.name).put("tracks", ta)
                .put("index", b.index).put("pos", b.posMs))
        }
        prefs(ctx).edit().putString("books", arr.toString()).apply()
    }

    fun get(ctx: Context, id: String): Book? = list(ctx).firstOrNull { it.id == id }

    fun saveProgress(ctx: Context, id: String, index: Int, posMs: Int) {
        val all = list(ctx)
        val b = all.firstOrNull { it.id == id } ?: return
        b.index = index; b.posMs = posMs
        saveAll(ctx, all)
    }

    fun remove(ctx: Context, id: String) {
        val all = list(ctx)
        all.firstOrNull { it.id == id }?.tracks?.forEach { t ->
            try {
                ctx.contentResolver.releasePersistableUriPermission(Uri.parse(t.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
        }
        prefs(ctx).getString("tree_$id", null)?.let {
            try {
                ctx.contentResolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
        }
        saveAll(ctx, all.filter { it.id != id })
    }

    /** 文件名里的数字按大小排（第2集排在第10集前面）。 */
    private val naturalOrder = Comparator<String> { a, b ->
        val re = Regex("\\d+|\\D+")
        val pa = re.findAll(a).map { it.value }.toList()
        val pb = re.findAll(b).map { it.value }.toList()
        for (i in 0 until minOf(pa.size, pb.size)) {
            val x = pa[i]; val y = pb[i]
            val c = if (x[0].isDigit() && y[0].isDigit())
                (x.toBigIntegerOrNull() ?: java.math.BigInteger.ZERO).compareTo(y.toBigIntegerOrNull() ?: java.math.BigInteger.ZERO)
            else x.compareTo(y)
            if (c != 0) return@Comparator c
        }
        pa.size - pb.size
    }

    private fun isAudio(name: String, mime: String?): Boolean =
        (mime?.startsWith("audio/") == true) || name.substringAfterLast('.', "").lowercase() in AUDIO_EXT

    /** 从「选文件夹」得到的地址建一本书（含子文件夹一层）。返回 null 表示里面没有音频。 */
    fun addFolder(ctx: Context, tree: Uri): Book? {
        try {
            ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val found = ArrayList<Pair<String, Track>>()
        var folderName = rootId.substringAfterLast('/').substringAfterLast(':').ifBlank { "我的有声书" }

        fun walk(docId: String, prefix: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            ctx.contentResolver.query(children, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0); val name = c.getString(1) ?: continue; val mime = c.getString(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < 1) walk(id, "$prefix$name/", depth + 1)
                    } else if (isAudio(name, mime)) {
                        val u = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        found.add("$prefix$name" to Track(u.toString(), name.substringBeforeLast('.')))
                    }
                }
            }
        }
        ctx.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0)?.let { n -> folderName = n }
        }
        walk(rootId, "", 0)
        if (found.isEmpty()) return null
        val tracks = found.sortedWith { a, b -> naturalOrder.compare(a.first, b.first) }.map { it.second }
        val id = "f" + System.currentTimeMillis()
        prefs(ctx).edit().putString("tree_$id", tree.toString()).apply()
        val book = Book(id, folderName, tracks)
        saveAll(ctx, list(ctx) + book)
        return book
    }

    /** 从「选几个文件」建一本书。 */
    fun addFiles(ctx: Context, uris: List<Uri>): Book? {
        val items = ArrayList<Track>()
        for (u in uris) {
            try {
                ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            var name = u.lastPathSegment ?: "音频"
            ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.let { n -> name = n }
            }
            items.add(Track(u.toString(), name))
        }
        if (items.isEmpty()) return null
        val sorted = items.sortedWith { a, b -> naturalOrder.compare(a.name, b.name) }
            .map { it.copy(name = it.name.substringBeforeLast('.')) }
        val id = "m" + System.currentTimeMillis()
        val title = if (sorted.size == 1) sorted[0].name else sorted[0].name + " 等 ${sorted.size} 集"
        val book = Book(id, title, sorted)
        saveAll(ctx, list(ctx) + book)
        return book
    }

    fun rename(ctx: Context, id: String, name: String) {
        val all = list(ctx)
        val i = all.indexOfFirst { it.id == id }
        if (i < 0) return
        val updated = all.toMutableList()
        updated[i] = all[i].copy(name = name)
        saveAll(ctx, updated)
    }

    fun getSpeed(ctx: Context): Float = prefs(ctx).getFloat("speed", 1.0f)
    fun setSpeed(ctx: Context, v: Float) { prefs(ctx).edit().putFloat("speed", v).apply() }

    fun fmt(ms: Int): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }
}
