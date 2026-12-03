package id.pastibangun

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioTrack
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
import android.os.BatteryManager
import id.pastibangun.engine.SleepGuard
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
    /** Pesan untuk pengguna dari layanan (mis. dihentikan karena baterai rendah). Null = tidak ada. */
    val notice = MutableStateFlow<String?>(null)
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
    /** Dipanggil UI setiap pengaturan berubah supaya langsung berlaku tanpa menghentikan dan memutar ulang. */
    fun reload() { service?.reload() }
    fun next() { service?.skip() }
    fun toggle(c: Context) { if (playing.value) stop() else start(c) }
    fun stopForAlarm() { service?.stopPlayback(); playing.value = false; musicActive.value = false; weather.value = null }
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
    private var musicOn = true
    private var focus: AudioFocusRequest? = null
    private var loadToken = 0
    private lateinit var audio: AudioManager

    // Volume disimpan di sini dan hanya diperbarui saat pengaturan berubah, bukan dibaca ulang tiap putaran.
    @Volatile internal var musicVol = SleepMusic.RECOMMENDED_VOLUME
    @Volatile internal var weatherVol = id.pastibangun.engine.SleepWeather.RECOMMENDED_VOLUME
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "musicVol") musicVol = Store.musicVolume(this)
        if (key == "wVol") weatherVol = Store.weatherVolume(this)
    }

    // Penjaga alarm: berhenti bila baterai rendah dan tidak dicas. Digerakkan oleh peristiwa sistem, bukan polling.
    private var batteryReceiverOn = false
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (running) checkBattery(i, atStart = false) }
    }

    // ---- cuaca ----
    private var wTrack: AudioTrack? = null
    private var wFrames = 1
    private var lastTimerMin = -1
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
            val mv = SleepMusic.volumeAt(musicVol, elapsed, timerMs)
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
            val wv = SleepMusic.volumeAt(weatherVol, elapsed, timerMs) * wGain
            runCatching { wTrack?.setVolume(wv) }
            wTrack?.let { tr -> runCatching {
                val frames = (tr.playbackHeadPosition.toLong() and 0xFFFFFFFFL) % wFrames
                MusicController.weatherPosMs = frames * 1000L / WeatherSynth.RATE; MusicController.weatherPosStamp = SystemClock.elapsedRealtime()
            } }
            MusicController.remainingMs.value = if (timerMs > 0) timerMs - elapsed else -1L
            // pelan (1 dtk) biasanya; cepat (250 ms) hanya selama transisi cuaca supaya pemudarannya mulus
            handler.postDelayed(this, SleepMusic.tickIntervalMs(wTransStart >= 0))
        }
    }

    override fun onCreate() {
        super.onCreate(); MusicController.service = this; audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        musicVol = Store.musicVolume(this); weatherVol = Store.weatherVolume(this)
        Store.registerListener(this, prefListener)
    }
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
        MusicController.notice.value = null
        // Baterai sudah rendah dan tidak dicas: jangan dinyalakan sama sekali (alarm lebih penting dari suara tidur).
        val sticky = androidx.core.content.ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        batteryReceiverOn = true
        if (checkBattery(sticky, atStart = true)) return
        playlist = buildPlaylist()
        lastTimerMin = Store.musicTimerMin(this)
        timerMs = lastTimerMin * 60_000L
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
        val v = SleepMusic.volumeAt(musicVol, SystemClock.elapsedRealtime() - startMs, timerMs)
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

    // ---- cuaca (berulang tanpa henti, tanpa jeda) ----
    private fun startWeather(type: WeatherType) {
        wType = type
        MusicController.weatherPosMs = -1L
        wRollMs = SystemClock.elapsedRealtime()
        MusicController.weather.value = type
        updateTitle(playlist.getOrNull(index)?.takeIf { musicOn && player != null }?.name ?: "")
        val token = ++wToken
        Thread {
            val pcm = runCatching { WeatherSynth.pcm(this, type) }.getOrNull()
            handler.post { if (running && token == wToken && pcm != null) playWeather(pcm) }
        }.start()
    }

    private fun playWeather(pcm: ShortArray) {
        releaseWeatherTrack()
        runCatching {
            val tr = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(WeatherSynth.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
            tr.write(pcm, 0, pcm.size)
            tr.setLoopPoints(0, pcm.size, -1)          // loop tanpa jeda
            val v = SleepMusic.volumeAt(weatherVol, SystemClock.elapsedRealtime() - startMs, timerMs) * wGain
            tr.setVolume(v); tr.play()
            wFrames = pcm.size.coerceAtLeast(1); wTrack = tr
        }
    }

    private fun releaseWeatherTrack() {
        runCatching { wTrack?.stop() }; runCatching { wTrack?.release() }; wTrack = null
    }

    private fun stopWeather() {
        wToken++; releaseWeatherTrack(); wType = null; wTransStart = -1; wPending = null; wGain = 1f
        MusicController.weather.value = null; MusicController.weatherPosMs = -1L
    }

    private fun buildPlaylist(): List<Source> {
        val sel = Store.musicSelected(this)
        val defs = LofiSynth.tracks.filter { it.id in sel }.map { Def(it.id, it.name) }
        val users = Store.userTracks(this).filter { "u:${it.uri}" in sel }.map { User(it.name, it.uri) }
        return (defs + users).ifEmpty { LofiSynth.tracks.map { Def(it.id, it.name) } }
    }

    /** Terapkan pengaturan terbaru langsung ke sesi yang sedang berjalan. */
    fun reload() {
        if (!running) return
        val now = SystemClock.elapsedRealtime()
        // timer: berubah berarti dihitung ulang dari sekarang
        val tm = Store.musicTimerMin(this)
        if (tm != lastTimerMin) { lastTimerMin = tm; timerMs = tm * 60_000L; startMs = now }
        wReroll = Store.weatherReroll(this)
        // musik
        val newMusic = Store.sleepMusicOn(this)
        if (!newMusic && musicOn) {
            musicOn = false; loadToken++
            runCatching { player?.stop() }; runCatching { player?.release() }; player = null
            MusicController.musicActive.value = false
        } else if (newMusic) {
            val list = buildPlaylist()
            val curName = playlist.getOrNull(index)?.name
            playlist = list
            if (!musicOn) { musicOn = true; MusicController.musicActive.value = true; index = 0; play(0) }
            else index = list.indexOfFirst { it.name == curName }.coerceAtLeast(0)
        }
        // cuaca
        val newMode = Store.weatherMode(this)
        val modeChanged = newMode != wMode
        wMode = newMode
        if (newMode == WeatherMode.OFF) { if (wType != null) stopWeather() }
        else {
            val picked = Store.weatherType(this)
            val target = when {
                newMode == WeatherMode.PICK -> picked
                wType == null || modeChanged -> SleepWeather.pickRandom(rnd, wType)
                else -> wType!!
            }
            if (wType == null) { wGain = 1f; startWeather(target) }
            else if (target != wType && wTransStart < 0) { wTransStart = now; wPending = target }
            else if (target != wType) wPending = target
        }
        if (!musicOn && wMode == WeatherMode.OFF) { stopPlayback(); return }
        updateTitle(if (musicOn) playlist.getOrNull(index)?.name ?: "" else "")
    }

    fun stopPlayback() {
        running = false
        stopBatteryWatch()
        handler.removeCallbacks(tick)
        runCatching { player?.stop() }; runCatching { player?.release() }; player = null
        stopWeather()
        focus?.let { audio.abandonAudioFocusRequest(it) }
        MusicController.playing.value = false
        MusicController.musicActive.value = false
        MusicController.weather.value = null
        MusicController.weatherPosMs = -1L
        MusicController.remainingMs.value = -1L
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopBatteryWatch() {
        if (batteryReceiverOn) { runCatching { unregisterReceiver(batteryReceiver) }; batteryReceiverOn = false }
    }

    /** True bila suara tidur dihentikan (atau dicegah menyala) karena baterai rendah dan tidak dicas. */
    private fun checkBattery(i: Intent?, atStart: Boolean): Boolean {
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = SleepGuard.percent(level, scale)
        if (!SleepGuard.shouldStop(pct, charging)) return false
        val msg = if (atStart) SleepGuard.blockedMessage(pct) else SleepGuard.stoppedMessage(pct)
        MusicController.notice.value = msg
        Scheduler.channel(this, "battery", "Pengingat baterai", NotificationManager.IMPORTANCE_DEFAULT)
        getSystemService(NotificationManager::class.java).notify(9, NotificationCompat.Builder(this, "battery")
            .setSmallIcon(R.drawable.ic_notif_alarm).setContentTitle("Suara tidur dihentikan").setContentText(msg)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg)).setAutoCancel(true).build())
        stopPlayback()
        return true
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
        stopBatteryWatch(); Store.unregisterListener(this, prefListener)
        runCatching { player?.release() }; player = null
        releaseWeatherTrack()
        MusicController.playing.value = false; MusicController.musicActive.value = false; MusicController.weather.value = null
        if (MusicController.service === this) MusicController.service = null
        super.onDestroy()
    }
}
