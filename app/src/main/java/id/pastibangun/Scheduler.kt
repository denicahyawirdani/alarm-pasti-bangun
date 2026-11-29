package id.pastibangun

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import id.pastibangun.engine.Schedule
import java.time.LocalDateTime
import java.time.ZoneId

object Scheduler {
    private const val REQ_ALARM = 1
    private const val REQ_BATTERY = 2
    const val EXTRA_ALARM_ID = "alarm_id"

    private fun mutable() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    /** Jadwalkan hanya Alarm berikutnya; dipanggil ulang setiap ada perubahan, Dering, atau reboot. */
    fun reschedule(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val alarmPi = PendingIntent.getBroadcast(c, REQ_ALARM, Intent(c, AlarmReceiver::class.java), mutable())
        val batPi = PendingIntent.getBroadcast(c, REQ_BATTERY, Intent(c, BatteryReminderReceiver::class.java), mutable())
        am.cancel(alarmPi); am.cancel(batPi)

        val now = LocalDateTime.now()
        val next = Schedule.nextAmong(Store.alarms(c), now) ?: return
        val (alarm, at) = next
        val zone = ZoneId.systemDefault()
        val atMs = at.atZone(zone).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            c, REQ_ALARM, Intent(c, AlarmReceiver::class.java).putExtra(EXTRA_ALARM_ID, alarm.id), mutable()
        )
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(atMs, show), pi)
        }

        // Pengingat baterai: 30 menit sebelum jam tidur (= Alarm berikutnya dikurangi durasi tidur).
        val remindMs = atMs - (Store.sleepHours(c) * 60L + 30L) * 60_000L
        if (remindMs > System.currentTimeMillis() && (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, remindMs, batPi)
        }
    }

    fun channel(c: Context, id: String, name: String, importance: Int) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(id) == null) {
            nm.createNotificationChannel(NotificationChannel(id, name, importance).apply { setSound(null, null) })
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra(Scheduler.EXTRA_ALARM_ID, -1)
        val alarm = Store.get(c, id) ?: run { Scheduler.reschedule(c); return }
        // Alarm sekali jalan dinonaktifkan setelah berbunyi.
        if (alarm.days.isEmpty()) Store.upsert(c, alarm.copy(enabled = false))
        ContextCompat.startForegroundService(c, RingService.startIntent(c, id, test = false))
        Scheduler.reschedule(c)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Scheduler.reschedule(c)
        val active = Store.activeRing(c)
        if (active >= 0 && !Store.isTestRing(c)) {
            runCatching { ContextCompat.startForegroundService(c, RingService.startIntent(c, active, test = false)) }
        }
    }
}

class BatteryReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val st = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = st?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = st?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = st?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0) level * 100 / scale else 100
        if (charging || pct >= 30) return
        Scheduler.channel(c, "battery", "Pengingat baterai", NotificationManager.IMPORTANCE_DEFAULT)
        val n = NotificationCompat.Builder(c, "battery")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Baterai $pct%")
            .setContentText("Colok charger sekarang supaya Alarm besok pasti berbunyi.")
            .setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java).notify(7, n)
    }
}
