package com.example.data.remote

import com.example.data.model.WebDavConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class WebDavClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun normalizeUrl(base: String, filename: String): String {
        val trimmedBase = base.trim()
        val separator = if (trimmedBase.endsWith("/")) "" else "/"
        return "$trimmedBase$separator$filename"
    }

    private fun authHeader(username: String, password: String): String {
        return Credentials.basic(username.trim(), password, Charsets.UTF_8)
    }

    suspend fun testConnection(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        val validated = com.example.data.model.validateWebDavConfig(
            serverUrl = config.serverUrl,
            username = config.username,
            password = config.password,
            autoSyncOnStart = config.autoSyncOnStart,
            alwaysSync = config.alwaysSync
        )
        if (validated.isFailure) {
            return@withContext Result.failure(validated.exceptionOrNull()!!)
        }
        val cleanConfig = validated.getOrThrow()

        try {
            val url = cleanConfig.serverUrl
            val protocol = cleanConfig.protocolLabel
            val headBuilder = Request.Builder().url(url).head()
            if (cleanConfig.username.isNotBlank()) {
                headBuilder.header("Authorization", authHeader(cleanConfig.username, cleanConfig.password))
            }

            client.newCall(headBuilder.build()).execute().use { response ->
                when {
                    response.isSuccessful || response.code == 207 -> {
                        return@withContext Result.success("Conexión $protocol exitosa (Código ${response.code})")
                    }
                    response.code == 401 || response.code == 403 -> {
                        return@withContext Result.failure(IOException("Credenciales rechazadas (${response.code}). Verifica usuario y contraseña."))
                    }
                    response.code == 405 || response.code == 501 || response.code == 400 -> {
                        // Many WebDAV servers disallow HEAD on collection URLs; try PROPFIND Depth 0 then GET
                        val propBuilder = Request.Builder()
                            .url(url)
                            .header("Depth", "0")
                            .method("PROPFIND", ByteArray(0).toRequestBody(null))
                        if (cleanConfig.username.isNotBlank()) {
                            propBuilder.header("Authorization", authHeader(cleanConfig.username, cleanConfig.password))
                        }
                        client.newCall(propBuilder.build()).execute().use { propResp ->
                            when {
                                propResp.isSuccessful || propResp.code == 207 || propResp.code == 405 -> {
                                    return@withContext Result.success("Conexión $protocol exitosa (Código ${propResp.code})")
                                }
                                propResp.code == 401 || propResp.code == 403 -> {
                                    return@withContext Result.failure(IOException("Credenciales rechazadas (${propResp.code}). Verifica usuario y contraseña."))
                                }
                                else -> {
                                    return@withContext Result.failure(IOException("El servidor respondió con código: ${propResp.code} ${propResp.message}"))
                                }
                            }
                        }
                    }
                    else -> {
                        return@withContext Result.failure(IOException("El servidor $protocol respondió con código: ${response.code} ${response.message}"))
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadFile(config: WebDavConfig, filename: String): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalArgumentException("URL de WebDAV no configurada"))
        }

        try {
            val fileUrl = normalizeUrl(config.serverUrl, filename)
            val requestBuilder = Request.Builder().url(fileUrl)
            if (config.username.isNotBlank()) {
                requestBuilder.header("Authorization", authHeader(config.username, config.password))
            }
            requestBuilder.header("Cache-Control", "no-cache")

            client.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.isSuccessful -> Result.success(response.body?.string() ?: "")
                    response.code == 404 -> Result.failure(FileNotFoundException("Archivo $filename no encontrado en servidor (404)"))
                    response.code == 401 || response.code == 403 -> Result.failure(IOException("Acceso denegado (${response.code}): verifica tus credenciales WebDAV"))
                    else -> Result.failure(IOException("Error al descargar $filename: HTTP ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadFile(config: WebDavConfig, filename: String, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalArgumentException("URL de WebDAV no configurada"))
        }

        try {
            val fileUrl = normalizeUrl(config.serverUrl, filename)
            val mediaType = "text/plain; charset=utf-8".toMediaType()
            val body = content.toRequestBody(mediaType)

            val requestBuilder = Request.Builder()
                .url(fileUrl)
                .put(body)

            if (config.username.isNotBlank()) {
                requestBuilder.header("Authorization", authHeader(config.username, config.password))
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.isSuccessful || response.code == 201 || response.code == 204 -> Result.success(Unit)
                    response.code == 401 || response.code == 403 -> Result.failure(IOException("Acceso denegado (${response.code}) al subir $filename"))
                    else -> Result.failure(IOException("Error al subir $filename: HTTP ${response.code} ${response.message}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadBinary(fullUrl: String, config: WebDavConfig): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val requestBuilder = Request.Builder().url(fullUrl)
            applyAuthIfMatchingHost(requestBuilder, fullUrl, config)
            requestBuilder.header("Cache-Control", "no-cache")

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (response.isSuccessful) {
                    val bytes = response.body?.bytes() ?: ByteArray(0)
                    Result.success(bytes)
                } else {
                    Result.failure(IOException("Error HTTP ${response.code} al descargar imagen $fullUrl"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun applyAuthIfMatchingHost(builder: Request.Builder, targetUrl: String, config: WebDavConfig) {
        if (config.username.isNotBlank() && config.isConfigured) {
            val serverHost = try { java.net.URI(config.serverUrl.trim()).host } catch (_: Exception) { null }
            val targetHost = try { java.net.URI(targetUrl).host } catch (_: Exception) { null }
            if (serverHost != null && targetHost != null && serverHost.equals(targetHost, ignoreCase = true)) {
                builder.header("Authorization", authHeader(config.username, config.password))
            }
        }
    }

    suspend fun downloadTextFromUrl(fullUrl: String, config: WebDavConfig, cacheBust: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        try {
            val effectiveUrl = if (cacheBust) {
                val sep = if (fullUrl.contains("?")) "&" else "?"
                "$fullUrl${sep}t=${System.currentTimeMillis()}"
            } else fullUrl

            val requestBuilder = Request.Builder()
                .url(effectiveUrl)
                .header("Cache-Control", "no-store, no-cache")
                .header("Pragma", "no-cache")
            applyAuthIfMatchingHost(requestBuilder, fullUrl, config)

            val response = client.newCall(requestBuilder.build()).execute()
            if (response.isSuccessful) {
                Result.success(response.body?.string() ?: "")
            } else if (response.code == 404) {
                Result.failure(FileNotFoundException("Archivo no encontrado en servidor (404)"))
            } else {
                Result.failure(IOException("Error HTTP ${response.code} al descargar $fullUrl"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadHtmlToUrl(fullUrl: String, config: WebDavConfig, htmlContent: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val mediaType = "text/html; charset=UTF-8".toMediaType()
            val body = htmlContent.toRequestBody(mediaType)
            val requestBuilder = Request.Builder()
                .url(fullUrl)
                .put(body)
            applyAuthIfMatchingHost(requestBuilder, fullUrl, config)

            val response = client.newCall(requestBuilder.build()).execute()
            if (response.isSuccessful || response.code == 201 || response.code == 204) {
                Result.success(Unit)
            } else {
                Result.failure(IOException("Error al guardar HTML: HTTP ${response.code} ${response.message}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun ensureDirectoryExists(dirUrl: String, config: WebDavConfig) = withContext(Dispatchers.IO) {
        try {
            val normalizedDir = if (dirUrl.endsWith("/")) dirUrl else "$dirUrl/"
            val requestBuilder = Request.Builder()
                .url(normalizedDir)
                .method("MKCOL", null)
            applyAuthIfMatchingHost(requestBuilder, normalizedDir, config)
            client.newCall(requestBuilder.build()).execute().close()
        } catch (_: Exception) {
            // Ignore if already exists or server returns 405
        }
    }

    suspend fun uploadBinaryToUrl(fullUrl: String, config: WebDavConfig, bytes: ByteArray, mimeType: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val mediaType = mimeType.ifBlank { "application/octet-stream" }.toMediaType()
            val body = bytes.toRequestBody(mediaType)
            val requestBuilder = Request.Builder()
                .url(fullUrl)
                .put(body)
            applyAuthIfMatchingHost(requestBuilder, fullUrl, config)

            val response = client.newCall(requestBuilder.build()).execute()
            if (response.isSuccessful || response.code == 201 || response.code == 204) {
                Result.success(Unit)
            } else {
                Result.failure(IOException("Error al subir adjunto: HTTP ${response.code} ${response.message}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchUrlMetadata(targetUrl: String, proxyBaseUrl: String): com.example.data.model.ChatLinkPreview? = withContext(Dispatchers.IO) {
        val ytId = com.example.util.ChatHtmlHelper.extractYoutubeVideoId(targetUrl)
        val ytThumb = ytId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" } ?: ""

        // Quick helper client with short timeout so sharing feels snappy even if local proxy is offline
        val metaClient = client.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()

        var resolvedTitle: String? = null
        var resolvedImage: String? = null

        // 1. Try local metadata proxy if configured (e.g., http://192.168.1.116:94/raw?url=...)
        val cleanProxy = proxyBaseUrl.trim()
        if (cleanProxy.isNotEmpty()) {
            try {
                val encoded = java.net.URLEncoder.encode(targetUrl, "UTF-8")
                val proxyUrl = if (cleanProxy.contains("url=")) "$cleanProxy$encoded"
                else if (cleanProxy.endsWith("/")) "${cleanProxy}raw?url=$encoded"
                else "$cleanProxy?url=$encoded"

                val req = Request.Builder().url(proxyUrl).build()
                val res = metaClient.newCall(req).execute()
                if (res.isSuccessful) {
                    val bodyStr = res.body?.string() ?: ""
                    if (bodyStr.trimStart().startsWith("{")) {
                        val json = org.json.JSONObject(bodyStr)
                        resolvedTitle = json.optString("title", "").ifBlank { null }
                        resolvedImage = json.optString("image", "").ifBlank { json.optString("thumbnail", "").ifBlank { null } }
                    } else if (bodyStr.isNotBlank()) {
                        val parsed = parseHtmlMeta(bodyStr, targetUrl)
                        resolvedTitle = parsed.first
                        resolvedImage = parsed.second
                    }
                }
            } catch (_: Exception) {
                // Fall through to direct fetch
            }
        }

        // 2. Direct HTML metadata fallback if proxy didn't yield title/image
        if (resolvedTitle.isNullOrBlank()) {
            try {
                val req = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                    .build()
                val res = metaClient.newCall(req).execute()
                if (res.isSuccessful) {
                    val contentType = res.header("Content-Type") ?: ""
                    if (contentType.contains("html", ignoreCase = true) || contentType.isBlank()) {
                        val html = res.body?.string()?.take(65536) ?: ""
                        val parsed = parseHtmlMeta(html, targetUrl)
                        resolvedTitle = parsed.first
                        if (resolvedImage.isNullOrBlank()) resolvedImage = parsed.second
                    }
                }
            } catch (_: Exception) {
                // Ignore network errors
            }
        }

        val finalTitle = resolvedTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: try { java.net.URI(targetUrl).host ?: targetUrl } catch (_: Exception) { targetUrl }
        val finalImage = (if (ytId != null) ytThumb else resolvedImage)?.trim() ?: ""

        com.example.data.model.ChatLinkPreview(
            title = finalTitle,
            url = targetUrl,
            imageUrl = finalImage,
            isYoutube = ytId != null
        )
    }

    private fun parseHtmlMeta(html: String, baseUrl: String): Pair<String?, String?> {
        val ogTitle = Regex("""<meta[^>]+(?:property|name)\s*=\s*["'](?:og:title|twitter:title)["'][^>]+content\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
            ?: Regex("""<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["'](?:og:title|twitter:title)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
        val htmlTitle = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)

        val title = (ogTitle ?: htmlTitle)?.let {
            com.example.util.ChatHtmlHelper.unescapeHtml(com.example.util.ChatHtmlHelper.stripHtmlTags(it)).trim()
        }

        val ogImage = Regex("""<meta[^>]+(?:property|name)\s*=\s*["'](?:og:image|twitter:image)["'][^>]+content\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
            ?: Regex("""<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["'](?:og:image|twitter:image)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)

        val resolvedImg = ogImage?.trim()?.let { img ->
            when {
                img.startsWith("http://", true) || img.startsWith("https://", true) -> img
                img.startsWith("//") -> "https:$img"
                img.startsWith("/") -> {
                    try {
                        val u = java.net.URI(baseUrl)
                        val port = if (u.port != -1) ":${u.port}" else ""
                        "${u.scheme}://${u.host}$port$img"
                    } catch (_: Exception) { img }
                }
                else -> img
            }
        }

        return Pair(title, resolvedImg)
    }
}

class FileNotFoundException(message: String) : IOException(message)
