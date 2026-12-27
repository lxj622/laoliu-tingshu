package com.laoliu.tingshu

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import org.json.JSONObject

/**
 * 自动检查更新：读取 GitHub 上最新发布版本，比当前新就提示下载。
 * 一天最多自动查一次；也可以在首页点「检查更新」手动查。
 */
object Updater {
    private const val API = "https://api.github.com/repos/lxj622/laoliu-tingshu/releases/latest"
    private const val PAGE = "https://github.com/lxj622/laoliu-tingshu/releases/latest"

    private fun currentVersion(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"

    /** "0.10.1" 和 "0.9.0" 这样逐段比较数字。 */
    fun newer(remote: String, local: String): Boolean {
        val r = remote.trimStart('v', 'V').split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val l = local.trimStart('v', 'V').split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    fun check(act: Activity, manual: Boolean) {
        val sp = act.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && !Books.getAutoUpdate(act)) return
        if (!manual && now - sp.getLong("lastUpdateCheck", 0) < 24L * 3600 * 1000) return
        sp.edit().putLong("lastUpdateCheck", now).apply()
        if (manual) Toast.makeText(act, "正在检查更新……", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val js = JSONObject(Sources.get(API))
                val tag = js.getString("tag_name")
                val notes = js.optString("body", "").take(600)
                var apk = PAGE
                val assets = js.optJSONArray("assets")
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) { apk = a.getString("browser_download_url"); break }
                }
                val local = currentVersion(act)
                act.runOnUiThread {
                    if (act.isFinishing) return@runOnUiThread
                    if (newer(tag, local)) {
                        AlertDialog.Builder(act)
                            .setTitle("发现新版本 $tag")
                            .setMessage("当前版本 v$local\n\n$notes")
                            .setPositiveButton("下载更新") { _, _ ->
                                act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apk)))
                            }
                            .setNegativeButton("以后再说", null)
                            .show()
                    } else if (manual) {
                        Toast.makeText(act, "已经是最新版 v$local", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                if (manual) act.runOnUiThread {
                    Toast.makeText(act, "检查更新失败：GitHub 暂时连不上，稍后再试", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}
