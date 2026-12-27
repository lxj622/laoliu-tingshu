package com.laoliu.tingshu

import android.content.Context
import java.io.File
import java.nio.charset.Charset

/** 书架：每本书是应用私有目录 books/ 下的一个 UTF-8 文本文件。 */
object Books {

    fun dir(ctx: Context): File = File(ctx.filesDir, "books").apply { mkdirs() }

    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles { f -> f.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun safeName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "_").take(60).ifBlank { "未命名" }

    fun save(ctx: Context, title: String, text: String): File {
        val f = File(dir(ctx), safeName(title) + ".txt")
        f.writeText(text, Charsets.UTF_8)
        return f
    }

    /** 导入 TXT：自动识别 UTF-8 / UTF-16 / GB18030。 */
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte())
            return String(bytes, Charsets.UTF_16LE).removePrefix("\uFEFF")
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
            return String(bytes, Charsets.UTF_16BE).removePrefix("\uFEFF")
        val utf8 = Charsets.UTF_8.newDecoder()
        return try {
            utf8.decode(java.nio.ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        } catch (e: Exception) {
            String(bytes, Charset.forName("GB18030"))
        }
    }

    /** 把全文切成适合朗读的段落（太长的段落再按句号切开）。 */
    fun paragraphs(text: String): List<String> {
        val out = ArrayList<String>()
        for (raw in text.split('\n')) {
            val p = raw.trim().replace('\u3000', ' ').trim()
            if (p.isEmpty()) continue
            if (p.length <= 300) { out.add(p); continue }
            val sb = StringBuilder()
            for (ch in p) {
                sb.append(ch)
                if (sb.length >= 120 && ch in "。！？；!?;…") { out.add(sb.toString()); sb.clear() }
                else if (sb.length >= 300) { out.add(sb.toString()); sb.clear() }
            }
            if (sb.isNotEmpty()) out.add(sb.toString())
        }
        return out
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("progress", Context.MODE_PRIVATE)

    fun getProgress(ctx: Context, book: File): Int = prefs(ctx).getInt(book.name, 0)

    fun setProgress(ctx: Context, book: File, index: Int) {
        prefs(ctx).edit().putInt(book.name, index).apply()
    }

    fun getTotal(ctx: Context, book: File): Int = prefs(ctx).getInt(book.name + "#total", 0)

    fun setTotal(ctx: Context, book: File, n: Int) {
        prefs(ctx).edit().putInt(book.name + "#total", n).apply()
    }

    /** 已读百分比；没打开过返回 -1。 */
    fun percent(ctx: Context, book: File): Int {
        val t = getTotal(ctx, book)
        if (t <= 0) return -1
        return (getProgress(ctx, book) * 100 / t).coerceIn(0, 100)
    }

    private val chapterRegex = Regex("^(第[0-9零一二三四五六七八九十百千两〇]+[章回节卷篇集部]|Chapter\\s*\\d+|序|楔子|引子|尾声)")

    /** 识别章节标题所在的段落下标。 */
    fun chapters(paras: List<String>): List<Int> =
        paras.indices.filter { paras[it].length <= 40 && chapterRegex.containsMatchIn(paras[it]) }

    fun getRate(ctx: Context): Float =
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getFloat("rate", 1.0f)

    fun setRate(ctx: Context, r: Float) {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putFloat("rate", r).apply()
    }

    // ---------- 设置 ----------
    private fun settings(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 默认书源：0 中华古籍，1 古登堡，2 维基文库 */
    fun getSource(ctx: Context): Int = settings(ctx).getInt("source", 0)
    fun setSource(ctx: Context, v: Int) { settings(ctx).edit().putInt("source", v).apply() }

    /** 原文字号（sp） */
    fun getFontSize(ctx: Context): Float = settings(ctx).getFloat("font", 19f)
    fun setFontSize(ctx: Context, v: Float) { settings(ctx).edit().putFloat("font", v).apply() }

    fun getAutoUpdate(ctx: Context): Boolean = settings(ctx).getBoolean("autoUpdate", true)
    fun setAutoUpdate(ctx: Context, v: Boolean) { settings(ctx).edit().putBoolean("autoUpdate", v).apply() }

    /** 书架上是否已有这本书（按书名）。 */
    fun find(ctx: Context, title: String): File? =
        File(dir(ctx), safeName(title) + ".txt").takeIf { it.exists() }
}
