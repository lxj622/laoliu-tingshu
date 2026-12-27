package com.laoliu.tingshu

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** 本地有声书播放页：进度条、快退快进、上一集下一集、倍速、定时关闭、分集列表。 */
class AudioPlayerActivity : Activity() {

    private var book: AudioBooks.Book? = null
    private lateinit var trackTitle: TextView
    private lateinit var seek: SeekBar
    private lateinit var posText: TextView
    private lateinit var durText: TextView
    private lateinit var playBtn: TextView
    private lateinit var speedBtn: TextView
    private lateinit var sleepBtn: TextView
    private lateinit var list: ListView
    private val adapter = Adapter()
    private var dragging = false

    private val isMine get() = AudioService.book?.id == book?.id

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("id")
        book = if (id != null) AudioBooks.get(this, id) else null
        val b = book
        if (b == null) { Toast.makeText(this, "这本书已移除", Toast.LENGTH_SHORT).show(); finish(); return }
        title = b.name

        val root = vbox(14).apply { setBackgroundColor(C.paper) }
        trackTitle = label("", 17f, C.ink, true).apply { gravity = Gravity.CENTER; maxLines = 2 }
        root.addView(trackTitle, margins(4, 8))

        seek = SeekBar(this)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) posText.text = AudioBooks.fmt(p)
            }
            override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
            override fun onStopTrackingTouch(s: SeekBar?) {
                dragging = false
                if (isMine) AudioService.seekTo(seek.progress)
                else { b.posMs = seek.progress; AudioBooks.saveProgress(this@AudioPlayerActivity, b.id, b.index, b.posMs) }
            }
        })
        root.addView(seek, margins(4, 0))
        val times = hbox()
        posText = label("00:00", 12f, C.inkSoft)
        durText = label("--:--", 12f, C.inkSoft).apply { gravity = Gravity.END }
        times.addView(posText, weighted()); times.addView(durText, weighted())
        root.addView(times, margins(0, 10))

        val ctrl = hbox().apply { gravity = Gravity.CENTER }
        fun small(t: String, f: () -> Unit) = ghostButton(t, f).apply { textSize = 14f }
        ctrl.addView(small("上一集") { if (isMine) AudioService.send(this, AudioService.ACTION_PREV) else playFrom(b.index - 1, 0) }, weighted(3, this))
        ctrl.addView(small("退15秒") { if (isMine) AudioService.skip(-15_000) }, weighted(3, this))
        playBtn = primaryButton("▶") { toggle() }
        ctrl.addView(playBtn, weighted(3, this))
        ctrl.addView(small("进30秒") { if (isMine) AudioService.skip(30_000) }, weighted(3, this))
        ctrl.addView(small("下一集") { if (isMine) AudioService.send(this, AudioService.ACTION_NEXT) else playFrom(b.index + 1, 0) }, weighted(3, this))
        root.addView(ctrl, margins(0, 10))

        val opts = hbox()
        speedBtn = ghostButton("") { chooseSpeed() }
        sleepBtn = ghostButton("") { chooseSleep() }
        opts.addView(speedBtn, weighted(4, this)); opts.addView(sleepBtn, weighted(4, this))
        root.addView(opts, margins(0, 10))

        root.addView(label("分集（共 ${b.tracks.size} 集，点哪集从哪集听）", 13f, C.inkSoft), margins(4, 4))
        list = ListView(this).apply { divider = null; adapter = this@AudioPlayerActivity.adapter }
        list.setOnItemClickListener { _, _, pos, _ ->
            val start = if (pos == currentIndex()) currentPos() else 0
            playFrom(pos, start)
        }
        root.addView(list, fill())
        setContentView(root)
    }

    private fun currentIndex(): Int = if (isMine) AudioService.index else (book?.index ?: 0)
    private fun currentPos(): Int = if (isMine) AudioService.posMs else (book?.posMs ?: 0)

    private fun playFrom(i: Int, startMs: Int) {
        val b = book ?: return
        if (i !in b.tracks.indices) return
        b.index = i; b.posMs = startMs
        AudioService.start(this, b, i, startMs)
        refresh()
    }

    private fun toggle() {
        val b = book ?: return
        if (isMine && AudioService.playing) AudioService.pause(this)
        else if (isMine) AudioService.send(this, AudioService.ACTION_PLAY)
        else playFrom(b.index, b.posMs)
    }

    private fun chooseSpeed() {
        val speeds = floatArrayOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        val names = speeds.map { "${it}x" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("播放速度").setItems(names) { _, w ->
            AudioBooks.setSpeed(this, speeds[w])
            AudioService.applySpeed(this)
            refresh()
        }.show()
    }

    private fun chooseSleep() {
        val mins = intArrayOf(0, 15, 30, 45, 60, 90)
        val names = arrayOf("不定时", "15 分钟", "30 分钟", "45 分钟", "60 分钟", "90 分钟")
        AlertDialog.Builder(this).setTitle("定时关闭").setItems(names) { _, w ->
            AudioService.setSleepTimer(this, mins[w]); refresh()
        }.show()
    }

    private fun refresh() {
        val b = book ?: return
        val idx = currentIndex()
        trackTitle.text = "第 ${idx + 1} 集 · " + (b.tracks.getOrNull(idx)?.name ?: "")
        val playing = isMine && AudioService.playing
        playBtn.text = if (playing) "❚❚" else "▶"
        if (!dragging) {
            val dur = if (isMine) AudioService.durMs else 0
            val pos = currentPos()
            seek.max = dur.coerceAtLeast(1)
            seek.progress = if (dur > 0) pos else 0
            seek.isEnabled = dur > 0
            posText.text = AudioBooks.fmt(pos)
            durText.text = if (dur > 0) AudioBooks.fmt(dur) else "--:--"
        }
        speedBtn.text = "倍速 ${AudioBooks.getSpeed(this)}x"
        sleepBtn.text = if (AudioService.sleepAt > 0) {
            val left = ((AudioService.sleepAt - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1)
            "定时：还剩 $left 分钟"
        } else "定时关闭"
        adapter.notifyDataSetChanged()
    }

    override fun onResume() {
        super.onResume()
        AudioService.listener = { runOnUiThread { refresh() } }
        refresh()
        list.post { list.setSelection((currentIndex() - 2).coerceAtLeast(0)) }
    }

    override fun onPause() {
        super.onPause()
        AudioService.listener = null
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = book?.tracks?.size ?: 0
        override fun getItem(position: Int) = book?.tracks?.get(position)
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: label("", 15f).apply {
                setPadding(dp(12), dp(12), dp(12), dp(12))
                maxLines = 2
            }
            val cur = position == currentIndex()
            tv.text = "${position + 1}. ${book?.tracks?.get(position)?.name ?: ""}" + if (cur) "  ◀ 听到这" else ""
            tv.setTextColor(if (cur) C.green else C.ink)
            tv.setBackgroundColor(if (cur) C.greenLight else Color.TRANSPARENT)
            return tv
        }
    }
}
