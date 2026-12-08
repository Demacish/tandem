package casa.moller.tandem.feature.recipes.detail

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentAdapter.LayoutResultCallback
import android.print.PrintDocumentAdapter.WriteResultCallback
import android.print.PrintManager
import android.util.AndroidRuntimeException
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Skriv ut eller spara som PDF" (thin Android glue around [RecipePrintDocument]): the page goes into
 * an off-screen [WebView], and once it has loaded, its print adapter goes to Android's [PrintManager],
 * whose dialog prints or offers "Spara som PDF" (A4 preselected). The WebView lays out and paginates
 * the text (line breaks, page breaks, fraction glyphs), which a hand-written PdfDocument would have to
 * do itself.
 *
 * The WebView runs no script, reads no file and loads nothing from the network: the page is
 * self-contained. It is kept here until its page has loaded (the print framework holds it after that)
 * and destroyed when the print job is done.
 *
 * @param context the screen's context; printing needs its Activity.
 */
internal class RecipePrinter(private val context: Context) {
    private var loading: WebView? = null

    /**
     * Prints [html] as the job [name] (also the suggested PDF file name). False when the device cannot
     * print right now (no WebView package, no print service, not in an Activity); [onFailed] is called
     * when printing fails after the page has loaded.
     */
    fun print(name: String, html: String, onFailed: () -> Unit): Boolean {
        val activity = context.findActivity() ?: return false
        val printManager = activity.getSystemService(PrintManager::class.java) ?: return false
        val webView = try {
            WebView(activity)
        } catch (e: AndroidRuntimeException) {
            // No WebView package on the device right now (being updated, or removed).
            return false
        }
        webView.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            textZoom = FULL_SIZE
        }
        webView.webViewClient = PrintClient(name, printManager, onFailed)
        loading?.destroy()
        loading = webView
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        return true
    }

    private inner class PrintClient(
        private val name: String,
        private val printManager: PrintManager,
        private val onFailed: () -> Unit,
    ) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun onPageFinished(view: WebView, url: String?) {
            if (loading !== view) return
            loading = null
            val attributes = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
            try {
                printManager.print(name, ReleasingAdapter(view.createPrintDocumentAdapter(name)) { view.destroy() }, attributes)
            } catch (e: IllegalStateException) {
                view.destroy()
                onFailed()
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (loading === view) {
                loading = null
                onFailed()
            }
            view.destroy()
            return true
        }
    }

    private companion object {
        /** The page's own sizes, whatever the system's font size (the print has its own type sizes). */
        const val FULL_SIZE = 100
    }
}

/** The WebView's adapter, which destroys the WebView when the print job is done or cancelled. */
private class ReleasingAdapter(private val adapter: PrintDocumentAdapter, private val onDone: () -> Unit) : PrintDocumentAdapter() {
    override fun onStart() = adapter.onStart()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) = adapter.onLayout(oldAttributes, newAttributes, cancellationSignal, callback, extras)

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) = adapter.onWrite(pages, destination, cancellationSignal, callback)

    override fun onFinish() {
        adapter.onFinish()
        onDone()
    }
}

/**
 * The recipe's photo as a `data:` URI for the printed page, only when it is on the device already
 * (Coil's memory or disk cache, or the demo's bundled image): printing never downloads anything and
 * works offline. Null when it is not there or cannot be read.
 */
internal suspend fun cachedImageDataUri(context: Context, url: String): String? {
    val request = ImageRequest.Builder(context)
        .data(url)
        .networkCachePolicy(CachePolicy.DISABLED)
        .diskCachePolicy(CachePolicy.READ_ONLY)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .allowHardware(false)
        .size(PRINT_IMAGE_SIZE)
        .build()
    val result = try {
        SingletonImageLoader.get(context).execute(request)
    } catch (e: CancellationException) {
        throw e
    } catch (e: IllegalStateException) {
        null
    }
    val bitmap = (result as? SuccessResult)?.image?.toBitmap() ?: return null
    return withContext(Dispatchers.Default) {
        val bytes = ByteArrayOutputStream()
        // WebP keeps a transparent background; WebView reads it.
        if (!bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, PRINT_IMAGE_QUALITY, bytes)) return@withContext null
        "data:image/webp;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray())
    }
}

/** Enough for 62 mm at about 300 dpi (the photo's width on the page), and still a small page. */
private const val PRINT_IMAGE_SIZE = 900

private const val PRINT_IMAGE_QUALITY = 85

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
