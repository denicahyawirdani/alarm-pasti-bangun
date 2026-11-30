package id.pastibangun

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import id.pastibangun.engine.CardShape
import id.pastibangun.engine.CardSpec
import java.io.FileOutputStream

/** Mencetak kartu pada ukuran fisik aslinya (85,6 mm untuk lebar kartu), bukan diregangkan memenuhi halaman. */
class CardPrintAdapter(
    private val ctx: Context, private val bitmap: Bitmap, private val shape: CardShape, private val jobName: String,
) : PrintDocumentAdapter() {
    private var pdf: PrintedPdfDocument? = null

    override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal?, cb: LayoutResultCallback, extras: Bundle?) {
        pdf = PrintedPdfDocument(ctx, new)
        if (cancel?.isCanceled == true) { cb.onLayoutCancelled(); return }
        cb.onLayoutFinished(PrintDocumentInfo.Builder(jobName).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(1).build(), new != old)
    }

    override fun onWrite(pages: Array<out PageRange>?, dest: ParcelFileDescriptor, cancel: CancellationSignal?, cb: WriteResultCallback) {
        val doc = pdf ?: run { cb.onWriteFailed("Dokumen belum siap"); return }
        try {
            val page = doc.startPage(0)
            val canvas = page.canvas
            // Kanvas halaman sudah digeser ke area konten; kembalikan ke sudut halaman supaya penempatan mm akurat.
            val cr = page.info.contentRect
            canvas.translate(-cr.left.toFloat(), -cr.top.toFloat())
            drawCardOnPage(canvas, page.info.pageWidth.toFloat(), bitmap, shape)
            doc.finishPage(page)
            FileOutputStream(dest.fileDescriptor).use { doc.writeTo(it) }
            cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            cb.onWriteFailed(e.message)
        } finally { doc.close(); pdf = null }
    }

    companion object {
        /** Menggambar kartu pada ukuran fisik aslinya di kanvas halaman (satuan titik PDF, 72 per inci), di tengah dan dekat tepi atas. */
        internal fun drawCardOnPage(canvas: android.graphics.Canvas, pageWidthPt: Float, bitmap: Bitmap, shape: CardShape) {
            val (x, y) = CardSpec.placement(pageWidthPt, shape)
            val w = CardSpec.mmToPoints(CardSpec.widthMm(shape)); val h = CardSpec.mmToPoints(CardSpec.heightMm(shape))
            canvas.drawBitmap(bitmap, null, RectF(x, y, x + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
        }

        fun print(ctx: Context, bitmap: Bitmap, shape: CardShape, jobName: String) {
            val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
            pm.print(jobName, CardPrintAdapter(ctx, bitmap, shape, jobName), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
        }
    }
}
