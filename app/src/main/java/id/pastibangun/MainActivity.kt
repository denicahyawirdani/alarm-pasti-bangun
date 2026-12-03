package id.pastibangun

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.pastibangun.engine.*
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Duration

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Scheduler.reschedule(this)
        setContent { PastiBangunTheme { App() } }
    }
}

private enum class Tab { HOME, MUSIC, QR, SETTINGS }
private val DAY_LABEL = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")

@Composable
fun App() {
    val ctx = LocalContext.current
    var alarms by remember { mutableStateOf(Store.alarms(ctx)) }
    var tab by remember { mutableStateOf(Tab.HOME) }
    var editing by remember { mutableStateOf<Alarm?>(null) }
    var creating by remember { mutableStateOf(false) }
    var permTick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { permTick++; alarms = Store.alarms(ctx) } }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }
    fun refresh() { alarms = Store.alarms(ctx); Scheduler.reschedule(ctx) }

    Box(Modifier.fillMaxSize().background(C.Midnight).statusBarsPadding().navigationBarsPadding()) {
        val showEditor = creating || editing != null
        if (showEditor) {
            BackHandler { editing = null; creating = false }
            Editor(editing ?: newAlarm(), isNew = creating,
                onClose = { editing = null; creating = false },
                onSave = { Store.upsert(ctx, it); refresh(); editing = null; creating = false },
                onDelete = { Store.delete(ctx, it.id); refresh(); editing = null; creating = false })
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        Tab.HOME -> HomeScreen(alarms, permTick, onEdit = { editing = it }, onNew = { creating = true },
                            onToggle = { a, on -> Store.upsert(ctx, a.copy(enabled = on)); refresh() },
                            onSettings = { tab = Tab.SETTINGS }, onMusic = { tab = Tab.MUSIC })
                        Tab.MUSIC -> MusicScreen()
                        Tab.QR -> QrScreen()
                        Tab.SETTINGS -> SettingsScreen(permTick)
                    }
                }
                TabBar(tab) { tab = it }
            }
        }
    }
}

private fun newAlarm() = Alarm(id = Store.newId(), hour = 6, minute = 0, days = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY))

@Composable
private fun TabBar(tab: Tab, onTab: (Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().background(C.Panel).padding(top = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceAround) {
        listOf(Triple(Tab.HOME, "home", "Beranda"), Triple(Tab.MUSIC, "music", "Tidur"), Triple(Tab.QR, "qr", "Kode QR"), Triple(Tab.SETTINGS, "gear", "Pengaturan")).forEach { (t, ic, name) ->
            val col = if (t == tab) C.Amber else C.Lav
            Column(Modifier.clickable { onTab(t) }.padding(horizontal = 10.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PixelIcon(ic, 18.dp, col); T(name, 12, col)
            }
        }
    }
}

// ================= BERANDA (varian D) =================
@Composable
private fun HomeScreen(alarms: List<Alarm>, permTick: Int, onEdit: (Alarm) -> Unit, onNew: () -> Unit, onToggle: (Alarm, Boolean) -> Unit, onSettings: () -> Unit, onMusic: () -> Unit) {
    val ctx = LocalContext.current
    val listState = rememberLazyListState()
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 40 } }
    var clock by remember { mutableStateOf(LocalTime.now()) }
    var confirmOff by remember { mutableStateOf<Alarm?>(null) }
    if (UiFlags.animate) WhileStarted { while (true) { clock = LocalTime.now(); UiFlags.clockTicks++; delay(1000) } }
    val missing = remember(permTick) { missingPermissions(ctx) }
    val active = alarms.count { it.enabled }
    val next = remember(alarms, clock.minute) { Schedule.nextAmong(alarms, LocalDateTime.now()) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PixelIcon("gear", 20.dp, C.Lav, Modifier.clickable { onSettings() }) }
            T("%02d:%02d".format(clock.hour, clock.minute), 28, pixel2 = true)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { T(phaseName(hourFloat()), 15, C.Amber) }
        }
        Box(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(14.dp))) {
            PixelScene(if (collapsed) SceneLayout.BANNER else SceneLayout.ROOM, ring = false)
        }
        Spacer(Modifier.height(6.dp))
        MusicBar(onMusic)
        Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            T("Alarm saya", 19)
            val n = next
            T(if (n == null) "$active aktif" else "$active aktif, ${untilText(n.second)}", 13, C.Lav)
        }
        if (missing.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                    .background(C.Amber.copy(alpha = .16f)).clickable { onSettings() }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelIcon("alarm", 14.dp, C.Amber); Spacer(Modifier.width(8.dp))
                T("${missing.size} izin belum lengkap. Ketuk untuk memperbaiki.", 13, C.Amber, modifier = Modifier.weight(1f))
            }
        }
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(14.dp, 6.dp, 14.dp, 180.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (alarms.isEmpty()) item { Panel(Modifier.fillMaxWidth()) { T("Belum ada Alarm. Ketuk tombol Alarm di bawah.", 15, C.Lav) } }
            items(alarms.sortedWith(compareBy({ it.hour }, { it.minute })), key = { it.id }) { a ->
                AlarmCard(a, onClick = { onEdit(a) }, onSwitch = { on ->
                    if (!on) confirmOff = a else onToggle(a, true)
                })
            }
        }
        Row(Modifier.fillMaxWidth().padding(14.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PButton("Uji Dering", Modifier.weight(1f), icon = "flask", ghost = true) {
                val a = alarms.firstOrNull()
                if (a == null) Toast.makeText(ctx, "Buat Alarm dulu", Toast.LENGTH_SHORT).show()
                else ContextCompat.startForegroundService(ctx, RingService.startIntent(ctx, a.id, test = true))
            }
            PButton("Alarm", Modifier.weight(1f), icon = "plus") { onNew() }
        }
    }
    confirmOff?.let { a ->
        AlertDialog(
            onDismissRequest = { confirmOff = null },
            title = { T("Matikan Alarm ${"%02d:%02d".format(a.hour, a.minute)}?", 18) },
            text = { T("Alarm ini tidak akan berbunyi sampai kamu menyalakannya lagi.", 14, C.Lav) },
            confirmButton = { PButton("Ya, matikan", Modifier.padding(4.dp)) { onToggle(a, false); confirmOff = null } },
            dismissButton = { PButton("Batal", ghost = true) { confirmOff = null } },
        )
    }
}

private fun untilText(at: LocalDateTime): String {
    val d = Duration.between(LocalDateTime.now(), at)
    val h = d.toHours(); val m = d.toMinutes() % 60
    return "dalam ${h} j ${m} m"
}

internal fun taskColor(t: TaskType) = when (t) {
    TaskType.MATH -> C.Amber; TaskType.QR -> C.Mint; TaskType.SHAKE -> C.Rose; TaskType.STEPS -> Color(0xFFA78BFA)
}
internal fun taskIconName(t: TaskType) = when (t) { TaskType.MATH -> "math"; TaskType.QR -> "qr"; TaskType.SHAKE -> "shake"; TaskType.STEPS -> "steps" }
internal fun tileName(t: TaskType) = when (t) { TaskType.MATH -> "Matematika"; TaskType.QR -> "QR"; TaskType.SHAKE -> "Goyang"; TaskType.STEPS -> "Jalan" }
internal fun tileDetail(s: TaskSpec) = when (s.type) {
    TaskType.MATH -> "${s.amount} soal"; TaskType.QR -> "scan"; TaskType.SHAKE -> "${s.amount}x"; TaskType.STEPS -> "${s.amount} langkah"
}

/** Ubin metode: ikon berwarna sesuai jenis, nama satu baris, detail satu baris; semua ubin berukuran sama. */
@Composable
private fun MethodTile(s: TaskSpec) {
    Column(
        Modifier.width(100.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x14FFFFFF)).padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        PixelIcon(taskIconName(s.type), 24.dp, taskColor(s.type))
        T(tileName(s.type), 12, modifier = Modifier.fillMaxWidth(), center = true, singleLine = true)
        T(tileDetail(s), 11, C.Lav, modifier = Modifier.fillMaxWidth(), center = true, singleLine = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmCard(a: Alarm, onClick: () -> Unit, onSwitch: (Boolean) -> Unit) {
    val locked = RingController.isRingingAlarm(a.id)
    Panel(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        // Kepala: jam, label, saklar
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("%02d:%02d".format(a.hour, a.minute), 24, if (a.enabled) C.Cream else C.Lav, pixel2 = true)
                if (a.label.isNotBlank()) T(a.label, 14, C.Lav, modifier = Modifier.padding(top = 6.dp))
            }
            if (locked) PixelIcon("lock", 18.dp, C.Lav, Modifier.padding(end = 8.dp))
            PSwitch(a.enabled, enabled = !locked, onChange = onSwitch)
        }
        // Hari: teks bergaris bawah (bukan kotak), supaya tidak terbaca sebagai metode
        if (a.days.isEmpty()) T("Sekali jalan", 13, C.Lav, modifier = Modifier.padding(top = 14.dp))
        else Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            DayOfWeek.values().forEachIndexed { i, d ->
                val on = d in a.days
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    T(DAY_LABEL[i], 13, if (on) C.Amber else C.Lav)
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) C.Amber else Color(0x408D829F)))
                }
            }
        }
        // Metode: ubin ikon
        FlowRow(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            a.tasks.forEach { MethodTile(it) }
        }
        // Kaki: aturan Jeda dan mode
        val modeText = if (a.tasks.size <= 1) "" else when (a.taskMode) {
            TaskMode.RANDOM_ONE -> "Acak 1 dari ${a.tasks.size}"
            TaskMode.PICK_ONE -> "Pilih saat dering"
            TaskMode.ALL_IN_ORDER -> "Semua berurutan"
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PixelIcon("snooze", 12.dp, C.Lav); Spacer(Modifier.width(7.dp))
                T("Jeda ${a.snooze.durationMinutes} mnt x${a.snooze.maxCount}${if (a.snooze.requiresEffort) ", effort" else ""}", 13, C.Lav)
            }
            if (modeText.isNotEmpty()) T(modeText, 13, C.Lav)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowRowCompat(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

// ================= EDITOR =================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Editor(initial: Alarm, isNew: Boolean, onClose: () -> Unit, onSave: (Alarm) -> Unit, onDelete: (Alarm) -> Unit) {
    val ctx = LocalContext.current
    val time = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    var label by remember { mutableStateOf(initial.label) }
    var days by remember { mutableStateOf(initial.days) }
    var tone by remember { mutableStateOf(initial.toneId) }
    var vibrate by remember { mutableStateOf(initial.vibrate) }
    var flash by remember { mutableStateOf(initial.flash) }
    var snDur by remember { mutableIntStateOf(initial.snooze.durationMinutes) }
    var snMax by remember { mutableIntStateOf(initial.snooze.maxCount) }
    var snEffort by remember { mutableStateOf(initial.snooze.requiresEffort) }
    var tasks by remember { mutableStateOf(initial.tasks) }
    var mode by remember { mutableStateOf(initial.taskMode) }
    var backupAmt by remember { mutableIntStateOf(initial.backupTask.amount) }
    var backupDiff by remember { mutableIntStateOf(initial.backupTask.difficulty) }
    var limit by remember { mutableIntStateOf(initial.taskTimeLimitMinutes) }
    var esc by remember { mutableStateOf(initial.escalation) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { runCatching { preview?.stop(); preview?.release() } } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            PixelIcon("left", 18.dp, C.Cream, Modifier.clickable { onClose() }.padding(end = 12.dp))
            T(if (isNew) "Tambah Alarm" else "Ubah Alarm", 20, modifier = Modifier.weight(1f))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimeInput(time) }
                OutlinedTextField(label, { label = it.take(30) }, label = { T("Label", 13, C.Lav) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(fontFamily = Pixel, fontSize = 16.sp, color = C.Cream), visualTransformation = clearDigitsTransformation(16))
            }
            Panel(Modifier.fillMaxWidth()) {
                T("Hari (kosong = sekali jalan)", 14, C.Lav)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DayOfWeek.values().forEachIndexed { i, d ->
                        DayChip(DAY_LABEL[i], on = d in days) { days = if (d in days) days - d else days + d }
                    }
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                T("Nada (semua keras)", 14, C.Lav)
                FlowRowCompat {
                    Tones.all.forEach { ti ->
                        Chip(ti.name, on = tone == ti.id) {
                            tone = ti.id
                            runCatching { preview?.stop(); preview?.release() }
                            preview = runCatching { Tones.player(ctx, ti.id).also { p ->
                                p.setVolume(.7f, .7f); p.start()
                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { p.stop() } }, 1800)
                            } }.getOrNull()
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) { T("Getar", 15, modifier = Modifier.weight(1f)); PSwitch(vibrate) { vibrate = it } }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { T("Senter berkedip", 15, modifier = Modifier.weight(1f)); PSwitch(flash) { flash = it } }
            }
            Panel(Modifier.fillMaxWidth()) {
                T("Jeda", 14, C.Lav)
                Stepper("Durasi", snDur, 1, 30, suffix = " mnt") { snDur = it }
                Stepper("Jumlah maksimal", snMax, 0, 10, suffix = "x") { snMax = it }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("Jeda butuh effort kecil", 15, modifier = Modifier.weight(1f)); PSwitch(snEffort) { snEffort = it }
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                T("Tugas Bangun", 14, C.Lav)
                tasks.forEachIndexed { i, t ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T("${i + 1}. ${taskName(t.type)}", 16, C.Amber, modifier = Modifier.weight(1f))
                            if (i > 0) PixelIcon("up", 16.dp, C.Cream, Modifier.clickable {
                                tasks = tasks.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) }
                            }.padding(6.dp))
                            if (i < tasks.size - 1) PixelIcon("down", 16.dp, C.Cream, Modifier.clickable {
                                tasks = tasks.toMutableList().also { l -> l.add(i + 1, l.removeAt(i)) }
                            }.padding(6.dp))
                            PixelIcon("trash", 16.dp, C.Rose, Modifier.clickable {
                                tasks = tasks.filterIndexed { k, _ -> k != i }
                            }.padding(6.dp))
                        }
                        when (t.type) {
                            TaskType.MATH -> { Stepper("Jumlah soal", t.amount, 1, 10) { v -> tasks = tasks.toMutableList().also { it[i] = t.copy(amount = v) } }
                                Stepper("Tingkat (1-3)", t.difficulty, 1, 3) { v -> tasks = tasks.toMutableList().also { it[i] = t.copy(difficulty = v) } } }
                            TaskType.SHAKE -> Stepper("Jumlah goyangan", t.amount, 10, 100, 10) { v -> tasks = tasks.toMutableList().also { it[i] = t.copy(amount = v) } }
                            TaskType.STEPS -> Stepper("Jumlah langkah", t.amount, 10, 300, 10) { v -> tasks = tasks.toMutableList().also { it[i] = t.copy(amount = v) } }
                            TaskType.QR -> T("Memakai kode QR terdaftar (tab Kode QR)", 13, C.Lav)
                        }
                    }
                }
                T("Tambah tugas:", 13, C.Lav, modifier = Modifier.padding(top = 6.dp))
                FlowRowCompat {
                    TaskType.values().forEach { tt ->
                        Chip("+ ${taskName(tt)}") {
                            tasks = tasks + when (tt) { TaskType.MATH -> TaskSpec(tt, 3, 2); TaskType.SHAKE -> TaskSpec(tt, 30); TaskType.QR -> TaskSpec(tt, 1); TaskType.STEPS -> TaskSpec(tt, 30) }
                        }
                    }
                }
                T("Mode", 14, C.Lav, modifier = Modifier.padding(top = 10.dp))
                FlowRowCompat {
                    Chip("Acak satu", on = mode == TaskMode.RANDOM_ONE) { mode = TaskMode.RANDOM_ONE }
                    Chip("Pilih sendiri saat dering", on = mode == TaskMode.PICK_ONE) { mode = TaskMode.PICK_ONE }
                    Chip("Semua berurutan", on = mode == TaskMode.ALL_IN_ORDER) { mode = TaskMode.ALL_IN_ORDER }
                }
                if (mode == TaskMode.PICK_ONE && tasks.size > 1) T("Saat Dering muncul, semua tugas di atas ditampilkan dan kamu memilih sendiri satu yang mau dikerjakan.", 12, C.Lav, modifier = Modifier.padding(top = 6.dp))
                if (mode == TaskMode.RANDOM_ONE && tasks.size > 1) T("Tiap Dering, satu dari tugas di atas dipilih acak.", 12, C.Lav, modifier = Modifier.padding(top = 6.dp))
            }
            Panel(Modifier.fillMaxWidth()) {
                T("Tugas Cadangan (soal matematika, jalan keluar kalau tugas utama mustahil)", 13, C.Lav)
                Stepper("Jumlah soal", backupAmt, 3, 30) { backupAmt = it }
                Stepper("Tingkat (1-3)", backupDiff, 1, 3) { backupDiff = it }
            }
            Panel(Modifier.fillMaxWidth()) {
                T("Batas waktu dan Eskalasi", 14, C.Lav)
                Stepper("Batas waktu (0 = tanpa batas)", limit, 0, 30, suffix = " mnt") { limit = it }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("Eskalasi setelah batas waktu", 15, modifier = Modifier.weight(1f)); PSwitch(esc) { esc = it }
                }
            }
            error?.let { T(it, 14, C.Rose) }
            Spacer(Modifier.height(4.dp))
            PButton("Simpan", Modifier.fillMaxWidth()) {
                error = when {
                    tasks.isEmpty() -> "Pilih minimal satu Tugas Bangun."
                    tasks.any { it.type == TaskType.QR } && Store.qrCodes(ctx).isEmpty() -> "Daftarkan kode QR dulu di tab Kode QR."
                    else -> null
                }
                if (error == null) onSave(initial.copy(
                    hour = time.hour, minute = time.minute, days = days, label = label.trim(), enabled = true, toneId = tone,
                    vibrate = vibrate, flash = flash, snooze = SnoozeRules(snDur, snMax, snEffort), tasks = tasks, taskMode = mode,
                    backupTask = TaskSpec(TaskType.MATH, backupAmt, backupDiff), taskTimeLimitMinutes = limit, escalation = esc,
                ))
            }
            if (!isNew) PButton("Hapus Alarm", Modifier.fillMaxWidth(), icon = "trash", ghost = true) { onDelete(initial) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ================= KODE QR =================
@Composable
private fun QrScreen() {
    val ctx = LocalContext.current
    var codes by remember { mutableStateOf(Store.qrCodes(ctx)) }
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var card by remember { mutableStateOf<CardDraft?>(null) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; if (it) scanning = true }

    card?.let { d ->
        QrCardScreen(d) { card = null; codes = Store.qrCodes(ctx) }
        return
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T("Kode QR / barcode", 22)
        T("Buat kartu QR sendiri lalu cetak dan tempel di tempat jauh dari kasur (kamar mandi, dapur), atau daftarkan kode yang sudah kamu punya dengan memindainya. Tugas Scan QR hanya menerima kode yang terdaftar.", 14, C.Lav)
        if (scanning && scanned == null) {
            Panel(Modifier.fillMaxWidth()) {
                QrScanner(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(12.dp))) { v -> scanned = v }
                Spacer(Modifier.height(8.dp))
                PButton("Batal", Modifier.fillMaxWidth(), ghost = true) { scanning = false }
            }
        } else if (scanned != null) {
            Panel(Modifier.fillMaxWidth()) {
                T("Terbaca: ${scanned!!.take(60)}", 14, C.Mint)
                OutlinedTextField(name, { name = it.take(30) }, label = { T("Nama tempat (misal: Kamar mandi)", 13, C.Lav) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), textStyle = TextStyle(fontFamily = Pixel, fontSize = 16.sp, color = C.Cream), visualTransformation = clearDigitsTransformation(16))
                PButton("Simpan kode", Modifier.fillMaxWidth(), enabled = name.isNotBlank()) {
                    val v = scanned!!
                    codes = (codes.filter { it.value != v } + QrCode(name.trim(), v)).also { Store.saveQr(ctx, it) }
                    scanned = null; scanning = false; name = ""
                }
            }
        } else {
            PButton("Buat kode QR", Modifier.fillMaxWidth(), icon = "plus") {
                card = CardDraft("", QrCodeId.generate(kotlin.random.Random.Default, codes.map { it.value }.toSet()), registered = false)
            }
            PButton("Daftarkan kode yang sudah ada (pindai)", Modifier.fillMaxWidth(), icon = "qr", ghost = true) { if (granted) scanning = true else launcher.launch(Manifest.permission.CAMERA) }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (codes.isEmpty()) item { T("Belum ada kode terdaftar.", 15, C.Lav) }
            items(codes, key = { it.value }) { c ->
                val ownId = QrCodeId.idOf(c.value)
                Panel(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { T(c.name, 17, C.Amber); T(if (ownId != null) QrCodeId.label(ownId) else c.value.take(40), 12, C.Lav) }
                        if (ownId != null) Chip("Kartu", on = true, modifier = Modifier.padding(end = 6.dp)) { card = CardDraft(c.name, ownId, registered = true) }
                        PixelIcon("trash", 18.dp, C.Rose, Modifier.clickable { codes = codes.filter { it.value != c.value }.also { Store.saveQr(ctx, it) } }.padding(8.dp))
                    }
                }
            }
        }
    }
}

// ================= PENGATURAN / IZIN =================
private data class PermRow(val name: String, val why: String, val ok: Boolean, val fix: (() -> Unit)?)

fun missingPermissions(c: Context): List<String> = permRows(c, null).filter { !it.ok }.map { it.name }

private fun permRows(c: Context, launch: ((android.content.Intent) -> Unit)?, requestRuntime: ((String) -> Unit)? = null): List<PermRow> {
    fun intent(i: Intent) = { launch?.invoke(i); Unit }
    fun granted(p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    val rows = mutableListOf<PermRow>()
    if (Build.VERSION.SDK_INT >= 33) rows += PermRow("Notifikasi", "Layar Dering dan pengingat baterai", granted(Manifest.permission.POST_NOTIFICATIONS)) { requestRuntime?.invoke(Manifest.permission.POST_NOTIFICATIONS) }
    rows += PermRow("Tampil di atas aplikasi lain", "Memunculkan layar Dering lagi saat kamu keluar", Settings.canDrawOverlays(c),
        intent(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}"))))
    val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    if (Build.VERSION.SDK_INT >= 31) rows += PermRow("Alarm tepat waktu", "Supaya berbunyi persis di menitnya", am.canScheduleExactAlarms(),
        intent(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${c.packageName}"))))
    if (Build.VERSION.SDK_INT >= 34) {
        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        rows += PermRow("Notifikasi layar penuh", "Dering muncul di layar terkunci", nm.canUseFullScreenIntent(),
            intent(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${c.packageName}"))))
    }
    val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
    rows += PermRow("Abaikan optimasi baterai", "Supaya sistem tidak mematikan Dering", pm.isIgnoringBatteryOptimizations(c.packageName),
        intent(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}"))))
    rows += PermRow("Kamera", "Untuk Tugas Scan QR", granted(Manifest.permission.CAMERA)) { requestRuntime?.invoke(Manifest.permission.CAMERA) }
    rows += PermRow("Sensor aktivitas", "Untuk Tugas Jalan", granted(Manifest.permission.ACTIVITY_RECOGNITION)) { requestRuntime?.invoke(Manifest.permission.ACTIVITY_RECOGNITION) }
    return rows
}

@Composable
private fun SettingsScreen(permTick: Int) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var sleep by remember { mutableIntStateOf(Store.sleepHours(ctx)) }
    val runtime = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val rows = remember(permTick, tick) { permRows(ctx, { settingsLauncher.launch(it) }, { runtime.launch(it) }) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T("Pengaturan", 22)
        Panel(Modifier.fillMaxWidth()) {
            T("Izin yang dibutuhkan", 14, C.Lav)
            rows.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PixelIcon(if (r.ok) "check" else "alarm", 18.dp, if (r.ok) C.Mint else C.Amber)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) { T(r.name, 15); T(r.why, 12, C.Lav) }
                    if (!r.ok) Chip("Izinkan", on = true) { r.fix?.invoke() }
                }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            T("Pengingat baterai", 14, C.Lav)
            Stepper("Durasi tidur", sleep, 4, 12, suffix = " jam") { sleep = it; Store.setSleepHours(ctx, it); Scheduler.reschedule(ctx) }
            T("Notifikasi muncul 30 menit sebelum jam tidur (Alarm berikutnya dikurangi durasi tidur) kalau baterai di bawah 30%.", 12, C.Lav)
        }
        Panel(Modifier.fillMaxWidth()) {
            val ver = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
            T("Tentang", 14, C.Lav)
            T("Pasti Bangun v$ver", 17, modifier = Modifier.padding(top = 6.dp))
            T("Based on Pasti Bangun by denicahyawirdani", 13, C.Amber, modifier = Modifier.padding(top = 6.dp))
            T("github.com/denicahyawirdani/alarm-pasti-bangun", 12, C.Cream, modifier = Modifier.padding(top = 2.dp))
            T("Lisensi: MIT dengan syarat atribusi. Aplikasi atau kode turunan wajib mencantumkan kredit ini.", 12, C.Lav, modifier = Modifier.padding(top = 6.dp))
            T("Font: Pixelify Sans dan Press Start 2P (SIL Open Font License 1.1).", 12, C.Lav, modifier = Modifier.padding(top = 6.dp))
        }
        Panel(Modifier.fillMaxWidth()) {
            T("Batas yang jujur", 14, C.Lav)
            T("Dering tidak bisa dicegah kalau HP dimatikan, baterai habis, atau aplikasi di-force stop lewat Pengaturan sistem.", 13)
        }
    }
}
