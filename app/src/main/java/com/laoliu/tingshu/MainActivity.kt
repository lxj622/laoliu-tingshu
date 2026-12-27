package com.laoliu.tingshu

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** 首页：底部三个栏目「书城 / 书架 / 我的」，上方是「正在听」小播放条。 */
class MainActivity : Activity() {

    private lateinit var content: FrameLayout
    private lateinit var storeView: View
    private lateinit var shelfView: View
    private lateinit var mineView: View
    private val tabs = ArrayList<TextView>()
    private var tab = 0

    // 书城
    private lateinit var rankBox: LinearLayout
    private val chipViews = ArrayList<TextView>()
    private var category = "全部"

    // 书架
    private lateinit var grid: GridView
    private lateinit var shelfEmpty: View
    private var books: List<File> = emptyList()

    // 我的
    private lateinit var downloadsRow: TextView

    // 小播放条
    private lateinit var mini: LinearLayout
    private lateinit var miniTitle: TextView
    private lateinit var miniSub: TextView
    private lateinit var miniBtn: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 23) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.paper) }
        content = FrameLayout(this)
        root.addView(content, fill())

        storeView = buildStore()
        shelfView = buildShelf()
        mineView = buildMine()
        content.addView(storeView); content.addView(shelfView); content.addView(mineView)

        root.addView(buildMini())
        root.addView(buildTabBar())
        setContentView(root)

        tab = if (Books.list(this).isEmpty()) 0 else 1
        showTab(tab)

        Updater.check(this, false)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    // ================= 底部栏目 =================

    private fun buildTabBar(): View {
        val bar = hbox().apply {
            setBackgroundColor(Color.WHITE)
            elevation = dp(10).toFloat()
            setPadding(0, dp(6), 0, dp(6))
        }
        listOf("书城", "书架", "我的").forEachIndexed { i, name ->
            val t = TextView(this).apply {
                text = name
                textSize = 16f
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(8))
                setOnClickListener { showTab(i) }
            }
            tabs.add(t)
            bar.addView(t, weighted())
        }
        return bar
    }

    private fun showTab(i: Int) {
        tab = i
        storeView.gone(i != 0); shelfView.gone(i != 1); mineView.gone(i != 2)
        tabs.forEachIndexed { k, t ->
            t.setTextColor(if (k == i) C.green else C.inkSoft)
            t.typeface = if (k == i) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        when (i) {
            0 -> renderRank()
            1 -> refreshShelf()
            2 -> refreshMine()
        }
    }

    // ================= 书城 =================

    private fun buildStore(): View {
        val scroll = ScrollView(this)
        val col = vbox(16)
        scroll.addView(col)

        // 搜索框
        val searchRow = hbox()
        val fakeSearch = TextView(this).apply {
            text = "🔍  搜书名，例如 西游记、史记"
            textSize = 15f
            setTextColor(C.inkSoft)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = pressable(Color.WHITE, 24)
            setOnClickListener { startActivity(Intent(this@MainActivity, SearchActivity::class.java)) }
        }
        searchRow.addView(fakeSearch, weighted())
        val dl = TextView(this).apply {
            text = "下载"
            textSize = 14f
            setTextColor(C.green)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = pressable(Color.WHITE, 24)
            setOnClickListener { startActivity(Intent(this@MainActivity, DownloadsActivity::class.java)) }
        }
        searchRow.addView(dl, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(10) })
        col.addView(searchRow)

        // 分类
        val chipScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chips = hbox()
        Catalog.categories.forEach { c ->
            val chip = TextView(this).apply {
                text = c
                textSize = 15f
                setPadding(dp(14), dp(7), dp(14), dp(7))
                setOnClickListener { category = c; renderRank() }
            }
            chipViews.add(chip)
            chips.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
        }
        chipScroll.addView(chips)
        col.addView(chipScroll, margins(14, 8))

        // 推荐榜
        val card = vbox(14).apply { background = rounded(Color.WHITE, 16) }
        val head = hbox()
        head.addView(label("公版名著榜", 18f, C.ink, true), weighted())
        head.addView(label("免费 · 可离线听", 12f, C.inkSoft))
        card.addView(head)
        rankBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(rankBox, margins(6))
        col.addView(card)

        col.addView(label("书源：中华古籍文库（殆知阁公版古籍）。更多书请用上方搜索。", 12f, C.inkSoft)
            .apply { gravity = Gravity.CENTER }, margins(14, 8))
        return scroll
    }

    private fun renderRank() {
        chipViews.forEach { v ->
            val on = v.text == category
            v.setTextColor(if (on) Color.WHITE else C.ink)
            v.background = rounded(if (on) C.green else Color.WHITE, 16)
        }
        rankBox.removeAllViews()
        val list = Catalog.books.filter { category == "全部" || it.category == category }
        list.forEachIndexed { i, b -> rankBox.addView(rankRow(i + 1, b)) }
    }

    private fun rankRow(rank: Int, b: CatalogBook): View {
        val row = hbox().apply {
            setPadding(0, dp(9), 0, dp(9))
            background = pressable(Color.WHITE, 8)
            setOnClickListener { onCatalogClick(b) }
        }
        row.addView(coverView(b.title, 15f), LinearLayout.LayoutParams(dp(54), dp(72)))
        val rankColor = if (rank <= 3) Color.parseColor("#E65100") else C.inkSoft
        row.addView(label("$rank", 20f, rankColor, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(dp(36), -2))
        val txt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        txt.addView(label(b.title, 16f, C.ink, true).apply { maxLines = 1 })
        txt.addView(label(b.blurb, 13f, C.inkSoft).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        txt.addView(label("${b.author} · ${b.category}", 12f, Color.parseColor("#A1887F")).apply { maxLines = 1 })
        row.addView(txt, weighted())
        val have = Books.find(this, b.title) != null
        row.addView(TextView(this).apply {
            text = if (have) "去听" else "下载"
            textSize = 13f
            setTextColor(if (have) Color.WHITE else C.green)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = if (have) rounded(C.green, 14) else rounded(Color.WHITE, 14, Color.parseColor("#C8E6C9"))
            setOnClickListener { onCatalogClick(b) }
        })
        return row
    }

    private fun onCatalogClick(b: CatalogBook) {
        val f = Books.find(this, b.title)
        if (f != null) { openBook(f); return }
        if (Downloads.add(this, b.toHit())) Toast.makeText(this, "已加入下载：《${b.title}》", Toast.LENGTH_SHORT).show()
        startActivity(Intent(this, DownloadsActivity::class.java))
    }

    private fun coverView(title: String, size: Float): TextView = TextView(this).apply {
        text = title.take(4).toList().joinToString("\n")
        setTextColor(Color.WHITE)
        textSize = size * 0.75f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setLineSpacing(0f, 1.0f)
        background = rounded(C.covers[Math.abs(title.hashCode()) % C.covers.size], 6)
    }

    // ================= 书架 =================

    private fun buildShelf(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = vbox(16)
        val top = hbox()
        top.addView(label("我的书架", 24f, C.ink, true), weighted())
        top.addView(ghostButton("导入 TXT") { pickTxt() })
        head.addView(top)
        col.addView(head)

        val body = FrameLayout(this)
        grid = GridView(this).apply {
            numColumns = 3
            verticalSpacing = dp(18)
            horizontalSpacing = dp(14)
            setPadding(dp(16), 0, dp(16), dp(16))
            clipToPadding = false
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        }
        body.addView(grid)
        shelfEmpty = vbox(32).apply {
            gravity = Gravity.CENTER
            addView(label("📚", 48f).apply { gravity = Gravity.CENTER })
            addView(label("书架还是空的", 18f, C.ink, true).apply { gravity = Gravity.CENTER }, margins(8))
            addView(primaryButton("去书城挑一本") { showTab(0) }, margins(16))
        }
        body.addView(shelfEmpty, FrameLayout.LayoutParams(-1, -1))
        col.addView(body, fill())

        grid.setOnItemClickListener { _, _, pos, _ -> openBook(books[pos]) }
        grid.setOnItemLongClickListener { _, _, pos, _ ->
            val f = books[pos]
            AlertDialog.Builder(this)
                .setMessage("从书架删除《${f.nameWithoutExtension}》？")
                .setPositiveButton("删除") { _, _ ->
                    if (ReadService.book?.absolutePath == f.absolutePath) ReadService.pause(this)
                    f.delete(); refreshShelf()
                }
                .setNegativeButton("取消", null)
                .show()
            true
        }
        return col
    }

    private fun refreshShelf() {
        books = Books.list(this)
        grid.adapter = ShelfAdapter()
        shelfEmpty.gone(books.isNotEmpty())
    }

    inner class ShelfAdapter : BaseAdapter() {
        override fun getCount() = books.size
        override fun getItem(position: Int) = books[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val f = books[position]
            val name = f.nameWithoutExtension
            val box = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            val cover = TextView(this@MainActivity).apply {
                text = name.take(6).toList().joinToString("\n")
                setTextColor(Color.WHITE)
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = rounded(C.covers[Math.abs(name.hashCode()) % C.covers.size], 8)
                elevation = dp(3).toFloat()
            }
            box.addView(cover, LinearLayout.LayoutParams(-1, dp(140)))
            box.addView(label(name, 14f, C.ink, true).apply { maxLines = 1; setPadding(0, dp(6), 0, 0) })
            val p = Books.percent(this@MainActivity, f)
            box.addView(label(if (p < 0) "未开始" else "已读 $p%", 12f, C.inkSoft))
            return box
        }
    }

    // ================= 我的（设置） =================

    private fun buildMine(): View {
        val scroll = ScrollView(this)
        val col = vbox(16)
        scroll.addView(col)
        col.addView(label("我的", 24f, C.ink, true), margins(0, 12))

        fun group(): LinearLayout = vbox(4).apply { background = rounded(Color.WHITE, 16) }
        fun row(g: LinearLayout, title: String, value: String = "", onClick: () -> Unit): TextView {
            val r = hbox().apply {
                setPadding(dp(12), dp(14), dp(12), dp(14))
                background = pressable(Color.WHITE, 12)
                setOnClickListener { onClick() }
            }
            r.addView(label(title, 16f, C.ink), weighted())
            val v = label(value, 14f, C.inkSoft)
            r.addView(v)
            r.addView(label("  ›", 18f, C.inkSoft))
            g.addView(r)
            return v
        }

        val g1 = group()
        downloadsRow = row(g1, "下载管理") { startActivity(Intent(this, DownloadsActivity::class.java)) }
        row(g1, "本地有声书", "MP3 / M4A") { startActivity(Intent(this, AudioListActivity::class.java)) }
        row(g1, "导入 TXT") { pickTxt() }
        row(g1, "自定义书源", "OPDS / 网址") { startActivity(Intent(this, CustomSourcesActivity::class.java)) }
        col.addView(g1, margins(0, 14))

        col.addView(label("朗读与阅读", 13f, C.inkSoft), margins(0, 6))
        val g2 = group()
        row(g2, "朗读声音", "手机语音引擎") { openTtsSettings() }
        val fontRow = row(g2, "原文字号", fontName()) {}
        (fontRow.parent as View).setOnClickListener {
            val names = arrayOf("小", "中", "大", "特大")
            val sizes = floatArrayOf(16f, 19f, 22f, 26f)
            AlertDialog.Builder(this).setTitle("原文字号").setItems(names) { _, w ->
                Books.setFontSize(this, sizes[w]); fontRow.text = fontName()
            }.show()
        }
        val srcRow = row(g2, "默认书源", srcName()) {}
        (srcRow.parent as View).setOnClickListener {
            val names = arrayOf("中华古籍（国内可用）", "古登堡计划", "维基文库（国内可能打不开）")
            AlertDialog.Builder(this).setTitle("默认书源").setItems(names) { _, w ->
                Books.setSource(this, w); srcRow.text = srcName()
            }.show()
        }
        col.addView(g2, margins(0, 14))

        col.addView(label("更新", 13f, C.inkSoft), margins(0, 6))
        val g3 = group()
        val sw = hbox().apply { setPadding(dp(12), dp(8), dp(12), dp(8)) }
        sw.addView(label("自动检查更新", 16f, C.ink), weighted())
        sw.addView(Switch(this).apply {
            isChecked = Books.getAutoUpdate(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Books.setAutoUpdate(this@MainActivity, on) }
        })
        g3.addView(sw)
        val ver = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        row(g3, "检查更新", "v$ver") { Updater.check(this, true) }
        col.addView(g3, margins(0, 14))

        val g4 = group()
        row(g4, "关于老刘听书") { showAbout() }
        row(g4, "开源地址", "GitHub") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/lxj622/laoliu-tingshu")))
        }
        col.addView(g4, margins(0, 14))
        return scroll
    }

    private fun fontName(): String = when (Books.getFontSize(this)) {
        16f -> "小"; 22f -> "大"; 26f -> "特大"; else -> "中"
    }

    private fun srcName(): String = arrayOf("中华古籍", "古登堡", "维基文库").getOrElse(Books.getSource(this)) { "中华古籍" }

    private fun refreshMine() {
        val n = Downloads.activeCount()
        downloadsRow.text = if (n > 0) "$n 本正在下载" else ""
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("老刘听书")
            .setMessage("免费开源的听书小工具，没有广告。\n\n书源：中华古籍文库、古登堡计划、维基文库，只收公版或自由授权的书。\n声音：手机自带的文字转语音引擎（谷歌语音或开源 sherpa-onnx）。\n本地有声书：播放您手机里自己的音频文件。\n\n导入的 TXT 和音频请使用您有权使用的内容。")
            .setPositiveButton("好", null)
            .show()
    }

    // ================= 小播放条 =================

    private fun buildMini(): View {
        mini = hbox().apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.WHITE)
            isClickable = true
            setOnClickListener {
                if (miniIsAudio()) AudioService.book?.let { b ->
                    startActivity(Intent(this@MainActivity, AudioPlayerActivity::class.java).putExtra("id", b.id))
                } else ReadService.book?.let { b -> openBook(b) }
            }
        }
        val miniCover = TextView(this).apply {
            text = "听"; setTextColor(Color.WHITE); gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            background = rounded(C.green, 8)
        }
        mini.addView(miniCover, LinearLayout.LayoutParams(dp(36), dp(44)))
        val miniText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0) }
        miniTitle = label("", 15f, C.ink, true).apply { maxLines = 1 }
        miniSub = label("", 12f, C.inkSoft).apply { maxLines = 1 }
        miniText.addView(miniTitle); miniText.addView(miniSub)
        mini.addView(miniText, weighted())
        miniBtn = TextView(this).apply {
            textSize = 17f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = pressable(C.green, 20)
            setOnClickListener {
                if (miniIsAudio()) {
                    if (AudioService.playing) AudioService.pause(this@MainActivity)
                    else AudioService.send(this@MainActivity, AudioService.ACTION_PLAY)
                    return@setOnClickListener
                }
                val b = ReadService.book ?: return@setOnClickListener
                if (ReadService.playing) ReadService.pause(this@MainActivity)
                else ReadService.play(this@MainActivity, b, ReadService.paragraphs, ReadService.index)
            }
        }
        mini.addView(miniBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
        return mini
    }

    /** 小播放条显示有声书还是朗读：正在放的优先，其次最近用的有声书。 */
    private fun miniIsAudio(): Boolean =
        AudioService.book != null && (AudioService.playing || !ReadService.playing)

    private fun updateMini() {
        if (miniIsAudio()) {
            val ab = AudioService.book!!
            mini.gone(false)
            miniTitle.text = ab.name
            miniSub.text = (if (AudioService.playing) "正在听 · " else "已暂停 · ") + "第 ${AudioService.index + 1}/${ab.tracks.size} 集"
            miniBtn.text = if (AudioService.playing) "❚❚" else "▶"
            return
        }
        val b = ReadService.book
        if (b == null || !b.exists() || ReadService.paragraphs.isEmpty()) { mini.gone(true); return }
        mini.gone(false)
        miniTitle.text = b.nameWithoutExtension
        val pct = ReadService.index * 100 / ReadService.paragraphs.size.coerceAtLeast(1)
        miniSub.text = (if (ReadService.playing) "正在听 · " else "已暂停 · ") + "$pct%"
        miniBtn.text = if (ReadService.playing) "❚❚" else "▶"
    }

    // ================= 生命周期 =================

    private var lastDone = -1
    private val onDownloads: () -> Unit = {
        val done = synchronized(Downloads.tasks) { Downloads.tasks.count { it.state == Downloads.State.DONE } }
        if (done != lastDone) { lastDone = done; refreshShelf(); if (tab == 0) renderRank() }
        refreshMine()
    }

    override fun onResume() {
        super.onResume()
        ReadService.listener = { runOnUiThread { updateMini() } }
        AudioService.listener = { runOnUiThread { updateMini() } }
        Downloads.listeners.add(onDownloads)
        updateMini()
        showTab(tab)
    }

    override fun onPause() {
        super.onPause()
        ReadService.listener = null
        AudioService.listener = null
        Downloads.listeners.remove(onDownloads)
    }

    private fun openBook(f: File) {
        startActivity(Intent(this, ReaderActivity::class.java).putExtra("path", f.absolutePath))
    }

    private fun openTtsSettings() {
        try {
            startActivity(Intent("com.android.settings.TTS_SETTINGS"))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
            Toast.makeText(this, "请在设置里搜索「文字转语音」", Toast.LENGTH_LONG).show()
        }
    }

    // ================= 导入 TXT =================

    private fun pickTxt() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/*"
        }
        try { startActivityForResult(i, 7) } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "找不到文件选择器", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 7 || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                val text = Books.decode(bytes)
                var name = "导入的书"
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) name = it.getString(0).removeSuffix(".txt").removeSuffix(".TXT")
                }
                Books.save(this, name, text)
                runOnUiThread {
                    Toast.makeText(this, "已导入《$name》", Toast.LENGTH_SHORT).show()
                    showTab(1)
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "导入失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }
}
