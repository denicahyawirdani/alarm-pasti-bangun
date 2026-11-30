package id.pastibangun

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.core.app.NotificationCompat
import id.pastibangun.engine.*
import kotlinx.coroutines.flow.MutableStateFlow

/** Keadaan Dering untuk UI. */
data class RingUi(
    val alarm: Alarm,
    val state: RingState,
    val snoozeUntilMs: Long,
    val nowMs: Long,
    val snoozesLeft: Int,
    val task: TaskSpec?,
    val taskIndex: Int,
    val taskCount: Int,
    val usingBackup: Boolean,
    val escalated: Boolean,
    val test: Boolean,
    /** Semua tugas yang bisa dipilih, dan apakah pengguna masih harus memilih (mode PICK_ONE). */
    val choices: List<TaskSpec> = emptyList(),
    val needsChoice: Boolean = false,
    val chosenIndex: Int? = null,
)

/** Jembatan antara UI dan layanan; semua dipanggil dari thread utama. */
object RingController {
    val ui = MutableStateFlow<RingUi?>(null)
    var session: RingSession? = null
    var test = false
    @Volatile var activityVisible = false

    fun snooze(effortDone: Boolean): SnoozeResult {
        val s = session ?: return SnoozeResult.NotRinging
        val r = s.snooze(SystemClock.elapsedRealtime(), effortDone)
        RingService.instance?.refresh()
        return r
    }

    /** Hanya menerima penyelesaian untuk tugas yang sedang aktif; panggilan ganda (mis. QR terbaca tiap frame) diabaikan. */
    fun choose(index: Int) { session?.choose(index); RingService.instance?.refresh() }
    fun resetChoice() { session?.resetChoice(); RingService.instance?.refresh() }

    /** Uji Dering bisa dibatalkan sekali ketuk. Dering asli tidak bisa. */
    fun cancelTest(): Boolean {
        if (!test || session == null) return false
        RingService.instance?.cancelTest()
        return true
    }

    fun taskDone(index: Int, backup: Boolean) {
        val s = session ?: return
        if (s.state == RingState.DONE || s.needsChoice || s.taskIndex != index || s.usingBackup != backup) return   // boleh saat Jeda
        s.completeCurrentTask()
        RingService.instance?.refresh()
    }

    fun useBackup() {
        session?.switchToBackup()
        RingService.instance?.refresh()
    }

    fun isRingingAlarm(id: Long) = session?.let { it.alarm.id == id && it.state != RingState.DONE } == true
}

class RingService : Service() {
    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TEST = "test"
        private const val NOTIF_ID = 42
        @Volatile var instance: RingService? = null

        fun startIntent(c: Context, id: Long, test: Boolean) =
            Intent(c, RingService::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_TEST, test)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var ringing = false
    private var tickCount = 0
    private var torchOn = false
    private var lastLaunch = 0L
    private var running = false
    private var wake: PowerManager.WakeLock? = null
    private lateinit var audio: AudioManager

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (ringing && !RingController.test) { wakeScreen(); launchActivity() }
        }
    }

    private val loop = object : Runnable {
        override fun run() {
            val s = RingController.session ?: return
            s.tick(SystemClock.elapsedRealtime())
            publish()
            if (s.state == RingState.DONE) { finishRing(); return }
            val want = s.state == RingState.RINGING
            if (want && !ringing) startRinging(s.alarm)
            if (!want && ringing) stopRinging()
            // Uji coba tidak boleh menjebak: kalau layarnya ditinggalkan, uji coba berhenti sendiri.
            if (RingController.test && !RingController.activityVisible && SystemClock.elapsedRealtime() - lastLaunch > 3000) { finishRing(); return }
            if (ringing) {
                forceVolume()
                tickCount++
                val fast = s.escalated
                if (s.alarm.flash && (fast || tickCount % 2 == 0)) setTorch(!torchOn)
                if (s.escalated && s.alarm.vibrate && tickCount % 8 == 0) vibrate(true)
                if (!RingController.test && !RingController.activityVisible && SystemClock.elapsedRealtime() - lastLaunch > 2000) launchActivity()
            }
            handler.postDelayed(this, 400)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        val id = intent?.getLongExtra(EXTRA_ID, -1L) ?: Store.activeRing(this)
        val test = intent?.getBooleanExtra(EXTRA_TEST, false) ?: Store.isTestRing(this)
        val alarm = if (id >= 0) Store.get(this, id) else null
        if (alarm == null) { stopSelf(); return START_NOT_STICKY }
        if (running && RingController.session?.alarm?.id == id) return START_STICKY
        begin(alarm, test)
        return START_STICKY
    }

    private fun begin(alarm: Alarm, test: Boolean) {
        MusicController.stopForAlarm()   // alarm selalu menang atas musik tidur
        running = true
        val s = RingSession(alarm)
        s.start(SystemClock.elapsedRealtime())
        RingController.session = s
        RingController.test = test
        RingController.ui.value = null
        publish()
        Store.setActiveRing(this, alarm.id, test)
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pb:ring").apply { acquire(2 * 60 * 60 * 1000L) }
        startRinging(alarm)
        launchActivity()
        handler.removeCallbacks(loop)
        handler.post(loop)
    }

    // ---- bunyi, getar, senter ----
    private fun startRinging(alarm: Alarm) {
        ringing = true
        runCatching {
            player?.release()
            player = Tones.player(this, alarm.toneId).also { it.start() }
        }
        requestFocus()
        forceVolume()
        if (alarm.vibrate) vibrate(false)
    }

    private fun stopRinging() {
        ringing = false
        runCatching { player?.stop() }
        player?.release(); player = null
        (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel()
        setTorch(false)
        focus?.let { audio.abandonAudioFocusRequest(it) }
    }

    private fun forceVolume() {
        runCatching {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            player?.setVolume(1f, 1f)
        }
    }

    private fun requestFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            .setOnAudioFocusChangeListener { }.build()
        focus = req
        audio.requestAudioFocus(req)
    }

    @Suppress("DEPRECATION")
    private fun vibrate(continuous: Boolean) {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        val pattern = if (continuous) longArrayOf(0, 1500) else longArrayOf(0, 600, 300, 600, 300)
        runCatching {
            v.vibrate(
                VibrationEffect.createWaveform(pattern, if (continuous) -1 else 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
        }
    }

    private fun setTorch(on: Boolean) {
        torchOn = on
        runCatching {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            cm.setTorchMode(id, on)
        }
    }

    // ---- layar ----
    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        runCatching {
            (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "pb:screen")
                .acquire(10_000)
        }
    }

    private fun launchActivity() {
        lastLaunch = SystemClock.elapsedRealtime()
        val i = Intent(this, RingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        runCatching {
            if (Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(this)) {
                // Tanpa izin overlay, andalkan full-screen intent dari notifikasi.
                getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
            } else startActivity(i)
        }
    }

    private fun buildNotification(): Notification {
        Scheduler.channel(this, "ring", "Dering alarm", NotificationManager.IMPORTANCE_HIGH)
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, "ring")
            .setSmallIcon(R.drawable.ic_notif_alarm)
            .setContentTitle("Dering! Bangun sekarang")
            .setContentText("Selesaikan Tugas Bangun untuk mematikan alarm.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .build()
    }

    private fun startInForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIF_ID, n)
    }

    // ---- UI ----
    fun refresh() {
        val s = RingController.session ?: return
        publish()
        if (s.state == RingState.DONE) finishRing()
    }

    private fun publish() {
        val s = RingController.session ?: return
        RingController.ui.value = RingUi(
            alarm = s.alarm, state = s.state, snoozeUntilMs = s.snoozeUntilMs,
            nowMs = SystemClock.elapsedRealtime(), snoozesLeft = s.snoozesLeft, task = s.currentTask,
            taskIndex = s.taskIndex, taskCount = if (s.usingBackup || s.needsChoice) 1 else s.plan.size,
            usingBackup = s.usingBackup, escalated = s.escalated, test = RingController.test,
            choices = s.allTasks, needsChoice = s.needsChoice, chosenIndex = s.choice,
        )
    }

    private fun finishRing() {
        handler.removeCallbacks(loop)
        stopRinging()
        running = false
        Store.setActiveRing(this, -1, false)
        RingController.ui.value = RingController.ui.value?.copy(state = RingState.DONE)
        RingController.session = null
        wake?.let { if (it.isHeld) it.release() }
        Scheduler.reschedule(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Batalkan Uji Dering. */
    fun cancelTest() { if (running && RingController.test) finishRing() }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App di-swipe dari recents: Dering asli tidak berhenti dan layarnya dimunculkan lagi; uji coba berhenti.
        if (running && RingController.test) finishRing()
        else if (running) launchActivity()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenOff) }
        if (running) {
            // Dimatikan paksa saat masih berdering: minta dihidupkan lagi (START_STICKY + Store.activeRing).
            stopRinging()
        }
        super.onDestroy()
    }
}
