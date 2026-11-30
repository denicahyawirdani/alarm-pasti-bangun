package id.pastibangun

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val Midnight = Color(0xFF1E1B2E); val Indigo = Color(0xFF3B2F5B); val Lav = Color(0xFF8D829F)
    val Cream = Color(0xFFF1DFC0); val Peach = Color(0xFFD99A6C); val Amber = Color(0xFFFBBF24)
    val Mint = Color(0xFF34D399); val Rose = Color(0xFFF87171); val Panel = Color(0xE01E1B2E)
    val Line = Color(0x738D829F)
}

val Pixel = FontFamily(Font(R.font.pixelify))
val Pixel2 = FontFamily(Font(R.font.pressstart))

private fun ts(size: Int, w: FontWeight = FontWeight.Normal, fam: FontFamily = Pixel) =
    TextStyle(fontFamily = fam, fontSize = size.sp, fontWeight = w, color = C.Cream)

@Composable
fun PastiBangunTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = C.Amber, onPrimary = Color(0xFF2A1D05), background = C.Midnight, onBackground = C.Cream,
        surface = C.Midnight, onSurface = C.Cream, secondary = C.Mint, error = C.Rose,
        surfaceVariant = Color(0xFF2A2442), onSurfaceVariant = C.Lav, outline = C.Line,
    )
    val base = Typography()
    val typo = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = Pixel2, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = 0.sp), displayMedium = base.displayMedium.copy(fontFamily = Pixel),
        displaySmall = base.displaySmall.copy(fontFamily = Pixel), headlineLarge = base.headlineLarge.copy(fontFamily = Pixel),
        headlineMedium = base.headlineMedium.copy(fontFamily = Pixel), headlineSmall = base.headlineSmall.copy(fontFamily = Pixel),
        titleLarge = base.titleLarge.copy(fontFamily = Pixel), titleMedium = base.titleMedium.copy(fontFamily = Pixel),
        titleSmall = base.titleSmall.copy(fontFamily = Pixel), bodyLarge = base.bodyLarge.copy(fontFamily = Pixel),
        bodyMedium = base.bodyMedium.copy(fontFamily = Pixel), bodySmall = base.bodySmall.copy(fontFamily = Pixel),
        labelLarge = base.labelLarge.copy(fontFamily = Pixel), labelMedium = base.labelMedium.copy(fontFamily = Pixel),
        labelSmall = base.labelSmall.copy(fontFamily = Pixel),
    )
    MaterialTheme(colorScheme = scheme, typography = typo, content = content)
}

/**
 * Semua angka ditulis dengan Press Start 2P: di ukuran kecil, angka Pixelify sering tertukar (5 terbaca S, 2 dan 8 mirip).
 * Huruf tetap Pixelify. Angka dibuat sedikit lebih kecil supaya tingginya serasi dengan huruf.
 */
internal fun clearDigits(text: String, size: Int): AnnotatedString {
    if (text.none { it.isDigit() }) return AnnotatedString(text)
    val digit = SpanStyle(fontFamily = Pixel2, fontSize = (size * 0.78f).sp, letterSpacing = 0.8.sp)
    return buildAnnotatedString { for (c in text) if (c.isDigit()) withStyle(digit) { append(c) } else append(c) }
}

@Composable
fun T(text: String, size: Int = 16, color: Color = C.Cream, bold: Boolean = false, pixel2: Boolean = false, modifier: Modifier = Modifier,
      center: Boolean = false, singleLine: Boolean = false) {
    val shown = remember(text, size, pixel2) { if (pixel2) AnnotatedString(text) else clearDigits(text, size) }
    Text(shown, modifier = modifier, color = color, fontSize = size.sp, fontFamily = if (pixel2) Pixel2 else Pixel,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = if (center) androidx.compose.ui.text.style.TextAlign.Center else null,
        maxLines = if (singleLine) 1 else Int.MAX_VALUE, softWrap = !singleLine)
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(C.Panel).border(BorderStroke(2.dp, C.Line), RoundedCornerShape(14.dp)).padding(14.dp),
        content = content
    )

@Composable
fun PButton(text: String, modifier: Modifier = Modifier, icon: String? = null, ghost: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = if (ghost) Color.Transparent else C.Amber
    val fg = if (ghost) C.Cream else Color(0xFF2A1D05)
    Row(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(if (enabled) bg else bg.copy(alpha = .4f))
            .then(if (ghost) Modifier.border(2.dp, C.Line, RoundedCornerShape(14.dp)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { PixelIcon(icon, 16.dp, fg); Spacer(Modifier.width(8.dp)) }
        T(text, 16, fg, bold = true, center = true)
    }
}

@Composable
fun Chip(text: String, on: Boolean = false, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier.clip(RoundedCornerShape(99.dp)).background(if (on) C.Amber else Color(0x478D829F))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) { T(text, 13, if (on) Color(0xFF2A1D05) else C.Cream) }
}

/** Kotak hari: tujuh kotak sama lebar dalam satu baris, teks tidak pernah membungkus. */
@Composable
fun RowScope.DayChip(text: String, on: Boolean, onClick: (() -> Unit)? = null) {
    Box(
        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
            .background(if (on) C.Amber else Color(0x478D829F))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (on) Color(0xFF2A1D05) else C.Cream, fontSize = 13.sp, fontFamily = Pixel, maxLines = 1, softWrap = false) }
}

@Composable
fun PSwitch(on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.width(54.dp).height(30.dp).clip(RoundedCornerShape(99.dp))
            .background(if (on) C.Mint else Color(0xFF4B4560).copy(alpha = if (enabled) 1f else .5f))
            .clickable(enabled = enabled) { onChange(!on) }
    ) {
        Box(Modifier.padding(3.dp).offset(x = if (on) 24.dp else 0.dp).size(24.dp).clip(RoundedCornerShape(99.dp)).background(C.Cream))
    }
}

@Composable
fun Stepper(label: String, value: Int, min: Int, max: Int, step: Int = 1, suffix: String = "", onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, 15, modifier = Modifier.weight(1f))
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x478D829F)).clickable { onChange((value - step).coerceAtLeast(min)) },
            contentAlignment = Alignment.Center) { T("-", 20) }
        T("$value$suffix", 16, C.Amber, modifier = Modifier.widthIn(min = 56.dp), bold = true)
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x478D829F)).clickable { onChange((value + step).coerceAtMost(max)) },
            contentAlignment = Alignment.Center) { T("+", 20) }
    }
}

val Int.dpx: Dp get() = this.dp

/** Untuk kolom isian: angka yang diketik pengguna ikut tampil dengan font angka yang tegas. Posisi kursor tidak berubah. */
fun clearDigitsTransformation(size: Int) = androidx.compose.ui.text.input.VisualTransformation { text ->
    androidx.compose.ui.text.input.TransformedText(clearDigits(text.text, size), androidx.compose.ui.text.input.OffsetMapping.Identity)
}
