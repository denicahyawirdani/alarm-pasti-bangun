package id.pastibangun

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.pastibangun.engine.CardShape
import id.pastibangun.engine.CardSpec
import id.pastibangun.engine.PngMeta
import id.pastibangun.engine.QrCodeId
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/** Kartu yang sedang dibuat atau dilihat. */
data class CardDraft(val place: String, val id: String, val registered: Boolean)

/**
 * Layar pembuat kartu QR. Kode baru langsung terdaftar saat disimpan, diunduh, atau dicetak, jadi kartu hasil cetakan
 * bisa dipakai untuk Tugas Scan QR tanpa perlu dipindai dulu.
 */
@Composable
fun QrCardScreen(draft: CardDraft, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var place by remember { mutableStateOf(draft.place) }
    var id by remember { mutableStateOf(draft.id) }
    var registered by remember { mutableStateOf(draft.registered) }
    var shape by remember { mutableStateOf(CardShape.LANDSCAPE) }
    var dark by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf<String?>(null) }
    BackHandler { onClose() }

    val bitmap: Bitmap = remember(place, id, shape, dark) { QrCardRenderer.render(ctx, shape, dark, place, id) }
    val current by rememberUpdatedState(bitmap)

    /** Mendaftarkan kode ke aplikasi (sekali). Mengembalikan false bila nama belum diisi. */
    fun ensureRegistered(): Boolean {
        if (registered) return true
        val name = CardSpec.cleanName(place)
        if (name.isEmpty()) { msg = "Isi nama tempat dulu."; return false }
        val value = QrCodeId.value(id)
        Store.saveQr(ctx, Store.qrCodes(ctx).filter { it.value != value } + QrCode(name, value))
        registered = true
        return true
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) {
            runCatching {
                val out = ByteArrayOutputStream(); current.compress(Bitmap.CompressFormat.PNG, 100, out)
                val bytes = PngMeta.insertPhys(out.toByteArray(), CardSpec.PX_PER_MM * 1000)   // penanda ukuran fisik
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            }.onSuccess { Toast.makeText(ctx, "Kartu tersimpan", Toast.LENGTH_SHORT).show() }
                .onFailure { msg = "Gagal menyimpan gambar." }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PixelIcon("left", 18.dp, C.Cream, Modifier.clickable { onClose() }.padding(end = 12.dp))
            T(if (draft.registered) "Kartu QR" else "Buat kode QR", 20, modifier = Modifier.weight(1f))
        }

        Panel(Modifier.fillMaxWidth()) {
            if (registered) {
                T("Nama tempat", 13, C.Lav); T(CardSpec.cleanName(place), 18, C.Amber, modifier = Modifier.padding(top = 2.dp))
                T("Kode terdaftar di aplikasi.", 12, C.Mint, modifier = Modifier.padding(top = 4.dp))
            } else {
                OutlinedTextField(
                    place, { place = it.take(CardSpec.MAX_NAME); msg = null }, label = { T("Nama tempat (misal: Kamar mandi)", 13, C.Lav) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(fontFamily = Pixel, fontSize = 16.sp, color = C.Cream), visualTransformation = clearDigitsTransformation(16),
                )
            }
            T("Bentuk", 13, C.Lav, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            FlowRowCompat {
                Chip("Landscape", on = shape == CardShape.LANDSCAPE) { shape = CardShape.LANDSCAPE }
                Chip("Lencana tali", on = shape == CardShape.BADGE) { shape = CardShape.BADGE }
                Chip("Dua sisi", on = shape == CardShape.TWO_SIDED) { shape = CardShape.TWO_SIDED }
            }
            T("Tema", 13, C.Lav, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            FlowRowCompat {
                Chip("Gelap", on = dark) { dark = true }
                Chip("Terang (hemat tinta)", on = !dark) { dark = false }
            }
        }

        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(2.dp, C.Line, RoundedCornerShape(12.dp)).padding(10.dp), contentAlignment = Alignment.Center) {
            Image(
                bitmap = bitmap.asImageBitmap(), contentDescription = "Pratinjau kartu QR", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(if (shape == CardShape.BADGE) .6f else 1f).aspectRatio(bitmap.width / bitmap.height.toFloat()),
            )
        }
        T("Ukuran asli: ${"%.1f".format(CardSpec.widthMm(shape)).replace('.', ',')} x ${"%.1f".format(CardSpec.heightMm(shape)).replace('.', ',')} mm. ${QrCodeId.label(id)}", 12, C.Lav)

        if (!registered) PButton("Simpan kode", Modifier.fillMaxWidth(), icon = "check") {
            if (ensureRegistered()) msg = "Kode tersimpan. Kartu ini sudah bisa dipakai untuk Tugas Scan QR."
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PButton("Unduh PNG", Modifier.weight(1f), icon = "qr", ghost = registered) {
                if (ensureRegistered()) saver.launch(CardSpec.fileName(place, id))
            }
            PButton("Cetak", Modifier.weight(1f), ghost = true) {
                if (ensureRegistered()) CardPrintAdapter.print(ctx, bitmap, shape, "Kartu QR ${CardSpec.cleanName(place)}")
            }
        }
        if (!registered) PButton("Kode baru", Modifier.fillMaxWidth(), ghost = true) {
            id = QrCodeId.generate(Random.Default, Store.qrCodes(ctx).map { it.value }.toSet())
        }
        msg?.let { T(it, 13, if (it.startsWith("Kode tersimpan")) C.Mint else C.Rose) }
        T("Kode baru otomatis terdaftar saat kamu menyimpan, mengunduh, atau mencetak. Cetak lewat tombol Cetak supaya ukurannya pas dengan ukuran kartu. Setelah dicetak, coba pindai dulu sebelum mengandalkannya.", 12, C.Lav)
        Spacer(Modifier.height(16.dp))
    }
}
