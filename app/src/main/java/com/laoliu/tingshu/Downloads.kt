package com.laoliu.tingshu

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

/** 后台下载队列：同时下 2 本，进度实时通知下载页。 */
object Downloads {

    enum class State { WAITING, RUNNING, DONE, FAILED }

    class Task(val hit: BookHit) {
        @Volatile var state = State.WAITING
        @Volatile var percent = -1          // -1 表示不知道百分比
        @Volatile var detail = "等待中"
        @Volatile var file: File? = null
        /** 分集名称；整本一次下载的书在下载完后才拆出分集。 */
        @Volatile var chapters: List<String> = emptyList()
        /** 每一集在全文里的起始段落号（下载完成后才有）。 */
        @Volatile var chapterStarts: List<Int> = emptyList()
        /** 已下载完的集数。 */
        @Volatile var chaptersDone = 0
    }

    fun find(source: String, id: String): Task? = synchronized(tasks) {
        tasks.firstOrNull { it.hit.source == source && it.hit.id == id }
    }

    val tasks = ArrayList<Task>()
    /** 下载页和书架都可以监听进度。 */
    val listeners = LinkedHashSet<() -> Unit>()
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private var lastNotify = 0L

    private fun notifyUi(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotify < 250) return
        lastNotify = now
        main.post { listeners.toList().forEach { it() } }
    }

    fun activeCount(): Int = synchronized(tasks) {
        tasks.count { it.state == State.WAITING || it.state == State.RUNNING }
    }

    /** 加入下载；同一本书正在下或已下完就不重复加。 */
    fun add(ctx: Context, hit: BookHit): Boolean {
        synchronized(tasks) {
            val dup = tasks.firstOrNull { it.hit.source == hit.source && it.hit.id == hit.id }
            if (dup != null && dup.state != State.FAILED) return false
            if (dup != null) tasks.remove(dup)
            val t = Task(hit)
            tasks.add(0, t)
            start(ctx.applicationContext, t)
        }
        notifyUi(true)
        return true
    }

    fun retry(ctx: Context, t: Task) {
        t.state = State.WAITING; t.percent = -1; t.detail = "等待中"; t.chaptersDone = 0
        start(ctx.applicationContext, t)
        notifyUi(true)
    }

    fun clearFinished() {
        synchronized(tasks) { tasks.removeAll { it.state == State.DONE || it.state == State.FAILED } }
        notifyUi(true)
    }

    private fun mb(b: Long) = String.format("%.1f MB", b / 1048576.0)

    private fun start(app: Context, t: Task) {
        pool.execute {
            t.state = State.RUNNING
            t.detail = "连接中……"
            notifyUi(true)
            try {
                val bytes: (Long, Long) -> Unit = { read, total ->
                    if (total > 0) {
                        t.percent = (read * 100 / total).toInt().coerceIn(0, 100)
                        t.detail = "${mb(read)} / ${mb(total)}"
                    } else {
                        t.detail = "已下载 ${mb(read)}"
                    }
                    notifyUi()
                }
                val text = when (t.hit.source) {
                    "古登堡" -> Sources.downloadGutenberg(t.hit.id, bytes)
                    "中华古籍" -> Sources.downloadJic(t.hit.id, bytes)
                    "网址", "自定义书库" -> Books.decode(Sources.getBytes(t.hit.id, bytes))
                    else -> Sources.downloadWikisource(t.hit.id, { t.chapters = it; notifyUi(true) }) { i, n ->
                        t.chaptersDone = i - 1
                        t.percent = (i - 1) * 100 / n.coerceAtLeast(1)
                        t.detail = "正在下第 $i / $n 集"
                        notifyUi()
                    }
                }
                t.file = Books.save(app, t.hit.title, text)
                // 拆分成分集
                val paras = Books.paragraphs(text)
                val starts = Books.chapters(paras)
                t.chapterStarts = starts
                t.chapters = if (starts.isNotEmpty()) starts.map { paras[it] } else listOf("全文")
                if (starts.isEmpty()) t.chapterStarts = listOf(0)
                t.chaptersDone = t.chapters.size
                t.percent = 100
                t.state = State.DONE
                t.detail = "已完成 · 共 ${t.chapters.size} 集"
            } catch (e: Exception) {
                t.state = State.FAILED
                t.detail = "失败：${e.message ?: "网络错误"} · 点一下重试"
            }
            notifyUi(true)
        }
    }
}
