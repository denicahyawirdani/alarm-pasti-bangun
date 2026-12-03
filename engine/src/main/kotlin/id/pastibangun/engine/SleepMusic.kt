package id.pastibangun.engine

/** Aturan musik pengantar tidur: volume disarankan, timer, dan memudar sebelum berhenti. Tanpa dependensi Android. */
object SleepMusic {
    /** Volume pemutar (bukan volume HP) yang disarankan untuk tidur. */
    const val RECOMMENDED_VOLUME = 0.25f
    const val MIN_VOLUME = 0.05f
    /** Di atas ini tidak lagi disarankan untuk tidur. */
    const val SLEEP_FRIENDLY_MAX = 0.40f
    const val FADE_MS = 60_000L

    /** Pengatur waktu layanan suara tidur: pelan (1 dtk) biasanya, cepat (250 ms) hanya saat transisi cuaca agar mulus. */
    const val TICK_SLOW_MS = 1_000L
    const val TICK_FAST_MS = 250L
    fun tickIntervalMs(crossfading: Boolean) = if (crossfading) TICK_FAST_MS else TICK_SLOW_MS

    /** Pilihan timer dalam menit; 0 = tanpa batas (sampai Alarm berbunyi atau dihentikan). */
    val TIMER_OPTIONS_MIN = listOf(15, 30, 60, 90, 0)
    const val DEFAULT_TIMER_MIN = 30

    fun clampVolume(v: Float) = v.coerceIn(MIN_VOLUME, 1f)

    /** Volume saat [elapsedMs] sejak mulai. Memudar linear selama [fadeMs] terakhir sebelum [timerMs]; timerMs 0 = tanpa timer. */
    fun volumeAt(base: Float, elapsedMs: Long, timerMs: Long, fadeMs: Long = FADE_MS): Float {
        val b = clampVolume(base)
        if (timerMs <= 0) return b
        if (elapsedMs >= timerMs) return 0f
        val fadeStart = (timerMs - fadeMs).coerceAtLeast(0)
        if (elapsedMs <= fadeStart) return b
        val left = (timerMs - elapsedMs).toFloat() / (timerMs - fadeStart).toFloat()
        return b * left
    }

    fun isFinished(elapsedMs: Long, timerMs: Long) = timerMs > 0 && elapsedMs >= timerMs

    fun nextIndex(current: Int, size: Int): Int = if (size <= 0) -1 else (current + 1) % size

    enum class Level { SLEEP, MEDIUM, LOUD }

    fun level(v: Float): Level = when {
        v <= SLEEP_FRIENDLY_MAX -> Level.SLEEP
        v <= 0.65f -> Level.MEDIUM
        else -> Level.LOUD
    }
}
