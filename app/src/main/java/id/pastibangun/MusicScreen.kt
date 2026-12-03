package id.pastibangun

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.pastibangun.engine.SleepMusic
import id.pastibangun.engine.SleepWeather
import id.pastibangun.engine.WeatherMode
import id.pastibangun.engine.WeatherType

private fun mmss(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

/** Baris pemutar mini di Beranda. */
@Composable
fun MusicBar(onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val playing by MusicController.playing.collectAsState()
    val title by MusicController.title.collectAsState()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(Color(0x1FFFFFFF)).clickable { onOpen() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PixelIcon("disc", 18.dp, if (playing) C.Amber else C.Lav); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            T("Suara tidur", 14, if (playing) C.Amber else C.Cream)
            T(if (playing) title else "Mati. Ketuk untuk mengatur.", 12, C.Lav)
        }
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(if (playing) C.Amber else Color(0x478D829F))
                .clickable {
                    if (!playing && !Store.sleepMusicOn(ctx) && Store.weatherMode(ctx) == id.pastibangun.engine.WeatherMode.OFF)
                        android.widget.Toast.makeText(ctx, "Nyalakan musik atau pilih cuaca dulu di tab Tidur", android.widget.Toast.LENGTH_SHORT).show()
                    else MusicController.toggle(ctx)
                }, contentAlignment = Alignment.Center
        ) { PixelIcon(if (playing) "pause" else "play", 16.dp, if (playing) Color(0xFF2A1D05) else C.Cream) }
    }
}

@Composable
fun MusicScreen() {
    val ctx = LocalContext.current
    val playing by MusicController.playing.collectAsState()
    val title by MusicController.title.collectAsState()
    val remaining by MusicController.remainingMs.collectAsState()
    val musicActive by MusicController.musicActive.collectAsState()
    val notice by MusicController.notice.collectAsState()
    var musicOn by remember { mutableStateOf(Store.sleepMusicOn(ctx)) }
    var wMode by remember { mutableStateOf(Store.weatherMode(ctx)) }
    var wType by remember { mutableStateOf(Store.weatherType(ctx)) }
    var wVol by remember { mutableFloatStateOf(Store.weatherVolume(ctx)) }
    var wReroll by remember { mutableStateOf(Store.weatherReroll(ctx)) }
    var volume by remember { mutableFloatStateOf(Store.musicVolume(ctx)) }
    var timer by remember { mutableIntStateOf(Store.musicTimerMin(ctx)) }
    var selected by remember { mutableStateOf(Store.musicSelected(ctx)) }
    var user by remember { mutableStateOf(Store.userTracks(ctx)) }
    var msg by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = runCatching {
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (c.moveToFirst() && i >= 0) c.getString(i) else null
                }
            }.getOrNull()?.substringBeforeLast('.') ?: "Lagu saya"
            val t = Store.UserTrack(name, uri.toString())
            user = (user.filter { it.uri != t.uri } + t).also { Store.saveUserTracks(ctx, it) }
            selected = (selected + "u:${t.uri}").also { Store.setMusicSelected(ctx, it) }
            MusicController.reload()
        }
    }

    fun toggleSel(id: String) {
        val n = if (id in selected) selected - id else selected + id
        if (n.isNotEmpty()) { selected = n; Store.setMusicSelected(ctx, n); MusicController.reload() }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        T("Suara tidur", 22)
        T("Musik dan suara cuaca, bisa berjalan bersama. Opsional: tidak menyala sendiri, dan berhenti otomatis begitu Alarm berbunyi.", 13, C.Lav)
        Box(Modifier.clip(RoundedCornerShape(14.dp))) {
            // pilihan cuaca langsung terlihat sebagai pratinjau sebelum diputar
            PixelScene(SceneLayout.BANNER, ring = false, weatherOverride = if (!playing && wMode == WeatherMode.PICK) wType else null)
        }

        Panel(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PButton(if (playing) "Hentikan" else "Putar", Modifier.weight(1f), icon = if (playing) "pause" else "play") {
                    if (playing) MusicController.stop() else msg = when {
                        !musicOn && wMode == WeatherMode.OFF -> "Nyalakan musik atau pilih cuaca dulu."
                        MusicController.start(ctx) -> null
                        else -> "Tidak bisa saat Dering berbunyi."
                    }
                }
                PButton("Berikutnya", Modifier.weight(1f), icon = "next", ghost = true, enabled = playing && musicActive) { MusicController.next() }
            }
            Spacer(Modifier.height(10.dp))
            T(if (playing) "Memutar: $title" else "Belum diputar", 14, if (playing) C.Amber else C.Lav)
            if (playing) T(if (remaining >= 0) "Berhenti dalam ${mmss(remaining)}" else "Tanpa timer", 13, C.Lav)
            msg?.let { T(it, 13, C.Rose) }
            notice?.let { T(it, 13, C.Amber, modifier = Modifier.padding(top = 4.dp)) }
        }

        Panel(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PixelIcon("music", 16.dp, C.Amber); Spacer(Modifier.width(10.dp))
                T("Musik", 16, modifier = Modifier.weight(1f))
                PSwitch(musicOn) { musicOn = it; Store.setSleepMusicOn(ctx, it); MusicController.reload() }
            }
        }

        Panel(Modifier.fillMaxWidth()) {
            T("Cuaca", 14, C.Lav)
            Spacer(Modifier.height(6.dp))
            FlowRowCompat {
                Chip("Mati", on = wMode == WeatherMode.OFF) { wMode = WeatherMode.OFF; Store.setWeatherMode(ctx, wMode); MusicController.reload() }
                Chip("Pilih sendiri", on = wMode == WeatherMode.PICK) { wMode = WeatherMode.PICK; Store.setWeatherMode(ctx, wMode); MusicController.reload() }
                Chip("Acak", on = wMode == WeatherMode.RANDOM) { wMode = WeatherMode.RANDOM; Store.setWeatherMode(ctx, wMode); MusicController.reload() }
            }
            if (wMode == WeatherMode.PICK) {
                Spacer(Modifier.height(10.dp))
                WeatherType.values().forEach { wt ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (wt == wType) Color(0x2EFBBF24) else Color.Transparent)
                            .clickable { wType = wt; Store.setWeatherType(ctx, wt); MusicController.reload() }.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelIcon(weatherIcon(wt), 20.dp, if (wt == wType) C.Amber else C.Lav); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) { T(weatherName(wt), 16, if (wt == wType) C.Amber else C.Cream); T(weatherDesc(wt), 12, C.Lav) }
                    }
                }
            }
            if (wMode == WeatherMode.RANDOM) {
                Spacer(Modifier.height(10.dp))
                T("Cuaca dipilih acak setiap kali diputar.", 13, C.Cream)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("Ganti cuaca tiap 20 menit", 14, modifier = Modifier.weight(1f)); PSwitch(wReroll) { wReroll = it; Store.setWeatherReroll(ctx, it); MusicController.reload() }
                }
            }
            if (wMode != WeatherMode.OFF) {
                Spacer(Modifier.height(10.dp))
                T("Volume cuaca", 14, C.Lav)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = wVol, onValueChange = { wVol = SleepMusic.clampVolume(it); Store.setWeatherVolume(ctx, wVol) },
                        valueRange = SleepMusic.MIN_VOLUME..1f, modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = C.Amber, activeTrackColor = C.Amber, inactiveTrackColor = Color(0x598D829F))
                    )
                    T("${(wVol * 100).toInt()}%", 16, C.Amber, bold = true, modifier = Modifier.padding(start = 8.dp))
                }
                Chip("Pakai yang disarankan (${(SleepWeather.RECOMMENDED_VOLUME * 100).toInt()}%)", on = wVol == SleepWeather.RECOMMENDED_VOLUME) {
                    wVol = SleepWeather.RECOMMENDED_VOLUME; Store.setWeatherVolume(ctx, wVol)
                }
                T("Cuaca berulang terus (loop) selama sesi dan berjalan bersama musik. Dibuat lebih pelan dari musik supaya tidak menutupinya. Timer dan pemudaran di bawah berlaku untuk keduanya.", 12, C.Lav, modifier = Modifier.padding(top = 8.dp))
            }
        }

        Panel(Modifier.fillMaxWidth()) {
            T("Volume musik", 14, C.Lav)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = volume, onValueChange = { volume = SleepMusic.clampVolume(it); Store.setMusicVolume(ctx, volume) },
                    valueRange = SleepMusic.MIN_VOLUME..1f, modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = C.Amber, activeTrackColor = C.Amber, inactiveTrackColor = Color(0x598D829F))
                )
                T("${(volume * 100).toInt()}%", 16, C.Amber, bold = true, modifier = Modifier.padding(start = 8.dp))
            }
            val (txt, col) = when (SleepMusic.level(volume)) {
                SleepMusic.Level.SLEEP -> "Volume pengantar tidur" to C.Mint
                SleepMusic.Level.MEDIUM -> "Agak keras untuk tidur" to C.Amber
                SleepMusic.Level.LOUD -> "Terlalu keras untuk tidur" to C.Rose
            }
            T(txt, 14, col)
            Spacer(Modifier.height(8.dp))
            Chip("Pakai yang disarankan (${(SleepMusic.RECOMMENDED_VOLUME * 100).toInt()}%)", on = volume == SleepMusic.RECOMMENDED_VOLUME) {
                volume = SleepMusic.RECOMMENDED_VOLUME; Store.setMusicVolume(ctx, volume)
            }
            T("Ini volume di dalam aplikasi. Volume media HP tetap kamu atur sendiri; untuk tidur, 20 sampai 40% biasanya cukup.", 12, C.Lav, modifier = Modifier.padding(top = 8.dp))
        }

        Panel(Modifier.fillMaxWidth()) {
            T("Timer tidur", 14, C.Lav)
            FlowRowCompat {
                SleepMusic.TIMER_OPTIONS_MIN.forEach { m ->
                    Chip(if (m == 0) "Tanpa batas" else "$m mnt", on = timer == m) { timer = m; Store.setMusicTimerMin(ctx, m); MusicController.reload() }
                }
            }
            T("Volume memudar pelan selama 1 menit terakhir, lalu berhenti sendiri.", 12, C.Lav, modifier = Modifier.padding(top = 8.dp))
        }

        Panel(Modifier.fillMaxWidth()) {
            T("Daftar lagu", 14, C.Lav)
            LofiSynth.tracks.forEach { tr ->
                Row(Modifier.fillMaxWidth().clickable { toggleSel(tr.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheckBox(tr.id in selected); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { T(tr.name, 16); T(tr.mood, 12, C.Lav) }
                }
            }
            user.forEach { ut ->
                val id = "u:${ut.uri}"
                Row(Modifier.fillMaxWidth().clickable { toggleSel(id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheckBox(id in selected); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { T(ut.name, 16); T("Lagu saya", 12, C.Lav) }
                    PixelIcon("trash", 16.dp, C.Rose, Modifier.clickable {
                        user = user.filter { it.uri != ut.uri }.also { Store.saveUserTracks(ctx, it) }
                        val n = selected - id; if (n.isNotEmpty()) { selected = n; Store.setMusicSelected(ctx, n) }
                        MusicController.reload()
                    }.padding(8.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            PButton("Tambah lagu sendiri", Modifier.fillMaxWidth(), icon = "plus", ghost = true) { picker.launch(arrayOf("audio/*")) }
        }

        Panel(Modifier.fillMaxWidth()) {
            T("Soal suara bawaan", 14, C.Lav)
            T("Lagu dan suara cuaca bawaan dibuat oleh aplikasi ini sendiri (orisinal, tanpa hak cipta, jalan tanpa internet) dan disaring hangat tanpa nada tinggi yang tajam. Lagu lofi terkenal berhak cipta sehingga tidak bisa disertakan; tambahkan file milikmu sendiri lewat tombol di atas. Aplikasi ini tidak mengklaim frekuensi tertentu membuat tidur.", 12, C.Cream)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CheckBox(on: Boolean) {
    Box(
        Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).background(if (on) C.Amber else Color(0x478D829F)), contentAlignment = Alignment.Center
    ) { if (on) PixelIcon("check", 14.dp, Color(0xFF2A1D05)) }
}

private fun weatherIcon(t: WeatherType) = when (t) {
    WeatherType.RAIN -> "rain"; WeatherType.STORM -> "storm"; WeatherType.WIND -> "wind"; WeatherType.SNOW -> "snow"; WeatherType.CRICKETS -> "moon"
}
