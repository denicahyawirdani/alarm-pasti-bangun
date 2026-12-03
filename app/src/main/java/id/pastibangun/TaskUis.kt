package id.pastibangun

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.pastibangun.engine.MathChallenge
import id.pastibangun.engine.TaskSpec
import id.pastibangun.engine.TaskType
import kotlin.math.sqrt
import kotlin.random.Random

fun taskName(t: TaskType) = when (t) {
    TaskType.MATH -> "Matematika"; TaskType.SHAKE -> "Goyang HP"; TaskType.QR -> "Scan QR"; TaskType.STEPS -> "Jalan"
}

fun taskLabel(s: TaskSpec) = when (s.type) {
    TaskType.MATH -> "Matematika ${s.amount} soal"; TaskType.SHAKE -> "Goyang ${s.amount}x"
    TaskType.QR -> "Scan QR"; TaskType.STEPS -> "Jalan ${s.amount} langkah"
}

private fun hasPerm(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

@Composable
fun TaskPanel(spec: TaskSpec, onDone: () -> Unit) {
    when (spec.type) {
        TaskType.MATH -> MathTask(spec.amount, spec.difficulty, onDone)
        TaskType.SHAKE -> ShakeTask(spec.amount, onDone)
        TaskType.STEPS -> StepsTask(spec.amount, onDone)
        TaskType.QR -> QrTask(onDone)
    }
}

@Composable
fun MathTask(amount: Int, difficulty: Int, onDone: () -> Unit) {
    var solved by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf(MathChallenge.generate(difficulty, Random.Default)) }
    var input by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var doneOnce by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        T("Soal ${solved + 1} dari $amount", 13, C.Lav)
        Spacer(Modifier.height(6.dp))
        T(problem.text.replace('×', 'x').replace('−', '-') + " = ?", 22, pixel2 = true, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        OutlinedTextField(
            value = input, onValueChange = { input = it.filter { ch -> ch.isDigit() || ch == '-' }.take(7); wrong = false },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = TextStyle(fontFamily = Pixel2, fontSize = 22.sp, color = C.Cream, textAlign = TextAlign.Center),
            isError = wrong,
        )
        if (wrong) T("Salah, coba lagi", 14, C.Rose)
        Spacer(Modifier.height(8.dp))
        PButton("Periksa", Modifier.fillMaxWidth()) {
            if (input.toIntOrNull() == problem.answer) {
                solved++; input = ""; wrong = false
                if (solved >= amount) { if (!doneOnce) { doneOnce = true; onDone() } } else problem = MathChallenge.generate(difficulty, Random.Default)
            } else { wrong = true; input = "" }
        }
    }
}

@Composable
fun ShakeTask(amount: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var count by remember { mutableIntStateOf(0) }
    val doneState by rememberUpdatedState(onDone)
    var fired by remember { mutableStateOf(false) }
    val sm = remember { ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val acc = remember { sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var last = 0L
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                val now = SystemClock.elapsedRealtime()
                if (g > 24f && now - last > 250 && !fired) { last = now; count++; if (count >= amount) { fired = true; doneState() } }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        // Sensor hanya aktif selagi layar terlihat; dilepas begitu aplikasi ke latar belakang atau layar mati.
        var on = false
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START && !on) { acc?.let { sm.registerListener(l, it, SensorManager.SENSOR_DELAY_GAME); on = true } }
            else if (e == Lifecycle.Event.ON_STOP && on) { sm.unregisterListener(l); on = false }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); sm.unregisterListener(l) }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        T("Goyangkan HP kuat-kuat", 15)
        T("$count / $amount", 30, C.Amber, pixel2 = true, modifier = Modifier.padding(vertical = 10.dp))
        if (acc == null) T("Sensor gerak tidak ada. Pakai Tugas Cadangan.", 14, C.Rose)
    }
}

@Composable
fun StepsTask(amount: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasPerm(ctx, Manifest.permission.ACTIVITY_RECOGNITION)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var steps by remember { mutableIntStateOf(0) }
    var fired by remember { mutableStateOf(false) }
    val doneState by rememberUpdatedState(onDone)
    val sm = remember { ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val det = remember { sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(granted, owner) {
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { if (fired) return; steps++; if (steps >= amount) { fired = true; doneState() } }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        var on = false
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START && !on && granted && det != null) { sm.registerListener(l, det, SensorManager.SENSOR_DELAY_FASTEST); on = true }
            else if (e == Lifecycle.Event.ON_STOP && on) { sm.unregisterListener(l); on = false }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); sm.unregisterListener(l) }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        T("Berjalanlah sampai tercapai", 15)
        T("$steps / $amount", 30, C.Amber, pixel2 = true, modifier = Modifier.padding(vertical = 10.dp))
        when {
            det == null -> T("Sensor langkah tidak ada. Pakai Tugas Cadangan.", 14, C.Rose)
            !granted -> PButton("Izinkan sensor aktivitas", Modifier.fillMaxWidth()) { launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION) }
        }
    }
}

@Composable
fun QrTask(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasPerm(ctx, Manifest.permission.CAMERA)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val codes = remember { Store.qrCodes(ctx).map { it.value }.toSet() }
    var msg by remember { mutableStateOf<String?>(null) }
    var fired by remember { mutableStateOf(false) }
    val doneState by rememberUpdatedState(onDone)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        T("Scan kode QR yang sudah kamu pasang", 15)
        Spacer(Modifier.height(8.dp))
        when {
            codes.isEmpty() -> T("Belum ada kode QR terdaftar. Pakai Tugas Cadangan.", 14, C.Rose)
            !granted -> PButton("Izinkan kamera", Modifier.fillMaxWidth()) { launcher.launch(Manifest.permission.CAMERA) }
            else -> {
                QrScanner(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp))) { v ->
                    if (fired) return@QrScanner
                    if (v in codes) { fired = true; doneState() } else msg = "Kode tidak dikenal"
                }
                msg?.let { T(it, 14, C.Rose) }
            }
        }
    }
}
