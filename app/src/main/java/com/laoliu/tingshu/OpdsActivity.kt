package com.laoliu.tingshu

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

/** 浏览一个 OPDS 书库：点目录进入下一层，点 TXT 书加入下载。 */
class OpdsActivity : Activity() {

    private var entries: List<OpdsEntry> = emptyList()
    private lateinit var list: ListView
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra("url") ?: run { finish(); return }
        title = intent.getStringExtra("name") ?: "书库"
        val root = vbox(12).apply { setBackgroundColor(C.paper) }
        status = label("正在读取……", 13f, C.inkSoft)
        root.addView(status, margins(0, 6))
        list = ListView(this).apply { divider = null }
        root.addView(list, fill())
        setContentView(root)

        list.setOnItemClickListener { _, _, pos, _ ->
            val e = entries[pos]
            when {
                e.txtUrl != null -> {
                    Downloads.add(this, BookHit("自定义书库", e.txtUrl, e.title, e.author))
                    Toast.makeText(this, "已加入下载：《${e.title}》", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, DownloadsActivity::class.java))
                }
                e.navUrl != null -> startActivity(Intent(this, OpdsActivity::class.java)
                    .putExtra("url", e.navUrl).putExtra("name", e.title))
                else -> Toast.makeText(this, "这本没有 TXT 格式，暂时不能下载", Toast.LENGTH_LONG).show()
            }
        }

        Thread {
            try {
                val (t, l) = CustomSources.fetch(url)
                runOnUiThread {
                    if (t.isNotBlank()) title = t
                    entries = l
                    list.adapter = Adapter()
                    status.text = if (l.isEmpty()) "这一页是空的" else "共 ${l.size} 项"
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "读取失败：${e.message}\n请确认地址正确、手机和书库在同一网络。" }
            }
        }.start()
    }

    inner class Adapter : BaseAdapter() {
        override fun getCount() = entries.size
        override fun getItem(position: Int) = entries[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val e = entries[position]
            val box = vbox(14).apply { background = rounded(Color.WHITE, 12) }
            val top = hbox()
            top.addView(label(e.title, 16f, C.ink, true).apply { maxLines = 2 }, weighted())
            val tag = when {
                e.txtUrl != null -> "TXT 下载"
                e.navUrl != null -> "打开 ›"
                else -> "无 TXT"
            }
            top.addView(label(tag, 13f, if (e.txtUrl != null) C.green else C.inkSoft, true))
            box.addView(top)
            val sub = listOf(e.author, if (e.otherFormats.isNotBlank()) "格式：${e.otherFormats}" else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) box.addView(label(sub, 12f, C.inkSoft))
            val wrap = FrameLayout(this@OpdsActivity).apply { setPadding(0, dp(5), 0, dp(5)) }
            wrap.addView(box)
            return wrap
        }
    }
}
