package id.pastibangun.engine

import kotlin.random.Random

enum class WeatherType { RAIN, STORM, WIND, SNOW, CRICKETS }

/** MATI: tidak ada cuaca. PILIH: jenis yang dipilih pengguna. ACAK: dipilih acak, dan berganti berkala bila diizinkan. */
enum class WeatherMode { OFF, PICK, RANDOM }

object SleepWeather {
    /** Cuaca lebih pelan dari musik supaya tidak menutupinya. */
    const val RECOMMENDED_VOLUME = 0.35f
    const val REROLL_MS = 20 * 60_000L
    const val CROSSFADE_MS = 2_000L

    /** Jenis acak; tidak pernah sama dengan [current] selama ada pilihan lain. */
    fun pickRandom(random: Random, current: WeatherType?): WeatherType {
        val all = WeatherType.values().filter { it != current }
        return all[random.nextInt(all.size)]
    }

    /** Jenis yang berlaku untuk satu sesi. */
    fun resolve(mode: WeatherMode, picked: WeatherType, random: Random): WeatherType? = when (mode) {
        WeatherMode.OFF -> null
        WeatherMode.PICK -> picked
        WeatherMode.RANDOM -> pickRandom(random, null)
    }

    fun rerollDue(mode: WeatherMode, reroll: Boolean, elapsedSinceRollMs: Long): Boolean =
        mode == WeatherMode.RANDOM && reroll && elapsedSinceRollMs >= REROLL_MS

    /** Pengali volume saat berganti cuaca: turun ke 0 selama [fadeMs], lalu naik lagi. progress 0..2 (0..1 turun, 1..2 naik). */
    fun crossfadeGain(progress: Float): Float = when {
        progress <= 0f -> 1f
        progress < 1f -> 1f - progress
        progress < 2f -> progress - 1f
        else -> 1f
    }

    fun volumeLabel(v: Float): SleepMusic.Level = SleepMusic.level(v)
}
