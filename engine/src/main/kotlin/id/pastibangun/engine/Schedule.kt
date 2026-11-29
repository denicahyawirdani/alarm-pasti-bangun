package id.pastibangun.engine

import java.time.LocalDateTime

object Schedule {
    /** Waktu Dering berikutnya setelah [now], atau null kalau Alarm tidak aktif. */
    fun nextTrigger(alarm: Alarm, now: LocalDateTime): LocalDateTime? {
        if (!alarm.enabled) return null
        for (offset in 0L..7L) {
            val date = now.toLocalDate().plusDays(offset)
            val candidate = date.atTime(alarm.hour, alarm.minute)
            if (!candidate.isAfter(now)) continue
            if (alarm.days.isEmpty() || date.dayOfWeek in alarm.days) return candidate
        }
        return null
    }

    fun nextAmong(alarms: List<Alarm>, now: LocalDateTime): Pair<Alarm, LocalDateTime>? =
        alarms.mapNotNull { a -> nextTrigger(a, now)?.let { a to it } }.minByOrNull { it.second }
}
