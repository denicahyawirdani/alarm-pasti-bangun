package id.pastibangun

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.pastibangun.engine.RingState
import id.pastibangun.engine.SnoozeResult
import id.pastibangun.engine.MathChallenge
import kotlinx.coroutines.delay
import java.time.LocalTime
import kotlin.random.Random

class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).requestDismissKeyguard(this, null)
        setContent { PastiBangunTheme { RingScreen(onFinish = { finishAndRemoveTask() }) } }
    }

    override fun onStart() { super.onStart(); RingController.activityVisible = true }
    override fun onStop() { RingController.activityVisible = false; super.onStop() }

    // Tombol volume tidak boleh membungkam atau mengubah apa pun saat Dering.
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) true
        else super.onKeyDown(keyCode, event)
}

@Composable
fun RingScreen(onFinish: () -> Unit) {
    BackHandler { /* tidak ada jalan keluar lewat tombol kembali */ }
    val ui by RingController.ui.collectAsStateWithLifecycle()
    var showEffort by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { while (true) { now = SystemClock.elapsedRealtime(); delay(300) } }
    // Tunggu layanan menyiapkan sesi; kalau tidak ada Dering aktif, tutup.
    LaunchedEffect(ui) {
        val u = ui
        if (u?.state == RingState.DONE) onFinish()
        else if (u == null) { delay(4000); if (RingController.ui.value == null) onFinish() }
    }
    val u = ui
    Box(Modifier.fillMaxSize().background(C.Midnight)) {
        if (u == null) { Box(Modifier.fillMaxSize(), Alignment.Center) { T("Memuat...", 18) }; return@Box }
        val snoozed = u.state == RingState.SNOOZED
        PixelScene(SceneLayout.FULL, ring = !snoozed, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent, Color(0xCC000000)))))
        Column(Modifier.fillMaxSize().padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(10.dp))
                val t = LocalTime.now()
                T("%02d:%02d".format(t.hour, t.minute), 44, pixel2 = true)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PixelIcon("alarm", 18.dp, if (snoozed) C.Lav else C.Rose); Spacer(Modifier.width(6.dp))
                    T(if (snoozed) "Hening sementara" else if (u.escalated) "ESKALASI! Selesaikan tugasmu" else "DERING, bangun!", 18, if (snoozed) C.Lav else C.Rose)
                }
                if (u.alarm.label.isNotBlank()) T(u.alarm.label, 14, C.Lav)
                if (u.test) T("Mode uji coba", 13, C.Amber)
            }
            Spacer(Modifier.height(260.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (snoozed) {
                    val left = ((u.snoozeUntilMs - now) / 1000).coerceAtLeast(0)
                    Panel(Modifier.fillMaxWidth()) {
                        T("JEDA", 12, C.Amber, pixel2 = true)
                        T("%02d:%02d".format(left / 60, left % 60), 34, pixel2 = true, modifier = Modifier.padding(vertical = 10.dp))
                        T("Suara kembali otomatis. Sisa jeda: ${u.snoozesLeft}x", 14, C.Lav)
                    }
                } else {
                    Panel(Modifier.fillMaxWidth()) {
                        val label = if (u.usingBackup) "CADANGAN" else "Tugas ${u.taskIndex + 1}/${u.taskCount}"
                        u.task?.let { task ->
                            T("$label | ${taskLabel(task)}", 13, C.Lav)
                            Spacer(Modifier.height(8.dp))
                            key(task, u.taskIndex, u.usingBackup) { TaskPanel(task) { RingController.taskDone() } }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PButton(
                            if (u.snoozesLeft > 0) "Jeda ${u.alarm.snooze.durationMinutes} mnt | sisa ${u.snoozesLeft}" else "Jeda habis",
                            Modifier.weight(1f), ghost = true, enabled = u.snoozesLeft > 0
                        ) {
                            if (u.alarm.snooze.requiresEffort) showEffort = true
                            else RingController.snooze(false)
                        }
                        if (!u.usingBackup) PButton("Tugas Cadangan", Modifier.weight(1f), ghost = true) { RingController.useBackup() }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) { PixelIcon("lock", 14.dp, C.Lav); Spacer(Modifier.width(6.dp)); T("Saklar Alarm terkunci", 13, C.Lav) }
                    T("Tidak ada tombol matikan", 13, C.Lav)
                }
                msg?.let { T(it, 13, C.Rose) }
            }
        }
        if (showEffort) EffortDialog(onCancel = { showEffort = false }) {
            showEffort = false
            val r = RingController.snooze(true)
            msg = if (r == SnoozeResult.Started) null else "Jeda tidak bisa dipakai"
        }
    }
}

@Composable
private fun EffortDialog(onCancel: () -> Unit, onOk: () -> Unit) {
    val problem = remember { MathChallenge.generate(1, Random.Default) }
    var input by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onCancel,
        confirmButton = { PButton("Periksa") { if (input.toIntOrNull() == problem.answer) onOk() else input = "" } },
        dismissButton = { PButton("Batal", ghost = true) { onCancel() } },
        title = { T("Selesaikan dulu untuk Jeda", 18) },
        text = {
            Column {
                T(problem.text.replace('×', 'x').replace('−', '-') + " = ?", 22, pixel2 = true)
                androidx.compose.material3.OutlinedTextField(
                    input, { input = it.filter(Char::isDigit).take(6) }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                )
            }
        },
    )
}
