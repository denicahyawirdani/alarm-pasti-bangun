package id.pastibangun

import android.content.Context
import id.pastibangun.engine.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek

data class QrCode(val name: String, val value: String)

object Store {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("pb", Context.MODE_PRIVATE)

    /** Pendengar perubahan pengaturan, supaya layanan latar tidak perlu membaca pengaturan berulang-ulang. */
    fun registerListener(c: Context, l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) = prefs(c).registerOnSharedPreferenceChangeListener(l)
    fun unregisterListener(c: Context, l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) = prefs(c).unregisterOnSharedPreferenceChangeListener(l)

    // ---- Alarm ----
    fun alarms(c: Context): List<Alarm> {
        val raw = prefs(c).getString("alarms", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { alarmFromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun saveAlarms(c: Context, list: List<Alarm>) {
        val arr = JSONArray(); list.forEach { arr.put(alarmToJson(it)) }
        prefs(c).edit().putString("alarms", arr.toString()).apply()
    }

    fun upsert(c: Context, a: Alarm) {
        val l = alarms(c).toMutableList()
        val i = l.indexOfFirst { it.id == a.id }
        if (i >= 0) l[i] = a else l.add(a)
        saveAlarms(c, l)
    }

    fun delete(c: Context, id: Long) = saveAlarms(c, alarms(c).filter { it.id != id })
    fun get(c: Context, id: Long) = alarms(c).firstOrNull { it.id == id }
    fun newId(): Long = System.currentTimeMillis()

    // ---- Kode QR terdaftar ----
    fun qrCodes(c: Context): List<QrCode> {
        val raw = prefs(c).getString("qr", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { val o = arr.getJSONObject(it); QrCode(o.getString("n"), o.getString("v")) }
        }.getOrDefault(emptyList())
    }

    fun saveQr(c: Context, l: List<QrCode>) {
        val arr = JSONArray(); l.forEach { arr.put(JSONObject().put("n", it.name).put("v", it.value)) }
        prefs(c).edit().putString("qr", arr.toString()).apply()
    }

    // ---- Pengaturan global ----
    fun sleepHours(c: Context) = prefs(c).getInt("sleepHours", 8)
    fun setSleepHours(c: Context, h: Int) = prefs(c).edit().putInt("sleepHours", h).apply()

    // ---- Musik tidur ----
    data class UserTrack(val name: String, val uri: String)
    fun musicVolume(c: Context) = prefs(c).getFloat("musicVol", id.pastibangun.engine.SleepMusic.RECOMMENDED_VOLUME)
    fun setMusicVolume(c: Context, v: Float) = prefs(c).edit().putFloat("musicVol", v).apply()
    fun musicTimerMin(c: Context) = prefs(c).getInt("musicTimer", id.pastibangun.engine.SleepMusic.DEFAULT_TIMER_MIN)
    fun setMusicTimerMin(c: Context, m: Int) = prefs(c).edit().putInt("musicTimer", m).apply()
    /** Id lagu terpilih: id bawaan atau "u:<uri>" untuk lagu sendiri. Kosong berarti belum memilih (semua bawaan). */
    fun musicSelected(c: Context): Set<String> =
        prefs(c).getStringSet("musicSel", null) ?: LofiSynth.tracks.map { it.id }.toSet()
    fun setMusicSelected(c: Context, s: Set<String>) = prefs(c).edit().putStringSet("musicSel", s).apply()
    fun userTracks(c: Context): List<UserTrack> {
        val raw = prefs(c).getString("musicUser", null) ?: return emptyList()
        return runCatching {
            val a = JSONArray(raw); (0 until a.length()).map { val o = a.getJSONObject(it); UserTrack(o.getString("n"), o.getString("u")) }
        }.getOrDefault(emptyList())
    }
    fun saveUserTracks(c: Context, l: List<UserTrack>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("n", it.name).put("u", it.uri)) }
        prefs(c).edit().putString("musicUser", a.toString()).apply()
    }

    // ---- Cuaca tidur ----
    fun sleepMusicOn(c: Context) = prefs(c).getBoolean("sleepMusicOn", true)
    fun setSleepMusicOn(c: Context, v: Boolean) = prefs(c).edit().putBoolean("sleepMusicOn", v).apply()
    fun weatherMode(c: Context) = runCatching { id.pastibangun.engine.WeatherMode.valueOf(prefs(c).getString("wMode", "OFF")!!) }.getOrDefault(id.pastibangun.engine.WeatherMode.OFF)
    fun setWeatherMode(c: Context, m: id.pastibangun.engine.WeatherMode) = prefs(c).edit().putString("wMode", m.name).apply()
    fun weatherType(c: Context) = runCatching { id.pastibangun.engine.WeatherType.valueOf(prefs(c).getString("wType", "RAIN")!!) }.getOrDefault(id.pastibangun.engine.WeatherType.RAIN)
    fun setWeatherType(c: Context, t: id.pastibangun.engine.WeatherType) = prefs(c).edit().putString("wType", t.name).apply()
    fun weatherVolume(c: Context) = prefs(c).getFloat("wVol", id.pastibangun.engine.SleepWeather.RECOMMENDED_VOLUME)
    fun setWeatherVolume(c: Context, v: Float) = prefs(c).edit().putFloat("wVol", v).apply()
    fun weatherReroll(c: Context) = prefs(c).getBoolean("wReroll", true)
    fun setWeatherReroll(c: Context, v: Boolean) = prefs(c).edit().putBoolean("wReroll", v).apply()

    // ---- Dering yang sedang aktif (bertahan saat proses dimatikan) ----
    fun activeRing(c: Context): Long = prefs(c).getLong("activeRing", -1)
    fun isTestRing(c: Context) = prefs(c).getBoolean("activeTest", false)
    fun setActiveRing(c: Context, id: Long, test: Boolean) =
        prefs(c).edit().putLong("activeRing", id).putBoolean("activeTest", test).apply()

    // ---- JSON ----
    private fun alarmToJson(a: Alarm) = JSONObject()
        .put("id", a.id).put("h", a.hour).put("m", a.minute)
        .put("days", JSONArray(a.days.map { it.value }))
        .put("label", a.label).put("on", a.enabled).put("tone", a.toneId)
        .put("vib", a.vibrate).put("flash", a.flash)
        .put("sn", JSONObject().put("d", a.snooze.durationMinutes).put("max", a.snooze.maxCount).put("fx", a.snooze.requiresEffort))
        .put("tasks", JSONArray(a.tasks.map { taskToJson(it) }))
        .put("mode", a.taskMode.name).put("backup", taskToJson(a.backupTask))
        .put("limit", a.taskTimeLimitMinutes).put("esc", a.escalation)

    /** "FIXED_ONE" dari versi lama kini berarti PICK_ONE (pilih sendiri saat Dering). */
    private fun parseMode(v: String) = when (v) {
        "FIXED_ONE" -> TaskMode.PICK_ONE
        else -> runCatching { TaskMode.valueOf(v) }.getOrDefault(TaskMode.RANDOM_ONE)
    }

    private fun taskToJson(t: TaskSpec) = JSONObject().put("t", t.type.name).put("a", t.amount).put("d", t.difficulty)
    private fun taskFromJson(o: JSONObject) = TaskSpec(TaskType.valueOf(o.getString("t")), o.getInt("a"), o.optInt("d", 1))

    private fun alarmFromJson(o: JSONObject): Alarm {
        val days = o.getJSONArray("days").let { a -> (0 until a.length()).map { DayOfWeek.of(a.getInt(it)) }.toSet() }
        val sn = o.getJSONObject("sn")
        val tasks = o.getJSONArray("tasks").let { a -> (0 until a.length()).map { taskFromJson(a.getJSONObject(it)) } }
        return Alarm(
            id = o.getLong("id"), hour = o.getInt("h"), minute = o.getInt("m"), days = days,
            label = o.optString("label"), enabled = o.optBoolean("on", true), toneId = o.optString("tone", "sirene"),
            vibrate = o.optBoolean("vib", true), flash = o.optBoolean("flash", true),
            snooze = SnoozeRules(sn.getInt("d"), sn.getInt("max"), sn.optBoolean("fx", false)),
            tasks = tasks, taskMode = parseMode(o.getString("mode")),
            backupTask = taskFromJson(o.getJSONObject("backup")),
            taskTimeLimitMinutes = o.optInt("limit", 5), escalation = o.optBoolean("esc", true),
        )
    }
}
