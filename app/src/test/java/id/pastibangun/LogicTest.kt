package id.pastibangun

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import id.pastibangun.engine.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

/** Menguji logika nyata aplikasi (bukan tampilan): penyimpanan, penjadwalan, penerima alarm, layanan Dering, dan editor. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class LogicTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() { TestState.reset(); UiFlags.animate = false; Store.saveAlarms(ctx, emptyList()) }
    @After fun tearDown() { TestState.reset() }

    private fun inTwoMinutes(): LocalDateTime = LocalDateTime.now().plusMinutes(2).withSecond(0).withNano(0)
    private fun alarmAt(t: LocalDateTime, id: Long = 1, days: Set<DayOfWeek> = emptySet(), tasks: List<TaskSpec> = listOf(TaskSpec(TaskType.MATH, 2, 1))) =
        Alarm(id, t.hour, t.minute, days = days, tasks = tasks)

    // ---------- Penyimpanan ----------
    @Test fun storeRoundTripKeepsEveryField() {
        val a = Alarm(
            id = 42, hour = 5, minute = 30, days = setOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY), label = "Uji", enabled = false, toneId = "klakson",
            vibrate = false, flash = false, snooze = SnoozeRules(7, 4, true),
            tasks = listOf(TaskSpec(TaskType.MATH, 4, 3), TaskSpec(TaskType.SHAKE, 50), TaskSpec(TaskType.QR, 1)),
            taskMode = TaskMode.PICK_ONE, backupTask = TaskSpec(TaskType.MATH, 12, 3), taskTimeLimitMinutes = 9, escalation = false,
        )
        Store.upsert(ctx, a)
        assertEquals(a, Store.get(ctx, 42))
    }

    @Test fun storeUpsertReplacesAndDeleteRemoves() {
        Store.upsert(ctx, Alarm(1, 6, 0)); Store.upsert(ctx, Alarm(1, 7, 0)); Store.upsert(ctx, Alarm(2, 8, 0))
        assertEquals(listOf(7, 8), Store.alarms(ctx).map { it.hour })
        Store.delete(ctx, 1); assertEquals(listOf(2L), Store.alarms(ctx).map { it.id })
    }

    // ---------- Penjadwalan ----------
    @Test fun rescheduleSetsAnAlarmClockAtTheNextTrigger() {
        val at = inTwoMinutes(); Store.upsert(ctx, alarmAt(at))
        Scheduler.reschedule(ctx)
        val sched = shadowOf(ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextScheduledAlarm
        assertNotNull("alarm harus terjadwal", sched)
        assertEquals(at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), sched!!.triggerAtMs)
    }

    @Test fun rescheduleStillWorksWhenExactAlarmPermissionIsDenied() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)
        Store.upsert(ctx, alarmAt(inTwoMinutes()))
        Scheduler.reschedule(ctx)
        assertNotNull("setAlarmClock tidak butuh izin alarm tepat", shadowOf(ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextScheduledAlarm)
    }

    @Test fun disabledAlarmIsNotScheduled() {
        Store.upsert(ctx, alarmAt(inTwoMinutes()).copy(enabled = false))
        Scheduler.reschedule(ctx)
        assertNull(shadowOf(ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextScheduledAlarm)
    }

    @Test fun earliestAlarmWins() {
        val soon = inTwoMinutes(); val later = soon.plusHours(3)
        Store.upsert(ctx, alarmAt(later, id = 1)); Store.upsert(ctx, alarmAt(soon, id = 2))
        Scheduler.reschedule(ctx)
        val sched = shadowOf(ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextScheduledAlarm!!
        assertEquals(soon.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), sched.triggerAtMs)
    }

    // ---------- Penerima alarm ----------
    @Test fun receiverStartsRingServiceAndDisablesOneShotAlarm() {
        Store.upsert(ctx, alarmAt(inTwoMinutes(), id = 7))
        AlarmReceiver().onReceive(ctx, Intent().putExtra(Scheduler.EXTRA_ALARM_ID, 7L))
        val started = shadowOf(ctx as android.app.Application).nextStartedService
        assertNotNull("layanan Dering harus dimulai", started)
        assertEquals(RingService::class.java.name, started.component!!.className)
        assertEquals(7L, started.getLongExtra(RingService.EXTRA_ID, -1))
        assertFalse("alarm sekali jalan harus mati setelah berbunyi", Store.get(ctx, 7)!!.enabled)
    }

    @Test fun receiverKeepsRepeatingAlarmEnabled() {
        Store.upsert(ctx, alarmAt(inTwoMinutes(), id = 8, days = setOf(DayOfWeek.values()[LocalDateTime.now().dayOfWeek.value - 1])))
        AlarmReceiver().onReceive(ctx, Intent().putExtra(Scheduler.EXTRA_ALARM_ID, 8L))
        assertTrue(Store.get(ctx, 8)!!.enabled)
    }

    @Test fun receiverIgnoresUnknownAlarmWithoutCrashing() {
        AlarmReceiver().onReceive(ctx, Intent().putExtra(Scheduler.EXTRA_ALARM_ID, 12345L))
        assertNull(shadowOf(ctx as android.app.Application).nextStartedService)
    }

    // ---------- Layanan Dering ----------
    private fun startRing(a: Alarm, test: Boolean = false): RingService {
        Store.upsert(ctx, a)
        return Robolectric.buildService(RingService::class.java, RingService.startIntent(ctx, a.id, test)).create().startCommand(0, 1).get()
    }

    @Test fun ringServicePublishesStateAndCompletesOnLastTask() {
        startRing(alarmAt(inTwoMinutes(), tasks = listOf(TaskSpec(TaskType.MATH, 1, 1))))
        val u = RingController.ui.value
        assertNotNull(u); assertEquals(RingState.RINGING, u!!.state)
        assertEquals(1L, Store.activeRing(ctx))
        RingController.taskDone(0, false)
        assertEquals(RingState.DONE, RingController.ui.value!!.state)
        assertEquals("sesi aktif harus dibersihkan", -1L, Store.activeRing(ctx))
        assertNull(RingController.session)
    }

    @Test fun duplicateTaskCompletionIsIgnored() {
        startRing(alarmAt(inTwoMinutes(), tasks = listOf(TaskSpec(TaskType.QR, 1), TaskSpec(TaskType.SHAKE, 10), TaskSpec(TaskType.STEPS, 10))).copy(taskMode = TaskMode.ALL_IN_ORDER))
        repeat(5) { RingController.taskDone(0, false) }           // QR terbaca 5 kali berturut-turut
        assertEquals("hanya satu tugas yang maju", 1, RingController.session!!.taskIndex)
        RingController.taskDone(0, false)                          // indeks lama: ditolak
        assertEquals(1, RingController.session!!.taskIndex)
        RingController.taskDone(5, false)                          // indeks tak dikenal: ditolak
        assertEquals(1, RingController.session!!.taskIndex)
        assertEquals(RingState.RINGING, RingController.session!!.state)
    }

    @Test fun snoozeIsLimitedAndNewRingStartsFresh() {
        startRing(alarmAt(inTwoMinutes()).copy(snooze = SnoozeRules(5, 1, false)))
        assertEquals(SnoozeResult.Started, RingController.snooze(false))
        assertEquals(RingState.SNOOZED, RingController.session!!.state)
        assertEquals(SnoozeResult.NotRinging, RingController.snooze(false))
        // Dering kedua tidak boleh mewarisi keadaan DONE dari Dering sebelumnya
        RingController.session!!.let { RingController.useBackup(); RingController.taskDone(0, true) }
        startRing(alarmAt(inTwoMinutes(), id = 2))
        assertEquals(RingState.RINGING, RingController.ui.value!!.state)
    }

    @Test fun taskDoneDuringSnoozeEndsTheRing() {
        startRing(alarmAt(inTwoMinutes(), tasks = listOf(TaskSpec(TaskType.MATH, 1, 1))))
        assertEquals(SnoozeResult.Started, RingController.snooze(false))
        assertEquals(RingState.SNOOZED, RingController.ui.value!!.state)
        assertNotNull("tugas harus tetap tersedia saat Jeda", RingController.ui.value!!.task)
        RingController.taskDone(0, false)
        assertEquals(RingState.DONE, RingController.ui.value!!.state)
        assertEquals(-1L, Store.activeRing(ctx))
    }

    @Test fun backupTaskEndsTheRing() {
        startRing(alarmAt(inTwoMinutes(), tasks = listOf(TaskSpec(TaskType.QR, 1))))
        RingController.useBackup()
        assertTrue(RingController.ui.value!!.usingBackup)
        RingController.taskDone(RingController.session!!.taskIndex, true)
        assertEquals(RingState.DONE, RingController.ui.value!!.state)
    }

    @Test fun switchIsLockedForTheRingingAlarmOnly() {
        startRing(alarmAt(inTwoMinutes(), id = 5))
        assertTrue(RingController.isRingingAlarm(5)); assertFalse(RingController.isRingingAlarm(6))
    }

    @Test fun soundSessionRefusesToStartDuringRing() {
        startRing(alarmAt(inTwoMinutes()))
        assertFalse(MusicController.start(ctx))
    }

    // ---------- Pilih sendiri saat Dering ----------
    private val three = listOf(TaskSpec(TaskType.MATH, 1, 1), TaskSpec(TaskType.SHAKE, 10), TaskSpec(TaskType.QR, 1))

    @Test fun pickModeRingAsksMeToChooseAndOnlyThenAcceptsTasks() {
        startRing(alarmAt(inTwoMinutes(), tasks = three).copy(taskMode = TaskMode.PICK_ONE))
        val u = RingController.ui.value!!
        assertTrue("harus menampilkan pilihan", u.needsChoice); assertEquals(3, u.choices.size); assertNull(u.task)
        RingController.taskDone(0, false)
        assertEquals("belum memilih: tidak boleh selesai", RingState.RINGING, RingController.ui.value!!.state)
        RingController.choose(1)
        val v = RingController.ui.value!!
        assertFalse(v.needsChoice); assertEquals(TaskType.SHAKE, v.task!!.type); assertEquals(1, v.chosenIndex)
        RingController.taskDone(0, false)
        assertEquals(RingState.DONE, RingController.ui.value!!.state)
    }

    @Test fun pickModeCanChangeChoiceAndChooseDuringSnooze() {
        startRing(alarmAt(inTwoMinutes(), tasks = three).copy(taskMode = TaskMode.PICK_ONE))
        RingController.snooze(false)
        assertTrue("saat Jeda pilihan tetap tampil", RingController.ui.value!!.needsChoice)
        RingController.choose(2); assertEquals(TaskType.QR, RingController.ui.value!!.task!!.type)
        RingController.resetChoice(); assertTrue(RingController.ui.value!!.needsChoice)
        RingController.choose(0); RingController.taskDone(0, false)
        assertEquals(RingState.DONE, RingController.ui.value!!.state)
    }

    // ---------- Uji Dering: bisa dibatalkan sekali ketuk ----------
    @Test fun testRingCanBeCancelledWithOneTap() {
        startRing(alarmAt(inTwoMinutes()), test = true)
        assertTrue(RingController.ui.value!!.test)
        assertTrue(RingController.cancelTest())
        assertEquals(RingState.DONE, RingController.ui.value!!.state)
        assertNull(RingController.session); assertEquals(-1L, Store.activeRing(ctx))
    }

    @Test fun realRingCannotBeCancelled() {
        startRing(alarmAt(inTwoMinutes()), test = false)
        assertFalse(RingController.cancelTest())
        assertEquals(RingState.RINGING, RingController.ui.value!!.state)
        assertNotNull(RingController.session)
    }

    // ---------- Editor: memilih mode "pilih sendiri saat dering" (ujung ke ujung) ----------
    @Test fun editorOffersPickAtRingTimeNotPerTaskPicker() {
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        rule.onNodeWithText("Alarm", substring = false).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("+ Goyang HP").performScrollTo().performClick()
        rule.onNodeWithText("Pilih sendiri saat dering").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Pakai tugas ini").assertDoesNotExist()                  // pilihan bukan di editor
        rule.onNodeWithText("Simpan").performScrollTo().performClick()
        rule.waitForIdle()
        val saved = Store.alarms(ctx).single()
        assertEquals(TaskMode.PICK_ONE, saved.taskMode)
        assertEquals(listOf(TaskType.MATH, TaskType.SHAKE), saved.tasks.map { it.type })
        assertTrue("saat dering harus memilih", RingSession(saved).needsChoice)
    }

    @Test fun oldFixedModeIsMigratedToPickMode() {
        Store.upsert(ctx, alarmAt(inTwoMinutes(), tasks = three).copy(taskMode = TaskMode.PICK_ONE))
        val raw = ctx.getSharedPreferences("pb", Context.MODE_PRIVATE).getString("alarms", "")!!.replace("PICK_ONE", "FIXED_ONE")
        ctx.getSharedPreferences("pb", Context.MODE_PRIVATE).edit().putString("alarms", raw).commit()
        assertEquals(TaskMode.PICK_ONE, Store.alarms(ctx).single().taskMode)
    }

    // ---------- Suara tidur: pengaturan berlaku langsung ----------
    private fun startSound(): MusicService {
        val svc = Robolectric.buildService(MusicService::class.java, Intent(ctx, MusicService::class.java).setAction(MusicService.ACTION_PLAY))
            .create().startCommand(0, 1).get()
        return svc
    }

    private fun advance(ms: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))

    @Test fun changingWeatherWhilePlayingSwitchesWithoutRestart() {
        Store.setSleepMusicOn(ctx, false); Store.setWeatherMode(ctx, WeatherMode.PICK); Store.setWeatherType(ctx, WeatherType.RAIN)
        startSound()
        assertTrue(MusicController.playing.value); assertEquals(WeatherType.RAIN, MusicController.weather.value)
        Store.setWeatherType(ctx, WeatherType.STORM); MusicController.reload()
        advance(4000)
        assertEquals("cuaca harus berganti otomatis", WeatherType.STORM, MusicController.weather.value)
        assertTrue("sesi tetap berjalan", MusicController.playing.value)
    }

    @Test fun turningWeatherOffWhilePlayingStopsWhenNothingElsePlays() {
        Store.setSleepMusicOn(ctx, false); Store.setWeatherMode(ctx, WeatherMode.PICK); Store.setWeatherType(ctx, WeatherType.WIND)
        startSound(); assertTrue(MusicController.playing.value)
        Store.setWeatherMode(ctx, WeatherMode.OFF); MusicController.reload()
        assertNull(MusicController.weather.value); assertFalse(MusicController.playing.value)
    }

    @Test fun turningWeatherOffKeepsMusicPlaying() {
        Store.setSleepMusicOn(ctx, true); Store.setWeatherMode(ctx, WeatherMode.PICK); Store.setWeatherType(ctx, WeatherType.SNOW)
        startSound(); assertTrue(MusicController.musicActive.value)
        Store.setWeatherMode(ctx, WeatherMode.OFF); MusicController.reload()
        assertNull(MusicController.weather.value); assertTrue("musik jalan terus", MusicController.playing.value && MusicController.musicActive.value)
    }

    @Test fun turningMusicOnWhilePlayingWeatherStartsMusic() {
        Store.setSleepMusicOn(ctx, false); Store.setWeatherMode(ctx, WeatherMode.PICK); Store.setWeatherType(ctx, WeatherType.CRICKETS)
        startSound(); assertFalse(MusicController.musicActive.value)
        Store.setSleepMusicOn(ctx, true); MusicController.reload()
        assertTrue(MusicController.musicActive.value); assertEquals(WeatherType.CRICKETS, MusicController.weather.value)
    }

    @Test fun turningMusicOffWhilePlayingKeepsWeather() {
        Store.setSleepMusicOn(ctx, true); Store.setWeatherMode(ctx, WeatherMode.PICK); Store.setWeatherType(ctx, WeatherType.RAIN)
        startSound(); assertTrue(MusicController.musicActive.value)
        Store.setSleepMusicOn(ctx, false); MusicController.reload()
        assertFalse(MusicController.musicActive.value); assertEquals(WeatherType.RAIN, MusicController.weather.value); assertTrue(MusicController.playing.value)
    }

    @Test fun ringStopsSoundSession() {
        Store.setSleepMusicOn(ctx, true); Store.setWeatherMode(ctx, WeatherMode.PICK); Store.setWeatherType(ctx, WeatherType.RAIN)
        startSound(); assertTrue(MusicController.playing.value)
        startRing(alarmAt(inTwoMinutes()))
        assertFalse("Dering harus menghentikan suara tidur", MusicController.playing.value)
        assertNull(MusicController.weather.value)
    }

    // ---------- Kredit sesuai lisensi ----------
    @Test fun settingsShowsTheAttributionRequiredByTheLicense() {
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        rule.onNodeWithText("Pengaturan").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Based on Pasti Bangun by denicahyawirdani").performScrollTo()
        rule.onNodeWithText("github.com/denicahyawirdani/alarm-pasti-bangun").performScrollTo()
        rule.onNodeWithText("Pasti Bangun v", substring = true).performScrollTo()   // nomor versi tampil
    }

    // ---------- Hemat baterai di latar belakang ----------
    private fun battery(level: Int, charging: Boolean = false) = Intent(Intent.ACTION_BATTERY_CHANGED)
        .putExtra(android.os.BatteryManager.EXTRA_LEVEL, level).putExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
        .putExtra(android.os.BatteryManager.EXTRA_STATUS, if (charging) android.os.BatteryManager.BATTERY_STATUS_CHARGING else android.os.BatteryManager.BATTERY_STATUS_DISCHARGING)
        .putExtra(android.os.BatteryManager.EXTRA_PLUGGED, if (charging) android.os.BatteryManager.BATTERY_PLUGGED_AC else 0)

    @Suppress("DEPRECATION") private fun stickyBattery(i: Intent) = ctx.sendStickyBroadcast(i)
    private fun weatherOnly() { Store.setSleepMusicOn(ctx, false); Store.setWeatherMode(ctx, WeatherMode.PICK); Store.setWeatherType(ctx, WeatherType.RAIN) }
    private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idle()

    @Test fun lowBatteryAtStartPreventsTheSoundFromStartingAtAll() {
        stickyBattery(battery(15)); weatherOnly()
        startSound()
        assertFalse(MusicController.playing.value); assertNull(MusicController.weather.value)
        val n = MusicController.notice.value!!
        assertTrue(n, n.contains("tidak dinyalakan") && n.contains("15%") && n.contains("alarm tetap berbunyi"))
    }

    @Test fun batteryDroppingToTheThresholdWhilePlayingStopsTheSound() {
        stickyBattery(battery(80)); weatherOnly()
        startSound(); assertTrue(MusicController.playing.value)
        ctx.sendBroadcast(battery(20)); idle()
        assertFalse("harus berhenti pada 20%", MusicController.playing.value)
        val n = MusicController.notice.value!!; assertTrue(n, n.contains("dihentikan") && n.contains("20%"))
    }

    @Test fun batteryJustAboveTheThresholdKeepsPlaying() {
        stickyBattery(battery(80)); weatherOnly(); startSound()
        ctx.sendBroadcast(battery(21)); idle()
        assertTrue(MusicController.playing.value); assertNull(MusicController.notice.value)
    }

    @Test fun chargingKeepsTheSoundPlayingEvenAtVeryLowBattery() {
        stickyBattery(battery(80)); weatherOnly(); startSound()
        ctx.sendBroadcast(battery(5, charging = true)); idle()
        assertTrue("dicas: tidak perlu berhenti", MusicController.playing.value)
    }

    @Test fun lowBatteryStopMusicAndWeatherTogether() {
        stickyBattery(battery(60)); Store.setSleepMusicOn(ctx, true); Store.setWeatherMode(ctx, WeatherMode.PICK); Store.setWeatherType(ctx, WeatherType.STORM)
        startSound(); assertTrue(MusicController.musicActive.value); assertEquals(WeatherType.STORM, MusicController.weather.value)
        ctx.sendBroadcast(battery(18)); idle()
        assertFalse(MusicController.playing.value); assertFalse(MusicController.musicActive.value); assertNull(MusicController.weather.value)
    }

    @Test fun theBatteryGuardNeverTouchesTheAlarm() {
        Store.upsert(ctx, alarmAt(inTwoMinutes()))
        stickyBattery(battery(60)); weatherOnly(); startSound()
        ctx.sendBroadcast(battery(10)); idle()
        assertFalse(MusicController.playing.value)
        Scheduler.reschedule(ctx)
        assertNotNull("alarm tetap terjadwal", shadowOf(ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextScheduledAlarm)
    }

    @Test fun unknownBatteryLevelNeverStopsTheSound() {
        weatherOnly(); startSound()
        ctx.sendBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED)); idle()
        assertTrue(MusicController.playing.value)
    }

    @Test fun volumesAreCachedAndUpdatedOnlyWhenSettingsChange() {
        weatherOnly(); val svc = startSound()
        Store.setMusicVolume(ctx, 0.4f); Store.setWeatherVolume(ctx, 0.6f); idle()
        assertEquals(0.4f, svc.musicVol, 0.0001f); assertEquals(0.6f, svc.weatherVol, 0.0001f)
    }

    // ---------- Loop dan sensor hanya selagi layar terlihat ----------
    private fun pump(ms: Int) { repeat(ms / 20) { Thread.sleep(20); idle() } }

    private fun background() = rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)   // aplikasi ke latar belakang
    private fun foreground() = rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)

    @Test fun aLoopInsideWhileStartedStopsInTheBackgroundAndResumesInTheForeground() {
        var ticks = 0L
        rule.mainClock.autoAdvance = false
        rule.setContent { WhileStarted { while (true) { ticks++; kotlinx.coroutines.delay(20) } } }
        rule.mainClock.advanceTimeBy(500); assertTrue("berjalan saat terlihat ($ticks)", ticks > 5)
        background()
        rule.mainClock.advanceTimeBy(200); val frozen = ticks
        rule.mainClock.advanceTimeBy(5_000)
        assertTrue("harus berhenti total di latar belakang (naik ${ticks - frozen})", ticks - frozen <= 1)
        foreground()
        rule.mainClock.advanceTimeBy(500); assertTrue("hidup lagi saat kembali (${ticks - frozen})", ticks - frozen > 5)
    }

    /** Loop jam di Beranda yang SEBENARNYA: dulu tetap berdetak tiap detik walau aplikasi sudah di latar belakang. */
    @Test fun theRealHomeClockLoopStopsWhenTheAppGoesToTheBackground() {
        UiFlags.animate = true
        rule.mainClock.autoAdvance = false
        rule.setContent { PastiBangunTheme { App() } }
        rule.mainClock.advanceTimeBy(3_500)
        assertTrue("jam Beranda berdetak saat terlihat (${UiFlags.clockTicks})", UiFlags.clockTicks >= 3)
        background()
        rule.mainClock.advanceTimeBy(1_500); val frozen = UiFlags.clockTicks; val frames = UiFlags.frameTicks
        rule.mainClock.advanceTimeBy(30_000)       // setengah menit di latar belakang
        assertTrue("jam harus berhenti di latar belakang (naik ${UiFlags.clockTicks - frozen} detak)", UiFlags.clockTicks - frozen <= 1)
        assertTrue("animasi adegan juga berhenti (naik ${UiFlags.frameTicks - frames} frame)", UiFlags.frameTicks - frames <= 2)
        foreground()
        rule.mainClock.advanceTimeBy(3_500)
        assertTrue("hidup lagi saat kembali", UiFlags.clockTicks - frozen >= 3)
    }

    @Test fun noLaunchedEffectInTheAppRunsAnEndlessLoopOutsideWhileStarted() {
        // Penjaga regresi: coroutine `LaunchedEffect { while (true) ... }` tetap jalan di latar belakang. Pakai WhileStarted.
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val offenders = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            val lines = f.readLines()
            fun code(l: String) = l.trim().let { !(it.startsWith("*") || it.startsWith("//") || it.startsWith("/*")) }
            lines.indices.filter { code(lines[it]) && lines[it].contains("LaunchedEffect") && lines.subList(it, minOf(it + 4, lines.size)).any { l -> code(l) && l.contains("while (true)") } }
                .map { "${f.name}:${it + 1}" }
        }.toList()
        assertTrue("loop tanpa henti di LaunchedEffect (jalan di latar belakang): $offenders", offenders.isEmpty())
    }

    private fun listenerCount(sm: android.hardware.SensorManager): Int {
        val sh = shadowOf(sm); val f = sh.javaClass.getDeclaredField("listeners").apply { isAccessible = true }
        val coll = f.get(sh)!!
        // struktur Guava milik simulator: panggil lewat antarmuka publik Multimap (kelas implementasinya tidak publik)
        val multimap = Class.forName("com.google.common.collect.Multimap", true, coll.javaClass.classLoader)
        return multimap.getMethod("size").invoke(coll) as Int
    }

    @Test fun motionSensorIsOnlyRegisteredWhileTheScreenIsVisible() {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
        shadowOf(sm).addSensor(org.robolectric.shadows.ShadowSensor.newInstance(android.hardware.Sensor.TYPE_ACCELEROMETER))
        rule.setContent { PastiBangunTheme { ShakeTask(30) {} } }
        rule.waitForIdle()
        assertEquals("terdaftar saat terlihat", 1, listenerCount(sm))
        background(); idle(); assertEquals("harus dilepas di latar belakang", 0, listenerCount(sm))
        foreground(); idle(); assertEquals("terdaftar lagi saat kembali", 1, listenerCount(sm))
    }
}

