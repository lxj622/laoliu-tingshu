package com.laoliu.tingshu

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** 在公版书源里搜书、下载。 */
class SearchActivity : Activity() {

    private var hits: List<BookHit> = emptyList()
    private lateinit var list: ListView
    private lateinit var status: TextView
    private lateinit var gutenberg: RadioButton
    private lateinit var jic: RadioButton

    @android.annotation.SuppressLint("ResourceType")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "找公版书"
        val root = vbox()

        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val src = Books.getSource(this)
        jic = RadioButton(this).apply { text = "中华古籍"; id = 1003; isChecked = src == 0 }
        gutenberg = RadioButton(this).apply { text = "古登堡"; id = 1002; isChecked = src == 1 }
        val wiki = RadioButton(this).apply { text = "维基文库"; id = 1001; isChecked = src == 2 }
        group.addView(jic); group.addView(gutenberg); group.addView(wiki)
        root.addView(group)

        val row = hbox()
        val input = EditText(this).apply {
            hint = "书名，例如：西游记、红楼梦、史记"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            textSize = 16f
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = rounded(android.graphics.Color.WHITE, 24, android.graphics.Color.parseColor("#C8E6C9"))
        }
        row.addView(input, weighted())
        row.addView(primaryButton("搜索") { search(input.text.toString()) }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        input.setOnEditorActionListener { _, _, _ -> search(input.text.toString()); true }
        root.addView(row)

        status = label("只收录公版或自由授权的书。\n中华古籍：简体古典小说、史书等，国内一般能直接用。\n维基文库：有鲁迅等近代作品，国内可能打不开。", 13f, C.inkSoft)
        root.addView(status, margins(10, 6))

        list = ListView(this).apply { divider = null }
        root.addView(list, fill())
        list.setOnItemClickListener { _, _, pos, _ -> confirmDownload(hits[pos]) }
        setContentView(root)

        intent.getStringExtra("query")?.takeIf { it.isNotBlank() }?.let {
            input.setText(it); search(it)
        } ?: run {
            input.requestFocus()
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
    }

    private fun search(q: String) {
        if (q.isBlank()) return
        status.text = "正在搜索……"
        val useGutenberg = gutenberg.isChecked
        val useJic = jic.isChecked
        Thread {
            try {
                val r = when {
                    useJic -> Sources.searchJic(q)
                    useGutenberg -> Sources.searchGutenberg(q)
                    else -> Sources.searchWikisource(q)
                }
                runOnUiThread {
                    hits = r
                    list.adapter = HitAdapter()
                    status.text = if (r.isEmpty()) "没找到，换个写法试试（维基文库、古登堡多为繁体书名）。" else "找到 ${r.size} 个结果，点一下下载。"
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "搜索失败：${e.message}（这个书源可能打不开，换一个试试）" }
            }
        }.start()
    }

    private fun confirmDownload(hit: BookHit) {
        if (Downloads.add(this, hit)) {
            Toast.makeText(this, "已加入下载：《${hit.title}》", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "这本已经在下载列表里了", Toast.LENGTH_SHORT).show()
        }
        startActivity(Intent(this, DownloadsActivity::class.java))
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        menu.add(0, 1, 0, "下载管理").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
        return true
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        if (item.itemId == 1) { startActivity(Intent(this, DownloadsActivity::class.java)); return true }
        return super.onOptionsItemSelected(item)
    }

    inner class HitAdapter : android.widget.BaseAdapter() {
        override fun getCount() = hits.size
        override fun getItem(position: Int) = hits[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup?): android.view.View {
            val h = hits[position]
            val box = vbox(14).apply { background = rounded(android.graphics.Color.WHITE, 12) }
            box.addView(label(h.title, 16f, C.ink, true))
            box.addView(label(listOf(h.author, h.source).filter { it.isNotBlank() }.joinToString(" · "), 12f, C.inkSoft))
            val wrap = android.widget.FrameLayout(this@SearchActivity).apply { setPadding(0, dp(5), 0, dp(5)) }
            wrap.addView(box)
            return wrap
        }
    }
}
