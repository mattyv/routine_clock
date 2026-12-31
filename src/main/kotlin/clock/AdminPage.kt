package clock.probe

import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.net.URI

@Composable
internal fun AdminPage(origin: String, close: () -> Unit) {
    val allowed = remember(origin) { AdminOrigin.parse(origin) }
    Column(Modifier.fillMaxSize()) {
        Button(onClick = close) { Text("Back to controls") }
        if (allowed == null) {
            Text("Admin page unavailable")
        } else {
            AndroidView(
                modifier = Modifier.weight(1f),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.setSupportMultipleWindows(false)
                        webViewClient = AdminClient(allowed)
                        loadUrl(allowed.home)
                    }
                },
                onReset = null,
                onRelease = { view ->
                    view.stopLoading()
                    view.destroy()
                }
            )
        }
    }
}

private class AdminClient(private val origin: AdminOrigin) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        !origin.permits(request.url.toString())

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
        if (origin.permits(request.url.toString())) null else blockedResponse()

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
    }

    private fun blockedResponse() = WebResourceResponse(
        "text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0))
    )
}

internal class AdminOrigin private constructor(private val uri: URI) {
    val home: String = "https://${uri.rawAuthority}/"

    fun permits(address: String): Boolean {
        val target = parseUri(address) ?: return false
        return target.isHttpsHost() && target.userInfo == null &&
            uri.host.equals(target.host, ignoreCase = true) && uri.httpsPort() == target.httpsPort()
    }

    companion object {
        fun parse(value: String): AdminOrigin? {
            val uri = parseUri(value) ?: return null
            if (!uri.isHttpsHost() || uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
                (uri.rawPath != "" && uri.rawPath != "/")) return null
            return AdminOrigin(uri)
        }
    }
}

// URI parsing and origin comparison are kept at the navigation boundary.
private fun parseUri(value: String): URI? = try { URI(value) } catch (_: java.net.URISyntaxException) { null }
private fun URI.isHttpsHost() = scheme.equals("https", ignoreCase = true) && host != null && port in -1..65535
private fun URI.httpsPort() = if (port == -1) 443 else port
