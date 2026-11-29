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
import id.pastibangun.engine.SleepWeather
import id.pastibangun.engine.WeatherMode
import id.pastibangun.engine.WeatherType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.random.Random

/** Keadaan suara tidur (musik dan/atau cuaca) untuk UI dan adegan pixel. */
object MusicController {
    /** Ada sesi suara tidur yang berjalan (musik, cuaca, atau keduanya). */
    val playing = MutableStateFlow(false)
    /** Musik lofi sedang diputar; menentukan apakah piringan di meja berputar. */
    val musicActive = MutableStateFlow(false)
    /** Cuaca yang sedang berjalan; menentukan animasi di jendela. */
    val weather = MutableStateFlow<WeatherType?>(null)
    val title = MutableStateFlow("")
    /** Sisa waktu timer; -1 = tanpa timer. */
    val remainingMs = MutableStateFlow(-1L)
    /** Posisi putar loop cuaca (ms) dan waktu pengambilannya; dipakai adegan agar kilat tepat dengan guntur. -1 = belum ada. */
    @Volatile var weatherPosMs = -1L
    @Volatile var weatherPosStamp = 0L
    @Volatile var service: MusicService? = null

    /** Suara tidur tidak pernah boleh menyala saat Dering berlangsung. */
    fun start(c: Context): Boolean {
        if (RingController.session != null) return false
        ContextCompat.startForegroundService(c, Intent(c, MusicService::class.java).setAction(MusicService.ACTION_PLAY))
        return true
    }

    fun stop() { service?.stopPlayback() }
    fun next() { service?.skip() }
    fun toggle(c: Context) { if (playing.value) stop() else start(c) }
    fun stopForAlarm() { service?.stopPlayback(); playing.value = false; musicActive.value = false; weather.value = null }
}

class MusicService : Service() {
    companion object {
        const val ACTION_PLAY = "pb.music.play"
        const val ACTION_STOP = "pb.music.stop"
        private const val NOTIF_ID = 77
        private const val TICK_MS = 250L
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
    private var musicOn = true
    private var focus: AudioFocusRequest? = null
    private var loadToken = 0
    private lateinit var audio: AudioManager

    // ---- cuaca ----
    private var wPlayer: MediaPlayer? = null
    private var wType: WeatherType? = null
    private var wMode = WeatherMode.OFF
    private var wReroll = true
    private var wRollMs = 0L
    private var wTransStart = -1L
    private var wPending: WeatherType? = null
    private var wToken = 0
    private var wGain = 1f
    private val rnd = Random.Default

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.elapsedRealtime()
            val elapsed = now - startMs
            if (SleepMusic.isFinished(elapsed, timerMs)) { stopPlayback(); return }
            val mv = SleepMusic.volumeAt(Store.musicVolume(this@MusicService), elapsed, timerMs)
            runCatching { player?.setVolume(mv, mv) }

            // pergantian cuaca acak: turun pelan, ganti, naik pelan
            if (wTransStart < 0 && wType != null && SleepWeather.rerollDue(wMode, wReroll, now - wRollMs)) {
                wTransStart = now; wPending = SleepWeather.pickRandom(rnd, wType)
            }
            if (wTransStart >= 0) {
                val p = (now - wTransStart).toFloat() / SleepWeather.CROSSFADE_MS
                if (p >= 1f && wPending != null) { startWeather(wPending!!); wPending = null }
                wGain = SleepWeather.crossfadeGain(p)
                if (p >= 2f) { wTransStart = -1; wGain = 1f }
            }
            val wv = SleepMusic.volumeAt(Store.weatherVolume(this@MusicService), elapsed, timerMs) * wGain
            runCatching { wPlayer?.setVolume(wv, wv) }
            wPlayer?.let { mp -> runCatching { if (mp.isPlaying) { MusicController.weatherPosMs = mp.currentPosition.toLong(); MusicController.weatherPosStamp = SystemClock.elapsedRealtime() } } }
            MusicController.remainingMs.value = if (timerMs > 0) timerMs - elapsed else -1L
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() { super.onCreate(); MusicController.service = this; audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { startInForeground("Suara tidur"); stopPlayback() }
            else -> {
                startInForeground("Suara tidur")
                if (RingController.session != null) { stopPlayback(); return START_NOT_STICKY }
                if (!running) begin()
            }
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        musicOn = Store.sleepMusicOn(this)
        wMode = Store.weatherMode(this); wReroll = Store.weatherReroll(this)
        if (!musicOn && wMode == WeatherMode.OFF) { stopPlayback(); return }   // tidak ada yang diputar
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
        if (musicOn) { MusicController.musicActive.value = true; play(index) } else updateTitle("")
        SleepWeather.resolve(wMode, Store.weatherType(this), rnd)?.let { startWeather(it) }
        handler.removeCallbacks(tick); handler.post(tick)
    }

    private fun updateTitle(music: String) {
        val w = wType?.let { weatherName(it) }
        val t = listOfNotNull(music.takeIf { it.isNotEmpty() }, w).joinToString(" + ").ifEmpty { "Suara tidur" }
        MusicController.title.value = t
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(t))
    }

    // ---- musik ----
    private fun play(i: Int) {
        val src = playlist.getOrNull(i) ?: return
        updateTitle(src.name)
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
        if (!ok) { if (playlist.size > 1) skip() else { MusicController.musicActive.value = false; if (wType == null) stopPlayback() } }
    }

    fun skip() {
        if (!running || !musicOn || playlist.isEmpty()) return
        index = SleepMusic.nextIndex(index, playlist.size)
        play(index)
    }

    // ---- cuaca (berulang tanpa henti) ----
    private fun startWeather(type: WeatherType) {
        wType = type
        MusicController.weatherPosMs = -1L
        wRollMs = SystemClock.elapsedRealtime()
        MusicController.weather.value = type
        updateTitle(playlist.getOrNull(index)?.takeIf { musicOn }?.name ?: "")
        val token = ++wToken
        Thread {
            val path = runCatching { WeatherSynth.file(this, type).absolutePath }.getOrNull()
            handler.post {
                if (!running || token != wToken || path == null) return@post
                runCatching { wPlayer?.release() }
                runCatching {
                    val mp = MediaPlayer()
                    mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    mp.setDataSource(path); mp.isLooping = true
                    mp.prepare()
                    val v = SleepMusic.volumeAt(Store.weatherVolume(this), SystemClock.elapsedRealtime() - startMs, timerMs) * wGain
                    mp.setVolume(v, v); mp.start()
                    wPlayer = mp
                }
            }
        }.start()
    }

    fun stopPlayback() {
        running = false
        handler.removeCallbacks(tick)
        runCatching { player?.stop() }; runCatching { player?.release() }; player = null
        runCatching { wPlayer?.stop() }; runCatching { wPlayer?.release() }; wPlayer = null
        wType = null; wTransStart = -1; wPending = null; wGain = 1f
        focus?.let { audio.abandonAudioFocusRequest(it) }
        MusicController.playing.value = false
        MusicController.musicActive.value = false
        MusicController.weather.value = null
        MusicController.weatherPosMs = -1L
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

    private fun notification(text: String): Notification {
        Scheduler.channel(this, "music", "Suara tidur", NotificationManager.IMPORTANCE_LOW)
        val stop = PendingIntent.getService(this, 1, Intent(this, MusicService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "music").setSmallIcon(R.drawable.ic_notif_alarm)
            .setContentTitle("Suara tidur").setContentText(text).setOngoing(true).setContentIntent(open)
            .addAction(0, "Hentikan", stop).build()
    }

    private fun startInForeground(text: String) {
        val n = notification(text)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(NOTIF_ID, n)
    }

    override fun onDestroy() {
        running = false; handler.removeCallbacksAndMessages(null)
        runCatching { player?.release() }; player = null
        runCatching { wPlayer?.release() }; wPlayer = null
        MusicController.playing.value = false; MusicController.musicActive.value = false; MusicController.weather.value = null
        if (MusicController.service === this) MusicController.service = null
        super.onDestroy()
    }
}
