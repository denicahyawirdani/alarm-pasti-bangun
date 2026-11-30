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
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        enableEdgeToEdge()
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
    BackHandler { if (RingController.test) RingController.cancelTest() /* Dering asli: tidak ada jalan keluar lewat tombol kembali */ }
    val ui by RingController.ui.collectAsStateWithLifecycle()
    var showEffort by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var clock by remember { mutableStateOf(LocalTime.now()) }
    if (UiFlags.animate) LaunchedEffect(Unit) { while (true) { now = SystemClock.elapsedRealtime(); clock = LocalTime.now(); delay(300) } }
    // Tunggu layanan menyiapkan sesi; kalau tidak ada Dering aktif, tutup.
    LaunchedEffect(ui) {
        val u = ui
        if (u?.state == RingState.DONE) onFinish()
        else if (u == null) { delay(4000); if (RingController.ui.value == null) onFinish() }
    }
    val u = ui
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(Modifier.fillMaxSize().background(if (u?.escalated == true && u.state == RingState.RINGING) Color(0xFF331A24) else C.Midnight).statusBarsPadding().navigationBarsPadding().imePadding()) {
        if (u == null) { Box(Modifier.fillMaxSize(), Alignment.Center) { T("Memuat...", 18) }; return@Column }
        val snoozed = u.state == RingState.SNOOZED
        val statusColor = if (snoozed) C.Lav else C.Rose

        // ---- Uji Dering: bisa dibatalkan sekali ketuk ----
        if (u.test) Row(
            Modifier.fillMaxWidth().padding(14.dp, 10.dp, 14.dp, 0.dp).clip(RoundedCornerShape(12.dp)).background(C.Rose)
                .clickable { RingController.cancelTest() }.padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) { T("Batalkan uji coba", 16, Color(0xFF2A0A0A), bold = true) }

        // ---- Kepala: jam dan status (tetap, tidak ikut menggulir) ----
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T("%02d:%02d".format(clock.hour, clock.minute), if (imeOpen) 30 else 44, pixel2 = true)
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.clip(RoundedCornerShape(99.dp)).background(statusColor.copy(alpha = if (u.escalated && !snoozed) .38f else .18f)).padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelIcon("alarm", 16.dp, statusColor); Spacer(Modifier.width(8.dp))
                T(if (snoozed) "Hening sementara" else if (u.escalated) "ESKALASI! Selesaikan tugasmu" else "DERING, bangun!", 15, statusColor, bold = true)
            }
            val sub = listOfNotNull(u.alarm.label.takeIf { it.isNotBlank() }, if (u.test) "Mode uji coba" else null).joinToString(", ")
            if (sub.isNotEmpty()) T(sub, 13, C.Lav, modifier = Modifier.padding(top = 4.dp))
        }

        // ---- Adegan di kartu sendiri (mengecil saat papan ketik muncul) ----
        Box(Modifier.padding(horizontal = 14.dp).clip(RoundedCornerShape(14.dp))) {
            PixelScene(if (imeOpen) SceneLayout.BANNER else SceneLayout.ROOM, ring = !snoozed)
        }

        // ---- Tengah: hitung mundur Jeda (bila sedang Jeda) dan tugas, yang tetap terlihat dan bisa dikerjakan ----
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp, 10.dp, 14.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (snoozed) {
                val left = ((u.snoozeUntilMs - now) / 1000).coerceAtLeast(0)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Amber.copy(alpha = .14f)).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        T("JEDA, suara kembali dalam", 12, C.Amber)
                        T("Sisa jeda: ${u.snoozesLeft}x. Selesaikan tugas untuk mematikan sekarang.", 12, C.Lav, modifier = Modifier.padding(top = 2.dp))
                    }
                    T("%02d:%02d".format(left / 60, left % 60), 24, C.Amber, pixel2 = true)
                }
            }
            if (u.needsChoice) {
                Panel(Modifier.fillMaxWidth()) {
                    T("Pilih tugasmu", 17)
                    T("Kerjakan satu tugas ini untuk mematikan alarm.", 12, C.Lav, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        u.choices.forEachIndexed { i, spec ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x14FFFFFF))
                                    .clickable { RingController.choose(i) }.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PixelIcon(taskIconName(spec.type), 26.dp, taskColor(spec.type)); Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) { T(tileName(spec.type), 18); T(tileDetail(spec), 12, C.Lav) }
                                PixelIcon("right", 14.dp, C.Lav)
                            }
                        }
                    }
                }
            } else {
                Panel(Modifier.fillMaxWidth()) {
                    val label = if (u.usingBackup) "CADANGAN" else "Tugas ${u.taskIndex + 1} dari ${u.taskCount}"
                    u.task?.let { task ->
                        T("$label: ${taskLabel(task)}", 13, C.Lav)
                        Spacer(Modifier.height(10.dp))
                        key(task, u.taskIndex, u.usingBackup) { TaskPanel(task) { RingController.taskDone(u.taskIndex, u.usingBackup) } }
                    }
                }
                if (u.alarm.taskMode == id.pastibangun.engine.TaskMode.PICK_ONE && u.choices.size > 1 && u.chosenIndex != null && !u.usingBackup)
                    Chip("Ganti pilihan", modifier = Modifier.align(Alignment.Start)) { RingController.resetChoice() }
            }
            msg?.let { T(it, 13, C.Rose) }
        }

        // ---- Bawah: Jeda dan Tugas Cadangan (tetap terlihat) ----
        Column(Modifier.fillMaxWidth().padding(14.dp, 4.dp, 14.dp, 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!snoozed) PButton(
                    if (u.snoozesLeft > 0) "Jeda ${u.alarm.snooze.durationMinutes} mnt\n(sisa ${u.snoozesLeft}x)" else "Jeda habis",
                    Modifier.weight(1f), ghost = true, enabled = u.snoozesLeft > 0
                ) {
                    if (u.alarm.snooze.requiresEffort) showEffort = true else RingController.snooze(false)
                }
                if (!u.usingBackup) PButton("Tugas\nCadangan", Modifier.weight(1f), ghost = true) { RingController.useBackup() }
            }
            if (!imeOpen) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                PixelIcon("lock", 13.dp, C.Lav); Spacer(Modifier.width(6.dp))
                T("Saklar Alarm terkunci. Tidak ada tombol matikan.", 12, C.Lav)
            }
        }
    }
    if (showEffort) EffortDialog(onCancel = { showEffort = false }) {
        showEffort = false
        val r = RingController.snooze(true)
        msg = if (r == SnoozeResult.Started) null else "Jeda tidak bisa dipakai"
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
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Pixel2, fontSize = 22.sp, color = C.Cream),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                )
            }
        },
    )
}
