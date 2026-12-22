package com.example.data.model

import android.content.Context
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.Normalizer
import java.util.UUID

data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val autoSyncOnStart: Boolean = true,
    val alwaysSync: Boolean = true
) {
    val isConfigured: Boolean
        get() {
            val trimmed = serverUrl.trim()
            return trimmed.isNotBlank() &&
                (trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true))
        }

    val protocolLabel: String
        get() {
            val trimmed = serverUrl.trim().lowercase()
            return when {
                trimmed.startsWith("https://") -> "HTTPS"
                trimmed.startsWith("http://") -> "HTTP"
                else -> "N/A"
            }
        }
}

fun validateWebDavConfig(
    serverUrl: String,
    username: String,
    password: String,
    autoSyncOnStart: Boolean = true,
    alwaysSync: Boolean = true
): Result<WebDavConfig> {
    val trimmedUrl = serverUrl.trim()
    val trimmedUser = username.trim()
    if (trimmedUrl.isBlank()) {
        return Result.failure(IllegalArgumentException("La dirección del servidor WebDAV no puede estar vacía."))
    }
    if (!trimmedUrl.startsWith("http://", ignoreCase = true) && !trimmedUrl.startsWith("https://", ignoreCase = true)) {
        return Result.failure(IllegalArgumentException("La dirección debe incluir el protocolo http:// o https://"))
    }
    return try {
        val uri = URI(trimmedUrl)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return Result.failure(IllegalArgumentException("Solo se admiten los protocolos HTTP y HTTPS."))
        }
        if (uri.host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("La dirección del servidor no es válida (host vacío)."))
        }
        if (password.isNotBlank() && trimmedUser.isBlank()) {
            return Result.failure(IllegalArgumentException("Introduce el nombre de usuario para autenticar con contraseña."))
        }
        Result.success(
            WebDavConfig(
                serverUrl = trimmedUrl,
                username = trimmedUser,
                password = password,
                autoSyncOnStart = autoSyncOnStart,
                alwaysSync = alwaysSync
            )
        )
    } catch (e: Exception) {
        Result.failure(IllegalArgumentException("URL del servidor inválida: ${e.message}"))
    }
}

data class DashboardGridConfig(
    val columnsPerRow: Int = 5,
    val iconSizeDp: Int = 64
)

data class AndroidListConfig(
    val iconSizeDp: Int = DEFAULT_ICON_SIZE_DP,
    val textScale: Float = DEFAULT_TEXT_SCALE
) {
    fun sanitized(): AndroidListConfig = AndroidListConfig(
        iconSizeDp = iconSizeDp.coerceIn(MIN_ICON_SIZE_DP, MAX_ICON_SIZE_DP),
        textScale = textScale.coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE)
    )

    companion object {
        const val DEFAULT_ICON_SIZE_DP = 68
        const val DEFAULT_TEXT_SCALE = 2.0f
        const val MIN_ICON_SIZE_DP = 32
        const val MAX_ICON_SIZE_DP = 128
        const val MIN_TEXT_SCALE = 1.0f
        const val MAX_TEXT_SCALE = 3.0f
    }
}

enum class SyncState {
    IDLE,
    SYNCING,
    SUCCESS,
    ERROR
}

data class Dashboard1Item(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "",
    val img: String = "",
    val name: String = "",
    val isFolder: Boolean = url.startsWith("CATEGORY:", ignoreCase = true),
    val folderTag: String = if (url.startsWith("CATEGORY:", ignoreCase = true)) {
        url.substringAfter(":").trim()
    } else "",
    val mappedPackage: String? = null,
    val mappedActivity: String? = null,
    val mappedAppName: String? = null
)

data class Dashboard2Item(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "",
    val img: String = "",
    val text: String = "",
    val count: Int = 0,
    val category: String = "",
    val pinned: Boolean = false,
    val mappedPackage: String? = null,
    val mappedActivity: String? = null,
    val mappedAppName: String? = null
)

data class SearchEngine(
    val prefix: String,
    val name: String,
    val baseUrl: String,
    val queryParam: String = "q",
    val byPath: Boolean = false
) {
    fun buildSearchUrl(query: String): String {
        val trimmedBase = baseUrl.trim()
        val encodedQuery = try {
            URLEncoder.encode(query, "UTF-8")
        } catch (_: Exception) {
            query
        }
        return when {
            byPath -> {
                val sep = if (trimmedBase.endsWith("/")) "" else "/"
                val pathEncoded = encodedQuery.replace("+", "%20")
                "$trimmedBase$sep$pathEncoded"
            }
            queryParam.isBlank() -> "$trimmedBase$encodedQuery"
            else -> {
                val sep = if (trimmedBase.contains("?")) "&" else "?"
                "$trimmedBase$sep$queryParam=$encodedQuery"
            }
        }
    }
}

data class AndroidAppMapping(
    val entryKey: String,
    val packageName: String,
    val activityName: String = "",
    val appName: String = "",
    val customIcon: String = ""
)

data class InstalledApp(
    val packageName: String,
    val activityName: String = "",
    val label: String = ""
)

enum class MessagingPlatform {
    TELEGRAM,
    WHATSAPP,
    SIGNAL,
    OTHER
}

data class InstalledMessengerApp(
    val packageName: String,
    val label: String,
    val platform: MessagingPlatform
)

data class ContactAppProfile(
    val platform: MessagingPlatform,
    val mimeType: String,
    val dataId: Long,
    val handle: String? = null,
    val ownerPackage: String? = null
)

data class DeviceContact(
    val id: String,
    val lookupKey: String,
    val name: String,
    val phoneNumber: String? = null,
    val photoUri: String? = null,
    val appProfiles: List<ContactAppProfile> = emptyList()
)

data class AppShortcutItem(
    val id: String,
    val packageName: String,
    val appName: String,
    val label: String,
    val longLabel: String = "",
    val iconResId: Int = 0,
    val intentAction: String? = null,
    val intentData: String? = null,
    val targetPackage: String? = null,
    val targetClass: String? = null,
    val intentUri: String? = null,
    val customIconPath: String? = null,
    val contactId: String? = null,
    val phoneNumber: String? = null,
    val contactPhotoUri: String? = null,
    val dataId: Long = 0L,
    val dataMimeType: String? = null,
    val messagingPlatform: MessagingPlatform? = null,
    val isSystemShortcutInfo: Boolean = false,
    val isImportedShortcut: Boolean = false
)

sealed class AndroidSearchResult {
    abstract val usageCount: Int
    abstract val lastUsedMs: Long
    abstract val isPinned: Boolean
    abstract val usageKey: String
    abstract val sortLabel: String

    data class AppItem(
        val app: InstalledApp,
        override val usageCount: Int = 0,
        override val lastUsedMs: Long = 0L,
        override val isPinned: Boolean = false
    ) : AndroidSearchResult() {
        override val usageKey: String get() = "app:${app.packageName}"
        override val sortLabel: String get() = app.label.lowercase()
    }

    data class ContactItem(
        val contact: DeviceContact,
        override val usageCount: Int = 0,
        override val lastUsedMs: Long = 0L,
        override val isPinned: Boolean = false
    ) : AndroidSearchResult() {
        override val usageKey: String get() = stableContactUsageKey(contact)
        override val sortLabel: String get() = contact.name.lowercase()
    }

    data class ShortcutItem(
        val shortcut: AppShortcutItem,
        override val usageCount: Int = 0,
        override val lastUsedMs: Long = 0L,
        override val isPinned: Boolean = false
    ) : AndroidSearchResult() {
        override val usageKey: String get() = "shortcut:${shortcut.packageName}:${shortcut.id}"
        override val sortLabel: String get() = shortcut.label.lowercase()
    }
}

data class ChatLinkPreview(
    val title: String,
    val url: String,
    val imageUrl: String = "",
    val isYoutube: Boolean = false
)

data class ChatAttachment(
    val href: String,
    val name: String,
    val isImage: Boolean = false
)

data class SharedAttachment(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val dataDate: String,
    val timeText: String,
    val text: String = "",
    val linkPreviews: List<ChatLinkPreview> = emptyList(),
    val attachments: List<ChatAttachment> = emptyList()
)

data class PendingSharePayload(
    val fullText: String,
    val detectedUrl: String,
    val suggestedTitle: String,
    val attachments: List<SharedAttachment> = emptyList()
)

fun normalizeForSearchText(input: String): String {
    if (input.isBlank()) return ""
    val decomposed = Normalizer.normalize(input.trim(), Normalizer.Form.NFD)
    return decomposed
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        .lowercase()
        .replace(Regex("\\s+"), " ")
}

fun canonicalPhoneKey(phoneNumber: String?): String {
    if (phoneNumber.isNullOrBlank()) return ""
    val digits = phoneNumber.filter { it.isDigit() }
    if (digits.isEmpty()) return ""
    return if (digits.length > 9) digits.takeLast(9) else digits
}

fun stableContactUsageKey(contact: DeviceContact): String {
    val phoneKey = canonicalPhoneKey(contact.phoneNumber)
    if (phoneKey.isNotEmpty()) return "contact:phone:$phoneKey"
    val normName = normalizeForSearchText(contact.name)
    if (normName.isNotEmpty()) return "contact:name:$normName"
    return "contact:${contact.id}"
}

fun resolveWebDavUrl(rawUrl: String, serverUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("data:", ignoreCase = true) ||
        trimmed.startsWith("content:", ignoreCase = true) ||
        trimmed.startsWith("file:", ignoreCase = true) ||
        trimmed.startsWith("android://", ignoreCase = true)
    ) {
        return trimmed
    }

    val cleanServer = serverUrl.trim()
    if (cleanServer.isEmpty()) return trimmed

    return if (trimmed.startsWith("/")) {
        try {
            val uri = URI(cleanServer)
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            if (!uri.scheme.isNullOrBlank() && !uri.host.isNullOrBlank()) {
                "${uri.scheme}://${uri.host}$portPart$trimmed"
            } else {
                "${cleanServer.trimEnd('/')}$trimmed"
            }
        } catch (_: Exception) {
            "${cleanServer.trimEnd('/')}$trimmed"
        }
    } else {
        val baseWithSlash = if (cleanServer.endsWith("/")) cleanServer else "$cleanServer/"
        val rel = trimmed.removePrefix("./")
        "$baseWithSlash$rel"
    }
}

fun resolveMessageRelativeUrl(rawHref: String, messagesPath: String, serverUrl: String): String {
    val trimmed = rawHref.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return trimmed
    }
    if (trimmed.startsWith("/")) {
        return resolveWebDavUrl(trimmed, serverUrl)
    }
    val resolvedMessagesUrl = resolveWebDavUrl(messagesPath, serverUrl)
    val baseDir = if (resolvedMessagesUrl.contains("/")) {
        resolvedMessagesUrl.substringBeforeLast("/") + "/"
    } else {
        resolvedMessagesUrl
    }
    val rel = trimmed.removePrefix("./")
    return "$baseDir$rel"
}

fun resolveImageModel(context: Context, rawImg: String, serverUrl: String): Any {
    val trimmed = rawImg.trim()
    if (trimmed.isEmpty() || trimmed == "#") return ""
    val resolvedUrl = resolveWebDavUrl(trimmed, serverUrl)
    if (resolvedUrl.startsWith("http://", ignoreCase = true) || resolvedUrl.startsWith("https://", ignoreCase = true)) {
        try {
            val digest = MessageDigest.getInstance("MD5")
            val md5 = digest.digest(resolvedUrl.toByteArray()).joinToString("") { "%02x".format(it) }
            val ext = when {
                resolvedUrl.endsWith(".png", true) -> ".png"
                resolvedUrl.endsWith(".jpg", true) || resolvedUrl.endsWith(".jpeg", true) -> ".jpg"
                resolvedUrl.endsWith(".svg", true) -> ".svg"
                resolvedUrl.endsWith(".webp", true) -> ".webp"
                resolvedUrl.endsWith(".ico", true) -> ".ico"
                else -> ".img"
            }
            val cacheFile = File(File(context.filesDir, "cached_icons"), "${md5}_$ext")
            if (cacheFile.exists() && cacheFile.length() > 0L) {
                return cacheFile
            }
        } catch (_: Exception) {
        }
    }
    return resolvedUrl
}

fun directFaviconUrl(pageUrl: String): String {
    return try {
        val uri = URI(pageUrl.trim())
        val scheme = uri.scheme?.lowercase()
        val host = uri.host
        if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank()) {
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            "$scheme://$host$portPart/favicon.ico"
        } else {
            ""
        }
    } catch (_: Exception) {
        ""
    }
}

fun resolveFaviconOrImageModel(context: Context, rawImg: String, url: String, serverUrl: String): Any {
    val trimmedImg = rawImg.trim()
    if (trimmedImg.isNotBlank() && trimmedImg != "#" &&
        !trimmedImg.contains("google.com/s2/favicons", ignoreCase = true)
    ) {
        return resolveImageModel(context, trimmedImg, serverUrl)
    }
    val resolvedPage = resolveWebDavUrl(url, serverUrl)
    return directFaviconUrl(resolvedPage)
}