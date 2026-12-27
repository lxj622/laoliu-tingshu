package com.laoliu.tingshu

import android.content.Context
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.URL

/**
 * 用户自己添加的书库（OPDS 格式，例如自家电脑上的 Calibre 书库、图书馆的开放目录）。
 * 本应用不内置、不推荐任何第三方书源；请只添加您有权使用的书库。
 */
data class CustomSource(val name: String, val url: String)

data class OpdsEntry(
    val title: String,
    val author: String,
    val navUrl: String?,   // 子目录
    val txtUrl: String?,   // 可下载的 TXT
    val otherFormats: String,
)

object CustomSources {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("custom_sources", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<CustomSource> {
        val arr = JSONArray(prefs(ctx).getString("list", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it); CustomSource(o.getString("name"), o.getString("url"))
        }
    }

    private fun save(ctx: Context, l: List<CustomSource>) {
        val arr = JSONArray()
        l.forEach { arr.put(JSONObject().put("name", it.name).put("url", it.url)) }
        prefs(ctx).edit().putString("list", arr.toString()).apply()
    }

    fun add(ctx: Context, s: CustomSource) = save(ctx, list(ctx).filter { it.url != s.url } + s)
    fun remove(ctx: Context, s: CustomSource) = save(ctx, list(ctx).filter { it.url != s.url })

    /** 读取一页 OPDS 目录。 */
    fun fetch(feedUrl: String): Pair<String, List<OpdsEntry>> {
        val xml = Sources.get(feedUrl)
        val base = URL(feedUrl)
        fun abs(h: String) = try { URL(base, h).toString() } catch (e: Exception) { h }

        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(xml.reader())
        var feedTitle = ""
        val out = ArrayList<OpdsEntry>()
        var inEntry = false; var inAuthor = false
        var tag = ""
        var title = ""; var author = ""; var nav: String? = null; var txt: String? = null
        val formats = LinkedHashSet<String>()
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    tag = p.name.substringAfter(':')
                    when (tag) {
                        "entry" -> { inEntry = true; title = ""; author = ""; nav = null; txt = null; formats.clear() }
                        "author" -> inAuthor = true
                        "link" -> if (inEntry) {
                            val href = p.getAttributeValue(null, "href") ?: ""
                            val type = p.getAttributeValue(null, "type") ?: ""
                            val rel = p.getAttributeValue(null, "rel") ?: ""
                            when {
                                href.isEmpty() -> {}
                                type.startsWith("text/plain") || href.lowercase().endsWith(".txt") -> txt = abs(href)
                                rel.contains("acquisition") -> formats.add(
                                    type.substringAfter('/').substringBefore(';').replace("epub+zip", "epub"))
                                type.contains("opds-catalog") || type.contains("atom+xml") ||
                                    rel == "subsection" -> if (nav == null) nav = abs(href)
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val t = p.text.trim()
                    if (t.isNotEmpty()) {
                        if (!inEntry && tag == "title" && feedTitle.isEmpty()) feedTitle = t
                        if (inEntry && tag == "title" && !inAuthor) title = t
                        if (inEntry && inAuthor && tag == "name") author = t
                    }
                }
                XmlPullParser.END_TAG -> {
                    val n = p.name.substringAfter(':')
                    if (n == "author") inAuthor = false
                    if (n == "entry") {
                        inEntry = false
                        if (title.isNotEmpty()) out.add(OpdsEntry(title, author, nav, txt, formats.joinToString("、")))
                    }
                    tag = ""
                }
            }
            p.next()
        }
        return feedTitle to out
    }
}
