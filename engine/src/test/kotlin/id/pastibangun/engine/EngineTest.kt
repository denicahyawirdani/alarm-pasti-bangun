package id.pastibangun.engine

import java.time.DayOfWeek
import java.time.LocalDateTime
import kotlin.random.Random
import kotlin.test.*

class RingSessionTest {
    private val min = 60_000L
    private fun alarm(
        snooze: SnoozeRules = SnoozeRules(),
        tasks: List<TaskSpec> = listOf(TaskSpec(TaskType.QR, 1)),
        mode: TaskMode = TaskMode.ALL_IN_ORDER,
        limit: Int = 5,
        escalation: Boolean = true,
    ) = Alarm(id = 1, hour = 6, minute = 0, snooze = snooze, tasks = tasks, taskMode = mode,
        taskTimeLimitMinutes = limit, escalation = escalation)

    @Test fun ringsUntilTaskCompleted() {
        val s = RingSession(alarm()); s.start(0)
        assertEquals(RingState.RINGING, s.state)
        s.tick(10 * 60 * min)
        assertEquals(RingState.RINGING, s.state)
        s.completeCurrentTask()
        assertEquals(RingState.DONE, s.state)
    }

    @Test fun snoozePausesThenResumes() {
        val s = RingSession(alarm()); s.start(0)
        assertEquals(SnoozeResult.Started, s.snooze(0))
        assertEquals(RingState.SNOOZED, s.state)
        s.tick(4 * min); assertEquals(RingState.SNOOZED, s.state)
        s.tick(5 * min); assertEquals(RingState.RINGING, s.state)
    }

    @Test fun snoozeLimited() {
        val s = RingSession(alarm(snooze = SnoozeRules(5, 2))); s.start(0)
        var t = 0L
        repeat(2) {
            assertEquals(SnoozeResult.Started, s.snooze(t)); t += 5 * min; s.tick(t)
        }
        assertEquals(SnoozeResult.NoneLeft, s.snooze(t))
        assertEquals(RingState.RINGING, s.state)
    }

    @Test fun zeroSnoozesMeansNoSnooze() {
        val s = RingSession(alarm(snooze = SnoozeRules(5, 0))); s.start(0)
        assertEquals(SnoozeResult.NoneLeft, s.snooze(0))
    }

    @Test fun snoozeEffortRequired() {
        val s = RingSession(alarm(snooze = SnoozeRules(5, 3, requiresEffort = true))); s.start(0)
        assertEquals(SnoozeResult.NeedsEffort, s.snooze(0))
        assertEquals(RingState.RINGING, s.state)
        assertEquals(SnoozeResult.Started, s.snooze(0, effortDone = true))
    }

    @Test fun cannotSnoozeWhileSnoozedOrDone() {
        val s = RingSession(alarm()); s.start(0)
        s.snooze(0)
        assertEquals(SnoozeResult.NotRinging, s.snooze(1))
        s.tick(5 * min); s.completeCurrentTask()
        assertEquals(SnoozeResult.NotRinging, s.snooze(6 * min))
    }

    @Test fun taskCanBeDoneDuringSnoozeAndEndsTheRing() {
        val s = RingSession(alarm()); s.start(0)
        s.snooze(0); assertEquals(RingState.SNOOZED, s.state)
        assertEquals(TaskType.QR, s.currentTask?.type, "tugas tetap terlihat saat Jeda")
        s.completeCurrentTask()
        assertEquals(RingState.DONE, s.state)
        s.tick(10 * min); assertEquals(RingState.DONE, s.state)       // tidak berbunyi lagi setelah Jeda habis
    }

    @Test fun partialProgressDuringSnoozeKeepsSnoozing() {
        val tasks = listOf(TaskSpec(TaskType.MATH, 3), TaskSpec(TaskType.QR, 1))
        val s = RingSession(alarm(tasks = tasks), Random(1)); s.start(0)
        s.snooze(0)
        s.completeCurrentTask()
        assertEquals(RingState.SNOOZED, s.state, "masih ada tugas, Jeda berlanjut")
        assertEquals(1, s.taskIndex)
        s.tick(5 * min); assertEquals(RingState.RINGING, s.state, "setelah Jeda habis berbunyi lagi, sisa tugas dilanjutkan")
        assertEquals(TaskType.QR, s.currentTask?.type)
    }

    @Test fun backupTaskCanBeChosenDuringSnooze() {
        val s = RingSession(alarm()); s.start(0)
        s.snooze(0); s.switchToBackup()
        assertTrue(s.usingBackup); assertEquals(RingState.SNOOZED, s.state)
        s.completeCurrentTask(); assertEquals(RingState.DONE, s.state)
    }

    @Test fun allInOrderNeedsEveryTask() {
        val tasks = listOf(TaskSpec(TaskType.MATH, 3), TaskSpec(TaskType.SHAKE, 30), TaskSpec(TaskType.QR, 1))
        val s = RingSession(alarm(tasks = tasks)); s.start(0)
        assertEquals(TaskType.MATH, s.currentTask?.type); s.completeCurrentTask()
        assertEquals(TaskType.SHAKE, s.currentTask?.type); s.completeCurrentTask()
        assertEquals(RingState.RINGING, s.state)
        assertEquals(TaskType.QR, s.currentTask?.type); s.completeCurrentTask()
        assertEquals(RingState.DONE, s.state)
    }

    @Test fun randomOnePicksExactlyOneFromChosen() {
        val tasks = listOf(TaskSpec(TaskType.MATH, 3), TaskSpec(TaskType.SHAKE, 30), TaskSpec(TaskType.QR, 1))
        val seen = mutableSetOf<TaskType>()
        repeat(60) {
            val s = RingSession(alarm(tasks = tasks, mode = TaskMode.RANDOM_ONE), Random(it))
            assertEquals(1, s.plan.size)
            seen += s.plan.single().type
        }
        assertEquals(setOf(TaskType.MATH, TaskType.SHAKE, TaskType.QR), seen)
    }

    private val three = listOf(TaskSpec(TaskType.MATH, 3), TaskSpec(TaskType.SHAKE, 30), TaskSpec(TaskType.QR, 1))

    @Test fun pickModeWaitsForTheUserToChoose() {
        val s = RingSession(alarm(tasks = three, mode = TaskMode.PICK_ONE)); s.start(0)
        assertTrue(s.needsChoice)
        assertNull(s.currentTask, "belum ada tugas sebelum memilih")
        assertEquals(RingState.RINGING, s.state)
        s.completeCurrentTask()
        assertEquals(RingState.RINGING, s.state, "tidak bisa selesai sebelum memilih")
    }

    @Test fun pickModeUsesExactlyTheChosenTaskNotRandomNotFirst() {
        for ((i, t) in three.withIndex()) {
            repeat(10) { seed ->
                val s = RingSession(alarm(tasks = three, mode = TaskMode.PICK_ONE), Random(seed)); s.start(0)
                s.choose(i)
                assertFalse(s.needsChoice)
                assertEquals(t.type, s.currentTask?.type, "pilihan=$i seed=$seed")
                s.completeCurrentTask()
                assertEquals(RingState.DONE, s.state, "hanya tugas pilihan yang perlu dikerjakan")
            }
        }
    }

    @Test fun invalidOrRepeatedChoiceIsIgnored() {
        val s = RingSession(alarm(tasks = three, mode = TaskMode.PICK_ONE)); s.start(0)
        s.choose(-1); s.choose(3); s.choose(99)
        assertTrue(s.needsChoice)
        s.choose(1); s.choose(2)
        assertEquals(TaskType.SHAKE, s.currentTask?.type, "pilihan kedua diabaikan")
    }

    @Test fun userCanChangeTheirMindWithResetChoice() {
        val s = RingSession(alarm(tasks = three, mode = TaskMode.PICK_ONE)); s.start(0)
        s.choose(0); s.resetChoice()
        assertTrue(s.needsChoice); s.choose(2)
        assertEquals(TaskType.QR, s.currentTask?.type)
    }

    @Test fun choosingWorksDuringSnoozeToo() {
        val s = RingSession(alarm(tasks = three, mode = TaskMode.PICK_ONE)); s.start(0)
        s.snooze(0); assertTrue(s.needsChoice)
        s.choose(1); s.completeCurrentTask()
        assertEquals(RingState.DONE, s.state)
    }

    @Test fun backupBypassesTheChoice() {
        val s = RingSession(alarm(tasks = three, mode = TaskMode.PICK_ONE)); s.start(0)
        s.switchToBackup()
        assertFalse(s.needsChoice); assertEquals(TaskType.MATH, s.currentTask?.type)
        s.completeCurrentTask(); assertEquals(RingState.DONE, s.state)
    }

    @Test fun singleTaskNeverAsksForAChoice() {
        val s = RingSession(alarm(tasks = listOf(TaskSpec(TaskType.QR, 1)), mode = TaskMode.PICK_ONE)); s.start(0)
        assertFalse(s.needsChoice); assertEquals(TaskType.QR, s.currentTask?.type)
    }

    @Test fun otherModesNeverAskForAChoice() {
        for (m in listOf(TaskMode.RANDOM_ONE, TaskMode.ALL_IN_ORDER)) assertFalse(RingSession(alarm(tasks = three, mode = m)).needsChoice)
    }

    @Test fun backupTaskEndsRing() {
        val s = RingSession(alarm()); s.start(0)
        s.switchToBackup()
        assertEquals(TaskType.MATH, s.currentTask?.type)
        s.completeCurrentTask()
        assertEquals(RingState.DONE, s.state)
    }

    @Test fun escalationAfterTimeLimitOnlyCountsRinging() {
        val s = RingSession(alarm(limit = 5)); s.start(0)
        s.tick(4 * min); assertFalse(s.escalated)
        s.snooze(4 * min)
        s.tick(9 * min)             // jeda berakhir, belum dihitung
        assertEquals(RingState.RINGING, s.state); assertFalse(s.escalated)
        s.tick(10 * min); assertTrue(s.escalated)
    }

    @Test fun escalationOffOrNoLimit() {
        val a = RingSession(alarm(escalation = false)); a.start(0); a.tick(60 * min)
        assertFalse(a.escalated)
        val b = RingSession(alarm(limit = 0)); b.start(0); b.tick(60 * min)
        assertFalse(b.escalated)
    }

    @Test fun switchLockedWhileRinging() {
        val s = RingSession(alarm()); s.start(0)
        assertFalse(RingSession.canToggleSwitch(s, 1))
        assertTrue(RingSession.canToggleSwitch(s, 2))
        assertTrue(RingSession.canToggleSwitch(null, 1))
        s.snooze(0)
        assertFalse(RingSession.canToggleSwitch(s, 1))
        s.tick(5 * min); s.completeCurrentTask()
        assertTrue(RingSession.canToggleSwitch(s, 1))
    }

    @Test fun emptyTaskListFallsBackToBackup() {
        val s = RingSession(alarm(tasks = emptyList()))
        assertEquals(listOf(TaskType.MATH), s.plan.map { it.type })
    }
}

class ScheduleTest {
    private val monday = LocalDateTime.of(2026, 11, 30, 5, 0) // Senin
    @Test fun oneShotToday() {
        val a = Alarm(1, 6, 0)
        assertEquals(LocalDateTime.of(2026, 11, 30, 6, 0), Schedule.nextTrigger(a, monday))
    }
    @Test fun oneShotTomorrowIfPassed() {
        val a = Alarm(1, 4, 0)
        assertEquals(LocalDateTime.of(2026, 12, 1, 4, 0), Schedule.nextTrigger(a, monday))
    }
    @Test fun weekdaysOnly() {
        val a = Alarm(1, 6, 0, days = setOf(DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY))
        assertEquals(LocalDateTime.of(2026, 12, 2, 6, 0), Schedule.nextTrigger(a, monday))
        val after = LocalDateTime.of(2026, 12, 2, 6, 0)
        assertEquals(LocalDateTime.of(2026, 12, 4, 6, 0), Schedule.nextTrigger(a, after))
    }
    @Test fun sameWeekdayNextWeek() {
        val a = Alarm(1, 6, 0, days = setOf(DayOfWeek.MONDAY))
        assertEquals(LocalDateTime.of(2026, 12, 7, 6, 0), Schedule.nextTrigger(a, LocalDateTime.of(2026, 11, 30, 6, 0)))
    }
    @Test fun disabledReturnsNull() {
        assertNull(Schedule.nextTrigger(Alarm(1, 6, 0, enabled = false), monday))
    }
    @Test fun nextAmongPicksEarliest() {
        val a = Alarm(1, 9, 0); val b = Alarm(2, 6, 30)
        assertEquals(2L, Schedule.nextAmong(listOf(a, b), monday)?.first?.id)
    }
}

class MathTest {
    @Test fun answersMatchText() {
        repeat(200) { i ->
            val d = i % 3 + 1
            val p = MathChallenge.generate(d, Random(i))
            assertTrue(p.text.isNotBlank())
        }
        val p = MathChallenge.generate(1, Random(1))
        val (a, b) = p.text.split(" + ").map { it.toInt() }
        assertEquals(a + b, p.answer)
    }
}

class SleepMusicTest {
    private val min = 60_000L

    @Test fun recommendedVolumeIsSleepFriendly() {
        assertEquals(SleepMusic.Level.SLEEP, SleepMusic.level(SleepMusic.RECOMMENDED_VOLUME))
        assertTrue(SleepMusic.RECOMMENDED_VOLUME <= SleepMusic.SLEEP_FRIENDLY_MAX)
    }

    @Test fun levels() {
        assertEquals(SleepMusic.Level.MEDIUM, SleepMusic.level(0.5f))
        assertEquals(SleepMusic.Level.LOUD, SleepMusic.level(0.9f))
    }

    @Test fun clampKeepsVolumeAudibleButBounded() {
        assertEquals(SleepMusic.MIN_VOLUME, SleepMusic.clampVolume(0f))
        assertEquals(1f, SleepMusic.clampVolume(3f))
    }

    @Test fun noTimerMeansConstantVolume() {
        assertEquals(0.25f, SleepMusic.volumeAt(0.25f, 5 * 60 * min, 0))
        assertFalse(SleepMusic.isFinished(999 * min, 0))
    }

    @Test fun fullVolumeBeforeFadeThenFadesToZero() {
        val timer = 30 * min
        assertEquals(0.3f, SleepMusic.volumeAt(0.3f, 10 * min, timer))
        val mid = SleepMusic.volumeAt(0.3f, timer - 30_000, timer)
        assertTrue(mid > 0f && mid < 0.3f, "mid=$mid")
        assertEquals(0.15f, mid, 0.001f)
        assertEquals(0f, SleepMusic.volumeAt(0.3f, timer, timer))
        assertTrue(SleepMusic.isFinished(timer, timer))
    }

    @Test fun fadeIsMonotonicallyDecreasing() {
        val timer = 15 * min
        var prev = Float.MAX_VALUE
        var t = timer - SleepMusic.FADE_MS
        while (t <= timer) { val v = SleepMusic.volumeAt(0.25f, t, timer); assertTrue(v <= prev); prev = v; t += 5_000 }
    }

    @Test fun shortTimerStillFades() {
        val timer = 20_000L
        val v = SleepMusic.volumeAt(0.25f, 10_000, timer)
        assertEquals(0.125f, v, 0.001f)
    }

    @Test fun playlistWrapsAndHandlesEmpty() {
        assertEquals(1, SleepMusic.nextIndex(0, 3))
        assertEquals(0, SleepMusic.nextIndex(2, 3))
        assertEquals(-1, SleepMusic.nextIndex(0, 0))
    }
}

class SleepWeatherTest {
    @Test fun randomNeverRepeatsCurrent() {
        repeat(300) { seed ->
            val cur = WeatherType.values()[seed % WeatherType.values().size]
            assertNotEquals(cur, SleepWeather.pickRandom(Random(seed), cur))
        }
    }

    @Test fun randomCoversEveryType() {
        val seen = (0 until 400).map { SleepWeather.pickRandom(Random(it), null) }.toSet()
        assertEquals(WeatherType.values().toSet(), seen)
    }

    @Test fun resolveByMode() {
        assertNull(SleepWeather.resolve(WeatherMode.OFF, WeatherType.RAIN, Random(1)))
        assertEquals(WeatherType.SNOW, SleepWeather.resolve(WeatherMode.PICK, WeatherType.SNOW, Random(1)))
        assertNotNull(SleepWeather.resolve(WeatherMode.RANDOM, WeatherType.SNOW, Random(1)))
    }

    @Test fun rerollOnlyInRandomModeWhenAllowed() {
        val due = SleepWeather.REROLL_MS
        assertTrue(SleepWeather.rerollDue(WeatherMode.RANDOM, true, due))
        assertFalse(SleepWeather.rerollDue(WeatherMode.RANDOM, true, due - 1))
        assertFalse(SleepWeather.rerollDue(WeatherMode.RANDOM, false, due * 3))
        assertFalse(SleepWeather.rerollDue(WeatherMode.PICK, true, due * 3))
        assertFalse(SleepWeather.rerollDue(WeatherMode.OFF, true, due * 3))
    }

    @Test fun crossfadeGoesDownThenUp() {
        assertEquals(1f, SleepWeather.crossfadeGain(0f))
        assertEquals(0.5f, SleepWeather.crossfadeGain(0.5f), 0.001f)
        assertEquals(0f, SleepWeather.crossfadeGain(1f), 0.001f)
        assertEquals(0.5f, SleepWeather.crossfadeGain(1.5f), 0.001f)
        assertEquals(1f, SleepWeather.crossfadeGain(2f))
    }

    @Test fun weatherDefaultIsQuieterThanMusicDefaultCeiling() {
        assertTrue(SleepWeather.RECOMMENDED_VOLUME <= 0.5f)
        assertEquals(SleepMusic.Level.SLEEP, SleepWeather.volumeLabel(SleepWeather.RECOMMENDED_VOLUME))
    }
}

class QrCardTest {
    @Test fun generatedIdsHaveTheRightShapeAndNoAmbiguousCharacters() {
        val r = Random(7)
        repeat(500) {
            val id = QrCodeId.generate(r)
            assertEquals(QrCodeId.LENGTH, id.length)
            assertTrue(id.none { it in "IO01" }, "karakter membingungkan di $id")
            assertEquals(id, QrCodeId.idOf(QrCodeId.value(id)))
        }
    }

    @Test fun idsAreUniqueAndAvoidExistingValues() {
        val r = Random(1)
        val seen = HashSet<String>()
        repeat(2000) { assertTrue(seen.add(QrCodeId.generate(r, seen.map { QrCodeId.value(it) }.toSet()))) }
        assertEquals(2000, seen.size)
    }

    @Test fun idOfRejectsForeignOrMalformedValues() {
        assertNull(QrCodeId.idOf("https://example.com"))
        assertNull(QrCodeId.idOf("pastibangun:v1:short"))
        assertNull(QrCodeId.idOf("pastibangun:v1:AB3DK9QRX"))
        assertNull(QrCodeId.idOf("pastibangun:v1:ab3dk9qr"))
        assertNull(QrCodeId.idOf("pastibangun:v1:AB0DK9QR"))       // 0 tidak ada di alfabet
        assertEquals("AB3DK9QR", QrCodeId.idOf("pastibangun:v1:AB3DK9QR"))
    }

    @Test fun labelIsReadable() = assertEquals("PB-AB3D-K9QR", QrCodeId.label("AB3DK9QR"))

    @Test fun cardSizesMatchTheStandardIdCard() {
        assertEquals(85.6f, CardSpec.widthMm(CardShape.LANDSCAPE)); assertEquals(54f, CardSpec.heightMm(CardShape.LANDSCAPE))
        assertEquals(54f, CardSpec.widthMm(CardShape.BADGE)); assertEquals(85.6f, CardSpec.heightMm(CardShape.BADGE))
        assertEquals(1027, CardSpec.widthPx(CardShape.LANDSCAPE)); assertEquals(648, CardSpec.heightPx(CardShape.LANDSCAPE))
        assertEquals(648, CardSpec.widthPx(CardShape.BADGE)); assertEquals(1027, CardSpec.heightPx(CardShape.BADGE))
        assertEquals(1368, CardSpec.heightPx(CardShape.TWO_SIDED))
    }

    @Test fun printMathConvertsMillimetresToPdfPoints() {
        assertEquals(72f, CardSpec.mmToPoints(25.4f), 0.001f)
        // kartu 85,6 mm harus 242,6 titik
        assertEquals(242.6f, CardSpec.mmToPoints(85.6f), 0.1f)
    }

    @Test fun everyShapeFitsOnA4WithMargins() {
        val a4w = CardSpec.mmToPoints(210f); val a4h = CardSpec.mmToPoints(297f)
        for (s in CardShape.values()) {
            val (x, y) = CardSpec.placement(a4w, s)
            assertTrue(x >= CardSpec.mmToPoints(10f), "margin kiri $s")
            assertTrue(x + CardSpec.mmToPoints(CardSpec.widthMm(s)) <= a4w - CardSpec.mmToPoints(10f), "margin kanan $s")
            assertTrue(y + CardSpec.mmToPoints(CardSpec.heightMm(s)) <= a4h - CardSpec.mmToPoints(10f), "margin bawah $s")
        }
    }

    @Test fun fileNameIsSafeAndStable() {
        assertEquals("kartu-qr-kamar-mandi-pb-ab3d-k9qr.png", CardSpec.fileName("Kamar mandi", "AB3DK9QR"))
        assertEquals("kartu-qr-kartu-pb-ab3d-k9qr.png", CardSpec.fileName("???", "AB3DK9QR"))
        assertEquals("kartu-qr-teras-belakang-2-pb-ab3d-k9qr.png", CardSpec.fileName("Teras Belakang #2/!", "AB3DK9QR"))
    }

    @Test fun nameIsTrimmedAndLimited() {
        assertEquals("Dapur", CardSpec.cleanName("  Dapur  "))
        assertEquals(CardSpec.MAX_NAME, CardSpec.cleanName("x".repeat(60)).length)
    }

    private fun tinyPng(): ByteArray {
        val img = java.awt.image.BufferedImage(3, 2, java.awt.image.BufferedImage.TYPE_INT_RGB)
        img.setRGB(1, 1, 0xFF8800)
        return java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(img, "png", it) }.toByteArray()
    }

    @Test fun physicalSizeChunkIsInsertedAndThePngStaysValid() {
        val src = tinyPng(); assertTrue(PngMeta.isPng(src)); assertFalse(PngMeta.hasPhys(src), "PNG awal belum punya penanda ukuran")
        val out = PngMeta.insertPhys(src, 12000)
        assertEquals(src.size + 21, out.size)
        assertTrue(PngMeta.hasPhys(out))
        val back = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(out))
        assertEquals(3, back.width); assertEquals(2, back.height); assertEquals(0xFF8800, back.getRGB(1, 1) and 0xFFFFFF, "piksel tidak berubah")
        // PNG masih diawali tanda tangan dan IHDR tetap pertama
        assertEquals("IHDR", String(out, 12, 4)); assertEquals("pHYs", String(out, 33 + 4, 4))
    }

    @Test fun insertingTwiceDoesNotDuplicate() {
        val once = PngMeta.insertPhys(tinyPng(), 12000)
        assertContentEquals(once, PngMeta.insertPhys(once, 12000))
    }

    @Test fun rejectsNonPng() { assertFailsWith<IllegalArgumentException> { PngMeta.insertPhys(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9), 12000) } }
}

class SleepGuardTest {
    @Test fun stopsWhenLowAndOnBattery() {
        assertTrue(SleepGuard.shouldStop(20, charging = false))
        assertTrue(SleepGuard.shouldStop(19, charging = false))
        assertTrue(SleepGuard.shouldStop(1, charging = false))
        assertTrue(SleepGuard.shouldStop(0, charging = false))
    }

    @Test fun keepsPlayingAboveTheThreshold() {
        assertFalse(SleepGuard.shouldStop(21, charging = false))
        assertFalse(SleepGuard.shouldStop(80, charging = false))
        assertFalse(SleepGuard.shouldStop(100, charging = false))
    }

    @Test fun neverStopsWhileCharging() {
        for (p in listOf(0, 5, 20, 50)) assertFalse(SleepGuard.shouldStop(p, charging = true), "dicas pada $p%")
    }

    @Test fun unknownLevelNeverStopsAnything() {
        assertFalse(SleepGuard.shouldStop(-1, charging = false))
        assertEquals(-1, SleepGuard.percent(-1, 100)); assertEquals(-1, SleepGuard.percent(50, 0))
    }

    @Test fun percentIsComputedFromLevelAndScale() {
        assertEquals(18, SleepGuard.percent(18, 100)); assertEquals(50, SleepGuard.percent(1, 2)); assertEquals(100, SleepGuard.percent(300, 100))
    }

    @Test fun messagesNameThePercentAndTheReason() {
        assertTrue(SleepGuard.stoppedMessage(18).contains("18%")); assertTrue(SleepGuard.stoppedMessage(18).contains("alarm tetap berbunyi"))
        assertTrue(SleepGuard.blockedMessage(15).contains("tidak dinyalakan")); assertTrue(SleepGuard.blockedMessage(15).contains("15%"))
    }

    @Test fun thresholdIsTwentyPercent() = assertEquals(20, SleepGuard.LOW_BATTERY_PERCENT)

    @Test fun backgroundTimerIsSlowExceptDuringCrossfade() {
        assertEquals(1_000L, SleepMusic.tickIntervalMs(crossfading = false))
        assertEquals(250L, SleepMusic.tickIntervalMs(crossfading = true))
        assertTrue(SleepMusic.TICK_SLOW_MS >= 4 * SleepMusic.TICK_FAST_MS, "dulu 4 kali per detik, sekarang paling sering 1 kali")
    }

    @Test fun fadeStaysSmoothEnoughAtOneSecondSteps() {
        // memudar 60 dtk dengan langkah 1 dtk: tiap langkah hanya mengubah volume ~1,7% dari volume dasar
        val base = 0.25f; var prev = SleepMusic.volumeAt(base, 0, 60_000)
        var maxStep = 0f
        for (t in 1_000..60_000 step 1_000) { val v = SleepMusic.volumeAt(base, t.toLong(), 60_000); maxStep = maxOf(maxStep, prev - v); prev = v }
        assertTrue(maxStep <= base * 0.02f, "langkah terbesar $maxStep")
    }
}

