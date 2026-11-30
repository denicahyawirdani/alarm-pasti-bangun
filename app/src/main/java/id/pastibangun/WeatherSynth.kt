package id.pastibangun

import android.content.Context
import id.pastibangun.engine.WeatherType
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

fun weatherName(t: WeatherType) = when (t) {
    WeatherType.RAIN -> "Hujan"; WeatherType.STORM -> "Badai petir"; WeatherType.WIND -> "Angin"
    WeatherType.SNOW -> "Salju"; WeatherType.CRICKETS -> "Malam jangkrik"
}
fun weatherDesc(t: WeatherType) = when (t) {
    WeatherType.RAIN -> "Hujan rintik yang rata"; WeatherType.STORM -> "Hujan deras, guntur terdengar jauh"
    WeatherType.WIND -> "Angin berhembus pelan dan bergelombang"; WeatherType.SNOW -> "Sunyi dan empuk, seperti salju turun"
    WeatherType.CRICKETS -> "Jangkrik di malam yang cerah"
}

/** Suara cuaca orisinal yang disintesis di perangkat. Setiap berkas dibuat bisa diulang tanpa putus (loop). */
object WeatherSynth {
    const val RATE = 22050
    private const val SR = RATE
    private const val SECS = 45
    private const val XFADE = SR * 3
    const val LOOP_MS = SECS * 1000L
    /** Waktu guntur di dalam loop badai (detik). Kilat di jendela dibuat tepat sebelum tiap guntur. */
    val THUNDER_AT_S = intArrayOf(9, 23, 37)

    fun file(c: Context, t: WeatherType): File {
        val f = File(c.filesDir, "weather_v1_${t.name.lowercase()}.wav")
        synchronized(this) {
            if (!f.exists() || f.length() < 10_000) {
                val tmp = File(c.filesDir, "weather_${t.name.lowercase()}.tmp")
                tmp.writeBytes(Tones.wav(render(t))); tmp.renameTo(f)
            }
        }
        return f
    }

    /** Data PCM 16-bit mono 22,05 kHz untuk AudioTrack (loop tanpa jeda). */
    fun pcm(c: Context, t: WeatherType): ShortArray {
        val b = file(c, t).readBytes()
        return ShortArray((b.size - 44) / 2) { ((b[44 + 2 * it].toInt() and 255) or (b[45 + 2 * it].toInt() shl 8)).toShort() }
    }

    private fun render(type: WeatherType): ShortArray {
        val len = SR * SECS; val tot = len + XFADE
        val buf = FloatArray(tot)
        val rnd = Random(1000L + type.ordinal)
        fun nz() = rnd.nextFloat() * 2 - 1
        when (type) {
            WeatherType.RAIN, WeatherType.STORM -> {
                val heavy = type == WeatherType.STORM
                var a = 0f; var b = 0f
                val k1 = if (heavy) 0.55f else 0.42f
                for (i in 0 until tot) {
                    a += k1 * (nz() - a); b += 0.03f * (a - b)
                    val swell = 0.8f + 0.2f * sin(2 * PI * i / SR / 9.0).toFloat()
                    buf[i] = (a - b) * (if (heavy) 0.9f else 0.55f) * swell
                }
                val rate = if (heavy) 0.003 else 0.0015
                for (i in 0 until tot) if (rnd.nextDouble() < rate) {
                    val f = 2500 + rnd.nextInt(3500); val n = (0.012 * SR).toInt()
                    val amp = (0.05f + rnd.nextFloat() * 0.10f) * (if (heavy) 1.2f else 1f)
                    for (j in 0 until n) { val idx = i + j; if (idx < tot) buf[idx] += amp * sin(2 * PI * f * j / SR).toFloat() * exp(-j / (0.003 * SR)).toFloat() }
                }
                if (heavy) for (ev in THUNDER_AT_S.indices) {
                    val at = SR * THUNDER_AT_S[ev]; val dur = SR * 5; var y = 0f
                    for (j in 0 until dur) {
                        val idx = at + j; if (idx >= tot) break
                        y += 0.02f * (nz() - y)
                        val env = if (j < SR * 0.15) j / (SR * 0.15) else exp(-(j - SR * 0.15) / (SR * 1.4))
                        val burst = if (j < SR * 0.25) nz() * 0.12f * (1 - j / (SR * 0.25f)) else 0f
                        buf[idx] += (y * env * 3.2).toFloat() + burst
                    }
                }
            }
            WeatherType.WIND -> {
                var a = 0f; var b = 0f
                for (i in 0 until tot) {
                    val t = i.toDouble() / SR
                    a += 0.06f * (nz() - a); b += 0.5f * (a - b)
                    val g = (0.5 + 0.5 * sin(2 * PI * t / 7.3 + 1.1 * sin(2 * PI * t / 3.1))).let { 0.3 + 0.7 * it * it }.toFloat()
                    val whistle = (0.015 * sin(2 * PI * (520 + 60 * sin(2 * PI * t / 5.0)) * t) * g).toFloat()
                    buf[i] = b * g * 4f + whistle
                }
            }
            WeatherType.SNOW -> {
                var a = 0f
                for (i in 0 until tot) {
                    a += 0.035f * (nz() - a)
                    buf[i] = a * 2.2f * (0.7f + 0.3f * sin(2 * PI * i / SR / 12.0).toFloat())
                }
            }
            WeatherType.CRICKETS -> {
                val fs = doubleArrayOf(4300.0, 4650.0, 4950.0); val ps = doubleArrayOf(0.55, 0.62, 0.70); var air = 0f
                for (i in 0 until tot) {
                    val t = i.toDouble() / SR
                    var v = 0.0
                    for (k in fs.indices) {
                        val ph = (t + k * 0.21) % ps[k]
                        for (pulse in 0 until 3) {
                            val st = pulse * 0.06; val d = ph - st
                            if (d in 0.0..0.025) { val e = sin(PI * d / 0.025); v += 0.06 * e * e * sin(2 * PI * fs[k] * t) }
                        }
                    }
                    air += 0.03f * (nz() - air)
                    buf[i] = v.toFloat() + air * 0.6f
                }
            }
        }
        // sambungkan ujung ke awal supaya loop tidak berderak
        val out = FloatArray(len)
        for (i in 0 until len) out[i] = buf[i]
        for (i in 0 until XFADE) { val w = i.toFloat() / XFADE; out[i] = buf[i] * w + buf[len + i] * (1 - w) }
        var sum = 0.0; for (v in out) sum += v * v
        val rms = kotlin.math.sqrt(sum / len).toFloat().coerceAtLeast(1e-4f)
        val g = 0.14f / rms
        return ShortArray(len) { (tanh(out[it] * g) * 28000f).toInt().toShort() }
    }
}
