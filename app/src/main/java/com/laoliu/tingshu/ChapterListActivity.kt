package com.laoliu.tingshu

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView

/** 分集下载进度：列出每一集的状态，下好的点一下从这一集开始听。 */
class ChapterListActivity : Activity() {

    private var task: Downloads.Task? = null
    private lateinit var bar: ProgressBar
    private lateinit var summary: TextView
    private lateinit var hint: TextView
    private lateinit var list: ListView
    private val adapter = Adapter()
    private var lastCount = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        task = Downloads.find(intent.getStringExtra("source") ?: "", intent.getStringExtra("id") ?: "")
        val t = task ?: run { finish(); return }
        title = "《${t.hit.title}》分集"

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.paper) }
        val head = vbox(16).apply { background = rounded(Color.WHITE, 0) }
        head.addView(label(t.hit.title, 20f, C.ink, true))
        summary = label("", 13f, C.inkSoft)
        head.addView(summary, margins(4))
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(C.green)
        }
        head.addView(bar, margins(8))
        hint = label("", 12f, C.inkSoft)
        head.addView(hint)
        root.addView(head)

        list = ListView(this).apply {
            divider = null
            setPadding(dp(12), dp(6), dp(12), dp(12))
            clipToPadding = false
            adapter = this@ChapterListActivity.adapter
        }
        root.addView(list, fill())
        setContentView(root)

        list.setOnItemClickListener { _, _, pos, _ ->
            val tk = task ?: return@setOnItemClickListener
            val f = tk.file ?: return@setOnItemClickListener
            if (tk.state != Downloads.State.DONE) return@setOnItemClickListener
            val start = tk.chapterStarts.getOrElse(pos) { 0 }
            startActivity(Intent(this, ReaderActivity::class.java)
                .putExtra("path", f.absolutePath).putExtra("start", start))
        }
    }

    private val onChange: () -> Unit = { refresh() }

    override fun onResume() {
        super.onResume()
        Downloads.listeners.add(onChange)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        Downloads.listeners.remove(onChange)
    }

    private fun refresh() {
        val t = task ?: return
        val n = t.chapters.size
        val done = if (t.state == Downloads.State.DONE) n else t.chaptersDone.coerceIn(0, n)
        summary.text = when {
            t.state == Downloads.State.DONE -> "已下载 $n / $n 集 · 点任意一集开始听"
            t.state == Downloads.State.FAILED -> "下载失败，回上一页点一下重试"
            n > 0 -> "已下载 $done / $n 集"
            else -> t.detail
        }
        bar.isIndeterminate = t.state == Downloads.State.RUNNING && t.percent < 0
        bar.progress = if (t.state == Downloads.State.DONE) 100 else t.percent.coerceAtLeast(0)
        hint.text = if (t.state != Downloads.State.DONE && n == 0)
            "这个书源是整本一次下载（${t.detail}），下完后自动拆成分集。" else ""
        hint.gone(hint.text.isEmpty())
        adapter.notifyDataSetChanged()
        if (t.state == Downloads.State.RUNNING && done != lastCount && done in 0 until n) {
            lastCount = done
            list.smoothScrollToPosition(done)
        }
    }

    inner class Adapter : BaseAdapter() {
        override fun getCount() = task?.chapters?.size ?: 0
        override fun getItem(position: Int) = task?.chapters?.get(position)
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val t = task!!
            val name = t.chapters[position]
            val done = t.state == Downloads.State.DONE || position < t.chaptersDone
            val running = !done && t.state == Downloads.State.RUNNING && position == t.chaptersDone
            val row = hbox().apply {
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = rounded(Color.WHITE, 12)
            }
            row.addView(label("${position + 1}", 14f, C.inkSoft).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(dp(36), -2))
            row.addView(label(name, 15f, if (done) C.ink else C.inkSoft).apply { maxLines = 1 }, weighted())
            val (tag, color) = when {
                done -> "✓ 已下载" to C.green
                running -> "下载中…" to Color.parseColor("#E65100")
                t.state == Downloads.State.FAILED -> "未下载" to Color.parseColor("#C62828")
                else -> "等待" to C.inkSoft
            }
            row.addView(label(tag, 13f, color, true))
            val wrap = LinearLayout(this@ChapterListActivity).apply { setPadding(0, dp(4), 0, dp(4)); addView(row, LinearLayout.LayoutParams(-1, -2)) }
            return wrap
        }
    }
}
