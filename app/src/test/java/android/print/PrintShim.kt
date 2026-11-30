package android.print

/** Callback cetak punya konstruktor paket-privat, jadi tes harus berada di paket android.print. */
class TestLayoutCallback : PrintDocumentAdapter.LayoutResultCallback() {
    var finished = false; var cancelled = false; var failed: CharSequence? = null; var info: PrintDocumentInfo? = null
    override fun onLayoutFinished(info: PrintDocumentInfo?, changed: Boolean) { finished = true; this.info = info }
    override fun onLayoutCancelled() { cancelled = true }
    override fun onLayoutFailed(error: CharSequence?) { failed = error }
}

class TestWriteCallback : PrintDocumentAdapter.WriteResultCallback() {
    var finished = false; var failed: CharSequence? = null
    override fun onWriteFinished(pages: Array<out PageRange>?) { finished = true }
    override fun onWriteFailed(error: CharSequence?) { failed = error }
}
