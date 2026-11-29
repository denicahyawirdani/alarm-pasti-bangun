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

    @Test fun fixedOneUsesFirst() {
        val tasks = listOf(TaskSpec(TaskType.SHAKE, 30), TaskSpec(TaskType.QR, 1))
        val s = RingSession(alarm(tasks = tasks, mode = TaskMode.FIXED_ONE))
        assertEquals(listOf(TaskType.SHAKE), s.plan.map { it.type })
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
