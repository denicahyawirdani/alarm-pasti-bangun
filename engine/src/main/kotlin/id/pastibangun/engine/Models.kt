package id.pastibangun.engine

import java.time.DayOfWeek

enum class TaskType { MATH, SHAKE, QR, STEPS }

/** RANDOM_ONE: satu tugas dipilih acak. PICK_ONE: pengguna memilih satu tugas sendiri saat Dering muncul. ALL_IN_ORDER: semua berurutan. */
enum class TaskMode { RANDOM_ONE, PICK_ONE, ALL_IN_ORDER }

/** Satu Tugas Bangun. [amount] = jumlah soal / goyangan / langkah; [difficulty] 1..3 untuk matematika. */
data class TaskSpec(val type: TaskType, val amount: Int, val difficulty: Int = 1)

data class SnoozeRules(
    val durationMinutes: Int = 5,
    val maxCount: Int = 3,
    val requiresEffort: Boolean = false,
)

data class Alarm(
    val id: Long,
    val hour: Int,
    val minute: Int,
    /** Hari aktif. Kosong = sekali jalan pada kemunculan jam berikutnya. */
    val days: Set<DayOfWeek> = emptySet(),
    val label: String = "",
    val enabled: Boolean = true,
    val toneId: String = "sirene",
    val vibrate: Boolean = true,
    val flash: Boolean = true,
    val snooze: SnoozeRules = SnoozeRules(),
    val tasks: List<TaskSpec> = listOf(TaskSpec(TaskType.MATH, 3, 2)),
    val taskMode: TaskMode = TaskMode.RANDOM_ONE,
    /** Tugas Cadangan: selalu berbasis layar (soal matematika). */
    val backupTask: TaskSpec = TaskSpec(TaskType.MATH, 10, 2),
    /** Batas Waktu Tugas Bangun dalam menit; 0 = tanpa batas. */
    val taskTimeLimitMinutes: Int = 5,
    val escalation: Boolean = true,
)
