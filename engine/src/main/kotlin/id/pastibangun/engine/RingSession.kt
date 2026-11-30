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
    /** Semua tugas yang tersedia untuk Alarm ini. */
    val allTasks: List<TaskSpec> = alarm.tasks.ifEmpty { listOf(alarm.backupTask) }

    /** Tugas Bangun yang harus diselesaikan pada Dering ini, berurutan. Pada mode PICK_ONE berisi semua pilihan sampai pengguna memilih. */
    var plan: List<TaskSpec> = planTasks(alarm, random)
        private set

    /** Indeks (di [allTasks]) tugas yang dipilih pengguna pada mode PICK_ONE; null bila belum memilih. */
    var choice: Int? = null
        private set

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

    /** Pengguna masih harus memilih salah satu tugas (mode PICK_ONE). Tugas Cadangan melewati pilihan ini. */
    val needsChoice: Boolean
        get() = alarm.taskMode == TaskMode.PICK_ONE && allTasks.size > 1 && choice == null && !usingBackup && state != RingState.DONE

    val currentTask: TaskSpec? get() = when {
        state == RingState.DONE -> null
        usingBackup -> alarm.backupTask
        needsChoice -> null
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
    /** Pilih satu tugas (mode PICK_ONE). Boleh juga saat Jeda. Pilihan di luar jangkauan atau kedua kalinya diabaikan. */
    fun choose(index: Int) {
        if (!needsChoice || index !in allTasks.indices) return
        choice = index; plan = listOf(allTasks[index]); taskIndex = 0
    }

    /** Batalkan pilihan supaya bisa memilih tugas lain. */
    fun resetChoice() {
        if (alarm.taskMode != TaskMode.PICK_ONE || allTasks.size <= 1 || choice == null || usingBackup || state == RingState.DONE) return
        choice = null; plan = allTasks; taskIndex = 0
    }

    fun completeCurrentTask() {
        // Tugas tetap bisa dikerjakan saat Jeda: menyelesaikannya mematikan Dering tanpa menunggu Jeda habis.
        if (state == RingState.DONE || needsChoice) return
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
                TaskMode.PICK_ONE -> if (tasks.size == 1) tasks else tasks   // semua jadi pilihan; satu tugas tak perlu memilih
                TaskMode.ALL_IN_ORDER -> tasks
            }
        }
    }
}
