package com.laoliu.tingshu

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView

/** 下载管理：每本书一张卡片，带进度条。 */
class DownloadsActivity : Activity() {

    private lateinit var list: ListView
    private lateinit var empty: TextView
    private val adapter = Adapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "下载管理"
        val root = FrameLayout(this).apply { setBackgroundColor(C.paper) }
        list = ListView(this).apply {
            divider = null
            setPadding(dp(14), dp(10), dp(14), dp(10))
            clipToPadding = false
            adapter = this@DownloadsActivity.adapter
        }
        root.addView(list)
        empty = label("还没有下载任务\n\n去「找公版书」搜一本吧", 15f, C.inkSoft).apply { gravity = Gravity.CENTER }
        root.addView(empty, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        list.setOnItemClickListener { _, _, pos, _ ->
            val t = snapshot().getOrNull(pos) ?: return@setOnItemClickListener
            if (t.state == Downloads.State.FAILED) { Downloads.retry(this, t); return@setOnItemClickListener }
            startActivity(Intent(this, ChapterListActivity::class.java)
                .putExtra("source", t.hit.source).putExtra("id", t.hit.id))
        }
    }

    private fun snapshot(): List<Downloads.Task> = synchronized(Downloads.tasks) { Downloads.tasks.toList() }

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
        adapter.items = snapshot()
        adapter.notifyDataSetChanged()
        empty.gone(adapter.items.isNotEmpty())
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "清除已完成").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == 1) { Downloads.clearFinished(); return true }
        return super.onOptionsItemSelected(item)
    }

    inner class Adapter : BaseAdapter() {
        var items: List<Downloads.Task> = emptyList()
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val t = items[position]
            val box = vbox(14).apply { background = rounded(Color.WHITE, 14) }
            val top = hbox()
            top.addView(label(t.hit.title, 16f, C.ink, true).apply { maxLines = 1 }, weighted())
            val (tag, color) = when (t.state) {
                Downloads.State.WAITING -> "等待" to C.inkSoft
                Downloads.State.RUNNING -> (if (t.percent >= 0) "${t.percent}%" else "下载中") to C.green
                Downloads.State.DONE -> "完成" to C.green
                Downloads.State.FAILED -> "失败" to Color.parseColor("#C62828")
            }
            top.addView(label(tag, 14f, color, true))
            box.addView(top)
            box.addView(label(t.hit.source + if (t.hit.author.isNotBlank()) " · ${t.hit.author}" else "", 12f, C.inkSoft))
            val bar = ProgressBar(this@DownloadsActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                isIndeterminate = t.state == Downloads.State.RUNNING && t.percent < 0
                progress = when (t.state) {
                    Downloads.State.DONE -> 100
                    Downloads.State.FAILED, Downloads.State.WAITING -> 0
                    else -> t.percent.coerceAtLeast(0)
                }
                progressTintList = android.content.res.ColorStateList.valueOf(
                    if (t.state == Downloads.State.FAILED) Color.parseColor("#C62828") else C.green)
            }
            box.addView(bar, margins(8, 2))
            val bottom = hbox()
            bottom.addView(label(t.detail, 12f, C.inkSoft).apply { maxLines = 2 }, weighted())
            if (t.state != Downloads.State.FAILED) bottom.addView(label("分集 ›", 13f, C.green, true))
            box.addView(bottom)
            val wrap = FrameLayout(this@DownloadsActivity).apply { setPadding(0, dp(6), 0, dp(6)) }
            wrap.addView(box)
            return wrap
        }
    }
}
