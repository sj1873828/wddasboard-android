package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import com.example.data.model.AndroidAppMapping
import com.example.data.model.Dashboard1Item
import com.example.data.model.Dashboard2Item
import com.example.data.model.InstalledApp
import com.example.data.model.SearchEngine
import com.example.data.model.SyncState
import com.example.data.model.WebDavConfig
import com.example.data.remote.WebDavClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class DashboardRepository(
    private val context: Context,
    private val webDavClient: WebDavClient = WebDavClient()
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("wddashboard_prefs", Context.MODE_PRIVATE)

    private val _syncState = MutableStateFlow(SyncState.IDLE)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val _syncMessage = MutableStateFlow("")
    val syncMessage: StateFlow<String> = _syncMessage.asStateFlow()

    companion object {
        const val FILE_DASHBOARD1 = "dashboard1.txt"
        const val FILE_DASHBOARD2 = "dashboard2.txt"
        const val FILE_BUSCADORES = "buscadores.txt"
        const val FILE_ANDROID = "android.txt"
        const val FILE_NOTAS = "notificacion.txt"
        const val FILE_ANDROID_USAGE = "android_uso.json"
        const val FILE_CUSTOM_SHORTCUTS = "android_shortcuts.json"
        const val FILE_ANDROID_UI_CONFIG = "android_ui_config.json"

        const val PREF_WEBDAV_URL = "webdav_url"
        const val PREF_WEBDAV_USER = "webdav_user"
        const val PREF_WEBDAV_PASS = "webdav_pass"
        const val PREF_WEBDAV_AUTOSYNC = "webdav_autosync"
        const val PREF_WEBDAV_ALWAYS_SYNC = "webdav_always_sync"
        const val PREF_CURRENT_ENGINE = "current_search_engine"
        const val PREF_SEARCH_MODE = "is_search_mode"
        const val PREF_GRID_COLUMNS = "grid_columns_per_row"
        const val PREF_GRID_ICON_SIZE = "grid_icon_size_dp"
        const val PREF_FLOATING_BUBBLE_ENABLED = "floating_bubble_enabled"
        const val PREF_INCLUDE_APPS_IN_LINKS = "include_apps_in_links"
        const val PREF_USE_INTERNAL_BROWSER = "use_internal_browser"
        const val PREF_MESSAGES_PATH = "messages_path"
        const val PREF_METADATA_PROXY_URL = "metadata_proxy_url"
        const val PREF_ANDROID_USAGE_STATS = "android_usage_stats"
        const val PREF_CUSTOM_SHORTCUTS = "custom_imported_shortcuts"
        const val PREF_ANDROID_LIST_ICON_SIZE = "android_list_icon_size"
        const val PREF_ANDROID_LIST_TEXT_SCALE = "android_list_text_scale"
        const val PREF_ANDROID_PINNED_KEYS = "android_pinned_keys"
        const val DEFAULT_MESSAGES_PATH = "/dav/Notas/html/notas/messages.html"
        const val DEFAULT_METADATA_PROXY_URL = "http://192.168.1.116:94/raw?url="
        const val FILE_MESSAGES_CACHE = "messages_cache.html"

        const val DELIMITER = "⇄"

        fun parseUsageJson(raw: String): Map<String, Pair<Int, Long>> {
            if (raw.isBlank()) return emptyMap()
            return try {
                val json = org.json.JSONObject(raw)
                val result = mutableMapOf<String, Pair<Int, Long>>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val obj = json.optJSONObject(key)
                    if (obj != null) {
                        val c = obj.optInt("c", 0)
                        val t = obj.optLong("t", 0L)
                        if (c > 0) result[key] = Pair(c, t)
                    } else {
                        val count = json.optInt(key, 0)
                        if (count > 0) result[key] = Pair(count, 0L)
                    }
                }
                result
            } catch (_: Exception) {
                emptyMap()
            }
        }

        fun serializeUsageJson(map: Map<String, Pair<Int, Long>>): String {
            val json = org.json.JSONObject()
            map.forEach { (k, v) ->
                val entry = org.json.JSONObject()
                entry.put("c", v.first)
                entry.put("t", v.second)
                json.put(k, entry)
            }
            return json.toString()
        }

        fun mergeUsageMaps(
            local: Map<String, Pair<Int, Long>>,
            remote: Map<String, Pair<Int, Long>>
        ): Map<String, Pair<Int, Long>> {
            if (remote.isEmpty()) return local
            if (local.isEmpty()) return remote
            val merged = LinkedHashMap<String, Pair<Int, Long>>(local.size + remote.size)
            val allKeys = local.keys + remote.keys
            for (key in allKeys) {
                val a = local[key]
                val b = remote[key]
                val count = maxOf(a?.first ?: 0, b?.first ?: 0)
                val ts = maxOf(a?.second ?: 0L, b?.second ?: 0L)
                if (count > 0) {
                    merged[key] = Pair(count, ts)
                }
            }
            return merged
        }

        fun serializePinnedKeysJson(keys: Set<String>): org.json.JSONArray {
            val arr = org.json.JSONArray()
            keys.filter { it.isNotBlank() }.sorted().forEach { arr.put(it) }
            return arr
        }

        fun parsePinnedKeysArray(arr: org.json.JSONArray?): Set<String> {
            if (arr == null) return emptySet()
            val set = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotBlank()) set.add(item)
            }
            return set
        }

        fun serializeAndroidUiJson(
            listConfig: com.example.data.model.AndroidListConfig,
            pinnedKeys: Set<String>
        ): String {
            val cleanCfg = listConfig.sanitized()
            val buffer = okio.Buffer()
            com.squareup.moshi.JsonWriter.of(buffer).use { writer ->
                writer.setIndent("  ")
                writer.beginObject()
                writer.name("androidListConfig")
                writer.beginObject()
                writer.name("iconSizeDp").value(cleanCfg.iconSizeDp.toLong())
                writer.name("textScale").value(cleanCfg.textScale.toDouble())
                writer.endObject()
                writer.name("androidPinnedKeys")
                writer.beginArray()
                pinnedKeys.map { it.trim() }.filter { it.isNotBlank() }.sorted().forEach { key ->
                    writer.value(key)
                }
                writer.endArray()
                writer.endObject()
            }
            return buffer.readUtf8()
        }

        fun parseAndroidUiJson(raw: String): Pair<com.example.data.model.AndroidListConfig?, Set<String>?> {
            if (raw.isBlank()) return Pair(null, null)
            return try {
                var parsedCfg: com.example.data.model.AndroidListConfig? = null
                var parsedPins: Set<String>? = null
                val buffer = okio.Buffer().writeUtf8(raw)
                com.squareup.moshi.JsonReader.of(buffer).use { reader ->
                    reader.isLenient = false
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "androidListConfig" -> {
                                var iconSize = com.example.data.model.AndroidListConfig.DEFAULT_ICON_SIZE_DP
                                var textScale = com.example.data.model.AndroidListConfig.DEFAULT_TEXT_SCALE
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "iconSizeDp" -> iconSize = reader.nextInt()
                                        "textScale" -> textScale = reader.nextDouble().toFloat()
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                                parsedCfg = com.example.data.model.AndroidListConfig(iconSize, textScale).sanitized()
                            }
                            "androidPinnedKeys" -> {
                                val set = LinkedHashSet<String>()
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    if (reader.peek() == com.squareup.moshi.JsonReader.Token.STRING) {
                                        val item = reader.nextString().trim()
                                        if (item.isNotBlank()) set.add(item)
                                    } else {
                                        reader.skipValue()
                                    }
                                }
                                reader.endArray()
                                parsedPins = set
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                Pair(parsedCfg, parsedPins)
            } catch (_: Exception) {
                Pair(null, null)
            }
        }
    }

    fun getAndroidUsageMap(): Map<String, Pair<Int, Long>> {
        val raw = prefs.getString(PREF_ANDROID_USAGE_STATS, "") ?: ""
        return parseUsageJson(raw)
    }

    private fun saveAndroidUsageMap(map: Map<String, Pair<Int, Long>>) {
        prefs.edit().putString(PREF_ANDROID_USAGE_STATS, serializeUsageJson(map)).apply()
    }

    fun recordAndroidItemUsage(usageKey: String): Map<String, Pair<Int, Long>> {
        if (usageKey.isBlank()) return getAndroidUsageMap()
        val current = getAndroidUsageMap().toMutableMap()
        val existing = current[usageKey]
        val newCount = (existing?.first ?: 0) + 1
        val now = System.currentTimeMillis()
        current[usageKey] = Pair(newCount, now)
        saveAndroidUsageMap(current)
        return current
    }

    suspend fun syncAndroidUsageWithWebDav(uploadIfChanged: Boolean = true): Map<String, Pair<Int, Long>> =
        withContext(Dispatchers.IO) {
            val local = getAndroidUsageMap()
            val config = getWebDavConfig()
            if (!config.isConfigured) return@withContext local

            try {
                val remoteRes = webDavClient.downloadFile(config, FILE_ANDROID_USAGE)
                if (remoteRes.isSuccess) {
                    val remoteText = remoteRes.getOrNull() ?: ""
                    val remote = parseUsageJson(remoteText)
                    val merged = mergeUsageMaps(local, remote)
                    if (merged != local) {
                        saveAndroidUsageMap(merged)
                    }
                    if (uploadIfChanged && merged != remote && merged.isNotEmpty()) {
                        webDavClient.uploadFile(config, FILE_ANDROID_USAGE, serializeUsageJson(merged))
                    }
                    return@withContext merged
                } else if (remoteRes.exceptionOrNull() is com.example.data.remote.FileNotFoundException) {
                    if (uploadIfChanged && local.isNotEmpty()) {
                        webDavClient.uploadFile(config, FILE_ANDROID_USAGE, serializeUsageJson(local))
                    }
                }
            } catch (_: Exception) {
            }
            local
        }

    fun getMessagesPath(): String {
        return prefs.getString(PREF_MESSAGES_PATH, DEFAULT_MESSAGES_PATH)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_MESSAGES_PATH
    }

    fun saveMessagesPath(path: String) {
        val clean = path.trim().ifBlank { DEFAULT_MESSAGES_PATH }
        prefs.edit().putString(PREF_MESSAGES_PATH, clean).apply()
    }

    fun getMetadataProxyUrl(): String {
        return prefs.getString(PREF_METADATA_PROXY_URL, DEFAULT_METADATA_PROXY_URL) ?: DEFAULT_METADATA_PROXY_URL
    }

    fun saveMetadataProxyUrl(url: String) {
        prefs.edit().putString(PREF_METADATA_PROXY_URL, url.trim()).apply()
    }

    fun isFloatingBubbleEnabled(): Boolean {
        return prefs.getBoolean(PREF_FLOATING_BUBBLE_ENABLED, false)
    }

    fun saveFloatingBubbleEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_FLOATING_BUBBLE_ENABLED, enabled).apply()
    }

    fun isIncludeAndroidAppsInLinks(): Boolean {
        return prefs.getBoolean(PREF_INCLUDE_APPS_IN_LINKS, false)
    }

    fun saveIncludeAndroidAppsInLinks(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_INCLUDE_APPS_IN_LINKS, enabled).apply()
    }

    fun isUseInternalBrowser(): Boolean {
        return prefs.getBoolean(PREF_USE_INTERNAL_BROWSER, false)
    }

    fun saveUseInternalBrowser(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_USE_INTERNAL_BROWSER, enabled).apply()
    }

    init {
        seedInitialFilesIfNeeded()
    }

    fun getGridConfig(): com.example.data.model.DashboardGridConfig {
        return com.example.data.model.DashboardGridConfig(
            columnsPerRow = prefs.getInt(PREF_GRID_COLUMNS, 5),
            iconSizeDp = prefs.getInt(PREF_GRID_ICON_SIZE, 64)
        )
    }

    fun saveGridConfig(config: com.example.data.model.DashboardGridConfig) {
        prefs.edit()
            .putInt(PREF_GRID_COLUMNS, config.columnsPerRow)
            .putInt(PREF_GRID_ICON_SIZE, config.iconSizeDp)
            .apply()
    }

    fun getWebDavConfig(): WebDavConfig {
        return WebDavConfig(
            serverUrl = prefs.getString(PREF_WEBDAV_URL, "") ?: "",
            username = prefs.getString(PREF_WEBDAV_USER, "") ?: "",
            password = prefs.getString(PREF_WEBDAV_PASS, "") ?: "",
            autoSyncOnStart = prefs.getBoolean(PREF_WEBDAV_AUTOSYNC, true),
            alwaysSync = prefs.getBoolean(PREF_WEBDAV_ALWAYS_SYNC, true)
        )
    }

    fun getAndroidListConfig(): com.example.data.model.AndroidListConfig {
        val file = getLocalFile(FILE_ANDROID_UI_CONFIG)
        if (!prefs.contains(PREF_ANDROID_LIST_ICON_SIZE) && file.exists()) {
            val (parsedCfg, _) = parseAndroidUiJson(file.readText())
            if (parsedCfg != null) {
                saveAndroidListConfigPrefsOnly(parsedCfg)
                return parsedCfg
            }
        }
        return com.example.data.model.AndroidListConfig(
            iconSizeDp = prefs.getInt(
                PREF_ANDROID_LIST_ICON_SIZE,
                com.example.data.model.AndroidListConfig.DEFAULT_ICON_SIZE_DP
            ),
            textScale = prefs.getFloat(
                PREF_ANDROID_LIST_TEXT_SCALE,
                com.example.data.model.AndroidListConfig.DEFAULT_TEXT_SCALE
            )
        ).sanitized()
    }

    private fun saveAndroidListConfigPrefsOnly(config: com.example.data.model.AndroidListConfig) {
        val clean = config.sanitized()
        prefs.edit()
            .putInt(PREF_ANDROID_LIST_ICON_SIZE, clean.iconSizeDp)
            .putFloat(PREF_ANDROID_LIST_TEXT_SCALE, clean.textScale)
            .apply()
    }

    fun saveAndroidListConfig(config: com.example.data.model.AndroidListConfig) {
        val clean = config.sanitized()
        saveAndroidListConfigPrefsOnly(clean)
        persistAndroidUiConfigJsonFile(clean, getAndroidPinnedKeys())
    }

    fun getAndroidPinnedKeys(): Set<String> {
        val rawPref = prefs.getString(PREF_ANDROID_PINNED_KEYS, null)
        if (rawPref != null) {
            return try {
                parsePinnedKeysArray(org.json.JSONArray(rawPref))
            } catch (_: Exception) {
                emptySet()
            }
        }
        val file = getLocalFile(FILE_ANDROID_UI_CONFIG)
        if (file.exists()) {
            val (_, parsedPins) = parseAndroidUiJson(file.readText())
            if (parsedPins != null) {
                prefs.edit().putString(PREF_ANDROID_PINNED_KEYS, serializePinnedKeysJson(parsedPins).toString()).apply()
                return parsedPins
            }
        }
        return emptySet()
    }

    fun saveAndroidPinnedKeys(keys: Set<String>) {
        val cleanKeys = keys.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        prefs.edit().putString(PREF_ANDROID_PINNED_KEYS, serializePinnedKeysJson(cleanKeys).toString()).apply()
        persistAndroidUiConfigJsonFile(getAndroidListConfig(), cleanKeys)
    }

    fun toggleAndroidPinnedKey(usageKey: String): Set<String> {
        val trimmed = usageKey.trim()
        if (trimmed.isBlank()) return getAndroidPinnedKeys()
        val updated = getAndroidPinnedKeys().toMutableSet()
        if (!updated.add(trimmed)) {
            updated.remove(trimmed)
        }
        saveAndroidPinnedKeys(updated)
        return updated
    }

    private fun persistAndroidUiConfigJsonFile(
        listConfig: com.example.data.model.AndroidListConfig,
        pinnedKeys: Set<String>
    ) {
        try {
            writeLocalFileText(FILE_ANDROID_UI_CONFIG, serializeAndroidUiJson(listConfig, pinnedKeys))
        } catch (_: Exception) {
        }
    }

    fun saveValidatedWebDavConfig(config: WebDavConfig): Result<WebDavConfig> {
        val validated = com.example.data.model.validateWebDavConfig(
            serverUrl = config.serverUrl,
            username = config.username,
            password = config.password,
            autoSyncOnStart = config.autoSyncOnStart,
            alwaysSync = config.alwaysSync
        )
        if (validated.isSuccess) {
            saveWebDavConfig(validated.getOrThrow())
        }
        return validated
    }

    fun saveWebDavConfig(config: WebDavConfig) {
        prefs.edit()
            .putString(PREF_WEBDAV_URL, config.serverUrl.trim())
            .putString(PREF_WEBDAV_USER, config.username.trim())
            .putString(PREF_WEBDAV_PASS, config.password)
            .putBoolean(PREF_WEBDAV_AUTOSYNC, config.autoSyncOnStart)
            .putBoolean(PREF_WEBDAV_ALWAYS_SYNC, config.alwaysSync)
            .apply()
    }

    fun getSelectedSearchEngine(): String {
        return prefs.getString(PREF_CURRENT_ENGINE, "g") ?: "g"
    }

    fun saveSelectedSearchEngine(prefix: String) {
        prefs.edit().putString(PREF_CURRENT_ENGINE, prefix).apply()
    }

    fun isSearchMode(): Boolean {
        return prefs.getBoolean(PREF_SEARCH_MODE, true)
    }

    fun saveSearchMode(isSearchMode: Boolean) {
        prefs.edit().putBoolean(PREF_SEARCH_MODE, isSearchMode).apply()
    }

    private fun getLocalFile(name: String): File {
        return File(context.filesDir, name)
    }

    private fun readLocalFileText(name: String): String {
        val file = getLocalFile(name)
        return if (file.exists()) file.readText() else ""
    }

    private fun writeLocalFileText(name: String, content: String) {
        val file = getLocalFile(name)
        file.writeText(content)
    }

    private fun seedInitialFilesIfNeeded() {
        val d1 = getLocalFile(FILE_DASHBOARD1)
        if (!d1.exists()) {
            val defaultD1 = """
                https://www.google.com⇄https://www.google.com/favicon.ico⇄Google
                https://mail.google.com⇄https://ssl.gstatic.com/ui/v1/icons/mail/rfr/gmail.ico⇄Gmail
                https://www.youtube.com⇄https://www.youtube.com/s/desktop/favicon.ico⇄YouTube
                https://web.whatsapp.com⇄https://static.whatsapp.net/rsrc.php/v3/yP/r/rN9x6iG9H1n.png⇄WhatsApp
                https://photos.google.com⇄https://ssl.gstatic.com/social/profile/images/photos_logo.png⇄Fotos
                https://camera.google.com⇄https://ssl.gstatic.com/camera/favicon.ico⇄Cámara
                CATEGORY:social⇄⇄Social
                CATEGORY:tools⇄⇄Herramientas
                https://github.com/uGeek/WDDashboard⇄https://github.githubassets.com/favicons/favicon.svg⇄uGeek
                https://duckduckgo.com⇄https://duckduckgo.com/favicon.ico⇄DuckDuckGo
            """.trimIndent()
            d1.writeText(defaultD1)
        }

        val d2 = getLocalFile(FILE_DASHBOARD2)
        if (!d2.exists()) {
            val defaultD2 = """
                https://www.google.com⇄https://www.google.com/favicon.ico⇄Google⇄15⇄search⇄1
                https://www.youtube.com⇄https://www.youtube.com/s/desktop/favicon.ico⇄YouTube⇄12⇄media social⇄1
                https://web.whatsapp.com⇄https://static.whatsapp.net/rsrc.php/v3/yP/r/rN9x6iG9H1n.png⇄WhatsApp⇄10⇄social⇄1
                https://mail.google.com⇄https://ssl.gstatic.com/ui/v1/icons/mail/rfr/gmail.ico⇄Gmail⇄9⇄tools⇄1
                https://photos.google.com⇄https://ssl.gstatic.com/social/profile/images/photos_logo.png⇄Fotos⇄7⇄media⇄0
                https://github.com/uGeek/WDDashboard⇄https://github.githubassets.com/favicons/favicon.svg⇄uGeek WDDashboard⇄6⇄tools dev⇄0
                https://duckduckgo.com⇄https://duckduckgo.com/favicon.ico⇄DuckDuckGo⇄5⇄search⇄0
                https://reddit.com⇄https://www.redditstatic.com/shreddit/assets/favicon/192x192.png⇄Reddit⇄4⇄social⇄0
                https://wikipedia.org⇄https://en.wikipedia.org/static/favicon/wikipedia.ico⇄Wikipedia⇄3⇄reference⇄0
                https://spotify.com⇄https://open.spotifycdn.com/cdn/images/favicon32.b64ecc03.png⇄Spotify⇄2⇄media⇄0
            """.trimIndent()
            d2.writeText(defaultD2)
        }

        val b = getLocalFile(FILE_BUSCADORES)
        if (!b.exists()) {
            val defaultB = """
                g⇄Google⇄https://www.google.com/search⇄q⇄false
                ddg⇄DuckDuckGo⇄https://duckduckgo.com/⇄q⇄false
                yt⇄YouTube⇄https://www.youtube.com/results⇄search_query⇄false
                w⇄Wikipedia⇄https://es.wikipedia.org/wiki/⇄⇄true
                gh⇄GitHub⇄https://github.com/search⇄q⇄false
            """.trimIndent()
            b.writeText(defaultB)
        }

        val a = getLocalFile(FILE_ANDROID)
        if (!a.exists()) {
            val defaultA = """
                https://mail.google.com⇄com.google.android.gm⇄com.google.android.gm.ConversationListActivityGmail⇄Gmail⇄
                https://www.youtube.com⇄com.google.android.youtube⇄com.google.android.youtube.HomeActivity⇄YouTube⇄
                https://web.whatsapp.com⇄com.whatsapp⇄com.whatsapp.HomeActivity⇄WhatsApp⇄
                https://photos.google.com⇄com.google.android.apps.photos⇄com.google.android.apps.photos.home.HomeActivity⇄Fotos⇄
            """.trimIndent()
            a.writeText(defaultA)
        }

        val n = getLocalFile(FILE_NOTAS)
        if (!n.exists()) {
            n.writeText("WDDashboard Android - Sincronizado con WebDAV")
        }
    }

    // --- Loading & Parsing ---

    suspend fun loadAndroidMappings(): Map<String, AndroidAppMapping> = withContext(Dispatchers.IO) {
        val text = readLocalFileText(FILE_ANDROID)
        val mappings = mutableMapOf<String, AndroidAppMapping>()
        text.lineSequence().forEach { line ->
            if (line.isNotBlank()) {
                val parts = line.split(DELIMITER)
                if (parts.size >= 2) {
                    val key = parts[0].trim()
                    val pkg = parts.getOrNull(1)?.trim() ?: ""
                    val act = parts.getOrNull(2)?.trim() ?: ""
                    val appName = parts.getOrNull(3)?.trim() ?: pkg
                    val icon = parts.getOrNull(4)?.trim() ?: ""
                    if (key.isNotEmpty() && pkg.isNotEmpty()) {
                        mappings[key] = AndroidAppMapping(key, pkg, act, appName, icon)
                    }
                }
            }
        }
        mappings
    }

    suspend fun loadDashboard1Items(): List<Dashboard1Item> = withContext(Dispatchers.IO) {
        val text = readLocalFileText(FILE_DASHBOARD1)
        val mappings = loadAndroidMappings()
        val list = mutableListOf<Dashboard1Item>()
        text.lineSequence().forEach { line ->
            if (line.isNotBlank()) {
                val parts = line.split(DELIMITER)
                val url = parts.getOrNull(0)?.trim() ?: "#"
                val img = parts.getOrNull(1)?.trim() ?: ""
                val name = parts.getOrNull(2)?.trim() ?: "Item"

                val mapping = mappings[url] ?: mappings[name]
                list.add(
                    Dashboard1Item(
                        url = url,
                        img = img,
                        name = name,
                        mappedPackage = mapping?.packageName,
                        mappedActivity = mapping?.activityName,
                        mappedAppName = mapping?.appName
                    )
                )
            }
        }
        list
    }

    suspend fun loadDashboard2Items(): List<Dashboard2Item> = withContext(Dispatchers.IO) {
        val text = readLocalFileText(FILE_DASHBOARD2)
        val mappings = loadAndroidMappings()
        val list = mutableListOf<Dashboard2Item>()
        text.lineSequence().forEach { line ->
            if (line.isNotBlank()) {
                val parts = line.split(DELIMITER)
                val url = parts.getOrNull(0)?.trim() ?: "#"
                val img = parts.getOrNull(1)?.trim() ?: ""
                val textContent = parts.getOrNull(2)?.trim() ?: "Link"
                val count = parts.getOrNull(3)?.trim()?.toIntOrNull() ?: 0
                val category = parts.getOrNull(4)?.trim() ?: ""
                val pinned = parts.getOrNull(5)?.trim() == "1"

                val mapping = mappings[url] ?: mappings[textContent]
                list.add(
                    Dashboard2Item(
                        url = url,
                        img = img,
                        text = textContent,
                        count = count,
                        category = category,
                        pinned = pinned,
                        mappedPackage = mapping?.packageName,
                        mappedActivity = mapping?.activityName,
                        mappedAppName = mapping?.appName
                    )
                )
            }
        }
        // Sort as in the HTML dashboard: pinned first, then by count descending
        list.sortedWith(
            compareByDescending<Dashboard2Item> { it.pinned }
                .thenByDescending { it.count }
        )
    }

    suspend fun loadSearchEngines(): List<SearchEngine> = withContext(Dispatchers.IO) {
        val text = readLocalFileText(FILE_BUSCADORES)
        val list = mutableListOf<SearchEngine>()
        text.lineSequence().forEach { line ->
            if (line.isNotBlank()) {
                val parts = line.split(DELIMITER)
                if (parts.size >= 3) {
                    val prefix = parts.getOrNull(0)?.trim() ?: ""
                    val name = parts.getOrNull(1)?.trim() ?: ""
                    val baseUrl = parts.getOrNull(2)?.trim() ?: ""
                    val queryParam = parts.getOrNull(3)?.trim() ?: ""
                    val byPath = parts.getOrNull(4)?.trim()?.lowercase() == "true"
                    if (prefix.isNotEmpty() && baseUrl.isNotEmpty()) {
                        list.add(SearchEngine(prefix, name, baseUrl, queryParam, byPath))
                    }
                }
            }
        }
        if (list.isEmpty()) {
            list.add(SearchEngine("g", "Google", "https://www.google.com/search", "q", false))
        }
        list
    }

    suspend fun loadNoteText(): String = withContext(Dispatchers.IO) {
        readLocalFileText(FILE_NOTAS)
    }

    suspend fun saveNoteText(content: String, uploadToWebDav: Boolean = true) = withContext(Dispatchers.IO) {
        writeLocalFileText(FILE_NOTAS, content)
        if (uploadToWebDav) {
            val config = getWebDavConfig()
            if (config.isConfigured) {
                webDavClient.uploadFile(config, FILE_NOTAS, content)
            }
        }
    }

    // --- Saving & Formatting ---

    private fun cleanField(value: String): String {
        return value.replace(DELIMITER, "").replace("\n", " ").trim()
    }

    suspend fun saveDashboard1Items(items: List<Dashboard1Item>, upload: Boolean = true) = withContext(Dispatchers.IO) {
        val lines = items.joinToString("\n") { item ->
            "${cleanField(item.url)}$DELIMITER${cleanField(item.img)}$DELIMITER${cleanField(item.name)}"
        }
        writeLocalFileText(FILE_DASHBOARD1, lines)
        if (upload) {
            val config = getWebDavConfig()
            if (config.isConfigured) {
                webDavClient.uploadFile(config, FILE_DASHBOARD1, lines)
            }
        }
    }

    suspend fun saveDashboard2Items(items: List<Dashboard2Item>, upload: Boolean = true) = withContext(Dispatchers.IO) {
        val sorted = items.sortedWith(
            compareByDescending<Dashboard2Item> { it.pinned }
                .thenByDescending { it.count }
        )
        val lines = sorted.joinToString("\n") { item ->
            val pinnedStr = if (item.pinned) "1" else "0"
            "${cleanField(item.url)}$DELIMITER${cleanField(item.img)}$DELIMITER${cleanField(item.text)}$DELIMITER${item.count}$DELIMITER${cleanField(item.category)}$DELIMITER$pinnedStr"
        }
        writeLocalFileText(FILE_DASHBOARD2, lines)
        if (upload) {
            val config = getWebDavConfig()
            if (config.isConfigured) {
                webDavClient.uploadFile(config, FILE_DASHBOARD2, lines)
            }
        }
    }

    suspend fun saveSearchEngines(engines: List<SearchEngine>, upload: Boolean = true) = withContext(Dispatchers.IO) {
        val lines = engines.joinToString("\n") { e ->
            "${cleanField(e.prefix)}$DELIMITER${cleanField(e.name)}$DELIMITER${cleanField(e.baseUrl)}$DELIMITER${cleanField(e.queryParam)}$DELIMITER${e.byPath}"
        }
        writeLocalFileText(FILE_BUSCADORES, lines)
        if (upload) {
            val config = getWebDavConfig()
            if (config.isConfigured) {
                webDavClient.uploadFile(config, FILE_BUSCADORES, lines)
            }
        }
    }

    suspend fun saveAndroidMappings(mappings: Map<String, AndroidAppMapping>, upload: Boolean = true) = withContext(Dispatchers.IO) {
        val lines = mappings.values.joinToString("\n") { m ->
            "${cleanField(m.entryKey)}$DELIMITER${cleanField(m.packageName)}$DELIMITER${cleanField(m.activityName)}$DELIMITER${cleanField(m.appName)}$DELIMITER${cleanField(m.customIcon)}"
        }
        writeLocalFileText(FILE_ANDROID, lines)
        if (upload) {
            val config = getWebDavConfig()
            if (config.isConfigured) {
                webDavClient.uploadFile(config, FILE_ANDROID, lines)
            }
        }
    }

    suspend fun incrementClickCount(url: String) = withContext(Dispatchers.IO) {
        val items = loadDashboard2Items().toMutableList()
        val index = items.indexOfFirst { it.url == url }
        if (index != -1) {
            val item = items[index]
            items[index] = item.copy(count = item.count + 1)
            saveDashboard2Items(items, upload = true)
        }
    }

    // --- WebDAV Sync Flow ---

    suspend fun syncAllFromWebDav(): Result<String> = withContext(Dispatchers.IO) {
        val config = getWebDavConfig()
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Servidor WebDAV no configurado. Ve a Ajustes."))
        }

        _syncState.value = SyncState.SYNCING
        _syncMessage.value = "Conectando al servidor WebDAV..."

        try {
            var downloadedCount = 0

            // 1. dashboard1.txt
            val d1Res = webDavClient.downloadFile(config, FILE_DASHBOARD1)
            if (d1Res.isSuccess) {
                val content = d1Res.getOrNull() ?: ""
                if (content.isNotBlank()) {
                    writeLocalFileText(FILE_DASHBOARD1, content)
                    downloadedCount++
                }
            }

            // 2. dashboard2.txt
            val d2Res = webDavClient.downloadFile(config, FILE_DASHBOARD2)
            if (d2Res.isSuccess) {
                val content = d2Res.getOrNull() ?: ""
                if (content.isNotBlank()) {
                    writeLocalFileText(FILE_DASHBOARD2, content)
                    downloadedCount++
                }
            }

            // 3. buscadores.txt
            val bRes = webDavClient.downloadFile(config, FILE_BUSCADORES)
            if (bRes.isSuccess) {
                val content = bRes.getOrNull() ?: ""
                if (content.isNotBlank()) {
                    writeLocalFileText(FILE_BUSCADORES, content)
                    downloadedCount++
                }
            }

            // 4. android.txt
            val aRes = webDavClient.downloadFile(config, FILE_ANDROID)
            if (aRes.isSuccess) {
                val content = aRes.getOrNull() ?: ""
                if (content.isNotBlank()) {
                    writeLocalFileText(FILE_ANDROID, content)
                    downloadedCount++
                }
            }

            // 5. notificacion.txt
            val nRes = webDavClient.downloadFile(config, FILE_NOTAS)
            if (nRes.isSuccess) {
                val content = nRes.getOrNull() ?: ""
                if (content.isNotBlank()) {
                    writeLocalFileText(FILE_NOTAS, content)
                }
            }

            // 6. android_uso.json (uso compartido multi-dispositivo de apps, contactos y shortcuts)
            syncAndroidUsageWithWebDav(uploadIfChanged = true)

            // 7. android_shortcuts.json (shortcuts importados sincronizados)
            syncCustomShortcutsWithWebDav()

            // 8. Descargar y almacenar en caché local todas las imágenes de dashboard1 y dashboard2
            _syncMessage.value = "Descargando imágenes y favicons a la caché local..."
            val d1Items = loadDashboard1Items()
            val d2Items = loadDashboard2Items()
            val allImages = (d1Items.map { it.img } + d2Items.map { it.img })
                .map { it.trim() }
                .filter { it.isNotBlank() && it != "#" }
                .distinct()

            val cacheDir = File(context.filesDir, "cached_icons").apply { mkdirs() }
            var cachedImgCount = 0

            for (img in allImages) {
                try {
                    val resolvedUrl = com.example.data.model.resolveWebDavUrl(img, config.serverUrl)
                    if (resolvedUrl.startsWith("http://", ignoreCase = true) || resolvedUrl.startsWith("https://", ignoreCase = true)) {
                        val md5 = try {
                            val digest = java.security.MessageDigest.getInstance("MD5")
                            digest.digest(resolvedUrl.toByteArray()).joinToString("") { "%02x".format(it) }
                        } catch (_: Exception) {
                            resolvedUrl.hashCode().toString()
                        }
                        val ext = when {
                            resolvedUrl.endsWith(".png", true) -> ".png"
                            resolvedUrl.endsWith(".jpg", true) || resolvedUrl.endsWith(".jpeg", true) -> ".jpg"
                            resolvedUrl.endsWith(".svg", true) -> ".svg"
                            resolvedUrl.endsWith(".webp", true) -> ".webp"
                            resolvedUrl.endsWith(".ico", true) -> ".ico"
                            else -> ".img"
                        }
                        val targetFile = File(cacheDir, "${md5}_$ext")
                        val binaryRes = webDavClient.downloadBinary(resolvedUrl, config)
                        if (binaryRes.isSuccess) {
                            val bytes = binaryRes.getOrNull()
                            if (bytes != null && bytes.isNotEmpty()) {
                                targetFile.writeBytes(bytes)
                                cachedImgCount++
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Ignorar errores individuales de imagen para que la sincronización general continúe
                }
            }

            _syncState.value = SyncState.SUCCESS
            val msg = if (cachedImgCount > 0) {
                "Sincronizado: $downloadedCount archivos y $cachedImgCount imágenes cacheadas para uso sin internet"
            } else {
                "Sincronizado: $downloadedCount archivos actualizados desde WebDAV"
            }
            _syncMessage.value = msg
            Result.success(msg)
        } catch (e: Exception) {
            _syncState.value = SyncState.ERROR
            val msg = "Error en sincronización: ${e.message}"
            _syncMessage.value = msg
            Result.failure(e)
        }
    }

    suspend fun uploadAllToWebDav(): Result<String> = withContext(Dispatchers.IO) {
        val config = getWebDavConfig()
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Servidor WebDAV no configurado"))
        }

        _syncState.value = SyncState.SYNCING
        _syncMessage.value = "Subiendo cambios al servidor WebDAV..."

        try {
            webDavClient.uploadFile(config, FILE_DASHBOARD1, readLocalFileText(FILE_DASHBOARD1))
            webDavClient.uploadFile(config, FILE_DASHBOARD2, readLocalFileText(FILE_DASHBOARD2))
            webDavClient.uploadFile(config, FILE_BUSCADORES, readLocalFileText(FILE_BUSCADORES))
            webDavClient.uploadFile(config, FILE_ANDROID, readLocalFileText(FILE_ANDROID))
            val notes = readLocalFileText(FILE_NOTAS)
            if (notes.isNotBlank()) {
                webDavClient.uploadFile(config, FILE_NOTAS, notes)
            }
            syncAndroidUsageWithWebDav(uploadIfChanged = true)
            val customShortcutsRaw = prefs.getString(PREF_CUSTOM_SHORTCUTS, "") ?: ""
            if (customShortcutsRaw.isNotBlank()) {
                webDavClient.uploadFile(config, FILE_CUSTOM_SHORTCUTS, customShortcutsRaw)
            }

            _syncState.value = SyncState.SUCCESS
            val msg = "Todos los cambios fueron subidos al servidor WebDAV"
            _syncMessage.value = msg
            Result.success(msg)
        } catch (e: Exception) {
            _syncState.value = SyncState.ERROR
            val msg = "Error al subir cambios: ${e.message}"
            _syncMessage.value = msg
            Result.failure(e)
        }
    }

    // --- Installed Apps Querying ---

    suspend fun getInstalledLaunchableApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, 0)
        val list = mutableListOf<InstalledApp>()

        for (resolveInfo in resolveInfos) {
            val pkg = resolveInfo.activityInfo.packageName
            // Skip self
            if (pkg == context.packageName) continue

            val activity = resolveInfo.activityInfo.name
            val label = resolveInfo.loadLabel(pm).toString()
            list.add(InstalledApp(pkg, activity, label))
        }

        list.sortedBy { it.label.lowercase() }
    }

    // --- JSON Export & Import Operations ---

    suspend fun exportConfigToJson(): String = withContext(Dispatchers.IO) {
        val root = org.json.JSONObject()
        root.put("version", 1)
        root.put("timestamp", System.currentTimeMillis())

        val webdav = org.json.JSONObject()
        val webDavConfig = getWebDavConfig()
        webdav.put("serverUrl", webDavConfig.serverUrl)
        webdav.put("username", webDavConfig.username)
        webdav.put("password", webDavConfig.password)
        webdav.put("autoSyncOnStart", webDavConfig.autoSyncOnStart)
        webdav.put("alwaysSync", webDavConfig.alwaysSync)
        root.put("webdav", webdav)

        val grid = org.json.JSONObject()
        val gridConfig = getGridConfig()
        grid.put("columnsPerRow", gridConfig.columnsPerRow)
        grid.put("iconSizeDp", gridConfig.iconSizeDp)
        root.put("grid", grid)

        val appProps = org.json.JSONObject()
        appProps.put("selectedSearchEngine", getSelectedSearchEngine())
        appProps.put("isSearchMode", isSearchMode())
        appProps.put("isLoggingEnabled", com.example.util.AppLogger.isLoggingEnabled())
        appProps.put("includeAndroidAppsInLinks", isIncludeAndroidAppsInLinks())
        appProps.put("useInternalBrowser", isUseInternalBrowser())
        appProps.put("messagesPath", getMessagesPath())
        appProps.put("metadataProxyUrl", getMetadataProxyUrl())
        root.put("app", appProps)

        // Dashboard1 items
        val d1Array = org.json.JSONArray()
        val d1Items = loadDashboard1Items()
        for (item in d1Items) {
            val obj = org.json.JSONObject()
            obj.put("url", item.url)
            obj.put("img", item.img)
            obj.put("name", item.name)
            if (item.mappedPackage != null) obj.put("mappedPackage", item.mappedPackage)
            if (item.mappedActivity != null) obj.put("mappedActivity", item.mappedActivity)
            if (item.mappedAppName != null) obj.put("mappedAppName", item.mappedAppName)
            d1Array.put(obj)
        }
        root.put("dashboard1", d1Array)

        // Dashboard2 items
        val d2Array = org.json.JSONArray()
        val d2Items = loadDashboard2Items()
        for (item in d2Items) {
            val obj = org.json.JSONObject()
            obj.put("url", item.url)
            obj.put("img", item.img)
            obj.put("text", item.text)
            obj.put("count", item.count)
            obj.put("category", item.category)
            obj.put("pinned", item.pinned)
            if (item.mappedPackage != null) obj.put("mappedPackage", item.mappedPackage)
            if (item.mappedActivity != null) obj.put("mappedActivity", item.mappedActivity)
            if (item.mappedAppName != null) obj.put("mappedAppName", item.mappedAppName)
            d2Array.put(obj)
        }
        root.put("dashboard2", d2Array)

        val androidListObj = org.json.JSONObject()
        val listConfig = getAndroidListConfig()
        androidListObj.put("iconSizeDp", listConfig.iconSizeDp)
        androidListObj.put("textScale", listConfig.textScale.toDouble())
        root.put("androidListConfig", androidListObj)

        val pinnedKeys = getAndroidPinnedKeys()
        root.put("androidPinnedKeys", serializePinnedKeysJson(pinnedKeys))

        val usageMap = getAndroidUsageMap()
        if (usageMap.isNotEmpty()) {
            root.put("androidUsage", org.json.JSONObject(serializeUsageJson(usageMap)))
        }

        root.toString(2)
    }

    suspend fun importConfigFromJson(jsonStr: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = jsonStr.trim()
        if (trimmed.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("El contenido JSON no puede estar vacío"))
        }

        try {
            val root = org.json.JSONObject(trimmed)

            // Validate that it contains at least one known parameter section
            if (!root.has("webdav") && !root.has("grid") && !root.has("app") &&
                !root.has("dashboard1") && !root.has("dashboard2") &&
                !root.has("androidListConfig") && !root.has("androidPinnedKeys") && !root.has("androidUsage")
            ) {
                return@withContext Result.failure(IllegalArgumentException("Estructura JSON incompatible: no contiene secciones de configuración válidas"))
            }

            var updatedSectionsCount = 0

            // Phase 1: Parse and validate all sections without modifying current state
            var parsedWebDav: WebDavConfig? = null
            if (root.has("webdav")) {
                val webdav = root.getJSONObject("webdav")
                val current = getWebDavConfig()
                val newUrl = if (webdav.has("serverUrl")) webdav.getString("serverUrl").trim() else current.serverUrl
                val newUser = if (webdav.has("username")) webdav.getString("username").trim() else current.username
                val newPass = if (webdav.has("password")) webdav.getString("password") else current.password
                val autoSync = if (webdav.has("autoSyncOnStart")) webdav.getBoolean("autoSyncOnStart") else current.autoSyncOnStart
                val alwaysSync = if (webdav.has("alwaysSync")) webdav.getBoolean("alwaysSync") else current.alwaysSync
                if (newUrl.isNotBlank()) {
                    val validated = com.example.data.model.validateWebDavConfig(newUrl, newUser, newPass, autoSync, alwaysSync)
                    if (validated.isFailure) {
                        return@withContext Result.failure(validated.exceptionOrNull()!!)
                    }
                    parsedWebDav = validated.getOrThrow()
                } else {
                    parsedWebDav = WebDavConfig("", newUser, newPass, autoSync, alwaysSync)
                }
                updatedSectionsCount++
            }

            var parsedGrid: com.example.data.model.DashboardGridConfig? = null
            if (root.has("grid")) {
                val grid = root.getJSONObject("grid")
                val current = getGridConfig()
                val cols = if (grid.has("columnsPerRow")) grid.getInt("columnsPerRow").coerceIn(2, 8) else current.columnsPerRow
                val sizeDp = if (grid.has("iconSizeDp")) grid.getInt("iconSizeDp").coerceIn(32, 128) else current.iconSizeDp
                parsedGrid = com.example.data.model.DashboardGridConfig(columnsPerRow = cols, iconSizeDp = sizeDp)
                updatedSectionsCount++
            }

            var parsedSearchEngine: String? = null
            var parsedIsSearchMode: Boolean? = null
            var parsedLoggingEnabled: Boolean? = null
            var parsedIncludeApps: Boolean? = null
            var parsedInternalBrowser: Boolean? = null
            var parsedMessagesPath: String? = null
            var parsedProxyUrl: String? = null
            if (root.has("app")) {
                val app = root.getJSONObject("app")
                if (app.has("selectedSearchEngine")) parsedSearchEngine = app.getString("selectedSearchEngine")
                if (app.has("isSearchMode")) parsedIsSearchMode = app.getBoolean("isSearchMode")
                if (app.has("isLoggingEnabled")) parsedLoggingEnabled = app.getBoolean("isLoggingEnabled")
                if (app.has("includeAndroidAppsInLinks")) parsedIncludeApps = app.getBoolean("includeAndroidAppsInLinks")
                if (app.has("useInternalBrowser")) parsedInternalBrowser = app.getBoolean("useInternalBrowser")
                if (app.has("messagesPath")) parsedMessagesPath = app.getString("messagesPath")
                if (app.has("metadataProxyUrl")) parsedProxyUrl = app.getString("metadataProxyUrl")
                updatedSectionsCount++
            }

            var parsedD1: List<Dashboard1Item>? = null
            if (root.has("dashboard1")) {
                val d1Array = root.getJSONArray("dashboard1")
                val newList = mutableListOf<Dashboard1Item>()
                for (i in 0 until d1Array.length()) {
                    val obj = d1Array.getJSONObject(i)
                    val url = obj.optString("url", "")
                    val img = obj.optString("img", "")
                    val name = obj.optString("name", "")
                    val mappedPkg = if (obj.has("mappedPackage")) obj.getString("mappedPackage") else null
                    val mappedAct = if (obj.has("mappedActivity")) obj.getString("mappedActivity") else null
                    val mappedApp = if (obj.has("mappedAppName")) obj.getString("mappedAppName") else null
                    if (name.isNotBlank() || url.isNotBlank()) {
                        newList.add(Dashboard1Item(url = url, img = img, name = name, mappedPackage = mappedPkg, mappedActivity = mappedAct, mappedAppName = mappedApp))
                    }
                }
                if (newList.isNotEmpty()) {
                    parsedD1 = newList
                    updatedSectionsCount++
                }
            }

            var parsedD2: List<Dashboard2Item>? = null
            if (root.has("dashboard2")) {
                val d2Array = root.getJSONArray("dashboard2")
                val newList = mutableListOf<Dashboard2Item>()
                for (i in 0 until d2Array.length()) {
                    val obj = d2Array.getJSONObject(i)
                    val url = obj.optString("url", "")
                    val img = obj.optString("img", "")
                    val text = obj.optString("text", "")
                    val count = obj.optInt("count", 0)
                    val category = obj.optString("category", "")
                    val pinned = obj.optBoolean("pinned", false)
                    val mappedPkg = if (obj.has("mappedPackage")) obj.getString("mappedPackage") else null
                    val mappedAct = if (obj.has("mappedActivity")) obj.getString("mappedActivity") else null
                    val mappedApp = if (obj.has("mappedAppName")) obj.getString("mappedAppName") else null
                    if (text.isNotBlank() || url.isNotBlank()) {
                        newList.add(Dashboard2Item(url = url, img = img, text = text, count = count, category = category, pinned = pinned, mappedPackage = mappedPkg, mappedActivity = mappedAct, mappedAppName = mappedApp))
                    }
                }
                if (newList.isNotEmpty()) {
                    parsedD2 = newList
                    updatedSectionsCount++
                }
            }

            var parsedUsage: Map<String, Pair<Int, Long>>? = null
            if (root.has("androidUsage")) {
                val remoteUsage = parseUsageJson(root.getJSONObject("androidUsage").toString())
                parsedUsage = mergeUsageMaps(getAndroidUsageMap(), remoteUsage)
                updatedSectionsCount++
            }

            var parsedAndroidListConfig: com.example.data.model.AndroidListConfig? = null
            if (root.has("androidListConfig")) {
                val cfgObj = root.getJSONObject("androidListConfig")
                val currentCfg = getAndroidListConfig()
                parsedAndroidListConfig = com.example.data.model.AndroidListConfig(
                    iconSizeDp = if (cfgObj.has("iconSizeDp")) cfgObj.getInt("iconSizeDp") else currentCfg.iconSizeDp,
                    textScale = if (cfgObj.has("textScale")) cfgObj.getDouble("textScale").toFloat() else currentCfg.textScale
                ).sanitized()
                updatedSectionsCount++
            }

            var parsedPinnedKeys: Set<String>? = null
            if (root.has("androidPinnedKeys")) {
                val arr = root.getJSONArray("androidPinnedKeys")
                parsedPinnedKeys = parsePinnedKeysArray(arr)
                updatedSectionsCount++
            }

            // Phase 2: All sections are valid; apply changes atomically
            parsedWebDav?.let { saveWebDavConfig(it) }
            parsedGrid?.let { saveGridConfig(it) }
            parsedSearchEngine?.let { saveSelectedSearchEngine(it) }
            parsedIsSearchMode?.let { saveSearchMode(it) }
            parsedLoggingEnabled?.let { com.example.util.AppLogger.setLoggingEnabled(context, it) }
            parsedIncludeApps?.let { saveIncludeAndroidAppsInLinks(it) }
            parsedInternalBrowser?.let { saveUseInternalBrowser(it) }
            parsedMessagesPath?.let { saveMessagesPath(it) }
            parsedProxyUrl?.let { saveMetadataProxyUrl(it) }
            parsedD1?.let { saveDashboard1Items(it, upload = false) }
            parsedD2?.let { saveDashboard2Items(it, upload = false) }
            parsedUsage?.let { saveAndroidUsageMap(it) }
            parsedAndroidListConfig?.let { saveAndroidListConfig(it) }
            parsedPinnedKeys?.let { saveAndroidPinnedKeys(it) }

            com.example.util.AppLogger.logBreadcrumb("Importación JSON Exitosa", "Secciones importadas: $updatedSectionsCount")
            Result.success("Se han cargado correctamente los parámetros importados ($updatedSectionsCount secciones actualizadas).")
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("JSON no válido o estructura incompatible: ${e.message}"))
        }
    }

    // --- HTML Chat Messages Operations (messages.html) ---

    suspend fun loadChatMessages(): Result<List<com.example.data.model.ChatMessage>> = withContext(Dispatchers.IO) {
        val config = getWebDavConfig()
        val messagesPath = getMessagesPath()
        val fullUrl = com.example.data.model.resolveWebDavUrl(messagesPath, config.serverUrl)

        if (config.isConfigured && (fullUrl.startsWith("http://", true) || fullUrl.startsWith("https://", true))) {
            val res = webDavClient.downloadTextFromUrl(fullUrl, config, cacheBust = true)
            if (res.isSuccess) {
                val html = res.getOrNull() ?: ""
                writeLocalFileText(FILE_MESSAGES_CACHE, html)
                return@withContext Result.success(com.example.util.ChatHtmlHelper.parseMessagesHtml(html))
            } else {
                val err = res.exceptionOrNull()
                if (err is com.example.data.remote.FileNotFoundException) {
                    // File does not exist yet on server; use empty or local cache
                    val cached = readLocalFileText(FILE_MESSAGES_CACHE)
                    return@withContext Result.success(com.example.util.ChatHtmlHelper.parseMessagesHtml(cached))
                }
                // Fallback to local cache on network error, returning failure so caller can still read cache if needed
                val cached = readLocalFileText(FILE_MESSAGES_CACHE)
                if (cached.isNotBlank()) {
                    return@withContext Result.success(com.example.util.ChatHtmlHelper.parseMessagesHtml(cached))
                }
                return@withContext Result.failure(err ?: Exception("Error al cargar mensajes"))
            }
        }

        val cached = readLocalFileText(FILE_MESSAGES_CACHE)
        Result.success(com.example.util.ChatHtmlHelper.parseMessagesHtml(cached))
    }

    suspend fun sendChatMessage(
        text: String,
        attachments: List<com.example.data.model.SharedAttachment> = emptyList()
    ): Result<List<com.example.data.model.ChatMessage>> = withContext(Dispatchers.IO) {
        val config = getWebDavConfig()
        val messagesPath = getMessagesPath()
        val proxyUrl = getMetadataProxyUrl()
        val fullMessagesUrl = com.example.data.model.resolveWebDavUrl(messagesPath, config.serverUrl)
        val isRemoteAvailable = config.isConfigured &&
            (fullMessagesUrl.startsWith("http://", true) || fullMessagesUrl.startsWith("https://", true))

        // 1. Upload any attachments to ./chat_attachments/<filename>
        val uploadedAttachments = mutableListOf<com.example.data.model.ChatAttachment>()
        if (attachments.isNotEmpty()) {
            val baseDirUrl = if (fullMessagesUrl.contains("/")) fullMessagesUrl.substringBeforeLast("/") + "/" else fullMessagesUrl
            val attachmentsDirUrl = "${baseDirUrl}chat_attachments/"
            if (isRemoteAvailable) {
                webDavClient.ensureDirectoryExists(attachmentsDirUrl, config)
            }

            for (att in attachments) {
                val safeName = att.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val uniqueName = "${System.currentTimeMillis()}_$safeName"
                val relHref = "./chat_attachments/$uniqueName"
                val isImg = att.mimeType.startsWith("image/", ignoreCase = true) ||
                    uniqueName.endsWith(".png", true) || uniqueName.endsWith(".jpg", true) ||
                    uniqueName.endsWith(".jpeg", true) || uniqueName.endsWith(".webp", true) ||
                    uniqueName.endsWith(".gif", true)

                if (isRemoteAvailable) {
                    val uploadUrl = "${attachmentsDirUrl}$uniqueName"
                    val uploadRes = webDavClient.uploadBinaryToUrl(uploadUrl, config, att.bytes, att.mimeType)
                    if (uploadRes.isFailure) {
                        return@withContext Result.failure(
                            uploadRes.exceptionOrNull() ?: Exception("No se pudo subir el archivo adjunto $safeName")
                        )
                    }
                } else {
                    // Save locally in filesDir/chat_attachments if offline
                    val localAttDir = File(context.filesDir, "chat_attachments").apply { mkdirs() }
                    File(localAttDir, uniqueName).writeBytes(att.bytes)
                }

                uploadedAttachments.add(
                    com.example.data.model.ChatAttachment(
                        href = relHref,
                        name = att.fileName,
                        isImage = isImg
                    )
                )
            }
        }

        // 2. Fetch link previews for URLs found in message text
        val urls = com.example.util.ChatHtmlHelper.extractUrls(text)
        val previews = mutableListOf<com.example.data.model.ChatLinkPreview>()
        for (url in urls.take(3)) {
            val meta = webDavClient.fetchUrlMetadata(url, proxyUrl)
            if (meta != null) {
                previews.add(meta)
            }
        }

        // 3. Build new message bubble with data-date="YYYY-MM-DD"
        val now = java.util.Date()
        val newMsg = com.example.data.model.ChatMessage(
            dataDate = com.example.util.ChatHtmlHelper.formatIsoDate(now),
            timeText = com.example.util.ChatHtmlHelper.formatDisplayTime(now),
            text = text.trim(),
            linkPreviews = previews,
            attachments = uploadedAttachments
        )
        val newBubbleHtml = com.example.util.ChatHtmlHelper.buildMessageBubbleHtml(newMsg)

        // 4. Read latest HTML from server (no-store + ?t=) and concatenate new bubble, then PUT
        var currentHtml = ""
        if (isRemoteAvailable) {
            val existingRes = webDavClient.downloadTextFromUrl(fullMessagesUrl, config, cacheBust = true)
            if (existingRes.isSuccess) {
                currentHtml = existingRes.getOrNull() ?: ""
            } else if (existingRes.exceptionOrNull() !is com.example.data.remote.FileNotFoundException) {
                currentHtml = readLocalFileText(FILE_MESSAGES_CACHE)
            }
        } else {
            currentHtml = readLocalFileText(FILE_MESSAGES_CACHE)
        }

        val combinedHtml = if (currentHtml.isBlank()) {
            newBubbleHtml
        } else {
            "${currentHtml.trimEnd()}\n$newBubbleHtml"
        }

        writeLocalFileText(FILE_MESSAGES_CACHE, combinedHtml)

        if (isRemoteAvailable) {
            // Ensure parent directories exist if possible, then PUT
            val parentDir = if (fullMessagesUrl.contains("/")) fullMessagesUrl.substringBeforeLast("/") + "/" else ""
            if (parentDir.isNotBlank()) {
                webDavClient.ensureDirectoryExists(parentDir, config)
            }
            val putRes = webDavClient.uploadHtmlToUrl(fullMessagesUrl, config, combinedHtml)
            if (putRes.isFailure) {
                return@withContext Result.failure(putRes.exceptionOrNull() ?: Exception("Error al guardar en WebDAV"))
            }
        }

        Result.success(com.example.util.ChatHtmlHelper.parseMessagesHtml(combinedHtml))
    }

    suspend fun saveEditedChatHistory(messages: List<com.example.data.model.ChatMessage>): Result<Unit> = withContext(Dispatchers.IO) {
        val config = getWebDavConfig()
        val messagesPath = getMessagesPath()
        val fullMessagesUrl = com.example.data.model.resolveWebDavUrl(messagesPath, config.serverUrl)
        val htmlContent = com.example.util.ChatHtmlHelper.serializeAllMessagesHtml(messages)

        writeLocalFileText(FILE_MESSAGES_CACHE, htmlContent)

        if (config.isConfigured && (fullMessagesUrl.startsWith("http://", true) || fullMessagesUrl.startsWith("https://", true))) {
            return@withContext webDavClient.uploadHtmlToUrl(fullMessagesUrl, config, htmlContent)
        }
        Result.success(Unit)
    }

    // --- Android Contacts, Shortcuts & Shared Links (F Mode) ---

    fun hasContactsPermission(): Boolean {
        return com.example.util.AndroidSystemHelper.hasContactsPermission(context)
    }

    suspend fun getDeviceContacts(): List<com.example.data.model.DeviceContact> = withContext(Dispatchers.IO) {
        com.example.util.AndroidSystemHelper.queryDeviceContacts(context)
    }

    suspend fun getAppShortcuts(): List<com.example.data.model.AppShortcutItem> = withContext(Dispatchers.IO) {
        com.example.util.AndroidSystemHelper.queryAppShortcuts(context)
    }

    suspend fun getInstalledMessengerApps(): List<com.example.data.model.InstalledMessengerApp> = withContext(Dispatchers.IO) {
        com.example.util.AndroidSystemHelper.discoverMessagingApps(context)
    }

    suspend fun getShortcutCreatorApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        com.example.util.AndroidSystemHelper.queryShortcutCreatorApps(context)
    }

    fun loadCustomShortcuts(): List<com.example.data.model.AppShortcutItem> {
        val raw = prefs.getString(PREF_CUSTOM_SHORTCUTS, "") ?: ""
        return parseCustomShortcutsJson(raw)
    }

    private fun parseCustomShortcutsJson(raw: String): List<com.example.data.model.AppShortcutItem> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            val list = mutableListOf<com.example.data.model.AppShortcutItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id", "").ifBlank { continue }
                val pkg = obj.optString("packageName", "").ifBlank { continue }
                val appName = obj.optString("appName", pkg)
                val label = obj.optString("label", "").ifBlank { continue }
                val intentUri = obj.optString("intentUri", "").ifBlank { null }
                val customIconPath = obj.optString("customIconPath", "").ifBlank { null }
                list.add(
                    com.example.data.model.AppShortcutItem(
                        id = id,
                        packageName = pkg,
                        appName = appName,
                        label = label,
                        longLabel = obj.optString("longLabel", ""),
                        intentUri = intentUri,
                        customIconPath = customIconPath,
                        isImportedShortcut = true
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun serializeCustomShortcutsJson(items: List<com.example.data.model.AppShortcutItem>): String {
        val arr = org.json.JSONArray()
        for (sc in items) {
            val obj = org.json.JSONObject()
            obj.put("id", sc.id)
            obj.put("packageName", sc.packageName)
            obj.put("appName", sc.appName)
            obj.put("label", sc.label)
            obj.put("longLabel", sc.longLabel)
            if (sc.intentUri != null) obj.put("intentUri", sc.intentUri)
            if (sc.customIconPath != null) obj.put("customIconPath", sc.customIconPath)
            arr.put(obj)
        }
        return arr.toString()
    }

    suspend fun saveImportedShortcut(
        sourcePackage: String,
        sourceAppName: String,
        label: String,
        shortcutIntent: Intent,
        iconBitmap: android.graphics.Bitmap?
    ): List<com.example.data.model.AppShortcutItem> = withContext(Dispatchers.IO) {
        val intentUri = shortcutIntent.toUri(Intent.URI_INTENT_SCHEME)
        val stableId = "imported_${Math.abs(intentUri.hashCode())}"
        var savedIconPath: String? = null
        if (iconBitmap != null) {
            try {
                val dir = File(context.filesDir, "shortcut_icons").apply { mkdirs() }
                val iconFile = File(dir, "$stableId.png")
                iconFile.outputStream().use { out ->
                    iconBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, out)
                }
                savedIconPath = iconFile.absolutePath
            } catch (_: Exception) {
            }
        }

        val current = loadCustomShortcuts().toMutableList()
        val newItem = com.example.data.model.AppShortcutItem(
            id = stableId,
            packageName = sourcePackage,
            appName = sourceAppName,
            label = label.trim(),
            longLabel = "Shortcut importado · $sourceAppName",
            intentUri = intentUri,
            customIconPath = savedIconPath,
            isImportedShortcut = true
        )
        val idx = current.indexOfFirst { it.id == stableId || it.intentUri == intentUri }
        if (idx >= 0) {
            current[idx] = newItem
        } else {
            current.add(newItem)
        }

        val jsonStr = serializeCustomShortcutsJson(current)
        prefs.edit().putString(PREF_CUSTOM_SHORTCUTS, jsonStr).apply()

        val config = getWebDavConfig()
        if (config.isConfigured) {
            webDavClient.uploadFile(config, FILE_CUSTOM_SHORTCUTS, jsonStr)
        }
        current
    }

    suspend fun deleteCustomShortcut(shortcutId: String): List<com.example.data.model.AppShortcutItem> = withContext(Dispatchers.IO) {
        val updated = loadCustomShortcuts().filter { it.id != shortcutId }
        val jsonStr = serializeCustomShortcutsJson(updated)
        prefs.edit().putString(PREF_CUSTOM_SHORTCUTS, jsonStr).apply()
        val config = getWebDavConfig()
        if (config.isConfigured) {
            webDavClient.uploadFile(config, FILE_CUSTOM_SHORTCUTS, jsonStr)
        }
        updated
    }

    private suspend fun syncCustomShortcutsWithWebDav(): List<com.example.data.model.AppShortcutItem> {
        val local = loadCustomShortcuts()
        val config = getWebDavConfig()
        if (!config.isConfigured) return local
        try {
            val remoteRes = webDavClient.downloadFile(config, FILE_CUSTOM_SHORTCUTS)
            if (remoteRes.isSuccess) {
                val remote = parseCustomShortcutsJson(remoteRes.getOrNull() ?: "")
                val mergedMap = LinkedHashMap<String, com.example.data.model.AppShortcutItem>()
                remote.forEach { mergedMap[it.id] = it }
                local.forEach { mergedMap[it.id] = it }
                val merged = mergedMap.values.toList()
                val jsonStr = serializeCustomShortcutsJson(merged)
                prefs.edit().putString(PREF_CUSTOM_SHORTCUTS, jsonStr).apply()
                if (merged.size > remote.size) {
                    webDavClient.uploadFile(config, FILE_CUSTOM_SHORTCUTS, jsonStr)
                }
                return merged
            } else if (remoteRes.exceptionOrNull() is com.example.data.remote.FileNotFoundException && local.isNotEmpty()) {
                webDavClient.uploadFile(config, FILE_CUSTOM_SHORTCUTS, serializeCustomShortcutsJson(local))
            }
        } catch (_: Exception) {
        }
        return local
    }

    suspend fun fetchUrlTitleSuggestion(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val preview = webDavClient.fetchUrlMetadata(url, getMetadataProxyUrl())
            preview?.title?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun addSharedLinkToDashboard2(item: Dashboard2Item): Result<List<Dashboard2Item>> = withContext(Dispatchers.IO) {
        try {
            val current = loadDashboard2Items().toMutableList()
            val idx = current.indexOfFirst { it.url.equals(item.url, ignoreCase = true) }
            if (idx != -1) {
                current[idx] = item.copy(count = current[idx].count.coerceAtLeast(item.count))
            } else {
                current.add(item)
            }
            saveDashboard2Items(current, upload = true)
            Result.success(loadDashboard2Items())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
