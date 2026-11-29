package id.pastibangun

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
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
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import id.pastibangun.engine.SleepMusic
import kotlinx.coroutines.flow.MutableStateFlow

/** Keadaan musik tidur untuk UI dan adegan pixel. */
object MusicController {
    val playing = MutableStateFlow(false)
    val title = MutableStateFlow("")
    /** Sisa waktu timer; -1 = tanpa timer. */
    val remainingMs = MutableStateFlow(-1L)
    @Volatile var service: MusicService? = null

    /** Musik tidak pernah boleh menyala saat Dering berlangsung. */
    fun start(c: Context): Boolean {
        if (RingController.session != null) return false
        ContextCompat.startForegroundService(c, Intent(c, MusicService::class.java).setAction(MusicService.ACTION_PLAY))
        return true
    }

    fun stop() { service?.stopPlayback() }
    fun next() { service?.skip() }
    fun toggle(c: Context) { if (playing.value) stop() else start(c) }
    fun stopForAlarm() { service?.stopPlayback(); playing.value = false }
}

class MusicService : Service() {
    companion object {
        const val ACTION_PLAY = "pb.music.play"
        const val ACTION_STOP = "pb.music.stop"
        private const val NOTIF_ID = 77
    }

    private sealed interface Source { val name: String }
    private data class Def(val id: String, override val name: String) : Source
    private data class User(override val name: String, val uri: String) : Source

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var playlist: List<Source> = emptyList()
    private var index = 0
    private var startMs = 0L
    private var timerMs = 0L
    private var running = false
    private var focus: AudioFocusRequest? = null
    private var loadToken = 0
    private lateinit var audio: AudioManager

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val elapsed = SystemClock.elapsedRealtime() - startMs
            if (SleepMusic.isFinished(elapsed, timerMs)) { stopPlayback(); return }
            val v = SleepMusic.volumeAt(Store.musicVolume(this@MusicService), elapsed, timerMs)
            runCatching { player?.setVolume(v, v) }
            MusicController.remainingMs.value = if (timerMs > 0) timerMs - elapsed else -1L
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() { super.onCreate(); MusicController.service = this; audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { startInForeground("Musik tidur"); stopPlayback() }
            else -> {
                startInForeground("Musik tidur")
                if (RingController.session != null) { stopPlayback(); return START_NOT_STICKY }
                if (!running) begin()
            }
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        val sel = Store.musicSelected(this)
        val defs = LofiSynth.tracks.filter { it.id in sel }.map { Def(it.id, it.name) }
        val users = Store.userTracks(this).filter { "u:${it.uri}" in sel }.map { User(it.name, it.uri) }
        playlist = (defs + users).ifEmpty { LofiSynth.tracks.map { Def(it.id, it.name) } }
        timerMs = Store.musicTimerMin(this) * 60_000L
        startMs = SystemClock.elapsedRealtime()
        index = 0
        running = true
        MusicController.playing.value = true
        requestFocus()
        play(index)
        handler.removeCallbacks(tick); handler.post(tick)
    }

    private fun play(i: Int) {
        val src = playlist.getOrNull(i) ?: return
        MusicController.title.value = src.name
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(src.name))
        val token = ++loadToken
        // Lagu bawaan disintesis di thread latar saat pertama kali dipakai.
        Thread {
            val path: String? = runCatching { if (src is Def) LofiSynth.file(this, src.id).absolutePath else null }.getOrNull()
            handler.post { if (running && token == loadToken) startPlayer(src, path) }
        }.start()
    }

    private fun startPlayer(src: Source, path: String?) {
        runCatching { player?.release() }
        val v = SleepMusic.volumeAt(Store.musicVolume(this), SystemClock.elapsedRealtime() - startMs, timerMs)
        val ok = runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            if (path != null) mp.setDataSource(path) else mp.setDataSource(this, Uri.parse((src as User).uri))
            mp.setOnCompletionListener { skip() }
            mp.setOnErrorListener { _, _, _ -> skip(); true }
            mp.prepare(); mp.setVolume(v, v); mp.start()
            player = mp
        }.isSuccess
        if (!ok) { if (playlist.size > 1) skip() else stopPlayback() }
    }

    fun skip() {
        if (!running || playlist.isEmpty()) return
        index = SleepMusic.nextIndex(index, playlist.size)
        play(index)
    }

    fun stopPlayback() {
        running = false
        handler.removeCallbacks(tick)
        runCatching { player?.stop() }; runCatching { player?.release() }; player = null
        focus?.let { audio.abandonAudioFocusRequest(it) }
        MusicController.playing.value = false
        MusicController.remainingMs.value = -1L
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun requestFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener { change -> if (change == AudioManager.AUDIOFOCUS_LOSS) handler.post { stopPlayback() } }
            .build()
        focus = req; audio.requestAudioFocus(req)
    }

    private fun notification(title: String): Notification {
        Scheduler.channel(this, "music", "Musik tidur", NotificationManager.IMPORTANCE_LOW)
        val stop = PendingIntent.getService(this, 1, Intent(this, MusicService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "music").setSmallIcon(R.drawable.ic_notif_alarm)
            .setContentTitle("Musik tidur").setContentText(title).setOngoing(true).setContentIntent(open)
            .addAction(0, "Hentikan", stop).build()
    }

    private fun startInForeground(title: String) {
        val n = notification(title)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(NOTIF_ID, n)
    }

    override fun onDestroy() {
        running = false; handler.removeCallbacksAndMessages(null)
        runCatching { player?.release() }; player = null
        MusicController.playing.value = false
        if (MusicController.service === this) MusicController.service = null
        super.onDestroy()
    }
}
