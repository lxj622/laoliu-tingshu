package com.laoliu.tingshu

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** 播放本地音频的后台服务：记住每本书听到哪一集、哪一秒。 */
class AudioService : Service() {

    companion object {
        const val ACTION_PLAY = "aplay"
        const val ACTION_PAUSE = "apause"
        const val ACTION_STOP = "astop"
        const val ACTION_NEXT = "anext"
        const val ACTION_PREV = "aprev"
        private const val CH = "audio"

        var book: AudioBooks.Book? = null
        var index = 0
        var playing = false
        var listener: (() -> Unit)? = null
        var sleepAt = 0L
        /** 当前位置/总长（毫秒），界面用。 */
        var posMs = 0
        var durMs = 0
        private var instance: AudioService? = null
        private val timerHandler = Handler(Looper.getMainLooper())
        private var timerTask: Runnable? = null

        fun start(ctx: Context, b: AudioBooks.Book, idx: Int, startMs: Int) {
            if (ReadService.playing) ReadService.pause(ctx)
            book = b; index = idx.coerceIn(0, (b.tracks.size - 1).coerceAtLeast(0))
            pendingSeek = startMs
            pendingLoad = true
            send(ctx, ACTION_PLAY)
        }

        fun send(ctx: Context, action: String) {
            val i = Intent(ctx, AudioService::class.java).setAction(action)
            if (action == ACTION_PLAY && Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i)
            else ctx.startService(i)
        }

        fun pause(ctx: Context) { if (playing) send(ctx, ACTION_PAUSE) }

        fun seekTo(ms: Int) { instance?.seek(ms) }
        fun skip(deltaMs: Int) { instance?.let { it.seek((posMs + deltaMs).coerceAtLeast(0)) } }
        fun applySpeed(ctx: Context) { instance?.applySpeedNow() }

        fun setSleepTimer(ctx: Context, minutes: Int) {
            timerTask?.let { timerHandler.removeCallbacks(it) }
            timerTask = null
            if (minutes <= 0) { sleepAt = 0; listener?.invoke(); return }
            sleepAt = System.currentTimeMillis() + minutes * 60_000L
            val app = ctx.applicationContext
            timerTask = Runnable { sleepAt = 0; pause(app); listener?.invoke() }
            timerHandler.postDelayed(timerTask!!, minutes * 60_000L)
            listener?.invoke()
        }

        private var pendingSeek = 0
        private var pendingLoad = false
    }

    private var player: MediaPlayer? = null
    private var prepared = false
    private val main = Handler(Looper.getMainLooper())
    private lateinit var am: AudioManager
    private var focusReq: AudioFocusRequest? = null
    private var lastSave = 0L

    private val tick = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && prepared) {
                try { posMs = p.currentPosition; durMs = p.duration } catch (_: Exception) {}
                if (System.currentTimeMillis() - lastSave > 5000) saveProgress()
            }
            listener?.invoke()
            main.postDelayed(this, 1000)
        }
    }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            // 拔耳机/断蓝牙时自动暂停
            if (i?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && playing) doPause()
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (playing) doPause()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        am = getSystemService(AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CH, "有声书播放", NotificationManager.IMPORTANCE_LOW))
        }
        registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        main.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                showNotification()
                if (pendingLoad || player == null) {
                    val from = if (pendingLoad) pendingSeek else posMs
                    pendingLoad = false; load(index, from, true)
                }
                else doPlay()
            }
            ACTION_PAUSE -> doPause()
            ACTION_NEXT -> jump(index + 1)
            ACTION_PREV -> jump(index - 1)
            ACTION_STOP -> {
                saveProgress()
                playing = false
                player?.pause()
                listener?.invoke()
                stopForegroundCompat()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun jump(i: Int) {
        val b = book ?: return
        if (i !in b.tracks.indices) return
        load(i, 0, playing || player == null)
    }

    private fun load(i: Int, startMs: Int, autoPlay: Boolean) {
        val b = book ?: return
        if (i !in b.tracks.indices) return
        index = i
        prepared = false
        player?.release()
        posMs = startMs; durMs = 0
        val mp = MediaPlayer()
        player = mp
        mp.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        mp.setWakeMode(this, android.os.PowerManager.PARTIAL_WAKE_LOCK)
        mp.setOnPreparedListener {
            prepared = true
            durMs = it.duration
            if (startMs > 0 && startMs < it.duration - 2000) it.seekTo(startMs)
            if (autoPlay) doPlay() else { listener?.invoke(); showNotification() }
        }
        mp.setOnCompletionListener {
            val bk = book
            if (bk != null && index + 1 < bk.tracks.size) {
                load(index + 1, 0, true)
            } else {
                playing = false
                index = 0; posMs = 0
                saveProgress()
                listener?.invoke()
                showNotification()
            }
        }
        mp.setOnErrorListener { _, _, _ ->
            playing = false
            listener?.invoke()
            android.widget.Toast.makeText(this, "这一集打不开，可能文件被移走了", android.widget.Toast.LENGTH_LONG).show()
            true
        }
        try {
            mp.setDataSource(this, Uri.parse(b.tracks[i].uri))
            mp.prepareAsync()
        } catch (e: Exception) {
            playing = false
            listener?.invoke()
            android.widget.Toast.makeText(this, "这一集打不开：${e.message}", android.widget.Toast.LENGTH_LONG).show()
        }
        saveProgress()
        listener?.invoke()
    }

    private fun requestFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= 26) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener(focusListener).build()
            focusReq = req
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun doPlay() {
        val p = player ?: return
        if (!prepared) return
        if (ReadService.playing) ReadService.pause(this)
        requestFocus()
        applySpeedNow()
        try { p.start() } catch (_: Exception) { return }
        playing = true
        listener?.invoke()
        showNotification()
    }

    private fun doPause() {
        try { if (prepared) player?.pause() } catch (_: Exception) {}
        playing = false
        saveProgress()
        listener?.invoke()
        showNotification()
    }

    fun seek(ms: Int) {
        val p = player ?: return
        if (!prepared) return
        val t = ms.coerceIn(0, (durMs - 500).coerceAtLeast(0))
        p.seekTo(t); posMs = t
        saveProgress()
        listener?.invoke()
    }

    fun applySpeedNow() {
        val p = player ?: return
        if (!prepared || Build.VERSION.SDK_INT < 23) return
        try {
            val wasPlaying = p.isPlaying
            p.playbackParams = p.playbackParams.setSpeed(AudioBooks.getSpeed(this))
            if (!wasPlaying) p.pause() // 某些机型设置速度会自动开始播放
        } catch (_: Exception) {}
    }

    private fun saveProgress() {
        val b = book ?: return
        lastSave = System.currentTimeMillis()
        AudioBooks.saveProgress(this, b.id, index, posMs)
    }

    private fun pi(code: Int, action: String) = PendingIntent.getService(
        this, code, Intent(this, AudioService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun showNotification() {
        val b = book
        val open = PendingIntent.getActivity(this, 10,
            Intent(this, AudioPlayerActivity::class.java).putExtra("id", b?.id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val nb = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH) else Notification.Builder(this)
        val track = b?.tracks?.getOrNull(index)?.name ?: ""
        val n = nb.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(b?.name ?: "老刘听书")
            .setContentText((if (playing) "正在播放 · " else "已暂停 · ") + track)
            .setContentIntent(open)
            .setOngoing(playing)
            .addAction(Notification.Action.Builder(null, "上一集", pi(11, ACTION_PREV)).build())
            .addAction(Notification.Action.Builder(null, if (playing) "暂停" else "继续",
                pi(12, if (playing) ACTION_PAUSE else ACTION_PLAY)).build())
            .addAction(Notification.Action.Builder(null, "下一集", pi(13, ACTION_NEXT)).build())
            .setDeleteIntent(pi(14, ACTION_STOP))
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(2, n)
        if (!playing && Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH)
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
    }

    override fun onDestroy() {
        saveProgress()
        playing = false
        main.removeCallbacks(tick)
        try { unregisterReceiver(noisy) } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= 26) focusReq?.let { am.abandonAudioFocusRequest(it) }
        else @Suppress("DEPRECATION") am.abandonAudioFocus(focusListener)
        player?.release(); player = null
        instance = null
        listener?.invoke()
        super.onDestroy()
    }
}
