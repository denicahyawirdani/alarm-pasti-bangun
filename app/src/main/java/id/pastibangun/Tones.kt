package id.pastibangun

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

data class ToneInfo(val id: String, val name: String)

/** Semua Nada keras dan tegas; tidak ada Nada lembut. Disintesis sekali lalu disimpan sebagai WAV. */
object Tones {
    val all = listOf(
        ToneInfo("sirene", "Sirene"),
        ToneInfo("bip", "Bip Cepat"),
        ToneInfo("klakson", "Klakson"),
        ToneInfo("digital", "Alarm Digital"),
        ToneInfo("sonar", "Sonar Keras"),
        ToneInfo("peluit", "Peluit"),
    )
    private const val SR = 22050

    private fun synth(id: String): ShortArray {
        val out = ArrayList<Short>()
        fun add(v: Double) { out.add((v.coerceIn(-1.0, 1.0) * 30000).toInt().toShort()) }
        fun square(p: Double) = if (sin(p) >= 0) 1.0 else -1.0
        fun tone(freq: Double, ms: Int, shape: (Double) -> Double) {
            val n = SR * ms / 1000; var ph = 0.0
            for (i in 0 until n) { add(shape(ph) * 0.95); ph += 2 * PI * freq / SR }
        }
        fun gap(ms: Int) { repeat(SR * ms / 1000) { add(0.0) } }
        when (id) {
            "sirene" -> { val n = SR * 24 / 10; var ph = 0.0
                for (i in 0 until n) { val t = i.toDouble() / SR
                    val f = 1100 + 450 * sin(2 * PI * t / 1.2)
                    ph += 2 * PI * f / SR; add(0.9 * (0.7 * sin(ph) + 0.3 * square(ph))) } }
            "bip" -> { repeat(4) { tone(2800.0, 90, ::square); gap(90) }; gap(300) }
            "klakson" -> { repeat(2) { tone(440.0, 260, ::square); tone(554.0, 260, ::square) } }
            "digital" -> { repeat(4) { tone(1800.0, 70, { sin(it) }); gap(70) }; gap(450) }
            "sonar" -> { repeat(3) { tone(1000.0, 160, { 0.6 * sin(it) + 0.4 * sin(2 * it) }); gap(140) }; gap(200) }
            else -> { // peluit
                val n = SR * 1000 / 1000; var ph = 0.0
                for (i in 0 until n) { val t = i.toDouble() / SR
                    ph += 2 * PI * 3000 / SR; add(0.95 * sin(ph) * (0.75 + 0.25 * sin(2 * PI * 32 * t))) }
                gap(300)
            }
        }
        return out.toShortArray()
    }

    internal fun wav(samples: ShortArray): ByteArray {
        val data = samples.size * 2
        val b = ByteArrayOutputStream()
        fun i32(v: Int) { b.write(v and 255); b.write(v shr 8 and 255); b.write(v shr 16 and 255); b.write(v shr 24 and 255) }
        fun i16(v: Int) { b.write(v and 255); b.write(v shr 8 and 255) }
        b.write("RIFF".toByteArray()); i32(36 + data); b.write("WAVEfmt ".toByteArray())
        i32(16); i16(1); i16(1); i32(SR); i32(SR * 2); i16(2); i16(16)
        b.write("data".toByteArray()); i32(data)
        samples.forEach { i16(it.toInt()) }
        return b.toByteArray()
    }

    private fun file(c: Context, id: String): File {
        val f = File(c.cacheDir, "tone_$id.wav")
        synchronized(this) {
            if (!f.exists() || f.length() < 1000) {
                val tmp = File(c.cacheDir, "tone_$id.tmp"); tmp.writeBytes(wav(synth(id))); tmp.renameTo(f)
            }
        }
        return f
    }

    fun player(c: Context, id: String): MediaPlayer = MediaPlayer().apply {
        setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        )
        setDataSource(file(c, id).absolutePath)
        isLooping = true
        setVolume(1f, 1f)
        prepare()
    }
}
