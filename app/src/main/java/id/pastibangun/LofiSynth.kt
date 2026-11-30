package id.pastibangun

import android.content.Context
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

data class LofiTrack(val id: String, val name: String, val mood: String)

/**
 * Lagu lofi orisinal yang disintesis di perangkat (bebas hak cipta, jalan offline).
 * Setiap lagu: kord piano listrik lembut, bass, ketukan pelan, derak piringan hitam, dan penyaring hangat.
 */
object LofiSynth {
    private const val SR = 22050
    private const val BARS = 16

    private class Spec(
        val track: LofiTrack, val bpm: Int, val root: Int,
        val prog: List<Pair<Int, IntArray>>, val rain: Boolean, val seed: Long, val crackle: Double,
    )

    private val M7 = intArrayOf(0, 3, 7, 10); private val MAJ7 = intArrayOf(0, 4, 7, 11); private val D7 = intArrayOf(0, 4, 7, 10)

    private val specs = listOf(
        Spec(LofiTrack("hujan", "Hujan Malam", "Piano lembut dengan suara hujan"), 64, 57,
            listOf(0 to M7, 5 to M7, 10 to D7, 3 to MAJ7), true, 11, 0.00025),
        Spec(LofiTrack("kopi", "Kopi Senja", "Hangat dan santai"), 68, 53,
            listOf(0 to MAJ7, 11 to M7, 9 to M7, 7 to MAJ7), false, 22, 0.0004),
        Spec(LofiTrack("bulan", "Bulan Biru", "Tenang, melayang pelan"), 62, 50,
            listOf(0 to MAJ7, 9 to M7, 5 to MAJ7, 7 to D7), false, 33, 0.0003),
        Spec(LofiTrack("kereta", "Kereta Malam", "Pelan dan dalam, derak piringan"), 60, 48,
            listOf(0 to M7, 5 to M7, 10 to D7, 3 to MAJ7), false, 44, 0.0008),
        Spec(LofiTrack("embun", "Embun Pagi", "Ringan dan jernih"), 66, 55,
            listOf(0 to MAJ7, 9 to M7, 5 to MAJ7, 7 to D7), true, 55, 0.0003),
    )

    val tracks: List<LofiTrack> = specs.map { it.track }

    fun file(c: Context, id: String): File {
        val f = File(c.filesDir, "lofi_v1_$id.wav")
        synchronized(this) {
            if (!f.exists() || f.length() < 10_000) {
                val spec = specs.first { it.track.id == id }
                val tmp = File(c.filesDir, "lofi_${id}.tmp")
                tmp.writeBytes(Tones.wav(render(spec))); tmp.renameTo(f)
            }
        }
        return f
    }

    private fun hz(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun render(sp: Spec): ShortArray {
        val beat = 60.0 / sp.bpm; val bar = 4 * beat
        val total = (bar * BARS * SR).toInt()
        val buf = FloatArray(total)
        val rnd = Random(sp.seed)

        /** Satu nada piano listrik; indeks memutar supaya lagu bisa diulang tanpa putus. */
        fun note(start: Double, midi: Int, dur: Double, amp: Float, decay: Double, pluck: Boolean) {
            val f = hz(midi); val s0 = (start * SR).toInt(); val n = (dur * SR).toInt()
            for (i in 0 until n) {
                val t = i.toDouble() / SR
                val attack = min(1.0, t / 0.015)
                val rel = min(1.0, max(0.0, (dur - t) / 0.2))
                val env = attack * exp(-t * decay) * rel
                var w = sin(2 * PI * f * t) + 0.32 * sin(4 * PI * f * t) * exp(-t * 3.0) + 0.1 * sin(6 * PI * f * t) * exp(-t * 5.0)
                if (!pluck) w *= 1.0 + 0.08 * sin(2 * PI * 4.2 * t)
                buf[(s0 + i) % total] += (w * env * amp).toFloat()
            }
        }

        fun drum(start: Double, kind: Int) {
            val s0 = (start * SR).toInt()
            val n = (if (kind == 0) 0.22 else if (kind == 1) 0.14 else 0.04).let { (it * SR).toInt() }
            var ph = 0.0
            for (i in 0 until n) {
                val t = i.toDouble() / SR
                val v = when (kind) {
                    0 -> { ph += 2 * PI * (45 + 55 * exp(-t * 28)) / SR; sin(ph) * exp(-t * 14) * 0.34 }
                    1 -> (rnd.nextDouble() * 2 - 1) * exp(-t * 26) * 0.11
                    else -> (rnd.nextDouble() * 2 - 1) * exp(-t * 90) * 0.028
                }
                buf[(s0 + i) % total] += v.toFloat()
            }
        }

        val penta = intArrayOf(0, 3, 5, 7, 10, 12, 15)
        for (b in 0 until BARS) {
            val (off, q) = sp.prog[b % 4]
            val t0 = b * bar
            for ((k, iv) in q.withIndex()) note(t0 + k * 0.025, sp.root + off + iv + 12, bar * 0.99, 0.085f, 1.0, false)
            note(t0, sp.root + off - 12, beat * 1.9, 0.20f, 1.4, false)
            note(t0 + 2 * beat, sp.root + off - 12 + (if (b % 2 == 0) 7 else 0), beat * 1.7, 0.16f, 1.6, false)
            // melodi jarang dan lembut
            repeat(2 + rnd.nextInt(2)) {
                val at = t0 + beat * (rnd.nextInt(8) * 0.5 + (if (rnd.nextBoolean()) 0.07 else 0.0))
                if (at < t0 + bar - 0.3) note(at, sp.root + off + 24 + penta[rnd.nextInt(penta.size)] - 12, beat * 1.2, 0.07f, 3.8, true)
            }
            // ketukan pelan dengan ayun
            drum(t0, 0); drum(t0 + 2 * beat + (if (b % 4 == 3) beat * 0.5 else 0.0), 0)
            drum(t0 + beat, 1); drum(t0 + 3 * beat, 1)
            for (h in 0 until 8) drum(t0 + h * beat * 0.5 + (if (h % 2 == 1) beat * 0.08 else 0.0), 2)
        }
        // derak piringan hitam + desis
        for (i in 0 until total) {
            if (rnd.nextDouble() < sp.crackle) {
                val a = (rnd.nextDouble() * 0.05 + 0.01).toFloat(); val len = 30 + rnd.nextInt(60)
                for (j in 0 until min(len, total - i)) buf[i + j] += a * (rnd.nextFloat() * 2 - 1) * exp(-j / 12.0).toFloat()
            }
            buf[i] += (rnd.nextFloat() * 2 - 1) * 0.0035f
        }
        // hujan: derau disaring pelan dengan gelombang lambat
        if (sp.rain) {
            var y1 = 0f; var y2 = 0f
            for (i in 0 until total) {
                val n = rnd.nextFloat() * 2 - 1
                y1 += 0.12f * (n - y1); y2 += 0.18f * (y1 - y2)
                val swell = 0.75f + 0.25f * sin(2 * PI * i / SR / 11.0).toFloat()
                buf[i] += y2 * 0.30f * swell
            }
        }
        // penyaring hangat (tanpa nada tinggi tajam) lalu normalisasi
        var y = 0f; var peak = 0.0001f
        for (i in 0 until total) { y += 0.42f * (buf[i] - y); buf[i] = y; peak = max(peak, kotlin.math.abs(y)) }
        val g = 0.8f / peak
        return ShortArray(total) { (buf[it] * g * 30000f).toInt().coerceIn(-32000, 32000).toShort() }
    }
}
