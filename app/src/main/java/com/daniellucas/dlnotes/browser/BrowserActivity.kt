package com.daniellucas.dlnotes.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import com.daniellucas.dlnotes.ui.DLTheme

/**
 * Navegador interno do DL Notes. Abre links http/https e arquivos .html
 * (content:// ou file://) sem sair do app.
 */
class BrowserActivity : ComponentActivity() {

    companion object {
        fun open(ctx: Context, url: String) {
            runCatching {
                ctx.startActivity(
                    Intent(ctx, BrowserActivity::class.java)
                        .setData(Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val start = intent?.data?.toString() ?: "about:blank"
        setContent { DLTheme { BrowserScreen(start, onClose = ::finish) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(startUrl: String, onClose: () -> Unit) {
    var title by remember { mutableStateOf(startUrl) }
    var url by remember { mutableStateOf(startUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current

    BackHandler(enabled = canGoBack) { webView?.goBack() }

    Scaffold(topBar = {
        Column {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Fechar") } },
                title = {
                    Column {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                },
                actions = {
                    IconButton(onClick = { webView?.reload() }) { Icon(Icons.Default.Refresh, "Recarregar") }
                    IconButton(onClick = {
                        runCatching {
                            ctx.startActivity(Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), "Compartilhar"))
                        }
                    }) { Icon(Icons.Default.Share, "Compartilhar") }
                    IconButton(onClick = {
                        // Abre no navegador externo explicitamente
                        runCatching {
                            val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
                            ctx.startActivity(Intent.createChooser(i, "Abrir com"))
                        }
                    }) { Icon(Icons.Default.OpenInBrowser, "Navegador externo") }
                }
            )
            if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
        }
    }) { pad ->
        AndroidView(
            modifier = Modifier.padding(pad).fillMaxSize(),
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowContentAccess = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                            val s = r.url.scheme ?: return false
                            if (s == "http" || s == "https") return false
                            // tel:, mailto:, intent: etc. → sistema
                            runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, r.url)) }
                            return true
                        }
                        override fun doUpdateVisitedHistory(v: WebView, u: String?, reload: Boolean) {
                            url = u ?: url; canGoBack = v.canGoBack()
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(v: WebView, p: Int) { progress = p }
                        override fun onReceivedTitle(v: WebView, t: String?) { if (!t.isNullOrBlank()) title = t }
                    }
                    loadUrl(startUrl)
                    webView = this
                }
            },
            onRelease = { it.destroy() }
        )
    }
}
