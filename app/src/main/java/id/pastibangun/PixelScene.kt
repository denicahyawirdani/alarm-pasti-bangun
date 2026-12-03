package id.pastibangun

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.pastibangun.engine.WeatherType
import android.os.SystemClock
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Dimatikan hanya oleh tes tangkapan layar agar tampilan bisa dianggap diam. */
object UiFlags { @Volatile var animate = true; @Volatile var frozenT = 0L; @Volatile var clockTicks = 0L; @Volatile var frameTicks = 0L }

enum class SceneLayout(val w: Int, val h: Int) { ROOM(96, 64), FULL(72, 156), BANNER(96, 30) }

private var hourOverride: Float? = null
fun hourFloat(): Float = hourOverride ?: LocalTime.now().let { it.hour + it.minute / 60f + it.second / 3600f }
fun phaseName(h: Float) = when { h < 5 || h >= 19 -> "Malam"; h < 7 -> "Subuh"; h < 11 -> "Pagi"; h < 15 -> "Siang"; h < 18 -> "Sore"; else -> "Petang" }

private fun hex(s: String): Color = Color(android.graphics.Color.parseColor(s))
private fun mix(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f
)

private data class Key(val h: Float, val top: Color, val bot: Color, val stars: Float)
private val SKY = listOf(
    Key(0f, hex("#14112a"), hex("#2d2450"), 1f), Key(4.5f, hex("#1e1b3a"), hex("#3b2f5b"), 1f),
    Key(6f, hex("#6b5b95"), hex("#f0a58a"), .3f), Key(8f, hex("#6fb7ee"), hex("#f3d9b0"), 0f),
    Key(11f, hex("#4aa3ee"), hex("#bfe6fb"), 0f), Key(15f, hex("#5aa8ea"), hex("#dff0fa"), 0f),
    Key(17f, hex("#e58a52"), hex("#f9c76e"), 0f), Key(18.7f, hex("#6a4a96"), hex("#e0764a"), .3f),
    Key(20f, hex("#2a2250"), hex("#4a3470"), .9f), Key(24f, hex("#14112a"), hex("#2d2450"), 1f),
)
private fun sky(h: Float): Triple<Color, Color, Float> {
    for (i in 0 until SKY.size - 1) {
        val a = SKY[i]; val b = SKY[i + 1]
        if (h >= a.h && h <= b.h) { val t = (h - a.h) / (b.h - a.h); return Triple(mix(a.top, b.top, t), mix(a.bot, b.bot, t), a.stars + (b.stars - a.stars) * t) }
    }
    return Triple(SKY[0].top, SKY[0].bot, 1f)
}

/** Kanvas piksel logis; satu unit logis = [s] piksel layar. */
private class Px(val d: DrawScope, val s: Float) {
    // Area potong: semua gambar di luar kotak ini dibuang. Dipakai untuk mengurung isi jendela (langit, awan, gedung, cuaca).
    private var cx0 = Int.MIN_VALUE; private var cy0 = Int.MIN_VALUE; private var cx1 = Int.MAX_VALUE; private var cy1 = Int.MAX_VALUE

    inline fun inside(x: Int, y: Int, w: Int, h: Int, block: () -> Unit) {
        val old = saveClip(); setClip(x, y, x + w, y + h)
        try { block() } finally { restoreClip(old) }
    }
    fun saveClip() = intArrayOf(cx0, cy0, cx1, cy1)
    fun setClip(x0: Int, y0: Int, x1: Int, y1: Int) { cx0 = x0; cy0 = y0; cx1 = x1; cy1 = y1 }
    fun restoreClip(c: IntArray) = setClip(c[0], c[1], c[2], c[3])

    fun r(col: Color, x: Int, y: Int, w: Int = 1, h: Int = 1, a: Float = 1f) {
        val x0 = maxOf(x, cx0); val y0 = maxOf(y, cy0); val x1 = minOf(x + w, cx1); val y1 = minOf(y + h, cy1)
        if (x1 <= x0 || y1 <= y0) return
        val pad = if (a < 1f) 0f else 0.6f   // piksel transparan tidak boleh saling menimpa
        d.drawRect(col.copy(alpha = a), Offset(x0 * s, y0 * s), Size((x1 - x0) * s + pad, (y1 - y0) * s + pad))
    }
    fun r(col: String, x: Int, y: Int, w: Int = 1, h: Int = 1, a: Float = 1f) = r(hex(col), x, y, w, h, a)
    fun disc(col: String, cx: Int, cy: Int, rad: Int) {
        for (y in -rad..rad) for (x in -rad..rad) if (x * x + y * y <= rad * rad + rad * .6f) r(col, cx + x, cy + y)
    }
    fun line(col: String, x0i: Float, y0i: Float, x1i: Float, y1i: Float) {
        var x0 = x0i.roundToInt(); var y0 = y0i.roundToInt(); val x1 = x1i.roundToInt(); val y1 = y1i.roundToInt()
        val dx = abs(x1 - x0); val dy = -abs(y1 - y0); val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
        var e = dx + dy
        while (true) {
            r(col, x0, y0); if (x0 == x1 && y0 == y1) break
            val e2 = 2 * e; if (e2 >= dy) { e += dy; x0 += sx }; if (e2 <= dx) { e += dx; y0 += sy }
        }
    }
}

private fun skyBlock(p: Px, x: Int, y: Int, w: Int, h: Int, H: Float, t: Long) {
    val (top, bot, stars) = sky(H)
    for (i in 0 until h) p.r(mix(top, bot, i / (h - 1f).coerceAtLeast(1f)), x, y + i, w, 1)
    if (stars > .05f) for (i in 0 until 14) {
        val sx = x + (i * 37) % w; val sy = y + (i * 53) % maxOf(2, h - 6)
        val tw = if ((t / 700 + i) % 4 == 0L) .4f else 1f
        p.r(hex("#fff6d8"), sx, sy, 1, 1, stars * tw)
    }
    val day = H >= 6 && H < 18
    val pr = if (day) (H - 6) / 12f else ((H + 6) % 24) / 12f
    val cx = (x + 4 + (w - 8) * pr).roundToInt(); val cy = (y + h - 3 - sin(pr * PI) * (h - 10)).roundToInt()
    if (day) { p.disc("#fff1a8", cx, cy, 3); p.disc("#ffd84a", cx, cy, 2) }
    else { p.disc("#f8ecc0", cx, cy, 3); p.r(top, cx + 2, cy - 1, 2, 2) }
    if (day) { val o = ((t / 900) % w).toInt()
        for ((bx, by) in listOf(8 to 3, (w * .6f).toInt() to 6)) {
            val px = x + ((bx + o) % (w + 8)) - 4
            p.r("#ffffff", px, y + by, 7, 2, .85f); p.r("#ffffff", px + 2, y + by - 1, 4, 1, .85f)
        } }
}

private fun skyline(p: Px, x: Int, y: Int, w: Int, H: Float, t: Long) {
    val night = H < 6 || H >= 18.7f
    val col = if (night) "#241c42" else if (H >= 17) "#6b4a7a" else "#7a8fb8"
    val hs = listOf(6, 10, 7, 13, 8, 11, 5, 9, 12, 7, 10, 6, 8, 11)
    var cx = x
    hs.forEachIndexed { i, bh ->
        if (cx >= x + w) return@forEachIndexed
        val bw = 5 + (i % 3)
        p.r(col, cx, y - bh, bw, bh)
        if (night) { var wy = y - bh + 2
            while (wy < y - 1) { var wx = cx + 1
                while (wx < cx + bw - 1) { if ((wx * 7 + wy * 3 + (t / 4000).toInt()) % 5 > 1) p.r("#fbbf24", wx, wy); wx += 2 }
                wy += 3 } }
        cx += bw
    }
}

private fun cat(p: Px, x: Int, y: Int, t: Long, ring: Boolean) {
    val h = hourFloat(); val awake = !ring && h >= 6 && h < 18
    val CR = "#F1DFC0"; val PE = "#D99A6C"; val DK = "#5a3d4a"; val PK = "#e58a8a"; val OUT = "#2b2140"
    val inhale = if (ring || awake) 0 else ((t / 700) % 2).toInt()
    val tail = ((t / (if (ring) 160 else if (awake) 420 else 650)) % 2).toInt()
    val ear = if (!ring && (t / (if (awake) 1800 else 4200)) % 6 == 5L) 1 else 0
    val blink = !ring && (t / (if (awake) 2400 else 3000)) % 5 == 4L
    val bh = 6 + inhale; val by = y + 10 - bh
    p.r(OUT, x + 5, by - 1, 15, bh + 2); p.r(CR, x + 6, by, 13, bh); p.r(PE, x + 11, by, 6, 2); p.r(PE, x + 8, by + 3, 3, 2); p.r(CR, x + 8, y + 10, 12, 1)
    val hy = y + (if (ring || awake) 0 else 1)
    p.r(OUT, x - 1, hy + 1, 10, 9); p.r(CR, x, hy + 2, 8, 7)
    p.r(OUT, x - 1, hy - ear, 3, 3); p.r(PE, x, hy + 1 - ear, 2, 2)
    p.r(OUT, x + 6, hy, 3, 3); p.r(PE, x + 6, hy + 1, 2, 2)
    p.r(PE, x + 3, hy + 2, 2, 2)
    if (ring || awake) { p.r(OUT, x + 1, hy + 4, 2, 3); p.r("#ffffff", x + 1, hy + 4); p.r(OUT, x + 5, hy + 4, 2, 3); p.r("#ffffff", x + 5, hy + 4) }
    else if (blink) { p.r("#9a7a5a", x + 1, hy + 5, 2, 1); p.r("#9a7a5a", x + 5, hy + 5, 2, 1) }
    else { p.r(DK, x + 1, hy + 5, 2, 1); p.r(DK, x + 5, hy + 5, 2, 1) }
    p.r(PK, x + 3, hy + 6, 2, 1)
    if (tail == 1) { p.r(OUT, x + 19, by, 3, 2); p.r(CR, x + 19, by + 1, 3, 1); p.r(OUT, x + 21, by - 3, 2, 4); p.r(PE, x + 22, by - 3, 1, 3) }
    else { p.r(OUT, x + 19, by + 3, 4, 2); p.r(CR, x + 19, by + 3, 3, 1); p.r(PE, x + 22, by + 3, 1, 1); p.r(OUT, x + 22, by + 1, 2, 3); p.r(PE, x + 23, by + 1, 1, 2) }
    if (ring) { if ((t / 250) % 2 == 0L) { p.r("#fbbf24", x + 3, y - 4, 1, 3); p.r("#fbbf24", x + 3, y, 1, 1) } }
    else if (!awake) { val ph = ((t / 600) % 6).toInt()
        for (k in 0 until 3) { val s = (ph + k * 2) % 6
            if (s < 4) { val a = 1f - s * .22f; val zx = x + 8 + k * 3 + s; val zy = y - s * 2 - 1 - k
                p.r("#cfc3ff", zx, zy, 3, 1, a); p.r("#cfc3ff", zx + 1, zy + 1, 1, 1, a); p.r("#cfc3ff", zx, zy + 2, 3, 1, a) } } }
}

private fun clock(p: Px, cx0: Int, cy: Int, r: Int, t: Long, ring: Boolean) {
    val cx = cx0 + if (ring) (if ((t / 90) % 2 == 0L) 1 else -1) else 0
    val ORG = "#f08a1c"; val DORG = "#b85a0c"; val CR = "#fbeed2"
    val bx = (r * .75f).roundToInt(); val by = (r * .85f).roundToInt(); val br = (r * .35f).roundToInt()
    p.disc(DORG, cx - bx, cy - by, br + 1); p.disc(ORG, cx - bx, cy - by, br)
    p.disc(DORG, cx + bx, cy - by, br + 1); p.disc(ORG, cx + bx, cy - by, br)
    p.r("#6b3a1c", cx - (r * .7f).roundToInt(), cy + r - 1, 3, 3); p.r("#6b3a1c", cx + (r * .7f).roundToInt() - 2, cy + r - 1, 3, 3)
    p.r(DORG, cx - 1, cy - r - 3, 3, 2)
    p.disc("#8a3f0a", cx, cy, r + 1); p.disc(ORG, cx, cy, r); p.disc(CR, cx, cy, r - 2)
    for (i in 0 until 12) { val a = i / 12f * 2 * PI; val rr = r - 3
        p.r(if (i % 3 == 0) "#3b2f5b" else "#9b8a74", cx + (sin(a) * rr).roundToInt(), cy - (cos(a) * rr).roundToInt()) }
    val H = hourFloat(); val m = (H % 1) * 60
    val ha = (H % 12) / 12 * 2 * PI; val ma = m / 60 * 2 * PI
    p.line("#3b2f5b", cx.toFloat(), cy.toFloat(), cx + (sin(ha) * r * .5).toFloat(), cy - (cos(ha) * r * .5).toFloat())
    p.line("#3b2f5b", cx.toFloat(), cy.toFloat(), cx + (sin(ma) * r * .75).toFloat(), cy - (cos(ma) * r * .75).toFloat())
    p.r("#f87171", cx, cy)
    if (ring && (t / 180) % 2 == 0L) for (s in intArrayOf(-1, 1)) for (k in 0 until 2) {
        p.line("#fff6d8", (cx + s * (r + 3 + k * 3)).toFloat(), (cy - 3).toFloat(), (cx + s * (r + 4 + k * 3)).toFloat(), cy.toFloat())
        p.line("#fff6d8", (cx + s * (r + 4 + k * 3)).toFloat(), cy.toFloat(), (cx + s * (r + 3 + k * 3)).toFloat(), (cy + 3).toFloat())
    }
}

private fun windowFrame(p: Px, x: Int, y: Int, w: Int, h: Int) { p.r("#2b2140", x - 2, y - 2, w + 4, h + 4); p.r("#6b4b3a", x - 1, y - 1, w + 2, h + 2) }

private fun sceneRoom(p: Px, t: Long, ring: Boolean, music: Boolean, weather: WeatherType?) {
    val H = hourFloat(); val dayish = H >= 6 && H < 18.7f
    p.r(if (dayish) "#6a5a8a" else "#2a2142", 0, 0, 96, 64)
    windowFrame(p, 22, 6, 52, 30)
    // semua yang ada di luar jendela dikurung ke bingkai jendela
    p.inside(22, 6, 52, 30) {
        skyBlock(p, 22, 6, 52, 30, H, t); skyline(p, 22, 36, 52, H, t)
        if (!ring) weatherOverlay(p, 22, 6, 52, 30, weather, t)
    }
    p.r("#6b4b3a", 47, 6, 2, 30); p.r("#6b4b3a", 22, 20, 52, 2)
    p.r("#b86a3c", 9, 44, 8, 8); p.r("#4cae6a", 10, 34, 2, 10); p.r("#4cae6a", 14, 36, 2, 8); p.r("#7ad28f", 8, 36, 3, 2); p.r("#7ad28f", 15, 34, 3, 2)
    p.r("#6b4b3a", 84, 36, 2, 16); p.r("#fbbf24", 80, 30, 10, 7); p.r("#fde68a", 81, 31, 8, 3)
    if (!dayish) for ((rad, al) in listOf(12 to .035f, 8 to .05f, 5 to .07f)) {
        for (y in -rad..rad) for (x in -rad..rad) if (x * x + y * y <= rad * rad) p.r("#ffb347", 85 + x, 34 + y, 1, 1, al)
    }
    p.r("#6b4b3a", 4, 52, 88, 3); p.r("#4b3326", 4, 55, 88, 9); p.r("#8a5a3c", 4, 52, 88, 1)
    cat(p, 32, 41, t, ring)
    if (ring) clock(p, 66, 43, 8, t, true) else recordPlayer(p, 58, 43, t, music)
}


/** Animasi cuaca di dalam jendela. Semua gerak berulang dan terukur (bukan acak bebas), seperti loop lofi. */
private var wpos = 0L

/** Gambar kotak yang dipotong ke area jendela. */
private fun clipR(p: Px, col: String, rx: Int, ry: Int, rw: Int, rh: Int, a: Float, x: Int, y: Int, w: Int, h: Int) {
    val x0 = maxOf(rx, x); val y0 = maxOf(ry, y); val x1 = minOf(rx + rw, x + w); val y1 = minOf(ry + rh, y + h)
    if (x1 > x0 && y1 > y0) p.r(col, x0, y0, x1 - x0, y1 - y0, a)
}

private fun cloud(p: Px, cx: Int, cy: Int, wd: Int, col: String, a: Float, x: Int, y: Int, w: Int, h: Int) {
    clipR(p, col, cx, cy + 3, wd, 3, a, x, y, w, h); clipR(p, col, cx + wd / 6, cy + 1, wd * 2 / 3, 3, a, x, y, w, h); clipR(p, col, cx + wd / 3, cy, wd / 3, 2, a, x, y, w, h)
}

/** Kilat: terlihat tepat sebelum tiap guntur di audio, dengan kilatan kedua yang lebih kecil. */
private fun lightning(p: Px, x: Int, y: Int, w: Int, h: Int) {
    val offs = intArrayOf(0, 1, 1, 0, -1, -1, 0, 1, 2, 1, 0, -1)
    for ((ev, ts) in WeatherSynth.THUNDER_AT_S.withIndex()) {
        val d = wpos - (ts * 1000L - 450)
        val bx0 = x + w * (25 + 20 * ev) / 100
        when {
            d in 0..140 -> { p.r("#ffffff", x, y, w, h, a = .55f)
                for (k in 0 until minOf(12, h / 2)) { val bx = bx0 + offs[k % offs.size] * 2; clipR(p, "#fff6b0", bx - 1, y + k * 2, 3, 2, 1f, x, y, w, h); clipR(p, "#ffffff", bx, y + k * 2, 1, 2, 1f, x, y, w, h) }
                if (h >= 20) for (k in 0 until 5) clipR(p, "#fff6b0", bx0 + 4 + k * 2, y + 10 + k, 2, 1, 1f, x, y, w, h) }
            d in 141..260 -> p.r("#ffffff", x, y, w, h, a = .16f)
            d in 330..440 -> { p.r("#ffffff", x, y, w, h, a = .36f)
                for (k in 0 until minOf(8, h / 2)) clipR(p, "#fff6b0", bx0 + 3 + offs[(k + 3) % offs.size] * 2, y + k * 2, 2, 2, 1f, x, y, w, h) }
            d in 441..900 -> p.r("#ffffff", x, y, w, h, a = .09f * (1f - (d - 441) / 460f))
        }
    }
}

private fun weatherOverlay(p: Px, x: Int, y: Int, w: Int, h: Int, type: WeatherType?, t: Long) {
    if (type == null) return
    when (type) {
        WeatherType.RAIN, WeatherType.STORM -> {
            val storm = type == WeatherType.STORM
            p.r(if (storm) "#161a2a" else "#2a3040", x, y, w, h, a = if (storm) .5f else .24f)
            // awan bergeser pelan (loop)
            val cc = if (storm) "#262b3d" else "#5c6a86"; val ca = if (storm) .9f else .6f
            for (i in 0 until 3) cloud(p, x + ((t / 260 + i * 24) % (w + 36)).toInt() - 18, y + (if (storm) 0 else 1) + (i % 2), 22 + i * 4, cc, ca, x, y, w, h)
            val n = if (storm) 46 else 28; val speed = if (storm) 34 else 55
            for (i in 0 until n) {
                val yy = (((t / speed) + i * 13) % (h + 6)).toInt() - 3
                val sx = x + (i * 37 + 11) % w - yy / (if (storm) 3 else 4)
                if (sx in x until x + w && yy in 0 until h) p.r("#a9c8ee", sx, y + yy, 1, 2, a = .85f)
            }
            // percikan di ambang jendela
            for (i in 0 until 6) if (((t / 110) + i) % 3 == 0L) p.r("#cfe2f7", x + ((i * 53 + (t / 110) * 7) % (w - 1)).toInt(), y + h - 1, 2, 1, a = .8f)
            if (storm) lightning(p, x, y, w, h)
        }
        WeatherType.SNOW -> {
            p.r("#dfe8f5", x, y, w, h, a = .12f)
            for (i in 0 until 24) {
                val fy = (((t / 150) + i * 7) % (h + 4)).toInt() - 2
                val fx = x + (i * 29 + 7) % w + (sin(t / 700.0 + i) * 2).toInt()
                if (fx in x until x + w && fy in 0 until h) { val big = i % 5 == 0; p.r("#ffffff", fx, y + fy, if (big) 2 else 1, if (big) 2 else 1, a = .9f) }
            }
        }
        WeatherType.WIND -> {
            for (i in 0 until 7) {
                val sy = y + (i * 5 + 2) % h
                val sx = x + (((t / 35) + i * 19) % (w + 20)).toInt() - 10
                for (k in 0 until 9) if (sx + k in x until x + w) p.r("#d6e6fa", sx + k, sy, 1, 1, a = .55f * (1f - abs(k - 4) / 5f))
            }
        }
        WeatherType.CRICKETS -> {
            for (i in 0 until 8) {
                val bx = x + (i * 23 + 5) % w; val by = y + h * 45 / 100 + (i * 11) % (h / 2)
                val dx = (sin(t / 900.0 + i * 1.7) * 3).toInt(); val dy = (cos(t / 1100.0 + i) * 2).toInt()
                val ph = ((t / 220) + i * 3) % 8
                val a = if (ph < 3) 1f else if (ph < 5) .4f else 0f
                if (a > 0f) { p.r("#e8ff7a", bx + dx, by + dy, 1, 1, a = a); p.r("#e8ff7a", bx + dx - 1, by + dy, 3, 1, a = a * .25f) }
            }
        }
    }
}

/** Pemutar piringan hitam di meja. Diam saat musik mati; saat menyala piringan berputar, lengan turun, dan not naik berulang. */
private fun recordPlayer(p: Px, px: Int, py: Int, t: Long, playing: Boolean) {
    val OUT = "#2b2140"; val VIN = "#17121f"; val GRV = "#3a3150"
    p.r(OUT, px - 1, py + 3, 22, 7); p.r("#6b4b3a", px, py + 4, 20, 5); p.r("#8a5a3c", px, py + 4, 20, 1)
    p.r("#3b2f5b", px + 15, py + 6, 3, 1); p.r("#fbbf24", px + 3, py + 6, 1, 1)   // tombol
    val cx = px + 8; val cy = py + 3
    for (dy in -3..3) for (dx in -8..8) {
        val e = (dx / 7.5) * (dx / 7.5) + (dy / 2.6) * (dy / 2.6)
        if (e <= 1.0) {
            val g = (dx / 5.0) * (dx / 5.0) + (dy / 1.7) * (dy / 1.7)
            p.r(if (g in 0.8..1.0) GRV else VIN, cx + dx, cy + dy)
        }
    }
    for (dy in -1..1) for (dx in -2..2) p.r("#fbbf24", cx + dx, cy + dy)
    p.r("#f1dfc0", cx, cy)
    val th = if (playing) t / 350.0 else 0.8
    for (sgn in intArrayOf(1, -1)) p.r("#9a8fc4", (cx + kotlin.math.cos(th) * 5.5 * sgn).roundToInt(), (cy + sin(th) * 1.9 * sgn).roundToInt())
    // lengan jarum
    val pivX = px + 17; val pivY = py + 1
    if (playing) p.line("#cfc3ff", pivX.toFloat(), pivY.toFloat(), (cx + 4).toFloat(), (cy + 1).toFloat())
    else p.line("#cfc3ff", pivX.toFloat(), pivY.toFloat(), (px + 14).toFloat(), (py - 2).toFloat())
    p.r("#fbbf24", pivX, pivY, 2, 2)
    if (playing) {
        val ph = ((t / 500) % 6).toInt()
        for (k in 0 until 3) {
            val st = (ph + k * 2) % 6
            if (st < 5) {
                val a = 1f - st * .18f; val nx = px + 3 + k * 5 + (st % 2); val ny = py - 3 - st * 2
                val col = if (k % 2 == 0) "#9be7ff" else "#fbbf24"
                p.r(col, nx, ny + 3, 2, 1, a); p.r(col, nx + 1, ny, 1, 3, a); p.r(col, nx + 2, ny, 1, 1, a)
            }
        }
    }
}

private fun sceneFull(p: Px, t: Long, ring: Boolean) {
    val H = hourFloat(); val dayish = H >= 6 && H < 18.7f; val W = 72
    p.r(if (dayish) "#6a5a8a" else "#251d3e", 0, 0, W, 156)
    skyBlock(p, 0, 0, W, 64, H, t); skyline(p, 0, 64, W, H, t)
    p.r("#6b4b3a", 0, 64, W, 3); p.r(if (dayish) "#5a4b7a" else "#1f1836", 0, 67, W, 89)
    p.r("#6b4b3a", 0, 0, 3, 64); p.r("#6b4b3a", W - 3, 0, 3, 64)
    p.r("#8a5a3c", 0, 112, W, 2); p.r("#4b3326", 0, 114, W, 42)
    clock(p, 22, 98, 11, t, ring); cat(p, 38, 102, t, ring)
    p.r("#b86a3c", 5, 128, 8, 7); p.r("#4cae6a", 6, 119, 2, 9); p.r("#4cae6a", 10, 121, 2, 7)
}

private fun sceneBanner(p: Px, t: Long, ring: Boolean, music: Boolean, weather: WeatherType?) {
    val H = hourFloat(); val h = 30; val dayish = H >= 6 && H < 18.7f
    // dinding kamar; langit dan cuaca hanya terlihat lewat jendela
    p.r(if (dayish) "#6a5a8a" else "#2a2142", 0, 0, 96, h)
    val wx = 8; val wy = 2; val ww = 80; val wh = 17
    windowFrame(p, wx, wy, ww, wh)
    p.inside(wx, wy, ww, wh) {
        skyBlock(p, wx, wy, ww, wh, H, t); skyline(p, wx, wy + wh, ww, H, t)
        if (!ring) weatherOverlay(p, wx, wy, ww, wh, weather, t)
    }
    p.r("#6b4b3a", wx + ww / 2 - 1, wy, 2, wh)
    p.r("#6b4b3a", 0, h - 6, 96, 6); p.r("#8a5a3c", 0, h - 6, 96, 1)
    cat(p, 60, h - 16, t, ring); clock(p, 18, h - 15, 7, t, ring)
    if (!ring) recordPlayer(p, 36, h - 15, t, music)
}

@Composable
fun PixelScene(layout: SceneLayout, ring: Boolean, modifier: Modifier = Modifier, weatherOverride: WeatherType? = null, fixedT: Long? = null, fixedHour: Float? = null) {
    var t by remember { mutableLongStateOf(UiFlags.frozenT) }
    val music by MusicController.musicActive.collectAsState()
    val live by MusicController.weather.collectAsState()
    val weather = live ?: weatherOverride
    if (UiFlags.animate) WhileStarted {
        var last = 0L
        while (true) androidx.compose.runtime.withFrameMillis { now -> if (now - last >= 60) { last = now; t = now; UiFlags.frameTicks++ } }
    }
    Canvas(modifier.fillMaxWidth().aspectRatio(layout.w / layout.h.toFloat())) {
        val s = size.width / layout.w
        val p = Px(this, s)
        hourOverride = fixedHour
        val t = fixedT ?: t
        // posisi loop cuaca: dari pemutar bila ada (kilat tepat dengan guntur), kalau tidak dari jam animasi
        wpos = if (!UiFlags.animate) UiFlags.frozenT
            else if (MusicController.weatherPosMs >= 0) (MusicController.weatherPosMs + (SystemClock.elapsedRealtime() - MusicController.weatherPosStamp)) % WeatherSynth.LOOP_MS
            else t % WeatherSynth.LOOP_MS
        when (layout) { SceneLayout.ROOM -> sceneRoom(p, t, ring, music, weather); SceneLayout.FULL -> sceneFull(p, t, ring); SceneLayout.BANNER -> sceneBanner(p, t, ring, music, weather) }
        hourOverride = null
    }
}

// ---------- Ikon piksel ----------
private val ICONS = mapOf(
    "gear" to listOf("....###....", ".#..###..#.", ".####.####.", "..##...##..", "###.....###", "###.....###", "###.....###", "..##...##..", ".####.####.", ".#..###..#.", "....###...."),
    "check" to listOf("........#.", ".......##.", "#.....##..", "##...##...", ".##.##....", "..###.....", "...#......"),
    "home" to listOf("....#....", "...###...", "..#####..", ".#######.", "#########", ".##...##.", ".##.#.##.", ".##.#.##.", ".#######."),
    "bars" to listOf("......###", "......###", "...#..###", "...#..###", "#..#..###", "#..#..###", "#..#..###", "#########"),
    "alarm" to listOf(".##...##.", "##.###.##", "..#...#..", ".#..#..#.", "#...#...#", "#...##..#", ".#.....#.", "..#####..", ".#.....#."),
    "plus" to listOf("...##...", "...##...", "...##...", "########", "########", "...##...", "...##...", "...##..."),
    "lock" to listOf("..####..", ".##..##.", ".#....#.", ".#....#.", "########", "########", "###..###", "###..###", "########"),
    "flask" to listOf("..####..", "...##...", "...##...", "..####..", ".######.", "########", "########", ".######."),
    "left" to listOf("...#", "..#.", ".#..", "#...", ".#..", "..#.", "...#"),
    "right" to listOf("#...", ".#..", "..#.", "...#", "..#.", ".#..", "#..."),
    "trash" to listOf("..###..", "#######", ".#.#.#.", ".#.#.#.", ".#.#.#.", ".#.#.#.", ".#####."),
    "qr" to listOf("###.###", "#.#.#.#", "###.###", "...#...", "###.#.#", "#.#..##", "###.#.#"),
    "math" to listOf("#######", "#.....#", "#.###.#", "#######", "#.#.#.#", "#######", "#.#.#.#", "#######"),
    "shake" to listOf("..#####..", "#.#...#.#", "#.#...#.#", "#.#...#.#", "#.#...#.#", "#.#####.#", "..#####.."),
    "steps" to listOf(".##.....", "####....", "####....", ".##.....", "...##...", "..####..", "..####..", "...##..."),
    "snooze" to listOf("#####", "...#.", "..#..", ".#...", "#####"),
    "disc" to listOf("..####..", ".#....#.", "#..##..#", "#.#..#.#", "#.#..#.#", "#..##..#", ".#....#.", "..####.."),
    "play" to listOf("#....", "##...", "###..", "####.", "###..", "##...", "#...."),
    "pause" to listOf("##.##", "##.##", "##.##", "##.##", "##.##", "##.##", "##.##"),
    "next" to listOf("#....#", "##...#", "###..#", "####.#", "###..#", "##...#", "#....#"),
    "music" to listOf("..####", "..#..#", "..#..#", "..#...", "###...", "###..."),
    "rain" to listOf("..####..", ".######.", "########", ".######.", "..#..#..", ".#..#...", "..#..#.."),
    "storm" to listOf("..####..", ".######.", "########", "..###...", "...##...", "..##....", "...#...."),
    "wind" to listOf("#####...", "......#.", "..#####.", "........", "########", "......#.", "....###."),
    "snow" to listOf("#..#..#", ".#.#.#.", "..###..", "#######", "..###..", ".#.#.#.", "#..#..#"),
    "moon" to listOf("..###.", ".##...", "##....", "##....", ".##...", "..###."),
    "up" to listOf("...#...", "..###..", ".#####.", "#######"),
    "down" to listOf("#######", ".#####.", "..###..", "...#..."),
)

@Composable
fun PixelIcon(name: String, size: Dp = 18.dp, tint: Color = Color.White, modifier: Modifier = Modifier) {
    val g = ICONS[name] ?: return
    val gw = g[0].length; val gh = g.size
    Canvas(modifier.then(Modifier.androidxSize(size, size * gw / gh))) {
        val s = this.size.height / gh
        g.forEachIndexed { y, row -> row.forEachIndexed { x, ch ->
            if (ch == '#') drawRect(tint, Offset(x * s, y * s), Size(s + .6f, s + .6f)) } }
    }
}

private fun Modifier.androidxSize(h: Dp, w: Dp): Modifier = this.then(Modifier.width(w).height(h))

