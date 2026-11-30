package id.pastibangun

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import id.pastibangun.engine.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Memotret layar di JVM supaya tata letak bisa diperiksa tanpa HP. Hasil ditulis ke -Dshot.dir. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @org.junit.Before fun noAnimation() { TestState.reset(); UiFlags.animate = false }
    @org.junit.After fun restore() { TestState.reset() }

    private val alarm = Alarm(1, 6, 0, setOf(java.time.DayOfWeek.MONDAY), "Kerja", tasks = listOf(TaskSpec(TaskType.MATH, 3, 2)))

    private fun ui(task: TaskSpec?, state: RingState = RingState.RINGING, esc: Boolean = false, backup: Boolean = false) = RingUi(
        alarm = alarm, state = state, snoozeUntilMs = android.os.SystemClock.elapsedRealtime() + 290_000, nowMs = 0, snoozesLeft = 3,
        task = task, taskIndex = 0, taskCount = 2, usingBackup = backup, escalated = esc, test = false,
    )

    private fun shot(name: String) {
        // Gambar langsung view akar ke bitmap; captureToImage menunggu PixelCopy yang tidak berjalan di JVM.
        val decor = rule.activity.window.decorView
        val w = decor.width.coerceAtLeast(1); val h = decor.height.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        decor.draw(android.graphics.Canvas(bmp))
        val dir = File(System.getProperty("shot.dir") ?: "build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name ${w}x$h")
    }

    private fun render(name: String, ui: RingUi) {
        RingController.ui.value = ui
        rule.setContent { PastiBangunTheme { RingScreen(onFinish = {}) } }
        rule.waitForIdle()
        shot(name)
    }

    @Test fun ringMath() = render("ring_math", ui(TaskSpec(TaskType.MATH, 3, 2)))
    @Test fun ringShake() = render("ring_shake", ui(TaskSpec(TaskType.SHAKE, 30)))
    @Test fun ringEscalated() = render("ring_escalated", ui(TaskSpec(TaskType.MATH, 3, 2), esc = true))
    @Test fun ringSnoozed() = render("ring_snoozed", ui(TaskSpec(TaskType.MATH, 3, 2), RingState.SNOOZED))
    @Test fun ringQrNoCodes() = render("ring_qr", ui(TaskSpec(TaskType.QR, 1)))

    @Test fun home() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store.saveAlarms(ctx, listOf(
            alarm.copy(days = java.time.DayOfWeek.values().take(5).toSet(), tasks = listOf(TaskSpec(TaskType.QR, 1), TaskSpec(TaskType.MATH, 3, 2), TaskSpec(TaskType.STEPS, 30))),
            Alarm(2, 8, 30, setOf(java.time.DayOfWeek.SATURDAY, java.time.DayOfWeek.SUNDAY), "Akhir pekan", tasks = listOf(TaskSpec(TaskType.STEPS, 30))),
            Alarm(3, 13, 0, emptySet(), "Tidur siang", enabled = false, tasks = listOf(TaskSpec(TaskType.SHAKE, 40))),
        ))
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        shot("home")
    }

    private fun homeWithMusic(name: String, t: Long) {
        MusicController.playing.value = true; MusicController.title.value = "Hujan Malam"
        UiFlags.frozenT = t
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store.saveAlarms(ctx, listOf(alarm))
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        shot(name)
        MusicController.playing.value = false; UiFlags.frozenT = 0
    }

    @Test fun homeMusicA() = homeWithMusic("home_music_a", 0)
    @Test fun homeMusicB() = homeWithMusic("home_music_b", 1800)

    @Test fun musicScreen() {
        MusicController.playing.value = true; MusicController.title.value = "Kopi Senja"; MusicController.remainingMs.value = 1_325_000
        UiFlags.frozenT = 900
        rule.setContent { PastiBangunTheme { MusicScreen() } }
        rule.waitForIdle()
        shot("music_screen")
        MusicController.playing.value = false; MusicController.remainingMs.value = -1; UiFlags.frozenT = 0
    }

    @Test fun lofiSynthProducesValidLoop() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        for (tr in LofiSynth.tracks) {
            val t0 = System.currentTimeMillis()
            val f = LofiSynth.file(ctx, tr.id)
            val bytes = f.readBytes()
            val samples = (bytes.size - 44) / 2
            val sec = samples / 22050.0
            var peak = 0; var sum = 0.0
            for (i in 0 until samples) { val v = (bytes[44 + 2 * i].toInt() and 255) or (bytes[45 + 2 * i].toInt() shl 8); val sv = v.toShort().toInt(); peak = maxOf(peak, kotlin.math.abs(sv)); sum += sv.toDouble() * sv }
            val rms = kotlin.math.sqrt(sum / samples)
            println("LOFI ${tr.id} ${"%.1f".format(sec)}s peak=$peak rms=${rms.toInt()} gen=${System.currentTimeMillis() - t0}ms")
            org.junit.Assert.assertTrue("durasi ${tr.id}", sec in 50.0..70.0)
            org.junit.Assert.assertTrue("tidak clipping ${tr.id}", peak < 32001)
            org.junit.Assert.assertTrue("ada suara ${tr.id}", rms > 1500)
            org.junit.Assert.assertEquals("RIFF", String(bytes, 0, 4))
            // WAV hasil sintesis disalin untuk didengarkan/diperiksa
            System.getProperty("shot.dir")?.let { d -> f.copyTo(File(d, "lofi_${tr.id}.wav"), overwrite = true) }
        }
    }

    private fun homeWeather(name: String, w: id.pastibangun.engine.WeatherType, t: Long) {
        MusicController.weather.value = w; UiFlags.frozenT = t
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store.saveAlarms(ctx, listOf(alarm))
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        shot(name)
        MusicController.weather.value = null; UiFlags.frozenT = 0
    }

    @Test fun weatherRain() = homeWeather("w_rain", id.pastibangun.engine.WeatherType.RAIN, 3000)
    @Test fun weatherStormDark() = homeWeather("w_storm_dark", id.pastibangun.engine.WeatherType.STORM, 3000)
    @Test fun weatherStormBolt() = homeWeather("w_storm_bolt", id.pastibangun.engine.WeatherType.STORM, 8600)
    @Test fun weatherStormSecond() = homeWeather("w_storm_second", id.pastibangun.engine.WeatherType.STORM, 8920)
    @Test fun weatherSnow() = homeWeather("w_snow", id.pastibangun.engine.WeatherType.SNOW, 5000)
    @Test fun weatherWind() = homeWeather("w_wind", id.pastibangun.engine.WeatherType.WIND, 2500)
    @Test fun weatherCrickets() = homeWeather("w_crickets", id.pastibangun.engine.WeatherType.CRICKETS, 1000)

    @Test fun musicScreenWeatherPick() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store.setWeatherMode(ctx, id.pastibangun.engine.WeatherMode.PICK); Store.setWeatherType(ctx, id.pastibangun.engine.WeatherType.STORM)
        MusicController.playing.value = true; MusicController.musicActive.value = true
        MusicController.weather.value = id.pastibangun.engine.WeatherType.STORM; MusicController.title.value = "Kopi Senja + Badai petir"
        UiFlags.frozenT = 1500
        rule.setContent { PastiBangunTheme { MusicScreen() } }
        rule.waitForIdle()
        shot("music_weather")
        MusicController.playing.value = false; MusicController.musicActive.value = false; MusicController.weather.value = null; UiFlags.frozenT = 0
    }

    @Test fun weatherSynthLoopsSeamlessly() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        for (t in id.pastibangun.engine.WeatherType.values()) {
            val f = WeatherSynth.file(ctx, t); val b = f.readBytes()
            val n = (b.size - 44) / 2
            fun smp(i: Int) = ((b[44 + 2 * i].toInt() and 255) or (b[45 + 2 * i].toInt() shl 8)).toShort().toInt()
            var peak = 0; var sum = 0.0; var dsum = 0.0
            for (i in 0 until n) { val v = smp(i); peak = maxOf(peak, kotlin.math.abs(v)); sum += v.toDouble() * v; if (i > 0) dsum += kotlin.math.abs(v - smp(i - 1)) }
            val rms = kotlin.math.sqrt(sum / n); val avgD = dsum / (n - 1); val wrap = kotlin.math.abs(smp(0) - smp(n - 1)).toDouble()
            println("WEATHER ${t.name} ${"%.1f".format(n / 22050.0)}s peak=$peak rms=${rms.toInt()} avgDelta=${avgD.toInt()} wrapDelta=${wrap.toInt()}")
            org.junit.Assert.assertTrue("durasi $t", n / 22050.0 in 44.0..46.0)
            org.junit.Assert.assertTrue("peak $t", peak <= 28001)
            org.junit.Assert.assertTrue("ada suara $t", rms > 800)
            org.junit.Assert.assertTrue("loop mulus $t: wrap=$wrap avg=$avgD", wrap <= avgD * 8 + 50)
            System.getProperty("shot.dir")?.let { d -> f.copyTo(File(d, "weather_${t.name.lowercase()}.wav"), overwrite = true) }
        }
    }

    @Test fun musicScreenPreviewRain() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store.setWeatherMode(ctx, id.pastibangun.engine.WeatherMode.PICK); Store.setWeatherType(ctx, id.pastibangun.engine.WeatherType.RAIN)
        MusicController.playing.value = false; MusicController.weather.value = null
        UiFlags.frozenT = 3000
        rule.setContent { PastiBangunTheme { MusicScreen() } }
        rule.waitForIdle()
        shot("music_preview_rain")
        UiFlags.frozenT = 0
    }

    @Test fun ringChoose() = render("ring_choose", ui(null).copy(
        alarm = alarm.copy(taskMode = TaskMode.PICK_ONE, tasks = listOf(TaskSpec(TaskType.MATH, 3, 2), TaskSpec(TaskType.QR, 1), TaskSpec(TaskType.SHAKE, 30))),
        choices = listOf(TaskSpec(TaskType.MATH, 3, 2), TaskSpec(TaskType.QR, 1), TaskSpec(TaskType.SHAKE, 30)), needsChoice = true))

    @Test fun ringTestCancelButton() = render("ring_test", ui(TaskSpec(TaskType.MATH, 3, 2)).copy(test = true))

    // ---- Cuaca tidak boleh bocor keluar jendela: bandingkan piksel di luar jendela dengan dan tanpa cuaca ----
    private fun snap(): Bitmap {
        val d = rule.activity.window.decorView
        val b = Bitmap.createBitmap(d.width, d.height, Bitmap.Config.ARGB_8888)
        d.draw(android.graphics.Canvas(b)); return b
    }

    private fun assertWeatherStaysInWindow(layout: SceneLayout, win: IntArray, type: id.pastibangun.engine.WeatherType, t: Long) {
        UiFlags.frozenT = t
        // Dua adegan identik ditumpuk dalam satu gambar: atas tanpa cuaca, bawah dengan cuaca.
        rule.setContent {
            PastiBangunTheme {
                androidx.compose.foundation.layout.Column {
                    PixelScene(layout, ring = false)
                    PixelScene(layout, ring = false, weatherOverride = type)
                }
            }
        }
        rule.waitForIdle()
        val img = snap()
        val sc = img.width / layout.w.toFloat()
        val sceneH = (img.width * layout.h.toFloat() / layout.w).toInt()
        val x0 = ((win[0] - 3) * sc).toInt(); val y0 = ((win[1] - 3) * sc).toInt()
        val x1 = ((win[0] + win[2] + 3) * sc).toInt(); val y1 = ((win[1] + win[3] + 3) * sc).toInt()
        var outside = 0; var inside = 0
        for (y in 0 until sceneH - 1) for (x in 0 until img.width) if (img.getPixel(x, y) != img.getPixel(x, y + sceneH)) {
            if (x in x0 until x1 && y in y0 until y1) inside++ else outside++
        }
        UiFlags.frozenT = 0
        org.junit.Assert.assertTrue("cuaca $type harus terlihat di jendela ($layout)", inside > 0)
        org.junit.Assert.assertEquals("cuaca $type bocor keluar jendela ($layout): $outside piksel", 0, outside)
    }

    private val room = intArrayOf(22, 6, 52, 30); private val banner = intArrayOf(8, 2, 80, 17)
    @Test fun roomRainStaysOutside() = assertWeatherStaysInWindow(SceneLayout.ROOM, room, id.pastibangun.engine.WeatherType.RAIN, 3000)
    @Test fun roomStormStaysOutside() = assertWeatherStaysInWindow(SceneLayout.ROOM, room, id.pastibangun.engine.WeatherType.STORM, 8600)
    @Test fun roomSnowStaysOutside() = assertWeatherStaysInWindow(SceneLayout.ROOM, room, id.pastibangun.engine.WeatherType.SNOW, 5000)
    @Test fun roomWindStaysOutside() = assertWeatherStaysInWindow(SceneLayout.ROOM, room, id.pastibangun.engine.WeatherType.WIND, 2500)
    @Test fun roomCricketsStayOutside() = assertWeatherStaysInWindow(SceneLayout.ROOM, room, id.pastibangun.engine.WeatherType.CRICKETS, 1000)
    @Test fun bannerRainStaysOutside() = assertWeatherStaysInWindow(SceneLayout.BANNER, banner, id.pastibangun.engine.WeatherType.RAIN, 3000)
    @Test fun bannerStormStaysOutside() = assertWeatherStaysInWindow(SceneLayout.BANNER, banner, id.pastibangun.engine.WeatherType.STORM, 8600)
    @Test fun bannerSnowStaysOutside() = assertWeatherStaysInWindow(SceneLayout.BANNER, banner, id.pastibangun.engine.WeatherType.SNOW, 5000)
    @Test fun bannerWindStaysOutside() = assertWeatherStaysInWindow(SceneLayout.BANNER, banner, id.pastibangun.engine.WeatherType.WIND, 2500)
    @Test fun bannerCricketsStayOutside() = assertWeatherStaysInWindow(SceneLayout.BANNER, banner, id.pastibangun.engine.WeatherType.CRICKETS, 1000)

    @Test fun bannerStormShot() {
        MusicController.weather.value = id.pastibangun.engine.WeatherType.STORM; UiFlags.frozenT = 8600
        rule.setContent { PastiBangunTheme { PixelScene(SceneLayout.BANNER, ring = false) } }
        rule.waitForIdle(); shot("banner_storm")
        MusicController.weather.value = null; UiFlags.frozenT = 0
    }

    @Test fun editorTaskSection() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store.saveAlarms(ctx, emptyList())
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        rule.onNodeWithText("Alarm").performClick(); rule.waitForIdle()
        rule.onNodeWithText("+ Goyang HP").performScrollTo().performClick()
        rule.onNodeWithText("+ Scan QR").performScrollTo().performClick()
        rule.onNodeWithText("Pilih sendiri saat dering").performScrollTo()
        rule.waitForIdle(); shot("editor_tasks")
    }

    // ---- Isi jendela (langit, awan, bintang, gedung, cuaca) tidak boleh menjorok ke dinding kamar ----
    private fun assertWallStaysClean(layout: SceneLayout, bands: List<IntArray>, hour: Float, weather: id.pastibangun.engine.WeatherType?) {
        // 12 adegan pada waktu animasi berbeda, ditata 3 kolom x 4 baris dalam satu gambar.
        val ts = (0 until 12).map { it * 6300L + (if (it % 3 == 1) 900L * 44 else 0L) }
        rule.setContent {
            PastiBangunTheme {
                androidx.compose.foundation.layout.Row {
                    for (c in 0 until 3) androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.weight(1f)) {
                        for (r in 0 until 4) PixelScene(layout, ring = false, weatherOverride = weather, fixedT = ts[c * 4 + r], fixedHour = hour)
                    }
                }
            }
        }
        rule.waitForIdle()
        val img = snap()
        val sceneW = img.width / 3.0; val sc = sceneW / layout.w; val sceneH = sceneW * layout.h / layout.w
        fun px(i: Int, lx: Int, ly: Int): Int {
            val c = i / 4; val r = i % 4
            return img.getPixel((c * sceneW + (lx + 0.5) * sc).toInt(), (r * sceneH + (ly + 0.5) * sc).toInt())
        }
        val bad = StringBuilder(); var total = 0
        for (i in 1 until 12) for (b in bands) for (ly in b[1]..b[3]) for (lx in b[0]..b[2]) {
            if (px(i, lx, ly) != px(0, lx, ly)) { total++; if (bad.length < 160) bad.append("[t=${ts[i]} x=$lx y=$ly] ") }
        }
        org.junit.Assert.assertEquals("isi jendela menjorok ke dinding ($layout, jam $hour, cuaca $weather): $total titik. $bad", 0, total)
    }

    // pita dinding di sekeliling jendela (x0,y0,x1,y1 dalam piksel logis), jauh dari tanaman, lampu, meja
    private val roomWall = listOf(intArrayOf(0, 0, 95, 3), intArrayOf(12, 4, 19, 28), intArrayOf(76, 4, 82, 28))
    private val bannerWall = listOf(intArrayOf(0, 0, 5, 22), intArrayOf(91, 0, 95, 22))
    private val hours = listOf(7f, 13f, 18.5f, 22f)
    @Test fun roomWallClean7() = assertWallStaysClean(SceneLayout.ROOM, roomWall, 7f, null)
    @Test fun roomWallClean13() = assertWallStaysClean(SceneLayout.ROOM, roomWall, 13f, null)
    @Test fun roomWallClean18() = assertWallStaysClean(SceneLayout.ROOM, roomWall, 18.5f, null)
    @Test fun roomWallClean22() = assertWallStaysClean(SceneLayout.ROOM, roomWall, 22f, null)
    @Test fun roomWallCleanStorm() = assertWallStaysClean(SceneLayout.ROOM, roomWall, 22f, id.pastibangun.engine.WeatherType.STORM)
    @Test fun roomWallCleanSnowDay() = assertWallStaysClean(SceneLayout.ROOM, roomWall, 13f, id.pastibangun.engine.WeatherType.SNOW)
    @Test fun bannerWallClean7() = assertWallStaysClean(SceneLayout.BANNER, bannerWall, 7f, null)
    @Test fun bannerWallClean13() = assertWallStaysClean(SceneLayout.BANNER, bannerWall, 13f, null)
    @Test fun bannerWallClean18() = assertWallStaysClean(SceneLayout.BANNER, bannerWall, 18.5f, null)
    @Test fun bannerWallClean22() = assertWallStaysClean(SceneLayout.BANNER, bannerWall, 22f, null)
    @Test fun bannerWallCleanStorm() = assertWallStaysClean(SceneLayout.BANNER, bannerWall, 22f, id.pastibangun.engine.WeatherType.STORM)

    @Test fun roomAndBannerByDay() {
        rule.setContent {
            PastiBangunTheme {
                androidx.compose.foundation.layout.Column {
                    PixelScene(SceneLayout.ROOM, ring = false, fixedT = 44 * 900L, fixedHour = 13f)
                    PixelScene(SceneLayout.BANNER, ring = false, fixedT = 44 * 900L, fixedHour = 13f)
                    PixelScene(SceneLayout.ROOM, ring = false, fixedT = 3000, fixedHour = 13f, weatherOverride = id.pastibangun.engine.WeatherType.RAIN)
                }
            }
        }
        rule.waitForIdle(); shot("day_views")
    }

    @Test fun numbersSheet() {
        rule.setContent {
            PastiBangunTheme {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.background(C.Midnight).padding(12.dp)) {
                    T("0123456789  S B", 14)
                    T("Jeda 5 mnt | sisa 2x", 13); T("Jeda 5 mnt x3", 13); T("2 aktif | dalam 7 j 52 m", 13)
                    T("Durasi 25 mnt  Jumlah soal 8  Tingkat 2", 15); T("Goyang 25x | Jalan 85 langkah | 3 soal", 12)
                    T("Volume 25%  Cuaca 35%  Timer 15 30 60 90 mnt", 12); T("Sisa jeda: 2x. Selesaikan tugas sekarang.", 11)
                    T("Soal 1 dari 3", 13); T("52 83 25 58 28 85 20 50 82 53", 16); T("S 5 B 8 Z 2 O 0 I 1 G 6", 16)
                }
            }
        }
        rule.waitForIdle(); shot("numbers_sheet")
    }

    @Test fun editorTopForDigits() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store.saveAlarms(ctx, emptyList())
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        rule.onNodeWithText("Alarm").performClick(); rule.waitForIdle()
        shot("editor_top")
    }

    @Test fun settingsForDigits() {
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        rule.onNodeWithText("Pengaturan").performClick(); rule.waitForIdle()
        shot("settings_screen")
    }

    @Test fun qrTabAndCardScreen() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Store.saveQr(ctx, listOf(QrCode("Kamar mandi", "pastibangun:v1:AB3DK9QR"), QrCode("Dapur", "https://contoh.id/kode-lama")))
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        rule.onNodeWithText("Kode QR").performClick(); rule.waitForIdle()
        shot("qr_tab")
        rule.onNodeWithText("Buat kode QR").performClick(); rule.waitForIdle()
        shot("qr_card_screen_empty")
    }
}
