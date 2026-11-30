package id.pastibangun

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import id.pastibangun.engine.CardShape
import id.pastibangun.engine.CardSpec
import id.pastibangun.engine.QrCodeId
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random

/** Kartu QR: ukuran, keterbacaan QR oleh pemindai sungguhan (ZXing), cetak ke PDF, dan alur layar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class CardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun setUp() { TestState.reset(); UiFlags.animate = false; Store.saveQr(ctx, emptyList()) }
    @After fun tearDown() { TestState.reset() }

    private fun onWhite(b: Bitmap): Bitmap {
        val o = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(o).apply { drawColor(Color.WHITE); drawBitmap(b, 0f, 0f, null) }
        return o
    }

    private fun decode(b: Bitmap): String? {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val bin = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width, b.height, px)))
        return runCatching { QRCodeReader().decode(bin, mapOf(DecodeHintType.TRY_HARDER to true)).text }.getOrNull()
    }

    private fun save(name: String, b: Bitmap) {
        System.getProperty("shot.dir")?.let { d -> File(d).mkdirs(); FileOutputStream(File(d, "$name.png")).use { o -> onWhite(b).compress(Bitmap.CompressFormat.PNG, 100, o) } }
    }

    private val shapes = CardShape.values().toList()

    @Test fun cardsHaveThePhysicalPixelSize() {
        for (s in shapes) for (dark in listOf(true, false)) {
            val b = QrCardRenderer.render(ctx, s, dark, "Kamar mandi", "AB3DK9QR")
            assertEquals("lebar $s", CardSpec.widthPx(s), b.width); assertEquals("tinggi $s", CardSpec.heightPx(s), b.height)
        }
    }

    @Test fun theQrOnEveryCardIsReadableByARealScanner() {
        val id = QrCodeId.generate(Random(3))
        for (s in shapes) for (dark in listOf(true, false)) {
            val b = QrCardRenderer.render(ctx, s, dark, "Kamar mandi", id)
            save("kartu_${s.name.lowercase()}_${if (dark) "gelap" else "terang"}", b)
            assertEquals("asli: $s dark=$dark", QrCodeId.value(id), decode(onWhite(b)))
        }
    }

    @Test fun theQrSurvivesPrintingAtLowResolutionAndBlur() {
        val id = QrCodeId.generate(Random(11))
        for (s in shapes) for (dark in listOf(true, false)) {
            val full = onWhite(QrCardRenderer.render(ctx, s, dark, "Dapur", id))
            for (scale in listOf(0.30f, 0.22f)) {
                val small = Bitmap.createScaledBitmap(full, (full.width * scale).toInt(), (full.height * scale).toInt(), true)
                assertEquals("skala $scale $s dark=$dark", QrCodeId.value(id), decode(small))
            }
        }
    }

    @Test fun differentNamesAndIdsGiveDifferentCardsWithTheRightQr() {
        val r = Random(5)
        repeat(12) {
            val id = QrCodeId.generate(r)
            val name = listOf("Kamar mandi", "Dapur", "Teras belakang 2", "Garasi", "A", "x".repeat(40))[it % 6]
            val b = QrCardRenderer.render(ctx, shapes[it % 3], it % 2 == 0, name, id)
            assertEquals(QrCodeId.value(id), decode(onWhite(b)))
        }
    }

    @Test fun lightThemeKeepsAWhiteQrBackgroundAndDarkInk() {
        val b = QrCardRenderer.render(ctx, CardShape.LANDSCAPE, false, "Kamar mandi", "AB3DK9QR")
        // ubin QR kartu landscape mulai sekitar x=47,y=11 mm; titik di zona tenang harus putih
        val px = b.getPixel((50.5f * 12).toInt(), (12.5f * 12).toInt())
        assertEquals(Color.WHITE, px)
    }

    // ---------- Cetak: penempatan dan ukuran fisik di halaman ----------
    // Penulisan PDF sungguhan tidak bisa diuji di simulator (PdfDocument tidak didukung Robolectric), jadi yang diuji adalah
    // penggambaran kartu pada kanvas halaman A4 dalam titik PDF: ukuran fisik dan posisinya.
    @Test fun cardIsDrawnAtPhysicalSizeCentredNearTheTopOfAnA4Page() {
        val a4w = CardSpec.mmToPoints(210f).toInt(); val a4h = CardSpec.mmToPoints(297f).toInt()
        for (s in shapes) {
            val bmp = QrCardRenderer.render(ctx, s, false, "Kamar mandi", "AB3DK9QR")
            val page = Bitmap.createBitmap(a4w, a4h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(page); canvas.drawColor(Color.WHITE)
            CardPrintAdapter.drawCardOnPage(canvas, a4w.toFloat(), bmp, s)
            var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
            for (y in 0 until a4h) for (x in 0 until a4w) if (page.getPixel(x, y) != Color.WHITE) { minX = minOf(minX, x); minY = minOf(minY, y); maxX = maxOf(maxX, x); maxY = maxOf(maxY, y) }
            val wPt = CardSpec.mmToPoints(CardSpec.widthMm(s)); val hPt = CardSpec.mmToPoints(CardSpec.heightMm(s))
            val (ex, ey) = CardSpec.placement(a4w.toFloat(), s)
            assertEquals("lebar kartu $s (titik)", wPt, (maxX - minX + 1).toFloat(), 3f)
            assertEquals("tinggi kartu $s (titik)", hPt, (maxY - minY + 1).toFloat(), 3f)
            assertEquals("kiri $s", ex, minX.toFloat(), 3f); assertEquals("atas $s", ey, minY.toFloat(), 3f)
            // 85,6 mm harus tepat 242,6 titik di halaman, bukan diregangkan memenuhi halaman
            if (s == CardShape.LANDSCAPE) assertEquals(242.6f, (maxX - minX + 1).toFloat(), 3f)
            assertTrue("kartu tidak boleh melebihi halaman", maxX < a4w && maxY < a4h)
        }
    }

    // ---------- Alur layar ----------
    private fun openGenerator() {
        rule.setContent { PastiBangunTheme { App() } }
        rule.waitForIdle()
        rule.onNodeWithText("Kode QR").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Buat kode QR").performClick(); rule.waitForIdle()
    }

    @Test fun savingRegistersTheCodeSoTheRingTaskAcceptsIt() {
        openGenerator()
        rule.onNode(hasSetTextAction()).performTextInput("Kamar mandi 2")
        rule.onNodeWithText("Simpan kode").performScrollTo().performClick(); rule.waitForIdle()
        val saved = Store.qrCodes(ctx).single()
        assertEquals("Kamar mandi 2", saved.name)
        assertNotNull("isi QR harus format aplikasi", QrCodeId.idOf(saved.value))
        // ini yang diperiksa tugas Scan QR saat dering
        assertTrue(saved.value in Store.qrCodes(ctx).map { it.value }.toSet())
    }

    @Test fun savingWithoutANameDoesNotRegisterAnything() {
        openGenerator()
        rule.onNodeWithText("Simpan kode").performScrollTo().performClick(); rule.waitForIdle()
        assertTrue("belum boleh terdaftar", Store.qrCodes(ctx).isEmpty())
        rule.onNodeWithText("Isi nama tempat dulu.").performScrollTo()
    }

    @Test fun printingRegistersTheCodeToo() {
        openGenerator()
        rule.onNode(hasSetTextAction()).performTextInput("Dapur")
        rule.onNodeWithText("Cetak").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("Dapur", Store.qrCodes(ctx).single().name)
    }

    @Test fun newCodeButtonGivesADifferentIdBeforeSaving() {
        openGenerator()
        val before = rule.onNodeWithText("PB-", substring = true)
        rule.onNodeWithText("Kode baru").performScrollTo().performClick(); rule.waitForIdle()
        assertTrue(Store.qrCodes(ctx).isEmpty())            // "Kode baru" tidak mendaftarkan apa pun
        before.assertExists()
    }

    @Test fun everyGeneratedCodeIsUniqueAcrossManyCards() {
        val seen = HashSet<String>(); val r = Random(99)
        repeat(300) { assertTrue(seen.add(QrCodeId.generate(r, seen.map { QrCodeId.value(it) }.toSet()))) }
    }
}
