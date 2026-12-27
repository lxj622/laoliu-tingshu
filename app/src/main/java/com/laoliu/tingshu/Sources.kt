package com.laoliu.tingshu

import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import android.util.Xml
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 搜索结果里的一本书。 */
data class BookHit(val source: String, val id: String, val title: String, val author: String)

/**
 * 只接公版 / 自由授权的书源：
 *  - 古登堡计划 Project Gutenberg（公版书）
 *  - 中文维基文库 zh.wikisource.org（公有领域或自由授权文本）
 *  - 中华古籍文库 cn.jic.io（殆知阁公版古籍，简体，国内一般可直接访问）
 */
object Sources {
    private const val UA = "LaoliuTingshu/0.1 (+https://github.com/lxj622/laoliu-tingshu)"

    fun get(url: String): String = getWithProgress(url, null)

    fun getWithProgress(url: String, progress: ((Long, Long) -> Unit)?): String =
        String(getBytes(url, progress), Charsets.UTF_8)

    /** 下载，边下边回调（已下字节数，总字节数；总数未知时为 -1）。 */
    fun getBytes(url: String, progress: ((Long, Long) -> Unit)?): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", UA)
        c.connectTimeout = 20000
        c.readTimeout = 60000
        c.instanceFollowRedirects = true
        // 要显示百分比时不压缩传输，这样能拿到文件总大小
        if (progress != null) c.setRequestProperty("Accept-Encoding", "identity")
        try {
            if (c.responseCode !in 200..299) throw RuntimeException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            val out = java.io.ByteArrayOutputStream()
            c.inputStream.use { ins ->
                val buf = ByteArray(16 * 1024)
                var read = 0L
                var lastReport = 0L
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    read += n
                    if (progress != null && read - lastReport > 32 * 1024) { progress(read, total); lastReport = read }
                }
                progress?.invoke(read, total)
            }
            return out.toByteArray()
        } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---------------- 中华古籍文库 ----------------

    fun searchJic(q: String): List<BookHit> {
        val js = JSONObject(get("https://cn.jic.io/api/find?limit=50&q=${enc(q)}"))
        val arr = js.optJSONArray("books") ?: return emptyList()
        val hits = ArrayList<BookHit>()
        for (i in 0 until arr.length()) {
            val b = arr.getJSONObject(i)
            val path = b.optString("path")
            if (path.isEmpty() || path.startsWith("CBETA")) continue // 佛典为非商用授权，这里不收
            val who = listOf(b.optString("dynasty"), b.optString("author")).filter { it.isNotBlank() }.joinToString(" ")
            hits.add(BookHit("中华古籍", path, b.optString("title", path), who))
        }
        return hits
    }

    fun downloadJic(path: String, progress: ((Long, Long) -> Unit)? = null): String {
        val url = "https://cn.jic.io/t/" + path.split('/').joinToString("/") { enc(it).replace("+", "%20") }
        return getWithProgress(url, progress).replace("\r\n", "\n").trim() +
            "\n\n（本书来自中华古籍文库 cn.jic.io，殆知阁公版古籍。）"
    }

    // ---------------- 古登堡 ----------------

    fun searchGutenberg(q: String): List<BookHit> {
        val xml = get("https://www.gutenberg.org/ebooks/search.opds/?query=${enc(q)}")
        val p = Xml.newPullParser()
        p.setInput(xml.reader())
        val hits = ArrayList<BookHit>()
        var inEntry = false
        var tag = ""
        var id = ""; var title = ""; var author = ""
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    tag = p.name
                    if (tag == "entry") { inEntry = true; id = ""; title = ""; author = "" }
                }
                XmlPullParser.TEXT -> if (inEntry) {
                    val t = p.text.trim()
                    when (tag) {
                        "id" -> id = t
                        "title" -> title = t
                        "content" -> author = t
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (p.name == "entry") {
                        inEntry = false
                        val m = Regex("/ebooks/(\\d+)").find(id)
                        if (m != null) hits.add(BookHit("古登堡", m.groupValues[1], title, author))
                    }
                    tag = ""
                }
            }
            p.next()
        }
        return hits
    }

    fun downloadGutenberg(id: String, progress: ((Long, Long) -> Unit)? = null): String {
        val raw = getWithProgress("https://www.gutenberg.org/ebooks/$id.txt.utf-8", progress)
        // 去掉英文版权页眉页脚，只留正文
        val start = Regex("\\*\\*\\* ?START OF (THE|THIS) PROJECT GUTENBERG[^\\n]*\\n").find(raw)
        val end = Regex("\\*\\*\\* ?END OF (THE|THIS) PROJECT GUTENBERG").find(raw)
        val body = raw.substring(start?.range?.last?.plus(1) ?: 0, end?.range?.first ?: raw.length)
        return body.replace("\r\n", "\n").trim() +
            "\n\n（本书来自古登堡计划 Project Gutenberg，公版书，可自由阅读。）"
    }

    // ---------------- 维基文库 ----------------

    private const val WS = "https://zh.wikisource.org/w/api.php"

    fun searchWikisource(q: String): List<BookHit> {
        val js = JSONObject(get("$WS?action=query&list=search&srnamespace=0&srlimit=30&format=json&formatversion=2&srsearch=${enc(q)}"))
        val arr = js.getJSONObject("query").getJSONArray("search")
        val hits = ArrayList<BookHit>()
        for (i in 0 until arr.length()) {
            val t = arr.getJSONObject(i).getString("title")
            if (t.contains('/')) continue // 只要书的首页，不要单个章节
            hits.add(BookHit("维基文库", t, t, ""))
        }
        return hits
    }

    private fun extract(title: String): String {
        val js = JSONObject(get("$WS?action=query&prop=extracts&explaintext=1&format=json&formatversion=2&redirects=1&titles=${enc(title)}"))
        val pages = js.getJSONObject("query").getJSONArray("pages")
        return if (pages.length() > 0) pages.getJSONObject(0).optString("extract", "") else ""
    }

    /** 列出 “书名/第xx回” 这样的子页面（章节），按顺序返回。 */
    private fun chapters(title: String): List<String> {
        val out = ArrayList<String>()
        var cont = ""
        do {
            val js = JSONObject(get("$WS?action=query&prop=links&plnamespace=0&pllimit=max&format=json&formatversion=2&redirects=1&titles=${enc(title)}$cont"))
            val pages = js.getJSONObject("query").getJSONArray("pages")
            if (pages.length() > 0) {
                val page = pages.getJSONObject(0)
                val real = page.optString("title", title)
                val links = page.optJSONArray("links")
                if (links != null) for (i in 0 until links.length()) {
                    val t = links.getJSONObject(i).getString("title")
                    if (t.startsWith("$real/")) out.add(t)
                }
            }
            val c = js.optJSONObject("continue")
            cont = if (c != null) "&plcontinue=" + enc(c.getString("plcontinue")) else ""
        } while (cont.isNotEmpty())
        return out.distinct()
    }

    fun downloadWikisource(title: String, onList: (List<String>) -> Unit = {}, progress: (Int, Int) -> Unit): String {
        val chs = chapters(title)
        onList(chs.map { it.substringAfter('/') })
        val sb = StringBuilder()
        if (chs.isEmpty()) {
            sb.append(extract(title))
        } else {
            chs.forEachIndexed { i, ch ->
                progress(i + 1, chs.size)
                sb.append("\n").append(ch.substringAfter('/')).append("\n")
                sb.append(extract(ch)).append("\n")
            }
        }
        if (sb.isBlank()) throw RuntimeException("这一页没有正文")
        return sb.toString().trim() +
            "\n\n（本书来自维基文库 zh.wikisource.org，按其页面所示授权使用。）"
    }
}
