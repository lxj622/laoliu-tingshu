package com.laoliu.tingshu

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File

/**
 * 后台朗读服务：用手机的「系统文字转语音引擎」逐段朗读。
 * 引擎可以是谷歌语音服务，也可以是 sherpa-onnx 等开源离线引擎。
 */
class ReadService : Service() {

    companion object {
        const val ACTION_PLAY = "play"
        const val ACTION_PAUSE = "pause"
        const val ACTION_STOP = "stop"
        private const val CH = "read"

        var book: File? = null
        var paragraphs: List<String> = emptyList()
        var index = 0
        var playing = false
        var listener: (() -> Unit)? = null
        /** 定时关闭的截止时间（毫秒时间戳），0 表示没开。 */
        var sleepAt = 0L
        private val timerHandler = Handler(Looper.getMainLooper())
        private var timerTask: Runnable? = null

        fun setSleepTimer(ctx: Context, minutes: Int) {
            timerTask?.let { timerHandler.removeCallbacks(it) }
            timerTask = null
            if (minutes <= 0) { sleepAt = 0; listener?.invoke(); return }
            sleepAt = System.currentTimeMillis() + minutes * 60_000L
            val app = ctx.applicationContext
            timerTask = Runnable { sleepAt = 0; if (playing) pause(app) }
            timerHandler.postDelayed(timerTask!!, minutes * 60_000L)
            listener?.invoke()
        }

        fun play(ctx: Context, b: File, paras: List<String>, from: Int) {
            if (AudioService.playing) AudioService.pause(ctx)
            book = b; paragraphs = paras; index = from.coerceIn(0, (paras.size - 1).coerceAtLeast(0))
            val i = Intent(ctx, ReadService::class.java).setAction(ACTION_PLAY)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun pause(ctx: Context) {
            ctx.startService(Intent(ctx, ReadService::class.java).setAction(ACTION_PAUSE))
        }
    }

    private var tts: TextToSpeech? = null
    private var ready = false
    private var wantPlay = false
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH, "朗读", NotificationManager.IMPORTANCE_LOW))
        }
        tts = TextToSpeech(this) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { main.post { onParagraphDone(id) } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { main.post { onParagraphDone(id) } }
                })
                if (wantPlay) startSpeaking()
            } else {
                playing = false
                listener?.invoke()
                stopSelf()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                showNotification()
                wantPlay = true
                if (ready) startSpeaking()
            }
            ACTION_PAUSE -> {
                wantPlay = false; playing = false
                tts?.stop()
                listener?.invoke()
                showNotification()
            }
            ACTION_STOP -> {
                wantPlay = false; playing = false
                tts?.stop()
                listener?.invoke()
                stopForegroundCompat()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startSpeaking() {
        if (paragraphs.isEmpty()) return
        playing = true
        tts?.setSpeechRate(Books.getRate(this))
        speak(index, TextToSpeech.QUEUE_FLUSH)
        speak(index + 1, TextToSpeech.QUEUE_ADD)
        listener?.invoke()
        showNotification()
    }

    private fun speak(i: Int, mode: Int) {
        if (i !in paragraphs.indices) return
        tts?.speak(paragraphs[i], mode, null, "p$i")
    }

    private fun onParagraphDone(id: String?) {
        if (!playing) return
        val done = id?.removePrefix("p")?.toIntOrNull() ?: return
        if (done != index) return // 旧队列的回调，忽略
        index = done + 1
        book?.let { Books.setProgress(this, it, index) }
        if (index >= paragraphs.size) {
            playing = false
            listener?.invoke()
            stopForegroundCompat()
            stopSelf()
            return
        }
        speak(index + 1, TextToSpeech.QUEUE_ADD)
        listener?.invoke()
    }

    private fun showNotification() {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, ReaderActivity::class.java).putExtra("path", book?.absolutePath)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggle = PendingIntent.getService(
            this, 1,
            Intent(this, ReadService::class.java).setAction(if (playing) ACTION_PAUSE else ACTION_PLAY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, ReadService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH) else Notification.Builder(this)
        val n = b.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(book?.nameWithoutExtension ?: "老刘听书")
            .setContentText(if (playing) "正在朗读" else "已暂停")
            .setContentIntent(open)
            .setOngoing(playing)
            .addAction(Notification.Action.Builder(null, if (playing) "暂停" else "继续", toggle).build())
            .addAction(Notification.Action.Builder(null, "停止", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(1, n)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
    }

    override fun onDestroy() {
        playing = false
        tts?.stop(); tts?.shutdown(); tts = null
        listener?.invoke()
        super.onDestroy()
    }
}
