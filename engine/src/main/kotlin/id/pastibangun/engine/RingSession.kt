package id.pastibangun.engine

import kotlin.random.Random

enum class RingState { RINGING, SNOOZED, DONE }

sealed interface SnoozeResult {
    data object Started : SnoozeResult
    data object NeedsEffort : SnoozeResult
    data object NoneLeft : SnoozeResult
    data object NotRinging : SnoozeResult
}

/**
 * Mesin Dering: aturan inti tanpa dependensi Android.
 * Waktu dipasok dari luar dalam milidetik (monotonik) lewat [start], [tick], dan [snooze].
 */
class RingSession(
    val alarm: Alarm,
    random: Random = Random.Default,
) {
    /** Tugas Bangun yang harus diselesaikan pada Dering ini, berurutan. */
    val plan: List<TaskSpec> = planTasks(alarm, random)

    var state: RingState = RingState.RINGING
        private set
    var snoozesUsed: Int = 0
        private set
    var taskIndex: Int = 0
        private set
    var usingBackup: Boolean = false
        private set
    var snoozeUntilMs: Long = 0
        private set

    private var ringingElapsedMs: Long = 0
    private var lastTickMs: Long = -1

    val snoozesLeft: Int get() = (alarm.snooze.maxCount - snoozesUsed).coerceAtLeast(0)

    val currentTask: TaskSpec? get() = when {
        state == RingState.DONE -> null
        usingBackup -> alarm.backupTask
        else -> plan.getOrNull(taskIndex)
    }

    /** True bila Batas Waktu lewat dan Eskalasi menyala. */
    val escalated: Boolean
        get() = alarm.escalation && alarm.taskTimeLimitMinutes > 0 &&
            ringingElapsedMs >= alarm.taskTimeLimitMinutes * 60_000L

    fun start(nowMs: Long) {
        lastTickMs = nowMs
    }

    fun tick(nowMs: Long) {
        if (lastTickMs < 0) lastTickMs = nowMs
        val delta = (nowMs - lastTickMs).coerceAtLeast(0)
        lastTickMs = nowMs
        when (state) {
            RingState.RINGING -> ringingElapsedMs += delta
            RingState.SNOOZED -> if (nowMs >= snoozeUntilMs) state = RingState.RINGING
            RingState.DONE -> Unit
        }
    }

    /** [effortDone] = pengguna sudah menyelesaikan effort kecil bila Jeda mewajibkannya. */
    fun snooze(nowMs: Long, effortDone: Boolean = false): SnoozeResult {
        if (state != RingState.RINGING) return SnoozeResult.NotRinging
        if (snoozesLeft <= 0) return SnoozeResult.NoneLeft
        if (alarm.snooze.requiresEffort && !effortDone) return SnoozeResult.NeedsEffort
        snoozesUsed++
        state = RingState.SNOOZED
        snoozeUntilMs = nowMs + alarm.snooze.durationMinutes * 60_000L
        lastTickMs = nowMs
        return SnoozeResult.Started
    }

    /** Tugas yang sedang aktif selesai. Dering Mati setelah tugas terakhir. */
    fun completeCurrentTask() {
        // Tugas tetap bisa dikerjakan saat Jeda: menyelesaikannya mematikan Dering tanpa menunggu Jeda habis.
        if (state == RingState.DONE) return
        if (usingBackup) { state = RingState.DONE; return }
        taskIndex++
        if (taskIndex >= plan.size) state = RingState.DONE
    }

    /** Pengguna beralih ke Tugas Cadangan karena tugas utama mustahil dikerjakan. */
    fun switchToBackup() {
        if (state != RingState.DONE) usingBackup = true
    }

    /** Saklar Alarm hanya boleh disentuh kalau tidak ada Dering aktif untuk Alarm itu. */
    companion object {
        fun canToggleSwitch(active: RingSession?, alarmId: Long): Boolean =
            active == null || active.alarm.id != alarmId || active.state == RingState.DONE

        fun planTasks(alarm: Alarm, random: Random): List<TaskSpec> {
            val tasks = alarm.tasks.ifEmpty { listOf(alarm.backupTask) }
            return when (alarm.taskMode) {
                TaskMode.RANDOM_ONE -> listOf(tasks[random.nextInt(tasks.size)])
                TaskMode.FIXED_ONE -> listOf(tasks[alarm.fixedIndex.coerceIn(0, tasks.size - 1)])
                TaskMode.ALL_IN_ORDER -> tasks
            }
        }
    }
}
