package com.laoliu.tingshu

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** 「本地有声书」书单：选手机里的音频文件夹或文件，加进来听。 */
class AudioListActivity : Activity() {

    private lateinit var listBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "本地有声书"
        val scroll = ScrollView(this).apply { setBackgroundColor(C.paper) }
        val col = vbox(16)
        scroll.addView(col)

        val btns = hbox()
        btns.addView(primaryButton("＋ 选文件夹") { pickFolder() }, weighted(4, this))
        btns.addView(ghostButton("＋ 选几个文件") { pickFiles() }, weighted(4, this))
        col.addView(btns, margins(0, 10))
        col.addView(label("一个文件夹算一本书，里面的音频按文件名顺序一集一集播放（第2集排在第10集前面）。" +
            "支持 MP3、M4A、M4B、AAC、OGG、WAV、FLAC 等。\n请只放您有权收听的音频。", 13f, C.inkSoft), margins(0, 14))

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        listBox.removeAllViews()
        val books = AudioBooks.list(this)
        if (books.isEmpty()) {
            listBox.addView(label("\n还没有有声书\n\n点上面「选文件夹」，选一个装着 MP3 的文件夹就行", 15f, C.inkSoft)
                .apply { gravity = Gravity.CENTER }, margins(20, 0))
            return
        }
        for (b in books.reversed()) {
            val card = hbox().apply {
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = pressable(Color.WHITE, 14)
                setOnClickListener {
                    startActivity(Intent(this@AudioListActivity, AudioPlayerActivity::class.java).putExtra("id", b.id))
                }
                setOnLongClickListener { manage(b); true }
            }
            val cover = TextView(this).apply {
                text = b.name.take(2); setTextColor(Color.WHITE); textSize = 15f
                typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                background = rounded(C.covers[Math.abs(b.name.hashCode()) % C.covers.size], 8)
            }
            card.addView(cover, LinearLayout.LayoutParams(dp(48), dp(62)))
            val txt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            txt.addView(label(b.name, 16f, C.ink, true).apply { maxLines = 2 })
            val playingNow = AudioService.book?.id == b.id && AudioService.playing
            val where = if (b.index == 0 && b.posMs == 0) "共 ${b.tracks.size} 集 · 未开始"
                else "共 ${b.tracks.size} 集 · 听到第 ${b.index + 1} 集 ${AudioBooks.fmt(b.posMs)}"
            txt.addView(label((if (playingNow) "▶ 正在播放 · " else "") + where, 13f, C.inkSoft))
            card.addView(txt, weighted())
            listBox.addView(card, margins(0, 10))
        }
        listBox.addView(label("长按一本书可以改名或移除（只移出列表，不删手机里的文件）。", 12f, C.inkSoft), margins(6, 0))
    }

    private fun manage(b: AudioBooks.Book) {
        AlertDialog.Builder(this).setTitle(b.name).setItems(arrayOf("改名", "从列表移除")) { _, w ->
            if (w == 0) {
                val et = EditText(this).apply { setText(b.name) }
                AlertDialog.Builder(this).setTitle("改名").setView(et)
                    .setPositiveButton("好") { _, _ ->
                        val n = et.text.toString().trim()
                        if (n.isNotEmpty()) { AudioBooks.rename(this, b.id, n); render() }
                    }.setNegativeButton("取消", null).show()
            } else {
                AlertDialog.Builder(this).setMessage("把《${b.name}》移出列表？手机里的音频文件不会删除。")
                    .setPositiveButton("移除") { _, _ ->
                        if (AudioService.book?.id == b.id) AudioService.send(this, AudioService.ACTION_STOP)
                        AudioBooks.remove(this, b.id); render()
                    }.setNegativeButton("取消", null).show()
            }
        }.show()
    }

    private fun pickFolder() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try { startActivityForResult(i, 21) } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "这台手机不支持选文件夹，请用「选几个文件」", Toast.LENGTH_LONG).show()
        }
    }

    private fun pickFiles() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try { startActivityForResult(i, 22) } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "找不到文件选择器", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        if (requestCode == 22) {
            data.clipData?.let { c -> for (k in 0 until c.itemCount) uris.add(c.getItemAt(k).uri) }
            if (uris.isEmpty()) data.data?.let { uris.add(it) }
        }
        val tree = if (requestCode == 21) data.data else null
        Toast.makeText(this, "正在读取…", Toast.LENGTH_SHORT).show()
        Thread {
            val book = try {
                if (tree != null) AudioBooks.addFolder(this, tree) else AudioBooks.addFiles(this, uris)
            } catch (e: Exception) { null }
            runOnUiThread {
                if (book == null) {
                    Toast.makeText(this, "这里面没找到音频文件", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "已加入《${book.name}》，共 ${book.tracks.size} 集", Toast.LENGTH_SHORT).show()
                    render()
                }
            }
        }.start()
    }
}
