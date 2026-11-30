package id.pastibangun.engine

import java.util.zip.CRC32
import kotlin.math.roundToInt
import kotlin.random.Random

/** ID dan isi kode QR yang dibuat aplikasi. Alfabet tanpa I, O, 0, 1 supaya kode yang dibaca manusia tidak membingungkan. */
object QrCodeId {
    const val PREFIX = "pastibangun:v1:"
    const val LENGTH = 8
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    /** ID baru yang isi QR-nya belum ada di [existingValues]. */
    fun generate(random: Random, existingValues: Set<String> = emptySet()): String {
        while (true) {
            val id = buildString { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
            if (value(id) !in existingValues) return id
        }
    }

    fun value(id: String) = PREFIX + id

    /** ID dari isi QR buatan aplikasi, atau null bila bukan. */
    fun idOf(value: String): String? =
        if (value.startsWith(PREFIX)) value.removePrefix(PREFIX).takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } } else null

    /** Label yang dicetak di kartu, mis. PB-AB3D-K9QR. */
    fun label(id: String) = "PB-${id.take(4)}-${id.drop(4)}"
}

enum class CardShape { LANDSCAPE, BADGE, TWO_SIDED }

/** Ukuran kartu: kartu ID standar (CR80) 85,6 x 54 mm. Gambar dibuat 12 piksel per mm (sekitar 305 dpi). */
object CardSpec {
    const val PX_PER_MM = 12
    const val MAX_NAME = 18

    fun widthMm(s: CardShape) = if (s == CardShape.BADGE) 54f else 85.6f
    fun heightMm(s: CardShape) = when (s) { CardShape.LANDSCAPE -> 54f; CardShape.BADGE -> 85.6f; CardShape.TWO_SIDED -> 114f }
    fun widthPx(s: CardShape) = (widthMm(s) * PX_PER_MM).roundToInt()
    fun heightPx(s: CardShape) = (heightMm(s) * PX_PER_MM).roundToInt()

    fun mmToPoints(mm: Float) = mm * 72f / 25.4f

    /** Kiri-atas gambar di halaman (titik PDF): tengah mendatar, margin atas [topMarginMm]. */
    fun placement(pageWidthPt: Float, shape: CardShape, topMarginMm: Float = 15f): Pair<Float, Float> =
        ((pageWidthPt - mmToPoints(widthMm(shape))) / 2f) to mmToPoints(topMarginMm)

    fun fileName(place: String, id: String): String {
        val slug = place.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "kartu" }
        return "kartu-qr-$slug-${QrCodeId.label(id).lowercase()}.png"
    }

    fun cleanName(raw: String) = raw.trim().take(MAX_NAME)
}

/** Menyisipkan penanda ukuran fisik (pHYs) ke PNG supaya program lain mencetaknya pada ukuran asli. */
object PngMeta {
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun isPng(b: ByteArray) = b.size > 8 && SIGNATURE.indices.all { b[it] == SIGNATURE[it] }

    fun hasPhys(png: ByteArray): Boolean {
        var i = 8
        while (i + 8 <= png.size) {
            val len = be32(png, i); val type = String(png, i + 4, 4, Charsets.ISO_8859_1)
            if (type == "pHYs") return true
            if (type == "IEND") return false
            i += 12 + len
        }
        return false
    }

    fun insertPhys(png: ByteArray, pixelsPerMeter: Int): ByteArray {
        require(isPng(png)) { "bukan PNG" }
        if (hasPhys(png)) return png
        val afterIhdr = 8 + 12 + be32(png, 8)                       // tanda tangan + seluruh potongan IHDR
        val data = ByteArray(9).also { put32(it, 0, pixelsPerMeter); put32(it, 4, pixelsPerMeter); it[8] = 1 }
        val type = "pHYs".toByteArray(Charsets.ISO_8859_1)
        val crc = CRC32().apply { update(type); update(data) }.value.toInt()
        val chunk = ByteArray(21).also { put32(it, 0, 9); type.copyInto(it, 4); data.copyInto(it, 8); put32(it, 17, crc) }
        return png.copyOfRange(0, afterIhdr) + chunk + png.copyOfRange(afterIhdr, png.size)
    }

    private fun be32(b: ByteArray, o: Int) = ((b[o].toInt() and 255) shl 24) or ((b[o + 1].toInt() and 255) shl 16) or ((b[o + 2].toInt() and 255) shl 8) or (b[o + 3].toInt() and 255)
    private fun put32(b: ByteArray, o: Int, v: Int) { b[o] = (v ushr 24).toByte(); b[o + 1] = (v ushr 16).toByte(); b[o + 2] = (v ushr 8).toByte(); b[o + 3] = v.toByte() }
}
