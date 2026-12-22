package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AndroidAppMapping
import com.example.data.model.Dashboard1Item
import com.example.data.model.Dashboard2Item
import com.example.data.model.InstalledApp
import com.example.data.model.SearchEngine
import com.example.data.model.SyncState
import com.example.data.model.WebDavConfig
import com.example.data.repository.DashboardRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val dashboard1Items: List<Dashboard1Item> = emptyList(),
    val dashboard2Items: List<Dashboard2Item> = emptyList(),
    val searchEngines: List<SearchEngine> = emptyList(),
    val currentSearchEngine: SearchEngine? = null,
    val searchQuery: String = "",
    val isSearchMode: Boolean = true,
    val selectedCategory: String = "all",
    val activeFolder: Dashboard1Item? = null,
    val isSettingsOpen: Boolean = false,
    val isEditorOpen: Boolean = false,
    val isAppPickerOpen: Boolean = false,
    val isNotesOpen: Boolean = false,
    val isMessagesOpen: Boolean = false,
    val isAddLinkOpen: Boolean = false,
    val isEngineSelectorOpen: Boolean = false,
    val isShortcutCreatorPickerOpen: Boolean = false,
    val itemForAppPicker: Dashboard1Item? = null,
    val contactForMessengerPicker: com.example.data.model.DeviceContact? = null,
    val installedApps: List<InstalledApp> = emptyList(),
    val installedMessengerApps: List<com.example.data.model.InstalledMessengerApp> = emptyList(),
    val shortcutCreatorApps: List<InstalledApp> = emptyList(),
    val pendingShortcutCreatorApp: InstalledApp? = null,
    val webDavConfig: WebDavConfig = WebDavConfig(),
    val gridConfig: com.example.data.model.DashboardGridConfig = com.example.data.model.DashboardGridConfig(5, 64),
    val androidListConfig: com.example.data.model.AndroidListConfig = com.example.data.model.AndroidListConfig(),
    val androidPinnedKeys: Set<String> = emptySet(),
    val isLoggingEnabled: Boolean = false,
    val isFloatingBubbleEnabled: Boolean = false,
    val includeAndroidAppsInLinks: Boolean = false,
    val useInternalBrowser: Boolean = false,
    val browserUrlToOpen: String? = null,
    val syncState: SyncState = SyncState.IDLE,
    val syncMessage: String = "",
    val noteContent: String = "",
    val messagesPath: String = DashboardRepository.DEFAULT_MESSAGES_PATH,
    val metadataProxyUrl: String = DashboardRepository.DEFAULT_METADATA_PROXY_URL,
    val chatMessages: List<com.example.data.model.ChatMessage> = emptyList(),
    val isChatLoading: Boolean = false,
    val isSendingChatMessage: Boolean = false,
    val isQuickSharing: Boolean = false,
    val pendingSharePayload: com.example.data.model.PendingSharePayload? = null,
    val isAndroidMode: Boolean = false,
    val androidFilterCategory: String = "all",
    val deviceContacts: List<com.example.data.model.DeviceContact> = emptyList(),
    val appShortcuts: List<com.example.data.model.AppShortcutItem> = emptyList(),
    val hasContactsPermission: Boolean = false,
    val androidUsageMap: Map<String, Pair<Int, Long>> = emptyMap(),
    val chatErrorMessage: String? = null,
    val testConnectionResult: String? = null,
    val isTestingConnection: Boolean = false
)

class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DashboardRepository(application)
    private var pendingFloatingBubbleAfterPermission = false

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    // Derived filtered results from dashboard2 based on search query, category, and integrated Android apps
    val filteredDashboard2: StateFlow<List<Dashboard2Item>> = combine(
        _uiState
    ) { stateArray ->
        val state = stateArray[0]
        val query = state.searchQuery.trim().lowercase()
        val category = state.selectedCategory

        val appItems = if (state.includeAndroidAppsInLinks) {
            state.installedApps.map { app ->
                Dashboard2Item(
                    id = "installed_app_${app.packageName}",
                    url = "android://${app.packageName}",
                    img = "",
                    text = app.label,
                    count = 0,
                    category = "apps",
                    pinned = false,
                    mappedPackage = app.packageName,
                    mappedActivity = app.activityName,
                    mappedAppName = app.label
                )
            }
        } else emptyList()

        var list = state.dashboard2Items + appItems

        // Filter by category if not 'all'
        if (category != "all") {
            list = list.filter { item ->
                item.category.split(" ").any { it.equals(category, ignoreCase = true) }
            }
        }

        // Filter by search query
        if (query.isNotEmpty() && !query.startsWith("!")) {
            list = list.filter { item ->
                item.text.lowercase().contains(query) ||
                        item.url.lowercase().contains(query) ||
                        item.category.lowercase().contains(query) ||
                        (item.mappedAppName?.lowercase()?.contains(query) == true) ||
                        (item.mappedPackage?.lowercase()?.contains(query) == true)
            }
        }

        list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // All categories list
    val categories: StateFlow<List<String>> = combine(
        _uiState
    ) { stateArray ->
        val state = stateArray[0]
        val allCats = state.dashboard2Items
            .flatMap { it.category.split(" ") }
            .filter { it.isNotBlank() }
            .toMutableList()

        if (state.includeAndroidAppsInLinks && state.installedApps.isNotEmpty()) {
            allCats.add("apps")
        }

        val sortedCats = allCats.distinct().sorted()
        listOf("all") + sortedCats
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf("all"))

    // Unified Android search results (Apps + Contacts + App Shortcuts) ordered by pinned first, then usage frequency and match relevance
    val androidSearchResults: StateFlow<List<com.example.data.model.AndroidSearchResult>> = combine(
        _uiState
    ) { stateArray ->
        val state = stateArray[0]
        val rawQuery = state.searchQuery.trim()
        val normQuery = normalizeForSearch(rawQuery)
        val filterCat = state.androidFilterCategory
        val usageMap = state.androidUsageMap
        val pinnedSet = state.androidPinnedKeys

        val candidates = mutableListOf<Pair<com.example.data.model.AndroidSearchResult, Int>>()

        if (filterCat == "all" || filterCat == "apps") {
            for (app in state.installedApps) {
                val normLabel = normalizeForSearch(app.label)
                val normPkg = normalizeForSearch(app.packageName)
                val matchRank = if (normQuery.isEmpty()) {
                    0
                } else {
                    when {
                        normLabel.startsWith(normQuery) -> 3
                        normLabel.split(" ").any { it.startsWith(normQuery) } -> 2
                        normLabel.contains(normQuery) -> 1
                        normPkg.contains(normQuery) -> 0
                        else -> -1
                    }
                }
                if (matchRank >= 0) {
                    val key = "app:${app.packageName}"
                    val stats = usageMap[key]
                    candidates.add(
                        com.example.data.model.AndroidSearchResult.AppItem(
                            app = app,
                            usageCount = stats?.first ?: 0,
                            lastUsedMs = stats?.second ?: 0L,
                            isPinned = key in pinnedSet
                        ) to matchRank
                    )
                }
            }
        }

        if (filterCat == "all" || filterCat == "contacts") {
            for (contact in state.deviceContacts) {
                val normName = normalizeForSearch(contact.name)
                val phoneDigits = contact.phoneNumber?.filter { it.isDigit() || it == '+' }.orEmpty()
                val rawPhone = contact.phoneNumber?.lowercase().orEmpty()
                val handleMatch = contact.appProfiles.any { p ->
                    normQuery.isNotEmpty() && p.handle?.let { normalizeForSearch(it).contains(normQuery) } == true
                }
                val matchRank = if (normQuery.isEmpty()) {
                    0
                } else {
                    when {
                        normName.startsWith(normQuery) -> 3
                        normName.split(" ").any { it.startsWith(normQuery) } -> 2
                        normName.contains(normQuery) -> 1
                        handleMatch -> 1
                        rawPhone.contains(normQuery) || (normQuery.isNotEmpty() && phoneDigits.contains(normQuery)) -> 0
                        else -> -1
                    }
                }
                if (matchRank >= 0) {
                    val stableKey = com.example.data.model.stableContactUsageKey(contact)
                    val stableStats = usageMap[stableKey]
                    val legacyStats = usageMap["contact:${contact.id}"]
                    val bestCount = maxOf(stableStats?.first ?: 0, legacyStats?.first ?: 0)
                    val bestTs = maxOf(stableStats?.second ?: 0L, legacyStats?.second ?: 0L)
                    val isPinned = (stableKey in pinnedSet) || ("contact:${contact.id}" in pinnedSet)
                    candidates.add(
                        com.example.data.model.AndroidSearchResult.ContactItem(
                            contact = contact,
                            usageCount = bestCount,
                            lastUsedMs = bestTs,
                            isPinned = isPinned
                        ) to matchRank
                    )
                }
            }
        }

        if (filterCat == "all" || filterCat == "shortcuts") {
            for (shortcut in state.appShortcuts) {
                val normLabel = normalizeForSearch(shortcut.label)
                val normLong = normalizeForSearch(shortcut.longLabel)
                val normApp = normalizeForSearch(shortcut.appName)
                val phoneDigits = shortcut.phoneNumber?.filter { it.isDigit() }.orEmpty()
                val matchRank = if (normQuery.isEmpty()) {
                    0
                } else {
                    when {
                        normLabel.startsWith(normQuery) -> 3
                        normLabel.split(" ").any { it.startsWith(normQuery) } -> 2
                        normLabel.contains(normQuery) || normLong.contains(normQuery) -> 1
                        normApp.contains(normQuery) || (normQuery.isNotEmpty() && phoneDigits.contains(normQuery)) -> 0
                        else -> -1
                    }
                }
                if (matchRank >= 0) {
                    val key = "shortcut:${shortcut.packageName}:${shortcut.id}"
                    val stats = usageMap[key]
                    candidates.add(
                        com.example.data.model.AndroidSearchResult.ShortcutItem(
                            shortcut = shortcut,
                            usageCount = stats?.first ?: 0,
                            lastUsedMs = stats?.second ?: 0L,
                            isPinned = key in pinnedSet
                        ) to matchRank
                    )
                }
            }
        }

        candidates
            .sortedWith(
                compareByDescending<Pair<com.example.data.model.AndroidSearchResult, Int>> { it.first.isPinned }
                    .thenByDescending { it.first.usageCount }
                    .thenByDescending { it.second }
                    .thenByDescending { it.first.lastUsedMs }
                    .thenBy { pair ->
                        when (val item = pair.first) {
                            is com.example.data.model.AndroidSearchResult.AppItem -> 0
                            is com.example.data.model.AndroidSearchResult.ContactItem -> 1
                            is com.example.data.model.AndroidSearchResult.ShortcutItem -> when {
                                item.shortcut.isImportedShortcut -> 2
                                item.shortcut.messagingPlatform == null -> 3
                                else -> 4
                            }
                        }
                    }
                    .thenBy { it.first.sortLabel }
            )
            .map { it.first }
    }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Dedicated Quick-Access Pinned Android Items (Apps, Contacts, Shortcuts)
    val pinnedAndroidItems: StateFlow<List<com.example.data.model.AndroidSearchResult>> = combine(
        _uiState
    ) { stateArray ->
        val state = stateArray[0]
        val pinnedSet = state.androidPinnedKeys
        if (pinnedSet.isEmpty()) return@combine emptyList()
        val usageMap = state.androidUsageMap
        val items = mutableListOf<com.example.data.model.AndroidSearchResult>()

        for (app in state.installedApps) {
            val key = "app:${app.packageName}"
            if (key in pinnedSet) {
                val stats = usageMap[key]
                items.add(
                    com.example.data.model.AndroidSearchResult.AppItem(
                        app = app,
                        usageCount = stats?.first ?: 0,
                        lastUsedMs = stats?.second ?: 0L,
                        isPinned = true
                    )
                )
            }
        }
        for (contact in state.deviceContacts) {
            val stableKey = com.example.data.model.stableContactUsageKey(contact)
            if (stableKey in pinnedSet || "contact:${contact.id}" in pinnedSet) {
                val stats = usageMap[stableKey] ?: usageMap["contact:${contact.id}"]
                items.add(
                    com.example.data.model.AndroidSearchResult.ContactItem(
                        contact = contact,
                        usageCount = stats?.first ?: 0,
                        lastUsedMs = stats?.second ?: 0L,
                        isPinned = true
                    )
                )
            }
        }
        for (shortcut in state.appShortcuts) {
            val key = "shortcut:${shortcut.packageName}:${shortcut.id}"
            if (key in pinnedSet) {
                val stats = usageMap[key]
                items.add(
                    com.example.data.model.AndroidSearchResult.ShortcutItem(
                        shortcut = shortcut,
                        usageCount = stats?.first ?: 0,
                        lastUsedMs = stats?.second ?: 0L,
                        isPinned = true
                    )
                )
            }
        }

        items.sortedWith(
            compareByDescending<com.example.data.model.AndroidSearchResult> { it.usageCount }
                .thenBy { it.sortLabel }
        )
    }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun normalizeForSearch(input: String): String {
        return com.example.data.model.normalizeForSearchText(input)
    }

    init {
        com.example.util.AppLogger.init(application)
        loadData()
        loadInstalledApps()
        refreshAndroidSystemData()
    }

    fun loadData() {
        viewModelScope.launch {
            val config = repository.getWebDavConfig()
            val gridCfg = repository.getGridConfig()
            val androidListCfg = repository.getAndroidListConfig()
            val pinnedKeys = repository.getAndroidPinnedKeys()
            val loggingEnabled = com.example.util.AppLogger.isLoggingEnabled()
            val floatingBubbleEnabled = repository.isFloatingBubbleEnabled()
            val includeAppsInLinks = repository.isIncludeAndroidAppsInLinks()
            val useInternalBrowser = repository.isUseInternalBrowser()
            val messagesPath = repository.getMessagesPath()
            val metadataProxyUrl = repository.getMetadataProxyUrl()
            val usageMap = repository.getAndroidUsageMap()
            val hasContacts = repository.hasContactsPermission()
            val d1 = repository.loadDashboard1Items()
            val d2 = repository.loadDashboard2Items()
            val engines = repository.loadSearchEngines()
            val selectedPrefix = repository.getSelectedSearchEngine()
            val isSearchMode = repository.isSearchMode()
            val note = repository.loadNoteText()

            val currentEngine = engines.find { it.prefix == selectedPrefix }
                ?: engines.firstOrNull()
                ?: SearchEngine("g", "Google", "https://www.google.com/search", "q", false)

            _uiState.value = _uiState.value.copy(
                dashboard1Items = d1,
                dashboard2Items = d2,
                searchEngines = engines,
                currentSearchEngine = currentEngine,
                isSearchMode = isSearchMode,
                webDavConfig = config,
                gridConfig = gridCfg,
                androidListConfig = androidListCfg,
                androidPinnedKeys = pinnedKeys,
                isLoggingEnabled = loggingEnabled,
                isFloatingBubbleEnabled = floatingBubbleEnabled,
                includeAndroidAppsInLinks = includeAppsInLinks,
                useInternalBrowser = useInternalBrowser,
                messagesPath = messagesPath,
                metadataProxyUrl = metadataProxyUrl,
                androidUsageMap = usageMap,
                hasContactsPermission = hasContacts,
                noteContent = note
            )

            if (floatingBubbleEnabled) {
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M || android.provider.Settings.canDrawOverlays(getApplication())) {
                    com.example.service.FloatingBubbleService.start(getApplication())
                }
            } else {
                com.example.service.FloatingBubbleService.stop(getApplication())
            }

            // Auto sync from WebDAV on start if configured or alwaysSync is active
            if (config.isConfigured && (config.autoSyncOnStart || config.alwaysSync)) {
                syncFromWebDav()
            }
        }
    }

    private fun loadInstalledApps() {
        viewModelScope.launch {
            val apps = repository.getInstalledLaunchableApps()
            _uiState.value = _uiState.value.copy(installedApps = apps)
        }
    }

    fun refreshAndroidSystemData() {
        viewModelScope.launch {
            val hasContacts = repository.hasContactsPermission()
            val contacts = if (hasContacts) repository.getDeviceContacts() else emptyList()
            val messengerApps = repository.getInstalledMessengerApps()
            val systemShortcuts = repository.getAppShortcuts()
            val customShortcuts = repository.loadCustomShortcuts()
            val messagingShortcuts = com.example.util.AndroidSystemHelper.buildMessagingContactShortcuts(
                contacts = contacts,
                messengerApps = messengerApps
            )
            val combinedShortcuts = LinkedHashMap<String, com.example.data.model.AppShortcutItem>()
            customShortcuts.forEach { combinedShortcuts["${it.packageName}:${it.id}"] = it }
            systemShortcuts.forEach { combinedShortcuts.putIfAbsent("${it.packageName}:${it.id}", it) }
            messagingShortcuts.forEach { combinedShortcuts.putIfAbsent("${it.packageName}:${it.id}", it) }

            val apps = repository.getInstalledLaunchableApps()
            val creatorApps = repository.getShortcutCreatorApps()
            val usage = repository.getAndroidUsageMap()
            _uiState.value = _uiState.value.copy(
                hasContactsPermission = hasContacts,
                deviceContacts = contacts,
                installedMessengerApps = messengerApps,
                shortcutCreatorApps = creatorApps,
                appShortcuts = combinedShortcuts.values.toList(),
                installedApps = if (apps.isNotEmpty()) apps else _uiState.value.installedApps,
                androidUsageMap = usage
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)

        // Handle bang triggers like !yt or !g
        if (query.startsWith("!") && query.length >= 2) {
            val bangPrefix = query.substring(1).substringBefore(" ").lowercase()
            val matchingEngine = _uiState.value.searchEngines.find { it.prefix.lowercase() == bangPrefix }
            if (matchingEngine != null) {
                _uiState.value = _uiState.value.copy(
                    currentSearchEngine = matchingEngine,
                    isEngineSelectorOpen = false
                )
            }
        }
    }

    fun clearSearch() {
        _uiState.value = _uiState.value.copy(searchQuery = "")
    }

    fun toggleSearchMode() {
        val newMode = if (_uiState.value.isAndroidMode) false else !_uiState.value.isSearchMode
        repository.saveSearchMode(newMode)
        _uiState.value = _uiState.value.copy(
            isSearchMode = newMode,
            isAndroidMode = false
        )
    }

    fun toggleAndroidMode() {
        val next = !_uiState.value.isAndroidMode
        _uiState.value = _uiState.value.copy(
            isAndroidMode = next,
            isEngineSelectorOpen = false
        )
        if (next) {
            refreshAndroidSystemData()
        }
    }

    fun selectAndroidFilterCategory(category: String) {
        _uiState.value = _uiState.value.copy(androidFilterCategory = category)
    }

    fun onContactsPermissionChanged(granted: Boolean) {
        _uiState.value = _uiState.value.copy(hasContactsPermission = granted)
        if (granted) {
            refreshAndroidSystemData()
        }
    }

    fun selectSearchEngine(engine: SearchEngine) {
        repository.saveSelectedSearchEngine(engine.prefix)
        _uiState.value = _uiState.value.copy(
            currentSearchEngine = engine,
            isEngineSelectorOpen = false
        )
    }

    fun toggleEngineSelector() {
        _uiState.value = _uiState.value.copy(
            isEngineSelectorOpen = !_uiState.value.isEngineSelectorOpen
        )
    }

    fun selectCategory(category: String) {
        _uiState.value = _uiState.value.copy(selectedCategory = category)
    }

    fun openFolder(item: Dashboard1Item) {
        _uiState.value = _uiState.value.copy(activeFolder = item)
    }

    fun closeFolder() {
        _uiState.value = _uiState.value.copy(activeFolder = null)
    }

    fun openSettings() {
        _uiState.value = _uiState.value.copy(isSettingsOpen = true, testConnectionResult = null)
    }

    fun closeSettings() {
        _uiState.value = _uiState.value.copy(isSettingsOpen = false)
    }

    fun openEditor() {
        _uiState.value = _uiState.value.copy(isEditorOpen = true)
    }

    fun closeEditor() {
        _uiState.value = _uiState.value.copy(isEditorOpen = false)
        // Refresh data
        loadData()
    }

    fun openAppPickerFor(item: Dashboard1Item) {
        _uiState.value = _uiState.value.copy(isAppPickerOpen = true, itemForAppPicker = item)
    }

    fun closeAppPicker() {
        _uiState.value = _uiState.value.copy(isAppPickerOpen = false, itemForAppPicker = null)
    }

    fun openNotes() {
        viewModelScope.launch {
            val note = repository.loadNoteText()
            _uiState.value = _uiState.value.copy(isNotesOpen = true, noteContent = note)
        }
    }

    fun closeNotes() {
        _uiState.value = _uiState.value.copy(isNotesOpen = false)
    }

    fun openMessages() {
        _uiState.value = _uiState.value.copy(isMessagesOpen = true, chatErrorMessage = null)
        refreshChatMessages()
    }

    fun closeMessages() {
        _uiState.value = _uiState.value.copy(isMessagesOpen = false, chatErrorMessage = null)
    }

    fun openAddLink() {
        _uiState.value = _uiState.value.copy(isAddLinkOpen = true)
    }

    fun closeAddLink() {
        _uiState.value = _uiState.value.copy(isAddLinkOpen = false)
    }

    // --- HTML Chat Messages & Incoming Share Handling ---

    fun saveMessagesPath(path: String) {
        repository.saveMessagesPath(path)
        _uiState.value = _uiState.value.copy(messagesPath = repository.getMessagesPath())
    }

    fun saveMetadataProxyUrl(url: String) {
        repository.saveMetadataProxyUrl(url)
        _uiState.value = _uiState.value.copy(metadataProxyUrl = repository.getMetadataProxyUrl())
    }

    fun refreshChatMessages() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isChatLoading = true, chatErrorMessage = null)
            val res = repository.loadChatMessages()
            if (res.isSuccess) {
                _uiState.value = _uiState.value.copy(
                    chatMessages = res.getOrNull() ?: emptyList(),
                    isChatLoading = false
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    isChatLoading = false,
                    chatErrorMessage = "No se pudo sincronizar messages.html: ${res.exceptionOrNull()?.message}"
                )
            }
        }
    }

    fun sendChatMessage(
        context: Context,
        text: String,
        attachments: List<com.example.data.model.SharedAttachment> = emptyList(),
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        if (text.isBlank() && attachments.isEmpty()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSendingChatMessage = true, chatErrorMessage = null)
            val res = repository.sendChatMessage(text, attachments)
            if (res.isSuccess) {
                _uiState.value = _uiState.value.copy(
                    chatMessages = res.getOrNull() ?: _uiState.value.chatMessages,
                    isSendingChatMessage = false
                )
                onComplete?.invoke(true)
            } else {
                val err = res.exceptionOrNull()?.message ?: "Error al guardar mensaje"
                _uiState.value = _uiState.value.copy(
                    isSendingChatMessage = false,
                    chatErrorMessage = err
                )
                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                onComplete?.invoke(false)
            }
        }
    }

    fun editChatMessage(context: Context, messageId: String, newText: String) {
        viewModelScope.launch {
            val updated = _uiState.value.chatMessages.map { msg ->
                if (msg.id == messageId) msg.copy(text = newText.trim()) else msg
            }
            _uiState.value = _uiState.value.copy(chatMessages = updated, isSendingChatMessage = true)
            val res = repository.saveEditedChatHistory(updated)
            _uiState.value = _uiState.value.copy(
                isSendingChatMessage = false,
                chatErrorMessage = res.exceptionOrNull()?.message
            )
            if (res.isFailure) {
                Toast.makeText(context, "Error al guardar edición: ${res.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun deleteChatMessage(context: Context, messageId: String) {
        deleteChatMessages(context, setOf(messageId))
    }

    fun deleteChatMessages(context: Context, messageIds: Set<String>) {
        if (messageIds.isEmpty()) return
        viewModelScope.launch {
            val updated = _uiState.value.chatMessages.filterNot { it.id in messageIds }
            _uiState.value = _uiState.value.copy(chatMessages = updated, isSendingChatMessage = true)
            val res = repository.saveEditedChatHistory(updated)
            _uiState.value = _uiState.value.copy(
                isSendingChatMessage = false,
                chatErrorMessage = res.exceptionOrNull()?.message
            )
            if (res.isFailure) {
                Toast.makeText(context, "Error al eliminar mensajes: ${res.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun moveChatMessage(context: Context, messageId: String, moveUp: Boolean) {
        viewModelScope.launch {
            val list = _uiState.value.chatMessages.toMutableList()
            val idx = list.indexOfFirst { it.id == messageId }
            if (idx == -1) return@launch
            val targetIdx = if (moveUp) idx - 1 else idx + 1
            if (targetIdx !in list.indices) return@launch
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            _uiState.value = _uiState.value.copy(chatMessages = list, isSendingChatMessage = true)
            val res = repository.saveEditedChatHistory(list)
            _uiState.value = _uiState.value.copy(
                isSendingChatMessage = false,
                chatErrorMessage = res.exceptionOrNull()?.message
            )
            if (res.isFailure) {
                Toast.makeText(context, "Error al reordenar: ${res.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun handleIncomingShare(
        context: Context,
        sharedText: String,
        attachments: List<com.example.data.model.SharedAttachment>,
        onCompleteClose: () -> Unit = {}
    ) {
        if (sharedText.isBlank() && attachments.isEmpty()) {
            onCompleteClose()
            return
        }
        val detectedUrl = com.example.util.ChatHtmlHelper.extractUrls(sharedText).firstOrNull()
        if (detectedUrl != null) {
            // URL detected: offer user dual share mode (M Mensajes vs F Enlaces)
            val lines = sharedText.lines().map { it.trim() }.filter { it.isNotBlank() }
            val nonUrlLine = lines.firstOrNull { !it.equals(detectedUrl, ignoreCase = true) && !it.startsWith("http", ignoreCase = true) }
            val fallbackTitle = nonUrlLine ?: try {
                java.net.URI(detectedUrl).host?.removePrefix("www.")?.replaceFirstChar { it.uppercase() } ?: detectedUrl
            } catch (_: Exception) {
                detectedUrl
            }

            _uiState.value = _uiState.value.copy(
                pendingSharePayload = com.example.data.model.PendingSharePayload(
                    fullText = sharedText,
                    detectedUrl = detectedUrl,
                    suggestedTitle = fallbackTitle,
                    attachments = attachments
                ),
                isMessagesOpen = false,
                isQuickSharing = false
            )

            // Optionally enrich title in background if no explicit subject/title line was included
            if (nonUrlLine == null) {
                viewModelScope.launch {
                    val fetchedTitle = repository.fetchUrlTitleSuggestion(detectedUrl)
                    val currentPending = _uiState.value.pendingSharePayload
                    if (!fetchedTitle.isNullOrBlank() && currentPending?.detectedUrl == detectedUrl && currentPending.suggestedTitle == fallbackTitle) {
                        _uiState.value = _uiState.value.copy(
                            pendingSharePayload = currentPending.copy(suggestedTitle = fetchedTitle)
                        )
                    }
                }
            }
            return
        }

        // No URL (image, file, or plain text note): ultra-fast direct save to Messages (M) and close
        savePayloadAsMessage(context, sharedText, attachments, onCompleteClose)
    }

    fun confirmShareAsMessage(
        context: Context,
        onCompleteClose: () -> Unit = {}
    ) {
        val payload = _uiState.value.pendingSharePayload ?: run {
            onCompleteClose()
            return
        }
        _uiState.value = _uiState.value.copy(pendingSharePayload = null)
        savePayloadAsMessage(context, payload.fullText, payload.attachments, onCompleteClose)
    }

    fun confirmShareAsDashboardLink(
        context: Context,
        title: String,
        url: String,
        category: String,
        pinned: Boolean,
        onCompleteClose: () -> Unit = {}
    ) {
        val cleanUrl = url.trim().let {
            if (!it.startsWith("http://", ignoreCase = true) && !it.startsWith("https://", ignoreCase = true)) "https://$it" else it
        }
        val cleanTitle = title.trim().ifBlank {
            try {
                java.net.URI(cleanUrl).host?.removePrefix("www.") ?: cleanUrl
            } catch (_: Exception) {
                cleanUrl
            }
        }
        val faviconImg = try {
            "https://www.google.com/s2/favicons?sz=64&domain_url=${java.net.URLEncoder.encode(cleanUrl, "UTF-8")}"
        } catch (_: Exception) {
            ""
        }

        val appContext = context.applicationContext
        _uiState.value = _uiState.value.copy(
            pendingSharePayload = null,
            isQuickSharing = true
        )
        viewModelScope.launch {
            val newItem = Dashboard2Item(
                url = cleanUrl,
                img = faviconImg,
                text = cleanTitle,
                count = 0,
                category = category.trim(),
                pinned = pinned
            )
            val res = repository.addSharedLinkToDashboard2(newItem)
            if (res.isSuccess) {
                _uiState.value = _uiState.value.copy(
                    dashboard2Items = res.getOrNull() ?: _uiState.value.dashboard2Items,
                    isQuickSharing = false
                )
                Toast.makeText(appContext, "Enlace guardado en F", Toast.LENGTH_SHORT).show()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Error al guardar enlace"
                _uiState.value = _uiState.value.copy(isQuickSharing = false)
                Toast.makeText(appContext, err, Toast.LENGTH_LONG).show()
            }
            onCompleteClose()
        }
    }

    fun dismissPendingShare(onCompleteClose: () -> Unit = {}) {
        _uiState.value = _uiState.value.copy(pendingSharePayload = null)
        onCompleteClose()
    }

    private fun savePayloadAsMessage(
        context: Context,
        sharedText: String,
        attachments: List<com.example.data.model.SharedAttachment>,
        onCompleteClose: () -> Unit
    ) {
        val appContext = context.applicationContext
        com.example.util.AppLogger.logBreadcrumb(
            "Compartir Rápido Recibido",
            "Texto: ${sharedText.length} chars, Adjuntos: ${attachments.size}"
        )
        _uiState.value = _uiState.value.copy(
            isMessagesOpen = false,
            isQuickSharing = true,
            isSendingChatMessage = true,
            chatErrorMessage = null
        )
        viewModelScope.launch {
            val res = repository.sendChatMessage(sharedText, attachments)
            if (res.isSuccess) {
                _uiState.value = _uiState.value.copy(
                    chatMessages = res.getOrNull() ?: emptyList(),
                    isSendingChatMessage = false,
                    isQuickSharing = false
                )
                Toast.makeText(
                    appContext,
                    "Guardado en mensajes",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Error al guardar en WebDAV"
                _uiState.value = _uiState.value.copy(
                    isSendingChatMessage = false,
                    isQuickSharing = false,
                    chatErrorMessage = err
                )
                Toast.makeText(
                    appContext,
                    "Guardado local; error WebDAV: $err",
                    Toast.LENGTH_LONG
                ).show()
            }
            onCompleteClose()
        }
    }

    // --- Browser & Settings Management ---

    fun setFloatingBubbleEnabled(context: Context, enabled: Boolean) {
        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            pendingFloatingBubbleAfterPermission = true
            Toast.makeText(context, "Concede el permiso 'Mostrar sobre otras aplicaciones'", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            _uiState.value = _uiState.value.copy(isFloatingBubbleEnabled = false)
            repository.saveFloatingBubbleEnabled(false)
            return
        }

        pendingFloatingBubbleAfterPermission = false
        repository.saveFloatingBubbleEnabled(enabled)
        _uiState.value = _uiState.value.copy(isFloatingBubbleEnabled = enabled)
        if (enabled) {
            com.example.service.FloatingBubbleService.start(context)
            Toast.makeText(context, "Icono flotante activado", Toast.LENGTH_SHORT).show()
        } else {
            com.example.service.FloatingBubbleService.stop(context)
            Toast.makeText(context, "Icono flotante desactivado", Toast.LENGTH_SHORT).show()
        }
    }

    fun onAppResumed(context: Context) {
        val hasOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
        if (pendingFloatingBubbleAfterPermission) {
            pendingFloatingBubbleAfterPermission = false
            if (hasOverlay) {
                repository.saveFloatingBubbleEnabled(true)
                _uiState.value = _uiState.value.copy(isFloatingBubbleEnabled = true)
                com.example.service.FloatingBubbleService.start(context)
                Toast.makeText(context, "Icono flotante activado", Toast.LENGTH_SHORT).show()
                return
            }
        }
        if (_uiState.value.isFloatingBubbleEnabled) {
            if (hasOverlay) {
                if (!com.example.service.FloatingBubbleService.isRunning) {
                    com.example.service.FloatingBubbleService.start(context)
                }
            } else {
                repository.saveFloatingBubbleEnabled(false)
                _uiState.value = _uiState.value.copy(isFloatingBubbleEnabled = false)
                com.example.service.FloatingBubbleService.stop(context)
            }
        }
    }

    fun setIncludeAndroidAppsInLinks(enabled: Boolean) {
        repository.saveIncludeAndroidAppsInLinks(enabled)
        _uiState.value = _uiState.value.copy(includeAndroidAppsInLinks = enabled)
    }

    fun setUseInternalBrowser(enabled: Boolean) {
        repository.saveUseInternalBrowser(enabled)
        _uiState.value = _uiState.value.copy(useInternalBrowser = enabled)
    }

    fun openUrl(context: Context, url: String) {
        val formattedUrl = if (!url.startsWith("http://") && !url.startsWith("https://")) {
            "https://$url"
        } else {
            url
        }
        if (_uiState.value.useInternalBrowser) {
            _uiState.value = _uiState.value.copy(browserUrlToOpen = formattedUrl)
        } else {
            openUrlInBrowser(context, formattedUrl)
        }
    }

    fun closeInternalBrowser() {
        _uiState.value = _uiState.value.copy(browserUrlToOpen = null)
    }

    fun openExternalBrowser(context: Context, url: String) {
        openUrlInBrowser(context, url)
    }

    private fun recordUsage(vararg usageKeys: String) {
        var updated = _uiState.value.androidUsageMap
        for (key in usageKeys) {
            if (key.isNotBlank()) {
                updated = repository.recordAndroidItemUsage(key)
            }
        }
        _uiState.value = _uiState.value.copy(androidUsageMap = updated)
        if (_uiState.value.webDavConfig.isConfigured) {
            viewModelScope.launch {
                val synced = repository.syncAndroidUsageWithWebDav(uploadIfChanged = true)
                _uiState.value = _uiState.value.copy(androidUsageMap = synced)
            }
        }
    }

    fun onAndroidAppClick(context: Context, app: InstalledApp) {
        val launched = launchAndroidApp(context, app.packageName, app.activityName)
        if (launched) {
            recordUsage("app:${app.packageName}")
        }
    }

    fun onContactClick(context: Context, contact: com.example.data.model.DeviceContact) {
        recordUsage(com.example.data.model.stableContactUsageKey(contact))
        try {
            val lookupUri = if (contact.lookupKey.isNotBlank()) {
                android.provider.ContactsContract.Contacts.getLookupUri(contact.id.toLong(), contact.lookupKey)
            } else {
                Uri.withAppendedPath(android.provider.ContactsContract.Contacts.CONTENT_URI, contact.id)
            }
            val intent = Intent(Intent.ACTION_VIEW, lookupUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            if (!contact.phoneNumber.isNullOrBlank()) {
                onContactDial(context, contact)
            } else {
                Toast.makeText(context, "No se pudo abrir el contacto", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun onContactDial(context: Context, contact: com.example.data.model.DeviceContact) {
        val number = contact.phoneNumber?.trim()
        if (number.isNullOrBlank()) return
        recordUsage(com.example.data.model.stableContactUsageKey(contact))
        try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo marcar el número", Toast.LENGTH_SHORT).show()
        }
    }

    fun onContactSms(context: Context, contact: com.example.data.model.DeviceContact) {
        val number = contact.phoneNumber?.trim()
        if (number.isNullOrBlank()) return
        recordUsage(com.example.data.model.stableContactUsageKey(contact))
        try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir mensajería", Toast.LENGTH_SHORT).show()
        }
    }

    fun openContactInMessenger(
        context: Context,
        contact: com.example.data.model.DeviceContact,
        messengerApp: com.example.data.model.InstalledMessengerApp
    ) {
        val launched = com.example.util.AndroidSystemHelper.openContactInMessenger(context, contact, messengerApp)
        if (launched) {
            recordUsage(
                com.example.data.model.stableContactUsageKey(contact),
                "app:${messengerApp.packageName}"
            )
            closeMessengerPicker()
        } else {
            Toast.makeText(context, "No se pudo abrir en ${messengerApp.label}", Toast.LENGTH_SHORT).show()
        }
    }

    fun openMessengerPickerForContact(contact: com.example.data.model.DeviceContact) {
        _uiState.value = _uiState.value.copy(contactForMessengerPicker = contact)
    }

    fun closeMessengerPicker() {
        _uiState.value = _uiState.value.copy(contactForMessengerPicker = null)
    }

    fun openShortcutCreatorPicker() {
        _uiState.value = _uiState.value.copy(isShortcutCreatorPickerOpen = true)
    }

    fun closeShortcutCreatorPicker() {
        _uiState.value = _uiState.value.copy(isShortcutCreatorPickerOpen = false)
    }

    fun setPendingShortcutCreatorApp(app: InstalledApp?) {
        _uiState.value = _uiState.value.copy(pendingShortcutCreatorApp = app)
    }

    fun saveImportedShortcutResult(
        context: Context,
        label: String,
        shortcutIntent: Intent,
        iconBitmap: android.graphics.Bitmap?
    ) {
        val sourceApp = _uiState.value.pendingShortcutCreatorApp
        val pkg = sourceApp?.packageName ?: shortcutIntent.`package` ?: shortcutIntent.component?.packageName ?: "custom.shortcut"
        val appName = sourceApp?.label?.substringBefore(" · ") ?: pkg
        _uiState.value = _uiState.value.copy(
            pendingShortcutCreatorApp = null,
            isShortcutCreatorPickerOpen = false
        )
        viewModelScope.launch {
            repository.saveImportedShortcut(pkg, appName, label, shortcutIntent, iconBitmap)
            refreshAndroidSystemData()
            Toast.makeText(context, "Shortcut '$label' guardado", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteCustomShortcut(shortcutId: String) {
        viewModelScope.launch {
            repository.deleteCustomShortcut(shortcutId)
            refreshAndroidSystemData()
        }
    }

    fun onShortcutClick(context: Context, shortcut: com.example.data.model.AppShortcutItem) {
        val launched = com.example.util.AndroidSystemHelper.launchShortcut(context, shortcut)
        if (launched) {
            val shortcutKey = "shortcut:${shortcut.packageName}:${shortcut.id}"
            val contactPhoneKey = com.example.data.model.canonicalPhoneKey(shortcut.phoneNumber)
            if (contactPhoneKey.isNotEmpty()) {
                recordUsage(shortcutKey, "contact:phone:$contactPhoneKey", "app:${shortcut.packageName}")
            } else {
                recordUsage(shortcutKey)
            }
        } else {
            Toast.makeText(context, "No se pudo abrir el acceso directo", Toast.LENGTH_SHORT).show()
        }
    }

    // --- Action Handlers ---

    fun onDashboard1ItemClick(context: Context, item: Dashboard1Item) {
        if (item.isFolder) {
            openFolder(item)
            return
        }

        // If mapped to Android app, launch it!
        if (!item.mappedPackage.isNullOrEmpty()) {
            val launched = launchAndroidApp(context, item.mappedPackage, item.mappedActivity)
            if (launched) {
                recordUsage("app:${item.mappedPackage}")
                return
            }
        }

        // Fallback or normal web url
        if (item.url.isNotBlank() && item.url != "#") {
            val resolvedUrl = com.example.data.model.resolveWebDavUrl(item.url, _uiState.value.webDavConfig.serverUrl)
            openUrl(context, resolvedUrl)
            viewModelScope.launch {
                repository.incrementClickCount(item.url)
                val d2 = repository.loadDashboard2Items()
                _uiState.value = _uiState.value.copy(dashboard2Items = d2)
            }
        }
    }

    fun onDashboard2ItemClick(context: Context, item: Dashboard2Item) {
        // If mapped to Android app, launch it!
        if (!item.mappedPackage.isNullOrEmpty()) {
            val launched = launchAndroidApp(context, item.mappedPackage, item.mappedActivity)
            if (launched) {
                recordUsage("app:${item.mappedPackage}")
                return
            }
        }

        if (item.url.isNotBlank() && item.url != "#") {
            val resolvedUrl = com.example.data.model.resolveWebDavUrl(item.url, _uiState.value.webDavConfig.serverUrl)
            openUrl(context, resolvedUrl)
            viewModelScope.launch {
                repository.incrementClickCount(item.url)
                val d2 = repository.loadDashboard2Items()
                _uiState.value = _uiState.value.copy(dashboard2Items = d2)
            }
        }
    }

    fun performSearch(context: Context) {
        val query = _uiState.value.searchQuery.trim()
        if (query.isEmpty()) return

        // If searching with bang, e.g. "!yt music video"
        val effectiveQuery = if (query.startsWith("!") && query.contains(" ")) {
            query.substringAfter(" ").trim()
        } else {
            query
        }

        val engine = _uiState.value.currentSearchEngine
            ?: SearchEngine("g", "Google", "https://www.google.com/search", "q", false)

        val targetUrl = engine.buildSearchUrl(effectiveQuery)
        openUrl(context, targetUrl)
        clearSearch()
    }

    private fun openUrlInBrowser(context: Context, url: String) {
        try {
            val formattedUrl = if (!url.startsWith("http://") && !url.startsWith("https://")) {
                "https://$url"
            } else {
                url
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(formattedUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir el enlace: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchAndroidApp(context: Context, packageName: String, activityName: String?): Boolean {
        try {
            val pm = context.packageManager
            val launchIntent = if (!activityName.isNullOrEmpty()) {
                Intent().apply {
                    setClassName(packageName, activityName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                pm.getLaunchIntentForPackage(packageName)
            }

            if (launchIntent != null) {
                context.startActivity(launchIntent)
                return true
            }
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir la app: ${e.message}", Toast.LENGTH_SHORT).show()
        }
        return false
    }

    // --- Grid & Logging Operations ---

    fun saveGridConfig(config: com.example.data.model.DashboardGridConfig) {
        repository.saveGridConfig(config)
        _uiState.value = _uiState.value.copy(gridConfig = config)
        com.example.util.AppLogger.logBreadcrumb("Ajustes de Cuadrícula Guardados", "Columnas: ${config.columnsPerRow}, Tamaño: ${config.iconSizeDp}dp")
    }

    fun saveAndroidListConfig(config: com.example.data.model.AndroidListConfig) {
        val clean = config.sanitized()
        repository.saveAndroidListConfig(clean)
        _uiState.value = _uiState.value.copy(androidListConfig = clean)
        com.example.util.AppLogger.logBreadcrumb(
            "Ajustes Tamaño Listado Android Guardados",
            "Icono: ${clean.iconSizeDp}dp, Escala texto: ${clean.textScale}x"
        )
    }

    fun togglePinAndroidItem(item: com.example.data.model.AndroidSearchResult) {
        val updated = when (item) {
            is com.example.data.model.AndroidSearchResult.ContactItem -> {
                val legacyKey = "contact:${item.contact.id}"
                val stableKey = item.usageKey
                val current = repository.getAndroidPinnedKeys().toMutableSet()
                val wasPinned = (stableKey in current) || (legacyKey in current)
                if (wasPinned) {
                    current.remove(stableKey)
                    current.remove(legacyKey)
                    repository.saveAndroidPinnedKeys(current)
                    current
                } else {
                    repository.toggleAndroidPinnedKey(stableKey)
                }
            }
            else -> repository.toggleAndroidPinnedKey(item.usageKey)
        }
        _uiState.value = _uiState.value.copy(androidPinnedKeys = updated)
    }

    fun setLoggingEnabled(context: Context, enabled: Boolean) {
        com.example.util.AppLogger.setLoggingEnabled(context, enabled)
        _uiState.value = _uiState.value.copy(isLoggingEnabled = enabled)
        val msg = if (enabled) "Logs de diagnóstico habilitados" else "Logs de diagnóstico deshabilitados"
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun copyLogsToClipboard(context: Context) {
        val content = com.example.util.AppLogger.getLogFileContent(context)
        if (content.isBlank()) {
            Toast.makeText(context, "No hay registros de diagnóstico disponibles", Toast.LENGTH_SHORT).show()
            return
        }

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        if (clipboard != null) {
            val clip = android.content.ClipData.newPlainText("WDDashboard Logs", content)
            clipboard.setPrimaryClip(clip)
            val sizeKb = com.example.util.AppLogger.getLogFileSizeKb(context)
            Toast.makeText(context, "Logs copiados al portapapeles ($sizeKb KB)", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Error al acceder al portapapeles", Toast.LENGTH_SHORT).show()
        }
    }

    fun clearLogs(context: Context) {
        val success = com.example.util.AppLogger.clearLogs(context)
        if (success) {
            Toast.makeText(context, "Registros de diagnóstico borrados", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "No se pudieron borrar los registros", Toast.LENGTH_SHORT).show()
        }
    }

    // --- JSON Parameter Export & Import ---

    fun exportConfigToJson(context: Context) {
        viewModelScope.launch {
            val jsonStr = repository.exportConfigToJson()
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            if (clipboard != null) {
                val clip = android.content.ClipData.newPlainText("WDDashboard Config JSON", jsonStr)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(context, "Parámetros exportados en JSON y copiados al portapapeles", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Parámetros exportados en JSON", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun importConfigFromJson(context: Context, jsonStr: String, onComplete: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = repository.importConfigFromJson(jsonStr)
            if (result.isSuccess) {
                val msg = result.getOrNull() ?: "Parámetros importados correctamente"
                loadData()
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                onComplete(true, msg)
            } else {
                val errorMsg = result.exceptionOrNull()?.message ?: "JSON no válido o incompatible"
                Toast.makeText(context, errorMsg, Toast.LENGTH_LONG).show()
                onComplete(false, errorMsg)
            }
        }
    }

    // --- WebDAV & Settings Operations ---

    fun saveValidatedWebDavConfig(config: WebDavConfig): Result<WebDavConfig> {
        val result = repository.saveValidatedWebDavConfig(config)
        if (result.isSuccess) {
            _uiState.value = _uiState.value.copy(webDavConfig = result.getOrThrow())
        }
        return result
    }

    fun saveWebDavConfig(config: WebDavConfig) {
        repository.saveWebDavConfig(config)
        _uiState.value = _uiState.value.copy(webDavConfig = config)
    }

    fun testWebDavConnection(candidateConfig: WebDavConfig? = null) {
        val config = candidateConfig ?: _uiState.value.webDavConfig
        val validation = com.example.data.model.validateWebDavConfig(
            serverUrl = config.serverUrl,
            username = config.username,
            password = config.password,
            autoSyncOnStart = config.autoSyncOnStart,
            alwaysSync = config.alwaysSync
        )
        if (validation.isFailure) {
            _uiState.value = _uiState.value.copy(
                isTestingConnection = false,
                testConnectionResult = "✗ Error de validación: ${validation.exceptionOrNull()?.message}"
            )
            return
        }
        val validConfig = validation.getOrThrow()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isTestingConnection = true, testConnectionResult = null)
            val client = com.example.data.remote.WebDavClient()
            val result = client.testConnection(validConfig)
            _uiState.value = _uiState.value.copy(
                isTestingConnection = false,
                testConnectionResult = if (result.isSuccess) {
                    "✓ ${result.getOrNull() ?: "Conexión establecida correctamente"}"
                } else {
                    "✗ Error: ${result.exceptionOrNull()?.message}"
                }
            )
        }
    }

    fun syncFromWebDav() {
        viewModelScope.launch {
            val result = repository.syncAllFromWebDav()
            _uiState.value = _uiState.value.copy(
                syncState = repository.syncState.value,
                syncMessage = repository.syncMessage.value
            )
            if (result.isSuccess) {
                // Reload updated files and synced Android usage/shortcuts into UI
                val d1 = repository.loadDashboard1Items()
                val d2 = repository.loadDashboard2Items()
                val engines = repository.loadSearchEngines()
                val note = repository.loadNoteText()
                val usageMap = repository.getAndroidUsageMap()
                _uiState.value = _uiState.value.copy(
                    dashboard1Items = d1,
                    dashboard2Items = d2,
                    searchEngines = engines,
                    noteContent = note,
                    androidUsageMap = usageMap
                )
                refreshAndroidSystemData()
            }
        }
    }

    fun uploadToWebDav() {
        viewModelScope.launch {
            val result = repository.uploadAllToWebDav()
            _uiState.value = _uiState.value.copy(
                syncState = repository.syncState.value,
                syncMessage = repository.syncMessage.value
            )
        }
    }

    // --- App Mapping (android.txt) ---

    fun assignAppToDashboard1(item: Dashboard1Item, app: InstalledApp) {
        viewModelScope.launch {
            val mappings = repository.loadAndroidMappings().toMutableMap()
            val key = if (item.url.isNotBlank() && item.url != "#") item.url else item.name
            mappings[key] = AndroidAppMapping(
                entryKey = key,
                packageName = app.packageName,
                activityName = app.activityName,
                appName = app.label,
                customIcon = item.img
            )
            repository.saveAndroidMappings(mappings, upload = true)

            // Update item in local state
            val updated = _uiState.value.dashboard1Items.map {
                if (it.id == item.id) {
                    it.copy(
                        mappedPackage = app.packageName,
                        mappedActivity = app.activityName,
                        mappedAppName = app.label
                    )
                } else it
            }
            _uiState.value = _uiState.value.copy(dashboard1Items = updated)
            closeAppPicker()
        }
    }

    fun removeAppMapping(item: Dashboard1Item) {
        viewModelScope.launch {
            val mappings = repository.loadAndroidMappings().toMutableMap()
            val key = if (item.url.isNotBlank() && item.url != "#") item.url else item.name
            mappings.remove(key)
            mappings.remove(item.url)
            mappings.remove(item.name)
            repository.saveAndroidMappings(mappings, upload = true)

            val updated = _uiState.value.dashboard1Items.map {
                if (it.id == item.id) {
                    it.copy(
                        mappedPackage = null,
                        mappedActivity = null,
                        mappedAppName = null
                    )
                } else it
            }
            _uiState.value = _uiState.value.copy(dashboard1Items = updated)
        }
    }

    // --- Editor Operations ---

    fun saveDashboard1Item(item: Dashboard1Item) {
        viewModelScope.launch {
            val current = _uiState.value.dashboard1Items.toMutableList()
            val index = current.indexOfFirst { it.id == item.id }
            if (index != -1) {
                current[index] = item
            } else {
                current.add(item)
            }
            repository.saveDashboard1Items(current, upload = true)
            _uiState.value = _uiState.value.copy(dashboard1Items = current)
        }
    }

    fun deleteDashboard1Item(item: Dashboard1Item) {
        viewModelScope.launch {
            val current = _uiState.value.dashboard1Items.filter { it.id != item.id }
            repository.saveDashboard1Items(current, upload = true)
            _uiState.value = _uiState.value.copy(dashboard1Items = current)
        }
    }

    fun moveDashboard1Item(fromIndex: Int, toIndex: Int) {
        val current = _uiState.value.dashboard1Items.toMutableList()
        if (fromIndex in current.indices && toIndex in current.indices) {
            val moved = current.removeAt(fromIndex)
            current.add(toIndex, moved)
            _uiState.value = _uiState.value.copy(dashboard1Items = current)
            viewModelScope.launch {
                repository.saveDashboard1Items(current, upload = true)
            }
        }
    }

    fun saveDashboard2Item(item: Dashboard2Item) {
        viewModelScope.launch {
            val current = _uiState.value.dashboard2Items.toMutableList()
            val index = current.indexOfFirst { it.id == item.id || it.url == item.url }
            if (index != -1) {
                current[index] = item
            } else {
                current.add(item)
            }
            repository.saveDashboard2Items(current, upload = true)
            _uiState.value = _uiState.value.copy(dashboard2Items = current)
        }
    }

    fun deleteDashboard2Item(item: Dashboard2Item) {
        viewModelScope.launch {
            val current = _uiState.value.dashboard2Items.filter { it.id != item.id && it.url != item.url }
            repository.saveDashboard2Items(current, upload = true)
            _uiState.value = _uiState.value.copy(dashboard2Items = current)
        }
    }

    fun saveSearchEngine(engine: SearchEngine) {
        viewModelScope.launch {
            val current = _uiState.value.searchEngines.toMutableList()
            val index = current.indexOfFirst { it.prefix == engine.prefix }
            if (index != -1) {
                current[index] = engine
            } else {
                current.add(engine)
            }
            repository.saveSearchEngines(current, upload = true)
            _uiState.value = _uiState.value.copy(searchEngines = current)
        }
    }

    fun deleteSearchEngine(prefix: String) {
        viewModelScope.launch {
            val current = _uiState.value.searchEngines.filter { it.prefix != prefix }
            repository.saveSearchEngines(current, upload = true)
            _uiState.value = _uiState.value.copy(searchEngines = current)
        }
    }

    fun saveNote(content: String) {
        viewModelScope.launch {
            repository.saveNoteText(content, uploadToWebDav = true)
            _uiState.value = _uiState.value.copy(noteContent = content)
        }
    }
}
