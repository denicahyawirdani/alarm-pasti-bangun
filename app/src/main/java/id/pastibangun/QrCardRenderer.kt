package id.pastibangun

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import id.pastibangun.engine.CardShape
import id.pastibangun.engine.CardSpec
import id.pastibangun.engine.QrCodeId
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Menggambar kartu ID QR khas Pasti Bangun ke Bitmap pada ukuran fisik asli (12 piksel per mm, sekitar 305 dpi).
 * Semua koordinat dalam milimeter; seni pixel memakai satuan sendiri [u] (mm per piksel-seni).
 */
object QrCardRenderer {
    fun render(ctx: Context, shape: CardShape, dark: Boolean, place: String, id: String): Bitmap {
        val bmp = Bitmap.createBitmap(CardSpec.widthPx(shape), CardSpec.heightPx(shape), Bitmap.Config.ARGB_8888)
        val pen = Pen(ctx, Canvas(bmp), dark, CardSpec.cleanName(place).ifBlank { "Nama tempat" }, id)
        when (shape) { CardShape.LANDSCAPE -> pen.landscape(); CardShape.BADGE -> pen.badge(); CardShape.TWO_SIDED -> pen.twoSided() }
        return bmp
    }

    /** Isi QR: pastibangun:v1:<ID>. */
    fun qrValue(id: String) = QrCodeId.value(id)
}

private class Theme(val card: Int, val fg: Int, val mut: Int, val accent: Int, val edge: Int, val qrInk: Int, val qrPaper: Int,
                    val band: Int, val stripeA: Int, val stripeB: Int, val slot: Int)

private val DARK = Theme(h("#262038"), h("#F1DFC0"), h("#8D829F"), h("#FBBF24"), h("#FBBF24"), h("#1E1B2E"), h("#FBF4E2"), h("#3B2F5B"), h("#FBBF24"), h("#3B2F5B"), h("#14111F"))
private val LIGHT = Theme(h("#FBF4E2"), h("#1E1B2E"), h("#6B5F80"), h("#B7791F"), h("#1E1B2E"), h("#000000"), h("#FFFFFF"), h("#EADFC2"), h("#FBBF24"), h("#EADFC2"), h("#FFFFFF"))
private fun h(s: String) = Color.parseColor(s)

private val ICON_ALARM = listOf(".##...##.", "##.###.##", "..#...#..", ".#..#..#.", "#...#...#", "#...##..#", ".#.....#.", "..#####..", ".#.....#.")

private class Pen(ctx: Context, val c: Canvas, dark: Boolean, val place: String, val id: String) {
    private val S = CardSpec.PX_PER_MM.toFloat()
    private val t = if (dark) DARK else LIGHT
    private val dk = dark
    private val pixelify: Typeface = ResourcesCompat.getFont(ctx, R.font.pixelify) ?: Typeface.DEFAULT
    private val press: Typeface = ResourcesCompat.getFont(ctx, R.font.pressstart) ?: Typeface.MONOSPACE
    private val fill = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }
    private val txt = Paint().apply { isAntiAlias = true }
    private val label get() = QrCodeId.label(id)

    // ---------- primitif ----------
    fun rect(x: Float, y: Float, w: Float, h: Float, col: Int) { fill.color = col; c.drawRect(x * S, y * S, (x + w) * S + 0.5f, (y + h) * S + 0.5f, fill) }
    fun px(col: Int, x: Int, y: Int, w: Int, hh: Int, u: Float, ox: Float, oy: Float) = rect(ox + x * u, oy + y * u, w * u, hh * u, col)
    fun px(col: String, x: Int, y: Int, w: Int, hh: Int, u: Float, ox: Float, oy: Float) = px(h(col), x, y, w, hh, u, ox, oy)

    fun disc(col: String, cx: Int, cy: Int, r: Int, u: Float, ox: Float, oy: Float) {
        for (y in -r..r) for (x in -r..r) if (x * x + y * y <= r * r + r * 0.6f) px(col, cx + x, cy + y, 1, 1, u, ox, oy)
    }

    fun line(col: String, x0i: Int, y0i: Int, x1i: Int, y1i: Int, u: Float, ox: Float, oy: Float) {
        var x0 = x0i; var y0 = y0i
        val dx = kotlin.math.abs(x1i - x0); val dy = -kotlin.math.abs(y1i - y0); val sx = if (x0 < x1i) 1 else -1; val sy = if (y0 < y1i) 1 else -1
        var e = dx + dy
        while (true) {
            px(col, x0, y0, 1, 1, u, ox, oy); if (x0 == x1i && y0 == y1i) break
            val e2 = 2 * e; if (e2 >= dy) { e += dy; x0 += sx }; if (e2 <= dx) { e += dx; y0 += sy }
        }
    }

    fun rrect(x: Float, y: Float, w: Float, hh: Float, r: Float, fillCol: Int?, stroke: Int? = null, lw: Float = 0f) {
        val rf = RectF(x * S, y * S, (x + w) * S, (y + hh) * S)
        val p = Paint().apply { isAntiAlias = true }
        if (fillCol != null) { p.style = Paint.Style.FILL; p.color = fillCol; c.drawRoundRect(rf, r * S, r * S, p) }
        if (stroke != null) { p.style = Paint.Style.STROKE; p.color = stroke; p.strokeWidth = lw * S; c.drawRoundRect(rf, r * S, r * S, p) }
    }

    fun text(s: String, x: Float, y: Float, mm: Float, col: Int, face: Typeface, align: Paint.Align = Paint.Align.LEFT, bold: Boolean = false) {
        txt.typeface = face; txt.textSize = mm * S; txt.color = col; txt.textAlign = align; txt.isFakeBoldText = bold
        c.drawText(s, x * S, y * S, txt)
    }

    fun fit(s: String, maxW: Float, mm: Float, face: Typeface, bold: Boolean): Float {
        var size = mm; txt.typeface = face; txt.isFakeBoldText = bold
        txt.textSize = size * S
        while (txt.measureText(s) > maxW * S && size > 1.6f) { size -= 0.1f; txt.textSize = size * S }
        return size
    }

    fun stripes(x: Float, y: Float, w: Float, hh: Float) {
        val u = 0.8f; var i = 0
        while (i * u < w) { rect(x + i * u, y, min(u, w - i * u), hh, if (i % 2 == 1) t.stripeB else t.stripeA); i++ }
    }

    fun frame(col: Int, x: Int, y: Int, w: Int, hh: Int, u: Float, ox: Float, oy: Float, th: Int = 1) {
        px(col, x, y, w, th, u, ox, oy); px(col, x, y + hh - th, w, th, u, ox, oy); px(col, x, y, th, hh, u, ox, oy); px(col, x + w - th, y, th, hh, u, ox, oy)
    }

    fun icon(x: Float, y: Float, u: Float, col: Int) {
        ICON_ALARM.forEachIndexed { j, row -> row.forEachIndexed { i, ch -> if (ch == '#') rect(x + i * u, y + j * u, u, u, col) } }
    }

    // ---------- seni pixel: kucing, jam weker, jendela ----------
    fun cat(x: Int, y: Int, u: Float, ox: Float, oy: Float) {
        val CR = "#F1DFC0"; val PE = "#D99A6C"; val DK = "#5a3d4a"; val PK = "#e58a8a"; val OUT = "#2b2140"
        fun p(col: String, a: Int, b: Int, w: Int, hh: Int) = px(col, x + a, y + b, w, hh, u, ox, oy)
        p(OUT, 5, 3, 15, 8); p(CR, 6, 4, 13, 6); p(PE, 11, 4, 6, 2); p(PE, 8, 7, 3, 2); p(CR, 8, 10, 12, 1)
        p(OUT, -1, 1, 10, 9); p(CR, 0, 2, 8, 7); p(OUT, -1, 0, 3, 3); p(PE, 0, 1, 2, 2); p(OUT, 6, 0, 3, 3); p(PE, 6, 1, 2, 2); p(PE, 3, 2, 2, 2)
        p(OUT, 1, 4, 2, 3); p("#ffffff", 1, 4, 1, 1); p(OUT, 5, 4, 2, 3); p("#ffffff", 5, 4, 1, 1); p(PK, 3, 6, 2, 1)
        p(OUT, 19, 3, 4, 2); p(CR, 19, 3, 3, 1); p(PE, 22, 3, 1, 1); p(OUT, 22, 1, 2, 3); p(PE, 23, 1, 1, 2)
        @Suppress("UNUSED_VARIABLE") val unused = DK
    }

    fun clock(cx: Int, cy: Int, r: Int, u: Float, ox: Float, oy: Float) {
        val ORG = "#f08a1c"; val DORG = "#b85a0c"; val CRM = "#fbeed2"
        fun p(col: String, x: Int, y: Int, w: Int = 1, hh: Int = 1) = px(col, x, y, w, hh, u, ox, oy)
        val bx = (r * .75f).roundToInt(); val by = (r * .85f).roundToInt(); val br = (r * .35f).roundToInt()
        disc(DORG, cx - bx, cy - by, br + 1, u, ox, oy); disc(ORG, cx - bx, cy - by, br, u, ox, oy)
        disc(DORG, cx + bx, cy - by, br + 1, u, ox, oy); disc(ORG, cx + bx, cy - by, br, u, ox, oy)
        p("#6b3a1c", cx - (r * .7f).roundToInt(), cy + r - 1, 3, 3); p("#6b3a1c", cx + (r * .7f).roundToInt() - 2, cy + r - 1, 3, 3); p(DORG, cx - 1, cy - r - 3, 3, 2)
        disc("#8a3f0a", cx, cy, r + 1, u, ox, oy); disc(ORG, cx, cy, r, u, ox, oy); disc(CRM, cx, cy, r - 2, u, ox, oy)
        for (i in 0 until 12) { val a = i / 12.0 * Math.PI * 2; val rr = r - 3
            p(if (i % 3 == 0) "#3b2f5b" else "#9b8a74", cx + (sin(a) * rr).roundToInt(), cy - (cos(a) * rr).roundToInt()) }
        line("#3b2f5b", cx, cy, cx, cy - (r * .5f).roundToInt(), u, ox, oy); line("#3b2f5b", cx, cy, cx + (r * .7f).roundToInt(), cy, u, ox, oy); p("#f87171", cx, cy)
    }

    fun windowScene(x: Int, y: Int, w: Int, hh: Int, u: Float, ox: Float, oy: Float) {
        val top = intArrayOf(0x1e, 0x1b, 0x3a); val bot = intArrayOf(0x3b, 0x2f, 0x5b)
        for (j in 0 until hh) {
            val tt = j / (hh - 1f)
            px(Color.rgb((top[0] + (bot[0] - top[0]) * tt).roundToInt(), (top[1] + (bot[1] - top[1]) * tt).roundToInt(), (top[2] + (bot[2] - top[2]) * tt).roundToInt()), x, y + j, w, 1, u, ox, oy)
        }
        for (i in 0 until 9) px("#fff6d8", x + (i * 37 + 3) % w, y + (i * 53) % max(2, hh - 6), 1, 1, u, ox, oy)
        disc("#f8ecc0", x + (w * .72f).roundToInt(), y + 4, 2, u, ox, oy); px("#2d2450", x + (w * .72f).roundToInt() + 1, y + 3, 2, 2, u, ox, oy)
        val hs = intArrayOf(3, 6, 4, 8, 5, 7, 3, 6, 8, 4, 6, 3); var cx = x
        for ((i, bh) in hs.withIndex()) {
            if (cx >= x + w) break
            val bw = min(3 + (i % 2), x + w - cx)
            px("#241c42", cx, y + hh - bh, bw, bh, u, ox, oy)
            var wy = y + hh - bh + 1
            while (wy < y + hh - 1) { var wx = cx + 1; while (wx < cx + bw - 1) { if ((wx * 7 + wy * 3) % 5 > 1) px("#fbbf24", wx, wy, 1, 1, u, ox, oy); wx += 2 }; wy += 2 }
            cx += bw
        }
    }

    // ---------- QR ----------
    fun qrTile(x: Float, y: Float, size: Float) {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q, EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8")
        val m = QRCodeWriter().encode(QrCodeId.value(id), BarcodeFormat.QR_CODE, 0, 0, hints)
        val n = m.width; val quiet = 2; val total = n + quiet * 2; val mod = size / total
        rect(x, y, size, size, t.qrPaper)
        fill.color = t.qrInk
        for (r in 0 until n) for (k in 0 until n) if (m.get(k, r)) {
            val l = Math.floor(((x + (k + quiet) * mod) * S).toDouble()).toFloat(); val tp = Math.floor(((y + (r + quiet) * mod) * S).toDouble()).toFloat()
            c.drawRect(l, tp, l + Math.ceil((mod * S).toDouble()).toFloat() + 0.5f, tp + Math.ceil((mod * S).toDouble()).toFloat() + 0.5f, fill)
        }
    }

    fun qrWithFrame(x: Float, y: Float, size: Float) {
        rrect(x - 1.2f, y - 1.2f, size + 2.4f, size + 2.4f, 1.2f, t.qrPaper)
        qrTile(x, y, size)
        // sudut pixel di sekeliling QR
        val l = 1.5f; val u = .5f; val bx = x - 1.2f; val by = y - 1.2f; val bs = size + 2.4f
        for ((cx, cy, sx, sy) in listOf(listOf(bx, by, 1f, 1f), listOf(bx + bs, by, -1f, 1f), listOf(bx, by + bs, 1f, -1f), listOf(bx + bs, by + bs, -1f, -1f))) {
            rect(if (sx > 0) cx else cx - l, if (sy > 0) cy else cy - u, l, u, t.accent); rect(if (sx > 0) cx else cx - u, if (sy > 0) cy else cy - l, u, l, t.accent)
        }
    }

    private fun topBand(ox: Float, oy: Float, w: Float, bandH: Float, r: Float) {
        c.save()
        c.clipPath(Path().apply { addRoundRect(RectF(ox * S, oy * S, (ox + w) * S, (oy + bandH) * S), floatArrayOf(r * S, r * S, r * S, r * S, 0f, 0f, 0f, 0f), Path.Direction.CW) })
        rect(ox, oy, w, bandH, t.band); c.restore()
    }

    private fun outline(ox: Float, oy: Float, w: Float, hh: Float) = rrect(ox + .2f, oy + .2f, w - .4f, hh - .4f, 3.1f, null, t.edge, .4f)
    private fun nameText(): String = place.uppercase()

    // ---------- A: kartu landscape 85,6 x 54 mm ----------
    fun landscape(ox: Float = 0f, oy: Float = 0f) {
        val W = 85.6f; val H = 54f
        rrect(ox, oy, W, H, 3.2f, t.card)
        topBand(ox, oy, W, 9.2f, 3.2f)
        icon(ox + 4, oy + 2.4f, .52f, t.accent)
        text("PASTI BANGUN", ox + 11, oy + 5.4f, 2.3f, t.accent, press); text("KARTU TUGAS BANGUN", ox + 11, oy + 7.9f, 1.55f, t.mut, press)
        val sx = ox + 4; val sy = oy + 12; val gu = .5f
        windowScene(0, 0, 72, 30, gu, sx, sy); px("#6b4b3a", 0, 26, 72, 4, gu, sx, sy); clock(12, 18, 6, gu, sx, sy); cat(42, 15, gu, sx, sy)
        frame(t.edge, 0, 0, 72, 30, gu, sx, sy, 1)
        val nm = nameText(); val sz = fit(nm, 38f, 5f, pixelify, true); text(nm, ox + 4, oy + 36.5f, sz, t.fg, pixelify, bold = true)
        text("Tempel jauh dari kasur.", ox + 4, oy + 41.2f, 1.9f, t.mut, pixelify); text("Scan saat alarm berbunyi.", ox + 4, oy + 44f, 1.9f, t.mut, pixelify)
        val qs = 33f; val qx = ox + W - qs - 5; val qy = oy + 11.4f
        qrWithFrame(qx, qy, qs)
        text(label, qx + qs / 2, qy + qs + 4.2f, 1.9f, t.accent, press, Paint.Align.CENTER)
        stripes(ox, oy + H - 3, W, 3f); outline(ox, oy, W, H)
    }

    // ---------- B: lencana potret 54 x 85,6 mm dengan lubang tali ----------
    fun badge(ox: Float = 0f, oy: Float = 0f) {
        val W = 54f; val H = 85.6f
        rrect(ox, oy, W, H, 3.2f, t.card)
        topBand(ox, oy, W, 16f, 3.2f)
        rrect(ox + W / 2 - 7, oy + 3, 14f, 3.2f, 1.6f, t.slot, t.edge, .3f)
        txt.typeface = press; txt.textSize = 2.2f * S; txt.isFakeBoldText = false
        val tw = txt.measureText("PASTI BANGUN") / S; val iw = 9 * .46f; val gap = 1.6f; val x0 = ox + W / 2 - (iw + gap + tw) / 2
        icon(x0, oy + 9.4f, .46f, t.accent); text("PASTI BANGUN", x0 + iw + gap, oy + 12.6f, 2.2f, t.accent, press)
        val qs = 38f; val qx = ox + (W - qs) / 2; val qy = oy + 19
        qwf(qx, qy, qs)
        text(label, ox + W / 2, qy + qs + 5, 1.9f, t.accent, press, Paint.Align.CENTER)
        val nm = nameText(); val sz = fit(nm, W - 8, 5.6f, pixelify, true); text(nm, ox + W / 2, oy + 68, sz, t.fg, pixelify, Paint.Align.CENTER, true)
        text("Scan saat alarm berbunyi", ox + W / 2, oy + 72.6f, 1.8f, t.mut, pixelify, Paint.Align.CENTER)
        val bx = ox + 5; val by = oy + 74.4f
        windowScene(0, 0, 88, 16, .5f, bx, by); px("#6b4b3a", 0, 14, 88, 2, .5f, bx, by); clock(16, 8, 4, .5f, bx, by); cat(52, 3, .5f, bx, by); frame(t.edge, 0, 0, 88, 16, .5f, bx, by, 1)
        stripes(ox, oy + H - 1.6f, W, 1.6f); outline(ox, oy, W, H)
    }
    private fun qwf(x: Float, y: Float, s: Float) = qrWithFrame(x, y, s)

    // ---------- C: dua sisi (depan di atas, belakang di bawah) ----------
    fun twoSided(ox: Float = 0f, oy: Float = 0f) {
        val W = 85.6f; val H = 54f
        // depan
        rrect(ox, oy, W, H, 3.2f, t.card)
        c.save(); c.clipPath(Path().apply { addRoundRect(RectF(ox * S, oy * S, (ox + W) * S, (oy + H) * S), 3.2f * S, 3.2f * S, Path.Direction.CW) })
        val gu = .75f; val bx = ox + .3f; val by = oy + .3f
        windowScene(0, 0, 113, 40, gu, bx, by); px("#6b4b3a", 0, 36, 113, 4, gu, bx, by); clock(22, 26, 8, gu, bx, by); cat(72, 25, gu, bx, by)
        rect(ox, oy + 30, W, H - 30, t.band); c.restore()
        icon(ox + 4, oy + 33, .5f, t.accent); text("PASTI BANGUN", ox + 10.4f, oy + 36.2f, 2.2f, t.accent, press)
        val nm = nameText(); val sz = fit(nm, W - 8, 6.4f, pixelify, true); text(nm, ox + 4, oy + 45, sz, t.fg, pixelify, bold = true)
        text(label, ox + W - 4, oy + 36.2f, 1.8f, t.accent, press, Paint.Align.RIGHT); text("KARTU TUGAS BANGUN", ox + 4, oy + 50.4f, 1.5f, t.mut, press)
        stripes(ox, oy + H - 1.6f, W, 1.6f); outline(ox, oy, W, H)
        // belakang
        val b0 = oy + H + 6
        rrect(ox, b0, W, H, 3.2f, t.card)
        val qs = 38f; val qx = ox + W - qs - 5; val qy = b0 + 8
        qrWithFrame(qx, qy, qs)
        text(label, qx + qs / 2, qy + qs + 4.4f, 1.8f, t.accent, press, Paint.Align.CENTER)
        text("CARA PAKAI", ox + 4, b0 + 7.2f, 2.1f, t.accent, press)
        val steps = listOf("1" to "Cetak, lalu tempel di tempat", "" to "jauh dari kasur.", "2" to "Saat alarm berbunyi,", "" to "pilih tugas Scan QR.", "3" to "Arahkan kamera ke kode ini.")
        steps.forEachIndexed { i, (n, s) ->
            val yy = b0 + 14.2f + i * 5.2f
            if (n.isNotEmpty()) { rrect(ox + 4, yy - 3.2f, 4.4f, 4.4f, .8f, t.accent); text(n, ox + 6.2f, yy + .15f, 2.4f, if (dk) h("#2a1d05") else h("#ffffff"), press, Paint.Align.CENTER) }
            text(s, ox + 10.4f, yy, 2.15f, t.fg, pixelify)
        }
        stripes(ox, b0 + H - 1.6f, W, 1.6f); outline(ox, b0, W, H)
    }
}
