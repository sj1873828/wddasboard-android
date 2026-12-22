package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.WebDavConfig
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.URI
import java.util.concurrent.TimeUnit

internal object InternalBrowserNetworkHelper {

    private fun effectivePort(uri: URI): Int {
        if (uri.port > 0) return uri.port
        return when (uri.scheme?.lowercase()) {
            "https" -> 443
            "http" -> 80
            else -> -1
        }
    }

    fun isSameWebDavOrigin(targetUrl: String, serverUrl: String): Boolean {
        val cleanTarget = targetUrl.trim()
        val cleanServer = serverUrl.trim()
        if (cleanTarget.isBlank() || cleanServer.isBlank()) return false
        return try {
            val targetUri = URI(cleanTarget)
            val serverUri = URI(cleanServer)
            val targetScheme = targetUri.scheme?.lowercase() ?: return false
            val serverScheme = serverUri.scheme?.lowercase() ?: return false
            if (targetScheme != "http" && targetScheme != "https") return false
            if (serverScheme != "http" && serverScheme != "https") return false
            val targetHost = targetUri.host ?: return false
            val serverHost = serverUri.host ?: return false
            targetScheme == serverScheme &&
                targetHost.equals(serverHost, ignoreCase = true) &&
                effectivePort(targetUri) == effectivePort(serverUri)
        } catch (_: Exception) {
            false
        }
    }

    fun isSameWebDavHostName(host: String, serverUrl: String): Boolean {
        val cleanHost = host.trim()
        val cleanServer = serverUrl.trim()
        if (cleanHost.isBlank() || cleanServer.isBlank()) return false
        return try {
            val serverHost = URI(cleanServer).host ?: return false
            cleanHost.equals(serverHost, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    fun parseMimeAndCharset(contentType: String?, requestUrl: String): Pair<String, String?> {
        if (!contentType.isNullOrBlank()) {
            val parts = contentType.split(";")
            val mime = parts.firstOrNull()?.trim()?.lowercase().orEmpty()
            val charset = parts.drop(1)
                .map { it.trim() }
                .firstOrNull { it.startsWith("charset=", ignoreCase = true) }
                ?.substringAfter("=")
                ?.trim()
                ?.trim('"', '\'')
                ?.takeIf { it.isNotBlank() }
            if (mime.isNotBlank()) {
                val resolvedCharset = charset ?: if (isTextLikeMime(mime)) "UTF-8" else null
                return Pair(mime, resolvedCharset)
            }
        }
        val guessed = guessMimeFromUrl(requestUrl)
        return Pair(guessed, if (isTextLikeMime(guessed)) "UTF-8" else null)
    }

    private fun isTextLikeMime(mime: String): Boolean {
        return mime.startsWith("text/") ||
            mime == "application/javascript" ||
            mime == "application/json" ||
            mime == "application/xml" ||
            mime == "image/svg+xml"
    }

    private fun guessMimeFromUrl(url: String): String {
        val path = url.substringBefore("?").substringBefore("#").lowercase()
        return when {
            path.endsWith(".html") || path.endsWith(".htm") -> "text/html"
            path.endsWith(".css") -> "text/css"
            path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
            path.endsWith(".json") -> "application/json"
            path.endsWith(".svg") -> "image/svg+xml"
            path.endsWith(".png") -> "image/png"
            path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".ico") -> "image/x-icon"
            path.endsWith(".txt") || path.endsWith(".md") -> "text/plain"
            else -> "text/html"
        }
    }

    fun buildPropfindDirectoryHtml(requestUrl: String, xmlBody: String): String? {
        val hrefRegex = Regex("<(?:[A-Za-z0-9_-]+:)?href>([^<]+)</(?:[A-Za-z0-9_-]+:)?href>", RegexOption.IGNORE_CASE)
        val rawHrefs = hrefRegex.findAll(xmlBody)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
        if (rawHrefs.isEmpty()) return null

        val reqUri = try { URI(requestUrl) } catch (_: Exception) { null }
        val reqPath = reqUri?.rawPath?.trimEnd('/') ?: ""

        val entries = rawHrefs.mapNotNull { href ->
            val resolvedHref = try {
                if (reqUri != null) reqUri.resolve(href).toString() else href
            } catch (_: Exception) {
                href
            }
            val itemPath = try { URI(resolvedHref).rawPath?.trimEnd('/') ?: "" } catch (_: Exception) { "" }
            if (itemPath == reqPath) return@mapNotNull null
            val displayName = try {
                val decoded = java.net.URLDecoder.decode(itemPath.substringAfterLast('/'), "UTF-8")
                if (href.endsWith("/")) "$decoded/" else decoded
            } catch (_: Exception) {
                href
            }.ifBlank { href }
            resolvedHref to displayName
        }

        val listItemsHtml = if (entries.isEmpty()) {
            "<li style=\"color:#94a3b8;padding:12px 0;\">Carpeta vacía</li>"
        } else {
            entries.joinToString("\n") { (href, name) ->
                val escapedHref = escapeHtml(href)
                val escapedName = escapeHtml(name)
                "<li style=\"border-bottom:1px solid #334155;\"><a href=\"$escapedHref\" style=\"display:block;padding:12px 8px;color:#38bdf8;text-decoration:none;font-size:15px;\">$escapedName</a></li>"
            }
        }

        return """
            <!DOCTYPE html>
            <html lang="es">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <title>Índice WebDAV</title>
            </head>
            <body style="margin:0;padding:16px;background:#0f172a;color:#f8fafc;font-family:sans-serif;">
              <h2 style="margin:0 0 12px 0;font-size:16px;color:#e2e8f0;word-break:break-all;">${escapeHtml(requestUrl)}</h2>
              <ul style="list-style:none;margin:0;padding:0;">$listItemsHtml</ul>
            </body>
            </html>
        """.trimIndent()
    }

    fun buildStatusPageHtml(requestUrl: String, statusCode: Int, message: String): String {
        val safeUrl = escapeHtml(requestUrl)
        val safeMsg = escapeHtml(message.ifBlank { "El servidor devolvió el código HTTP $statusCode." })
        return """
            <!DOCTYPE html>
            <html lang="es">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <title>Respuesta HTTP $statusCode</title>
            </head>
            <body style="margin:0;padding:24px;background:#0f172a;color:#f8fafc;font-family:sans-serif;">
              <div style="max-width:520px;margin:24px auto;padding:20px;border-radius:16px;background:#1e293b;border:1px solid #334155;">
                <div style="font-size:13px;color:#fbbf24;font-weight:bold;margin-bottom:8px;">HTTP $statusCode</div>
                <div style="font-size:16px;font-weight:600;margin-bottom:8px;">$safeMsg</div>
                <div style="font-size:12px;color:#94a3b8;word-break:break-all;margin-bottom:16px;">$safeUrl</div>
                <button onclick="location.reload()" style="padding:10px 16px;border:none;border-radius:10px;background:#38bdf8;color:#0f172a;font-weight:bold;font-size:14px;">Reintentar</button>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}

private class ResponseClosingInputStream(
    private val delegate: InputStream,
    private val response: Response
) : FilterInputStream(delegate) {
    override fun close() {
        try {
            super.close()
        } finally {
            try {
                response.close()
            } catch (_: Exception) {
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InternalBrowserScreen(
    url: String,
    webDavConfig: WebDavConfig = WebDavConfig(),
    onClose: () -> Unit,
    onOpenInExternal: (String) -> Unit
) {
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(url) }
    var pageTitle by remember { mutableStateOf("Cargando...") }
    var loadProgress by remember { mutableStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var mainFrameErrorMessage by remember { mutableStateOf<String?>(null) }
    var lastRequestedUrl by remember { mutableStateOf("") }

    val latestWebDavConfig by rememberUpdatedState(webDavConfig)

    val browserHttpClient = remember {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun buildAuthHeadersFor(targetUrl: String, config: WebDavConfig): Map<String, String> {
        if (config.username.isNotBlank() && InternalBrowserNetworkHelper.isSameWebDavOrigin(targetUrl, config.serverUrl)) {
            return mapOf("Authorization" to Credentials.basic(config.username.trim(), config.password, Charsets.UTF_8))
        }
        return emptyMap()
    }

    fun executeWebDavGetForWebView(request: WebResourceRequest, config: WebDavConfig): WebResourceResponse? {
        val reqUrl = request.url?.toString() ?: return null
        if (!request.method.equals("GET", ignoreCase = true)) return null
        if (!InternalBrowserNetworkHelper.isSameWebDavOrigin(reqUrl, config.serverUrl)) return null

        return try {
            val reqBuilder = Request.Builder().url(reqUrl)
            request.requestHeaders?.forEach { (key, value) ->
                val lower = key.lowercase()
                if (lower != "host" && lower != "content-length" && lower != "connection" && lower != "authorization") {
                    reqBuilder.header(key, value)
                }
            }
            val cookies = try {
                CookieManager.getInstance().getCookie(reqUrl)
            } catch (_: Exception) {
                null
            }
            if (!cookies.isNullOrBlank() && request.requestHeaders?.keys?.none { it.equals("Cookie", ignoreCase = true) } != false) {
                reqBuilder.header("Cookie", cookies)
            }
            val authValue = if (config.username.isNotBlank()) {
                Credentials.basic(config.username.trim(), config.password, Charsets.UTF_8)
            } else null
            if (authValue != null) {
                reqBuilder.header("Authorization", authValue)
            }

            val response = browserHttpClient.newCall(reqBuilder.build()).execute()
            val finalUrl = response.request.url.toString()

            try {
                val cm = CookieManager.getInstance()
                response.headers("Set-Cookie").forEach { setCookie ->
                    cm.setCookie(finalUrl, setCookie)
                }
            } catch (_: Exception) {
            }

            val sanitizedHeaders = LinkedHashMap<String, String>()
            for (i in 0 until response.headers.size) {
                val name = response.headers.name(i)
                val lower = name.lowercase()
                if (lower == "content-encoding" || lower == "transfer-encoding" || lower == "content-length" ||
                    lower == "x-frame-options" || lower == "content-security-policy"
                ) {
                    continue
                }
                val existing = sanitizedHeaders[name]
                val value = response.headers.value(i)
                sanitizedHeaders[name] = if (existing == null) value else "$existing, $value"
            }

            val code = response.code
            val reason = response.message.ifBlank { if (code in 200..299) "OK" else "HTTP $code" }
            val contentType = response.header("Content-Type")
            val (mime, charset) = InternalBrowserNetworkHelper.parseMimeAndCharset(contentType, finalUrl)

            // Handle main-frame WebDAV collections / non-2xx responses so Chromium never fails with net::ERR_HTTP_RESPONSE_CODE_FAILURE
            if (request.isForMainFrame && code >= 400) {
                if (code == 403 || code == 404 || code == 405 || code == 501) {
                    val propBuilder = Request.Builder()
                        .url(finalUrl)
                        .header("Depth", "1")
                        .method("PROPFIND", ByteArray(0).toRequestBody(null))
                    if (authValue != null) {
                        propBuilder.header("Authorization", authValue)
                    }
                    try {
                        browserHttpClient.newCall(propBuilder.build()).execute().use { propResp ->
                            if (propResp.isSuccessful || propResp.code == 207) {
                                val xml = propResp.body?.string().orEmpty()
                                val html = InternalBrowserNetworkHelper.buildPropfindDirectoryHtml(finalUrl, xml)
                                if (html != null) {
                                    response.close()
                                    return WebResourceResponse(
                                        "text/html",
                                        "UTF-8",
                                        200,
                                        "OK",
                                        mapOf("Cache-Control" to "no-cache"),
                                        ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
                                    )
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }

                val bodyBytes = response.use { it.body?.bytes() ?: ByteArray(0) }
                if (bodyBytes.isNotEmpty() && mime.contains("html")) {
                    return WebResourceResponse(
                        mime,
                        charset ?: "UTF-8",
                        200,
                        "OK",
                        sanitizedHeaders,
                        ByteArrayInputStream(bodyBytes)
                    )
                }

                val statusMsg = when (code) {
                    401, 403 -> "Acceso denegado ($code). Revisa el usuario y contraseña WebDAV en Ajustes."
                    404 -> "Recurso no encontrado en el servidor (404)."
                    405 -> "El servidor no permite abrir esta ruta directamente con GET (405)."
                    else -> "El servidor respondió con código HTTP $code ($reason)."
                }
                val fallbackHtml = InternalBrowserNetworkHelper.buildStatusPageHtml(finalUrl, code, statusMsg)
                return WebResourceResponse(
                    "text/html",
                    "UTF-8",
                    200,
                    "OK",
                    mapOf("Cache-Control" to "no-cache"),
                    ByteArrayInputStream(fallbackHtml.toByteArray(Charsets.UTF_8))
                )
            }

            // Stream subresources and successful main-frame responses directly
            val bodyStream = response.body?.byteStream()
            if (bodyStream == null) {
                response.close()
                return WebResourceResponse(
                    mime,
                    charset,
                    if (code in 100..599) code else 200,
                    reason,
                    sanitizedHeaders,
                    ByteArrayInputStream(ByteArray(0))
                )
            }

            WebResourceResponse(
                mime,
                charset,
                if (code in 100..599) code else 200,
                reason,
                sanitizedHeaders,
                ResponseClosingInputStream(bodyStream, response)
            )
        } catch (_: Exception) {
            null
        }
    }

    // Intercept back button: go back in web history if possible, otherwise close browser
    BackHandler {
        if (webViewInstance?.canGoBack() == true) {
            webViewInstance?.goBack()
        } else {
            onClose()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("internal_browser_fullscreen"),
        color = Color(0xFF0F172A)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // WebView Content Container (full height above footer)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.White)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )

                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            cookieManager.setAcceptThirdPartyCookies(this, true)

                            if (webDavConfig.username.isNotBlank() && webDavConfig.serverUrl.isNotBlank()) {
                                try {
                                    val host = URI(webDavConfig.serverUrl.trim()).host
                                    if (!host.isNullOrBlank()) {
                                        @Suppress("DEPRECATION")
                                        WebViewDatabase.getInstance(ctx).setHttpAuthUsernamePassword(
                                            host,
                                            "",
                                            webDavConfig.username.trim(),
                                            webDavConfig.password
                                        )
                                    }
                                } catch (_: Exception) {
                                }
                            }

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                @Suppress("DEPRECATION")
                                databaseEnabled = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                builtInZoomControls = true
                                displayZoomControls = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                cacheMode = WebSettings.LOAD_DEFAULT
                                userAgentString = userAgentString.replace("; wv", "")
                            }

                            var authRetryCount = 0

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, pageUrl: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, pageUrl, favicon)
                                    if (!pageUrl.isNullOrBlank() && pageUrl != "about:blank") {
                                        currentUrl = pageUrl
                                    }
                                    mainFrameErrorMessage = null
                                    isLoading = true
                                }

                                override fun onPageFinished(view: WebView?, pageUrl: String?) {
                                    super.onPageFinished(view, pageUrl)
                                    if (!pageUrl.isNullOrBlank() && pageUrl != "about:blank") {
                                        currentUrl = pageUrl
                                    }
                                    view?.title?.let { if (it.isNotBlank()) pageTitle = it }
                                    authRetryCount = 0
                                    isLoading = false
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    if (request?.isForMainFrame == true && !request.isRedirect) {
                                        val targetUrl = request.url?.toString() ?: return false
                                        val headers = buildAuthHeadersFor(targetUrl, latestWebDavConfig)
                                        if (headers.isNotEmpty()) {
                                            view?.loadUrl(targetUrl, headers)
                                            return true
                                        }
                                    }
                                    return false
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    if (request == null) return null
                                    return executeWebDavGetForWebView(request, latestWebDavConfig)
                                }

                                override fun onReceivedHttpAuthRequest(
                                    view: WebView?,
                                    handler: HttpAuthHandler?,
                                    host: String?,
                                    realm: String?
                                ) {
                                    val cfg = latestWebDavConfig
                                    if (handler != null &&
                                        !host.isNullOrBlank() &&
                                        cfg.username.isNotBlank() &&
                                        InternalBrowserNetworkHelper.isSameWebDavHostName(host, cfg.serverUrl) &&
                                        authRetryCount < 2
                                    ) {
                                        authRetryCount++
                                        handler.proceed(cfg.username.trim(), cfg.password)
                                    } else {
                                        handler?.cancel()
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    super.onReceivedError(view, request, error)
                                    if (request?.isForMainFrame != true) return
                                    isLoading = false
                                    val desc = error?.description?.toString().orEmpty()
                                    mainFrameErrorMessage = if (desc.contains("ERR_HTTP_RESPONSE_CODE_FAILURE", ignoreCase = true)) {
                                        "El servidor rechazó la respuesta HTTP. Comprueba la URL o credenciales en Ajustes."
                                    } else {
                                        desc.ifBlank { "No se pudo cargar la página solicitada." }
                                    }
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    super.onProgressChanged(view, newProgress)
                                    loadProgress = newProgress
                                    if (newProgress >= 100) {
                                        isLoading = false
                                    }
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    super.onReceivedTitle(view, title)
                                    title?.let { if (it.isNotBlank()) pageTitle = it }
                                }
                            }

                            val initialHeaders = buildAuthHeadersFor(url, webDavConfig)
                            lastRequestedUrl = url
                            if (initialHeaders.isNotEmpty()) {
                                loadUrl(url, initialHeaders)
                            } else {
                                loadUrl(url)
                            }
                            webViewInstance = this
                        }
                    },
                    update = { view ->
                        webViewInstance = view
                        if (lastRequestedUrl != url) {
                            lastRequestedUrl = url
                            currentUrl = url
                            mainFrameErrorMessage = null
                            val headers = buildAuthHeadersFor(url, webDavConfig)
                            if (headers.isNotEmpty()) {
                                view.loadUrl(url, headers)
                            } else {
                                view.loadUrl(url)
                            }
                        }
                    }
                )

                // Clean error recovery overlay replacing Chromium's raw net::ERR_HTTP_RESPONSE_CODE_FAILURE screen
                val errorMsg = mainFrameErrorMessage
                if (errorMsg != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0F172A))
                            .padding(24.dp)
                            .testTag("browser_error_overlay"),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WifiOff,
                                    contentDescription = null,
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "No se pudo abrir la página",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCBD5E1)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = currentUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            mainFrameErrorMessage = null
                                            val headers = buildAuthHeadersFor(currentUrl, webDavConfig)
                                            if (headers.isNotEmpty()) {
                                                webViewInstance?.loadUrl(currentUrl, headers)
                                            } else {
                                                webViewInstance?.reload()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Reintentar")
                                    }
                                    Button(
                                        onClick = { onOpenInExternal(currentUrl) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Abrir fuera")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Loading progress bar right above the bottom footer bar
            AnimatedVisibility(
                visible = isLoading && loadProgress in 1..99,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color(0xFF334155)
                )
            }

            // Footer Bar (Pie de página): Close, Title + URL, Reload, Open in External Browser
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("browser_footer_bar"),
                color = Color(0xFF1E293B),
                tonalElevation = 8.dp,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Close Browser Button
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("browser_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cerrar navegador",
                            tint = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    // Title & URL badge
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 4.dp)
                    ) {
                        Text(
                            text = if (pageTitle.isNotBlank()) pageTitle else "Navegador",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (currentUrl.startsWith("https://", ignoreCase = true)) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = null,
                                tint = if (currentUrl.startsWith("https://", ignoreCase = true)) Color(0xFF22C55E) else Color(0xFFF59E0B),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = currentUrl.removePrefix("http://").removePrefix("https://"),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 11.sp,
                                modifier = Modifier.testTag("browser_footer_url")
                            )
                        }
                    }

                    // Reload Button
                    IconButton(
                        onClick = {
                            mainFrameErrorMessage = null
                            val headers = buildAuthHeadersFor(currentUrl, webDavConfig)
                            if (headers.isNotEmpty()) {
                                webViewInstance?.loadUrl(currentUrl, headers)
                            } else {
                                webViewInstance?.reload()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("browser_reload_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Recargar",
                            tint = Color(0xFFCBD5E1),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Open in External Browser Button
                    IconButton(
                        onClick = { onOpenInExternal(currentUrl) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("browser_external_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInBrowser,
                            contentDescription = "Abrir en navegador externo",
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
