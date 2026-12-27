package com.laoliu.tingshu

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** 自定义书库：添加 OPDS 书库地址，或直接输入 TXT 网址下载。 */
class CustomSourcesActivity : Activity() {

    private lateinit var listBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "自定义书源"
        val scroll = ScrollView(this).apply { setBackgroundColor(C.paper) }
        val col = vbox(16)
        scroll.addView(col)

        col.addView(label("本应用不提供任何第三方书源。请只添加您有权使用的书库，例如自家电脑上的 Calibre 书库、学校或图书馆的开放目录。", 13f, C.inkSoft),
            margins(0, 12))

        val row = hbox()
        row.addView(primaryButton("＋ 添加书库") { addDialog() }, weighted(4, this))
        row.addView(ghostButton("网址下载 TXT") { urlDialog() }, weighted(4, this))
        col.addView(row, margins(0, 14))

        col.addView(label("我的书库", 13f, C.inkSoft), margins(0, 6))
        listBox = vbox(4).apply { background = rounded(Color.WHITE, 16) }
        col.addView(listBox)
        col.addView(label("书库需支持 OPDS 格式；目前只能下载其中的 TXT 格式书籍。长按可删除。", 12f, C.inkSoft), margins(10))
        setContentView(scroll)
        render()
    }

    private fun render() {
        listBox.removeAllViews()
        val l = CustomSources.list(this)
        if (l.isEmpty()) {
            listBox.addView(label("还没有添加书库", 15f, C.inkSoft).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(20), 0, dp(20))
            })
            return
        }
        l.forEach { s ->
            val r = vbox(12).apply {
                background = pressable(Color.WHITE, 12)
                setOnClickListener {
                    startActivity(Intent(this@CustomSourcesActivity, OpdsActivity::class.java)
                        .putExtra("url", s.url).putExtra("name", s.name))
                }
                setOnLongClickListener {
                    AlertDialog.Builder(this@CustomSourcesActivity).setMessage("删除书库「${s.name}」？")
                        .setPositiveButton("删除") { _, _ -> CustomSources.remove(this@CustomSourcesActivity, s); render() }
                        .setNegativeButton("取消", null).show()
                    true
                }
            }
            r.addView(label(s.name, 16f, C.ink, true))
            r.addView(label(s.url, 12f, C.inkSoft).apply { maxLines = 1 })
            listBox.addView(r)
        }
    }

    private fun field(hint: String, type: Int = InputType.TYPE_CLASS_TEXT) = EditText(this).apply {
        this.hint = hint; inputType = type; isSingleLine = true
    }

    private fun addDialog() {
        val box = vbox(20)
        val name = field("名称，例如：我家书库")
        val url = field("OPDS 地址，例如 http://192.168.1.5:8080/opds", InputType.TYPE_TEXT_VARIATION_URI)
        box.addView(name); box.addView(url)
        AlertDialog.Builder(this)
            .setTitle("添加书库")
            .setView(box)
            .setPositiveButton("添加") { _, _ ->
                val u = url.text.toString().trim()
                if (!u.startsWith("http")) { Toast.makeText(this, "地址要以 http 开头", Toast.LENGTH_LONG).show(); return@setPositiveButton }
                CustomSources.add(this, CustomSource(name.text.toString().trim().ifBlank { "我的书库" }, u))
                render()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun urlDialog() {
        val box = vbox(20)
        val name = field("书名")
        val url = field("TXT 文件网址（https://…/xxx.txt）", InputType.TYPE_TEXT_VARIATION_URI)
        box.addView(name); box.addView(url)
        AlertDialog.Builder(this)
            .setTitle("网址下载 TXT")
            .setMessage("请只下载您有权使用的书。")
            .setView(box)
            .setPositiveButton("下载") { _, _ ->
                val u = url.text.toString().trim()
                if (!u.startsWith("http")) { Toast.makeText(this, "网址要以 http 开头", Toast.LENGTH_LONG).show(); return@setPositiveButton }
                val t = name.text.toString().trim().ifBlank { u.substringAfterLast('/').substringBefore('.').ifBlank { "网址下载的书" } }
                Downloads.add(this, BookHit("网址", u, t, ""))
                startActivity(Intent(this, DownloadsActivity::class.java))
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
