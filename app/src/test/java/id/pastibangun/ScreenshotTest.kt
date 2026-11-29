package id.pastibangun

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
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

    @org.junit.Before fun noAnimation() { UiFlags.animate = false }
    @org.junit.After fun restore() { UiFlags.animate = true }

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
    @Test fun ringSnoozed() = render("ring_snoozed", ui(null, RingState.SNOOZED))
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
}
