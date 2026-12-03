package id.pastibangun.engine

/**
 * Pelindung alarm: suara tidur yang menyala semalaman tidak boleh menghabiskan baterai sampai HP mati sebelum alarm berbunyi.
 * Suara tidur dihentikan (atau tidak dinyalakan) bila baterai sudah rendah dan HP tidak sedang dicas.
 */
object SleepGuard {
    const val LOW_BATTERY_PERCENT = 20

    /** [percent] = -1 bila level tidak diketahui (tidak pernah memicu henti). */
    fun shouldStop(percent: Int, charging: Boolean): Boolean = !charging && percent in 0..LOW_BATTERY_PERCENT

    /** Persen dari level dan skala baterai Android; -1 bila tidak valid. */
    fun percent(level: Int, scale: Int): Int = if (level < 0 || scale <= 0) -1 else (level * 100 / scale).coerceIn(0, 100)

    fun stoppedMessage(percent: Int) = "Suara tidur dihentikan karena baterai tinggal $percent%, supaya alarm tetap berbunyi."
    fun blockedMessage(percent: Int) = "Suara tidur tidak dinyalakan karena baterai tinggal $percent%, supaya alarm tetap berbunyi."
}
