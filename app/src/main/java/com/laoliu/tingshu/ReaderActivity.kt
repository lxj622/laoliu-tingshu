package com.laoliu.tingshu

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import java.io.File

/**
 * 播放页：大封面、章节名、进度条、播放 / 上一章 / 下一章、倍速、定时、目录。
 * 点「原文」切换到文字阅读，点任意一段从那里开始读。
 */
class ReaderActivity : Activity() {

    private lateinit var book: File
    private var paras: List<String> = emptyList()
    private var chapters: List<Int> = emptyList()
    private var current = 0

    private lateinit var listenView: View
    private lateinit var textList: ListView
    private lateinit var chapterLabel: TextView
    private lateinit var snippet: TextView
    private lateinit var seek: SeekBar
    private lateinit var posLabel: TextView
    private lateinit var playBtn: TextView
    private lateinit var speedBtn: TextView
    private lateinit var timerBtn: TextView
    private lateinit var modeBtn: TextView
    private var textMode = false
    private var dragging = false

    private val speeds = floatArrayOf(0.8f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("path")
        if (path == null) { finish(); return }
        book = File(path)
        title = book.nameWithoutExtension

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.readerPaper) }
        val body = FrameLayout(this)

        // ---- 听书模式 ----
        val listen = vbox(24).apply { gravity = Gravity.CENTER_HORIZONTAL }
        val name = book.nameWithoutExtension
        val cover = TextView(this).apply {
            text = name.take(6).toList().joinToString("\n")
            setTextColor(Color.WHITE); textSize = 22f; typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = rounded(C.covers[Math.abs(name.hashCode()) % C.covers.size], 14)
            elevation = dp(10).toFloat()
        }
        listen.addView(cover, LinearLayout.LayoutParams(dp(130), dp(175)).apply { topMargin = dp(4) })
        listen.addView(label(name, 20f, C.ink, true).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
            margins(16).apply { width = -1 })
        chapterLabel = label("", 14f, C.inkSoft).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        listen.addView(chapterLabel, margins(6))
        snippet = label("", 15f, C.ink).apply {
            gravity = Gravity.CENTER; maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(Color.parseColor("#80FFFFFF"), 12)
        }
        listen.addView(snippet, margins(16))
        val scroller = android.widget.ScrollView(this).apply { isFillViewport = true; addView(listen) }
        listenView = scroller
        body.addView(scroller, FrameLayout.LayoutParams(-1, -1))

        // ---- 原文模式 ----
        textList = ListView(this).apply {
            divider = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            clipToPadding = false
            visibility = View.GONE
        }
        body.addView(textList, FrameLayout.LayoutParams(-1, -1))
        root.addView(body, fill())

        // ---- 底部控制区 ----
        val panel = vbox(16).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                val r = dp(22).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            elevation = dp(12).toFloat()
        }
        seek = SeekBar(this)
        panel.addView(seek)
        posLabel = label("", 12f, C.inkSoft).apply { gravity = Gravity.CENTER }
        panel.addView(posLabel)

        val ctrl = hbox().apply { gravity = Gravity.CENTER }
        ctrl.addView(roundIcon("⏮", 48) { jumpChapter(-1) })
        playBtn = roundIcon("▶", 68, filled = true) { toggle() }
        ctrl.addView(playBtn, LinearLayout.LayoutParams(dp(68), dp(68)).apply { leftMargin = dp(28); rightMargin = dp(28) })
        ctrl.addView(roundIcon("⏭", 48) { jumpChapter(1) })
        panel.addView(ctrl, margins(6, 10))

        val tools = hbox()
        tools.addView(toolButton("目录") { showChapters() }, weighted())
        speedBtn = toolButton("") { cycleSpeed() }
        tools.addView(speedBtn, weighted())
        timerBtn = toolButton("定时") { chooseTimer() }
        tools.addView(timerBtn, weighted())
        modeBtn = toolButton("原文") { toggleMode() }
        tools.addView(modeBtn, weighted())
        panel.addView(tools)
        root.addView(panel, LinearLayout.LayoutParams(-1, -2))
        panel.setPadding(dp(16), dp(12), dp(16), dp(14))

        setContentView(root)
        updateSpeed()

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) posLabel.text = posText(p)
            }
            override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
            override fun onStopTrackingTouch(s: SeekBar?) {
                dragging = false
                goTo(seek.progress)
            }
        })
        textList.setOnItemClickListener { _, _, pos, _ ->
            current = pos
            ReadService.play(this, book, paras, pos)
        }

        Thread {
            val text = try { book.readText(Charsets.UTF_8) } catch (e: Exception) { "" }
            val p = Books.paragraphs(text)
            val ch = Books.chapters(p)
            runOnUiThread {
                paras = p; chapters = ch
                Books.setTotal(this, book, p.size)
                val start = intent.getIntExtra("start", -1)
                current = if (start >= 0) start.coerceIn(0, (p.size - 1).coerceAtLeast(0))
                else if (isMine()) ReadService.index
                else Books.getProgress(this, book).coerceIn(0, (p.size - 1).coerceAtLeast(0))
                if (start >= 0) {
                    Books.setProgress(this, book, current)
                    ReadService.play(this, book, p, current)
                }
                seek.max = (p.size - 1).coerceAtLeast(0)
                textList.adapter = Adapter()
                refreshUi(scroll = true)
            }
        }.start()
    }

    // ---------- 小部件 ----------

    private fun roundIcon(t: String, sizeDp: Int, filled: Boolean = false, onClick: () -> Unit) =
        TextView(this).apply {
            text = t
            textSize = if (filled) 26f else 20f
            gravity = Gravity.CENTER
            setTextColor(if (filled) Color.WHITE else C.green)
            background = pressable(if (filled) C.green else C.greenLight, sizeDp / 2)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            setOnClickListener { onClick() }
        }

    private fun toolButton(t: String, onClick: () -> Unit) = TextView(this).apply {
        text = t
        textSize = 14f
        maxLines = 1
        setTextColor(C.ink)
        gravity = Gravity.CENTER
        setPadding(0, dp(10), 0, dp(10))
        background = pressable(Color.WHITE, 12)
        setOnClickListener { onClick() }
    }

    // ---------- 状态 ----------

    override fun onResume() {
        super.onResume()
        ReadService.listener = { runOnUiThread { onProgress() } }
        if (paras.isNotEmpty()) onProgress()
    }

    override fun onPause() {
        super.onPause()
        ReadService.listener = null
        if (paras.isNotEmpty()) Books.setProgress(this, book, current)
    }

    private fun isMine() = ReadService.book?.absolutePath == book.absolutePath

    private fun onProgress() {
        if (isMine()) current = ReadService.index.coerceIn(0, (paras.size - 1).coerceAtLeast(0))
        refreshUi(scroll = true)
    }

    private fun chapterIndexOf(pos: Int): Int = chapters.indexOfLast { it <= pos }

    private fun posText(p: Int): String {
        val pct = if (paras.size > 1) p * 100 / (paras.size - 1) else 0
        return "第 ${p + 1} / ${paras.size} 段 · $pct%"
    }

    private fun refreshUi(scroll: Boolean) {
        if (paras.isEmpty()) {
            snippet.text = "这本书是空的"
            return
        }
        val ci = chapterIndexOf(current)
        chapterLabel.text = if (ci >= 0) paras[chapters[ci]] else "开头"
        snippet.text = paras[current]
        if (!dragging) { seek.progress = current; posLabel.text = posText(current) }
        playBtn.text = if (isMine() && ReadService.playing) "❚❚" else "▶"
        timerBtn.text = if (ReadService.sleepAt > 0) {
            val m = ((ReadService.sleepAt - System.currentTimeMillis()) / 60000 + 1).coerceAtLeast(1)
            "${m}分钟"
        } else "定时"
        (textList.adapter as? BaseAdapter)?.notifyDataSetChanged()
        if (scroll && textMode) {
            val first = textList.firstVisiblePosition
            val last = textList.lastVisiblePosition
            if (current < first || current > last - 1) textList.setSelection((current - 1).coerceAtLeast(0))
        }
    }

    // ---------- 操作 ----------

    private fun toggle() {
        if (paras.isEmpty()) return
        if (isMine() && ReadService.playing) ReadService.pause(this)
        else ReadService.play(this, book, paras, current)
    }

    private fun goTo(pos: Int) {
        current = pos.coerceIn(0, (paras.size - 1).coerceAtLeast(0))
        if (isMine() && ReadService.playing) ReadService.play(this, book, paras, current)
        else Books.setProgress(this, book, current)
        if (textMode) textList.setSelection((current - 1).coerceAtLeast(0))
        refreshUi(scroll = false)
    }

    private fun jumpChapter(dir: Int) {
        if (chapters.isEmpty()) { goTo(if (dir < 0) 0 else paras.size - 1); return }
        val ci = chapterIndexOf(current)
        val target = when {
            dir < 0 && ci >= 0 && current > chapters[ci] + 2 -> chapters[ci] // 先回到本章开头
            dir < 0 -> if (ci - 1 >= 0) chapters[ci - 1] else 0
            else -> if (ci + 1 < chapters.size) chapters[ci + 1] else return
        }
        goTo(target)
    }

    private fun showChapters() {
        if (chapters.isEmpty()) {
            AlertDialog.Builder(this).setMessage("没认出章节标题，可以拖动进度条或看原文点段落。")
                .setPositiveButton("好", null).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("目录")
            .setItems(chapters.map { paras[it] }.toTypedArray()) { _, which -> goTo(chapters[which]) }
            .show()
    }

    private fun cycleSpeed() {
        val r = Books.getRate(this)
        val i = speeds.indexOfFirst { it > r + 0.01f }
        Books.setRate(this, if (i < 0) speeds[0] else speeds[i])
        updateSpeed()
        if (isMine() && ReadService.playing) ReadService.play(this, book, paras, ReadService.index)
    }

    private fun updateSpeed() {
        val r = Books.getRate(this)
        speedBtn.text = (if (r == r.toInt().toFloat()) "${r.toInt()}.0" else "$r") + "x"
    }

    private fun chooseTimer() {
        val labels = arrayOf("关闭定时", "15 分钟后停", "30 分钟后停", "60 分钟后停", "90 分钟后停")
        val mins = intArrayOf(0, 15, 30, 60, 90)
        AlertDialog.Builder(this)
            .setTitle("定时关闭")
            .setItems(labels) { _, w -> ReadService.setSleepTimer(this, mins[w]); refreshUi(false) }
            .show()
    }

    private fun toggleMode() {
        textMode = !textMode
        textList.gone(!textMode)
        listenView.gone(textMode)
        modeBtn.text = if (textMode) "听书" else "原文"
        if (textMode) textList.setSelection((current - 1).coerceAtLeast(0))
    }

    inner class Adapter : BaseAdapter() {
        override fun getCount() = paras.size
        override fun getItem(position: Int) = paras[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(this@ReaderActivity).apply {
                textSize = Books.getFontSize(this@ReaderActivity)
                setLineSpacing(0f, 1.4f)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setTextColor(Color.parseColor("#3B3024"))
            }
            tv.text = paras[position]
            tv.background = if (position == current) rounded(C.highlight, 8) else null
            return tv
        }
    }
}
