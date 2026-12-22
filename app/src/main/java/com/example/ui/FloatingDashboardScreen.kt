package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import com.example.data.model.AndroidSearchResult
import com.example.data.model.Dashboard1Item
import com.example.data.model.Dashboard2Item
import com.example.data.model.InstalledMessengerApp
import com.example.data.model.MessagingPlatform
import com.example.data.model.PendingSharePayload
import com.example.data.model.SearchEngine
import com.example.data.model.SyncState
import com.example.ui.components.*

private enum class DockViewMode {
    ICONS_GRID,
    LINKS_FILTER,
    ANDROID_SEARCH
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloatingDashboardScreen(
    viewModel: DashboardViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val filteredResults by viewModel.filteredDashboard2.collectAsState()
    val androidResults by viewModel.androidSearchResults.collectAsState()
    val pinnedAndroidItems by viewModel.pinnedAndroidItems.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val context = LocalContext.current

    // Runtime permission launcher for READ_CONTACTS (used in Android search mode)
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onContactsPermissionChanged(granted)
    }

    // Native Android Shortcut Creator Launcher (imports chat/page shortcuts from Telegram, forks, WhatsApp, etc.)
    @Suppress("DEPRECATION")
    val shortcutCreatorLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val data = result.data!!
            val shortcutIntent: Intent? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java)
            } else {
                data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT)
            }
            val label = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)?.trim().orEmpty()
                .ifBlank { uiState.pendingShortcutCreatorApp?.label ?: "Shortcut" }
            val iconBitmap: android.graphics.Bitmap? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON, android.graphics.Bitmap::class.java)
            } else {
                data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON)
            } ?: run {
                val resParcel = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Intent.ShortcutIconResource::class.java)
                } else {
                    data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE)
                }
                if (resParcel != null) {
                    try {
                        val pkgRes = context.packageManager.getResourcesForApplication(resParcel.packageName)
                        val resId = pkgRes.getIdentifier(resParcel.resourceName, null, null)
                        if (resId != 0) pkgRes.getDrawable(resId, null)?.toBitmap() else null
                    } catch (_: Exception) {
                        null
                    }
                } else null
            }

            if (shortcutIntent != null) {
                viewModel.saveImportedShortcutResult(context, label, shortcutIntent, iconBitmap)
            } else {
                viewModel.setPendingShortcutCreatorApp(null)
            }
        } else {
            viewModel.setPendingShortcutCreatorApp(null)
        }
    }

    // Speech Recognizer Launcher for Voice Search
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.onSearchQueryChanged(spoken)
                if (uiState.isSearchMode && !uiState.isAndroidMode) {
                    viewModel.performSearch(context)
                }
            }
        }
    }

    // Full screen integrated WebView browser if active
    if (uiState.browserUrlToOpen != null) {
        InternalBrowserScreen(
            url = uiState.browserUrlToOpen!!,
            webDavConfig = uiState.webDavConfig,
            onClose = { viewModel.closeInternalBrowser() },
            onOpenInExternal = { extUrl -> viewModel.openExternalBrowser(context, extUrl) }
        )
        return
    }

    // Dual Share Mode overlay when an external app shares a URL (M: Messages vs F: Dashboard Link)
    val pendingShare = uiState.pendingSharePayload
    if (pendingShare != null) {
        PendingShareChooserOverlay(
            payload = pendingShare,
            onShareAsMessage = {
                viewModel.confirmShareAsMessage(context) {
                    (context as? Activity)?.finish()
                }
            },
            onShareAsLink = { title, url, category, pinned ->
                viewModel.confirmShareAsDashboardLink(
                    context = context,
                    title = title,
                    url = url,
                    category = category,
                    pinned = pinned
                ) {
                    (context as? Activity)?.finish()
                }
            },
            onDismiss = {
                viewModel.dismissPendingShare {
                    (context as? Activity)?.finish()
                }
            }
        )
        return
    }

    // Ultra-fast Share Mode UI: minimal transparent pill while saving, no messages timeline opened
    if (uiState.isQuickSharing) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .navigationBarsPadding()
                .padding(bottom = 32.dp)
                .testTag("quick_share_overlay"),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF1E293B).copy(alpha = 0.95f),
                tonalElevation = 8.dp,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Guardando...",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        return
    }

    // Floating Launcher root container with transparent background
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .testTag("floating_dashboard_root")
    ) {
        // Transparent upper space (tapping here dismisses the floating dock)
        Spacer(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    (context as? Activity)?.finish()
                }
        )

        // Floating Launcher Dock Panel (icons, search bar, bottom buttons)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Above Search Bar: Android Search OR Dashboard2 Links OR Dashboard1 Icons Grid
            val dockViewMode = when {
                uiState.isAndroidMode -> DockViewMode.ANDROID_SEARCH
                uiState.searchQuery.isNotBlank() || !uiState.isSearchMode -> DockViewMode.LINKS_FILTER
                else -> DockViewMode.ICONS_GRID
            }

            AnimatedContent(
                targetState = dockViewMode,
                transitionSpec = {
                    fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(200))
                },
                label = "DashboardTransition"
            ) { mode ->
                when (mode) {
                    DockViewMode.ANDROID_SEARCH -> {
                        AndroidSearchResultsCard(
                            results = androidResults,
                            pinnedItems = pinnedAndroidItems,
                            listConfig = uiState.androidListConfig,
                            selectedCategory = uiState.androidFilterCategory,
                            searchQuery = uiState.searchQuery,
                            hasContactsPermission = uiState.hasContactsPermission,
                            installedMessengerApps = uiState.installedMessengerApps,
                            onCategorySelect = { viewModel.selectAndroidFilterCategory(it) },
                            onRequestContactsPermission = {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            onOpenShortcutCreator = { viewModel.openShortcutCreatorPicker() },
                            onTogglePin = { item -> viewModel.togglePinAndroidItem(item) },
                            onAppClick = { app -> viewModel.onAndroidAppClick(context, app) },
                            onContactClick = { contact -> viewModel.onContactClick(context, contact) },
                            onContactDial = { contact -> viewModel.onContactDial(context, contact) },
                            onContactSms = { contact -> viewModel.onContactSms(context, contact) },
                            onContactOpenMessenger = { contact, messenger ->
                                viewModel.openContactInMessenger(context, contact, messenger)
                            },
                            onContactOpenMessengerPicker = { contact ->
                                viewModel.openMessengerPickerForContact(contact)
                            },
                            onShortcutClick = { shortcut -> viewModel.onShortcutClick(context, shortcut) },
                            onDeleteCustomShortcut = { shortcutId ->
                                viewModel.deleteCustomShortcut(shortcutId)
                            }
                        )
                    }
                    DockViewMode.LINKS_FILTER -> {
                        SearchResultsCard(
                            results = filteredResults,
                            categories = categories,
                            selectedCategory = uiState.selectedCategory,
                            searchQuery = uiState.searchQuery,
                            currentEngine = uiState.currentSearchEngine,
                            isSearchMode = uiState.isSearchMode,
                            serverUrl = uiState.webDavConfig.serverUrl,
                            onCategorySelect = { viewModel.selectCategory(it) },
                            onItemClick = { item -> viewModel.onDashboard2ItemClick(context, item) },
                            onSearchWithEngine = { viewModel.performSearch(context) }
                        )
                    }
                    DockViewMode.ICONS_GRID -> {
                        DashboardIconGridCard(
                            items = uiState.dashboard1Items,
                            gridConfig = uiState.gridConfig,
                            serverUrl = uiState.webDavConfig.serverUrl,
                            onItemClick = { item -> viewModel.onDashboard1ItemClick(context, item) },
                            onItemLongClick = { item -> viewModel.openAppPickerFor(item) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // The Bottom Search Bar (Pill Shape with App Logo, Mic & 3-dots)
            SearchBarPill(
                query = uiState.searchQuery,
                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                onClear = { viewModel.clearSearch() },
                onSearch = {
                    if (uiState.isAndroidMode) {
                        val first = androidResults.firstOrNull()
                        when (first) {
                            is AndroidSearchResult.AppItem -> viewModel.onAndroidAppClick(context, first.app)
                            is AndroidSearchResult.ContactItem -> viewModel.onContactClick(context, first.contact)
                            is AndroidSearchResult.ShortcutItem -> viewModel.onShortcutClick(context, first.shortcut)
                            null -> Unit
                        }
                    } else {
                        viewModel.performSearch(context)
                    }
                },
                isSearchMode = uiState.isSearchMode,
                isAndroidMode = uiState.isAndroidMode,
                currentEngine = uiState.currentSearchEngine,
                onEngineIconClick = {
                    if (uiState.isAndroidMode) {
                        viewModel.toggleAndroidMode()
                    } else {
                        viewModel.toggleEngineSelector()
                    }
                },
                onVoiceClick = {
                    try {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla para buscar...")
                        }
                        speechLauncher.launch(intent)
                    } catch (e: Exception) {
                        // Voice search not available
                    }
                },
                onSettingsClick = { viewModel.openSettings() }
            )

            // Engine Selector Dropdown if open
            if (uiState.isEngineSelectorOpen && !uiState.isAndroidMode) {
                Spacer(modifier = Modifier.height(6.dp))
                SearchEngineSelectorCard(
                    engines = uiState.searchEngines,
                    selectedEngine = uiState.currentSearchEngine,
                    onSelect = { viewModel.selectSearchEngine(it) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Bottom Actions Toolbar Row (F/B, +, N, M, E, Sync Dot, Android)
            BottomActionBar(
                isSearchMode = uiState.isSearchMode,
                isAndroidMode = uiState.isAndroidMode,
                syncState = uiState.syncState,
                isWebDavConfigured = uiState.webDavConfig.isConfigured,
                onToggleSearchMode = { viewModel.toggleSearchMode() },
                onOpenAddLink = { viewModel.openAddLink() },
                onOpenNotes = { viewModel.openNotes() },
                onOpenMessages = { viewModel.openMessages() },
                onOpenEditor = { viewModel.openEditor() },
                onToggleAndroidMode = {
                    val turningOn = !uiState.isAndroidMode
                    viewModel.toggleAndroidMode()
                    if (turningOn && !uiState.hasContactsPermission) {
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                },
                onQuickSync = { viewModel.syncFromWebDav() }
            )
        }
    }

    // --- Modal Dialogs ---

    // 1. Settings Dialog (WebDAV configuration)
    if (uiState.isSettingsOpen) {
        SettingsDialog(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { viewModel.closeSettings() }
        )
    }

    // 2. Folder Dialog (shows contents of category)
    if (uiState.activeFolder != null) {
        FolderDialog(
            folderItem = uiState.activeFolder!!,
            allLinks = uiState.dashboard2Items,
            serverUrl = uiState.webDavConfig.serverUrl,
            onLinkClick = { item -> viewModel.onDashboard2ItemClick(context, item) },
            onDismiss = { viewModel.closeFolder() }
        )
    }

    // 3. App Picker Dialog (maps installed Android app to dashboard icon)
    if (uiState.isAppPickerOpen && uiState.itemForAppPicker != null) {
        AppPickerDialog(
            item = uiState.itemForAppPicker!!,
            installedApps = uiState.installedApps,
            onAppSelected = { app -> viewModel.assignAppToDashboard1(uiState.itemForAppPicker!!, app) },
            onRemoveMapping = { viewModel.removeAppMapping(uiState.itemForAppPicker!!) },
            onDismiss = { viewModel.closeAppPicker() }
        )
    }

    // 4. Dashboard Editor Dialog
    if (uiState.isEditorOpen) {
        DashboardEditorDialog(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { viewModel.closeEditor() }
        )
    }

    // 5. Notes Dialog
    if (uiState.isNotesOpen) {
        NotesDialog(
            initialContent = uiState.noteContent,
            onSave = { viewModel.saveNote(it) },
            onDismiss = { viewModel.closeNotes() }
        )
    }

    // 6. Messages Dialog
    if (uiState.isMessagesOpen) {
        MessagesDialog(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { viewModel.closeMessages() }
        )
    }

    // 7. Add Link Dialog
    if (uiState.isAddLinkOpen) {
        AddLinkDialog(
            onAdd = { newLink ->
                viewModel.saveDashboard2Item(newLink)
                viewModel.closeAddLink()
            },
            onDismiss = { viewModel.closeAddLink() }
        )
    }

    // 8. Contact Messenger Chooser (Telegram, Telegram Forks, WhatsApp, Signal, Dial, SMS)
    if (uiState.contactForMessengerPicker != null) {
        ContactMessengerChooserDialog(
            contact = uiState.contactForMessengerPicker!!,
            messengerApps = uiState.installedMessengerApps,
            onSelectMessenger = { messenger ->
                viewModel.openContactInMessenger(context, uiState.contactForMessengerPicker!!, messenger)
            },
            onDial = {
                viewModel.onContactDial(context, uiState.contactForMessengerPicker!!)
                viewModel.closeMessengerPicker()
            },
            onSms = {
                viewModel.onContactSms(context, uiState.contactForMessengerPicker!!)
                viewModel.closeMessengerPicker()
            },
            onDismiss = { viewModel.closeMessengerPicker() }
        )
    }

    // 9. Native Shortcut Creator Picker (Import chat/page shortcuts from Telegram, forks, WhatsApp, etc.)
    if (uiState.isShortcutCreatorPickerOpen) {
        ShortcutCreatorPickerDialog(
            creatorApps = uiState.shortcutCreatorApps,
            onSelectCreator = { creatorApp ->
                viewModel.setPendingShortcutCreatorApp(creatorApp)
                try {
                    val intent = Intent(Intent.ACTION_CREATE_SHORTCUT).apply {
                        setClassName(creatorApp.packageName, creatorApp.activityName)
                    }
                    shortcutCreatorLauncher.launch(intent)
                } catch (e: Exception) {
                    viewModel.setPendingShortcutCreatorApp(null)
                    android.widget.Toast.makeText(
                        context,
                        "No se pudo abrir creador de shortcuts: ${e.message}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { viewModel.closeShortcutCreatorPicker() }
        )
    }
}

// --- SUB-COMPONENTS ---

@Composable
fun DashboardIconGridCard(
    items: List<Dashboard1Item>,
    gridConfig: com.example.data.model.DashboardGridConfig = com.example.data.model.DashboardGridConfig(),
    serverUrl: String = "",
    onItemClick: (Dashboard1Item) -> Unit,
    onItemLongClick: (Dashboard1Item) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_icons_card"),
        shape = RoundedCornerShape(26.dp),
        color = Color(0xFF1E293B).copy(alpha = 0.85f),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 14.dp)
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridConfig.columnsPerRow),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 310.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    DashboardCircularIcon(
                        item = item,
                        iconSizeDp = gridConfig.iconSizeDp,
                        serverUrl = serverUrl,
                        onClick = { onItemClick(item) },
                        onLongClick = { onItemLongClick(item) }
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DashboardCircularIcon(
    item: Dashboard1Item,
    iconSizeDp: Int = 64,
    serverUrl: String = "",
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current

    val appIcon = remember(item.mappedPackage) {
        if (!item.mappedPackage.isNullOrEmpty()) {
            try {
                context.packageManager.getApplicationIcon(item.mappedPackage).toBitmap()
            } catch (e: Exception) {
                null
            }
        } else null
    }

    val imageModel = remember(item.img, serverUrl) {
        com.example.data.model.resolveImageModel(context, item.img, serverUrl)
    }

    val boxSize = iconSizeDp.dp
    val innerImgSize = (iconSizeDp * 0.62f).dp

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 4.dp)
            .testTag("dashboard_icon_${item.name.replace(" ", "_")}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(boxSize)
                .shadow(4.dp, CircleShape)
                .background(Color(0xFF222834), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            when {
                // If mapped to an installed Android app
                appIcon != null -> {
                    Image(
                        bitmap = appIcon.asImageBitmap(),
                        contentDescription = item.mappedAppName ?: item.name,
                        modifier = Modifier
                            .size(innerImgSize)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
                // If it's a folder
                item.isFolder -> {
                    if (item.img.isNotBlank()) {
                        AsyncImage(
                            model = imageModel,
                            contentDescription = item.name,
                            modifier = Modifier
                                .size(innerImgSize)
                                .clip(RoundedCornerShape(6.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = item.name,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(innerImgSize)
                        )
                    }
                }
                // Standard URL / Image
                item.img.isNotBlank() -> {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = item.name,
                        modifier = Modifier
                            .size(innerImgSize)
                            .clip(RoundedCornerShape(6.dp))
                    )
                }
                else -> {
                    Text(
                        text = item.name.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (iconSizeDp * 0.35f).sp
                    )
                }
            }

            // Bottom-right mini Android icon with green background for local apps
            if (appIcon != null || !item.mappedPackage.isNullOrEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size((iconSizeDp * 0.32f).coerceIn(16f, 22f).dp)
                        .clip(CircleShape)
                        .background(Color(0xFF16A34A))
                        .padding(2.dp)
                        .testTag("android_app_badge_${item.name.replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Android,
                        contentDescription = "App local Android",
                        tint = Color.White,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = item.mappedAppName ?: item.name,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            fontSize = 11.sp
        )
    }
}

@Composable
fun SearchBarPill(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
    isSearchMode: Boolean,
    isAndroidMode: Boolean = false,
    currentEngine: SearchEngine?,
    onEngineIconClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .shadow(6.dp, RoundedCornerShape(29.dp))
            .testTag("search_bar_pill"),
        shape = RoundedCornerShape(29.dp),
        color = Color(0xFF263238),
        tonalElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Application Icon
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { onEngineIconClick() }
                    .testTag("app_logo_search_btn"),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.wddashboard_icon),
                    contentDescription = "Icono de la aplicación WDDashboard",
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Mode / Engine badge (AND green when Android mode is active, else !prefix engine badge)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isAndroidMode) Color(0xFF16A34A) else Color(0xFF374151))
                    .clickable { onEngineIconClick() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("engine_badge_btn"),
                contentAlignment = Alignment.Center
            ) {
                if (isAndroidMode) {
                    Icon(
                        imageVector = Icons.Default.Android,
                        contentDescription = "Modo Android activo",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Text(
                        text = "!${currentEngine?.prefix ?: "g"}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF38BDF8)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Search Text Field
            TextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("search_text_field"),
                placeholder = {
                    Text(
                        text = when {
                            isAndroidMode -> "Filtrar apps, contactos, shortcuts..."
                            isSearchMode -> "Buscar con ${currentEngine?.name ?: "Google"}..."
                            else -> "Filtrar enlaces..."
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (isSearchMode && !isAndroidMode) ImeAction.Search else ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onSearch = { onSearch() },
                    onDone = { onSearch() }
                )
            )

            // Clear 'X' icon if text is not empty
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Limpiar",
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Microphone icon
            IconButton(
                onClick = onVoiceClick,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("mic_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Búsqueda por voz",
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(22.dp)
                )
            }

            // 3 vertical dots icon (Settings/Ajustes) as requested by user
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("settings_overflow_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Ajustes WebDAV",
                    tint = Color(0xFFE2E8F0),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun SearchEngineSelectorCard(
    engines: List<SearchEngine>,
    selectedEngine: SearchEngine?,
    onSelect: (SearchEngine) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("engine_selector_card"),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF1E293B),
        tonalElevation = 8.dp
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = "Buscador predeterminado (o escribe !prefijo):",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
                modifier = Modifier.padding(bottom = 6.dp)
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(engines) { engine ->
                    val isSelected = selectedEngine?.prefix == engine.prefix
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelect(engine) },
                        label = { Text("!${engine.prefix} ${engine.name}") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun BottomActionBar(
    isSearchMode: Boolean,
    isAndroidMode: Boolean,
    syncState: SyncState,
    isWebDavConfigured: Boolean,
    onToggleSearchMode: () -> Unit,
    onOpenAddLink: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenEditor: () -> Unit,
    onToggleAndroidMode: () -> Unit,
    onQuickSync: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Toggle Search/Filter mode (F / B)
        QuickActionButton(
            text = if (isSearchMode) "F" else "B",
            tooltip = if (isSearchMode) "Modo Filtro" else "Modo Búsqueda",
            onClick = onToggleSearchMode,
            tag = "toggle_mode_btn"
        )

        // Add link button (+)
        QuickActionButton(
            text = "+",
            tooltip = "Añadir enlace",
            onClick = onOpenAddLink,
            tag = "add_link_btn"
        )

        // Notes button (N)
        QuickActionButton(
            text = "N",
            tooltip = "Notas",
            onClick = onOpenNotes,
            tag = "notes_btn"
        )

        // Messages button (M)
        QuickActionButton(
            text = "M",
            tooltip = "Mensajes",
            onClick = onOpenMessages,
            tag = "messages_btn"
        )

        // Edit Dashboard button (E)
        QuickActionButton(
            text = "E",
            tooltip = "Editar Dashboard",
            onClick = onOpenEditor,
            tag = "editor_btn"
        )

        // Quick Sync dot button
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(0xFF1E293B).copy(alpha = 0.8f))
                .clickable { onQuickSync() }
                .testTag("footer_sync_btn"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(
                        when (syncState) {
                            SyncState.SUCCESS -> Color(0xFF22C55E)
                            SyncState.SYNCING -> Color(0xFFEAB308)
                            SyncState.ERROR -> Color(0xFFEF4444)
                            else -> if (isWebDavConfigured) Color(0xFF22C55E) else Color(0xFF64748B)
                        }
                    )
            )
        }

        // Android Search Mode button (Apps, Contacts, Shortcuts)
        IconButton(
            onClick = onToggleAndroidMode,
            modifier = Modifier
                .size(38.dp)
                .background(
                    color = if (isAndroidMode) Color(0xFF16A34A) else Color(0xFF1E293B).copy(alpha = 0.85f),
                    shape = CircleShape
                )
                .testTag("footer_android_mode_btn")
        ) {
            Icon(
                imageVector = Icons.Default.Android,
                contentDescription = "Buscar apps, contactos y shortcuts Android",
                tint = if (isAndroidMode) Color.White else Color(0xFF22C55E),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun QuickActionButton(
    text: String,
    tooltip: String,
    onClick: () -> Unit,
    tag: String
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(Color(0xFF1E293B).copy(alpha = 0.9f))
            .clickable { onClick() }
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = Color(0xFFE2E8F0),
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
    }
}

@Composable
fun SearchResultsCard(
    results: List<Dashboard2Item>,
    categories: List<String>,
    selectedCategory: String,
    searchQuery: String,
    currentEngine: SearchEngine?,
    isSearchMode: Boolean,
    serverUrl: String = "",
    onCategorySelect: (String) -> Unit,
    onItemClick: (Dashboard2Item) -> Unit,
    onSearchWithEngine: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .testTag("search_results_card"),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF1E293B).copy(alpha = 0.95f),
        tonalElevation = 8.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            // Category horizontal tabs
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(categories) { cat ->
                    val isSelected = cat == selectedCategory
                    FilterChip(
                        selected = isSelected,
                        onClick = { onCategorySelect(cat) },
                        label = {
                            Text(
                                text = if (cat == "all") "TODOS" else cat.uppercase(),
                                fontSize = 11.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // If user typed a search and search engine is ready: show search prompt item
            if (searchQuery.isNotBlank() && isSearchMode) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSearchWithEngine() }
                        .padding(bottom = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Buscar '$searchQuery' en ${currentEngine?.name ?: "Internet"}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Results list from dashboard2.txt
            if (results.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No se encontraron enlaces para '$searchQuery'",
                        color = Color(0xFF94A3B8),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(results, key = { it.id }) { item ->
                        SearchResultRow(item = item, serverUrl = serverUrl, onClick = { onItemClick(item) })
                    }
                }
            }
        }
    }
}

@Composable
fun SearchResultRow(
    item: Dashboard2Item,
    serverUrl: String = "",
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val pm = remember { context.packageManager }

    val appIcon = remember(item.mappedPackage) {
        if (!item.mappedPackage.isNullOrEmpty()) {
            try {
                pm.getApplicationIcon(item.mappedPackage).toBitmap()
            } catch (e: Exception) {
                null
            }
        } else null
    }

    val imageModel = remember(item.img, item.url, serverUrl) {
        com.example.data.model.resolveFaviconOrImageModel(context, item.img, item.url, serverUrl)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("result_row_${item.text.replace(" ", "_")}"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2A3648).copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.pinned) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "Fijado",
                    tint = Color(0xFFFFB300),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1E2430)),
                contentAlignment = Alignment.Center
            ) {
                when {
                    appIcon != null -> {
                        Image(
                            bitmap = appIcon.asImageBitmap(),
                            contentDescription = item.mappedAppName ?: item.text,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    imageModel.toString().isNotBlank() -> {
                        AsyncImage(
                            model = imageModel,
                            contentDescription = item.text,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Mini green indicator badge for local Android apps
                if (appIcon != null || !item.mappedPackage.isNullOrEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF16A34A))
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
                if (item.mappedAppName != null) {
                    Text(
                        text = "📱 ${item.mappedAppName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF38BDF8)
                    )
                }
            }

            if (item.category.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFF374151)
                ) {
                    Text(
                        text = item.category.split(" ").firstOrNull() ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
fun AndroidSearchResultsCard(
    results: List<AndroidSearchResult>,
    pinnedItems: List<AndroidSearchResult> = emptyList(),
    listConfig: com.example.data.model.AndroidListConfig = com.example.data.model.AndroidListConfig(),
    selectedCategory: String,
    searchQuery: String,
    hasContactsPermission: Boolean,
    installedMessengerApps: List<InstalledMessengerApp>,
    onCategorySelect: (String) -> Unit,
    onRequestContactsPermission: () -> Unit,
    onOpenShortcutCreator: () -> Unit,
    onTogglePin: (AndroidSearchResult) -> Unit = {},
    onAppClick: (com.example.data.model.InstalledApp) -> Unit,
    onContactClick: (com.example.data.model.DeviceContact) -> Unit,
    onContactDial: (com.example.data.model.DeviceContact) -> Unit,
    onContactSms: (com.example.data.model.DeviceContact) -> Unit,
    onContactOpenMessenger: (com.example.data.model.DeviceContact, InstalledMessengerApp) -> Unit,
    onContactOpenMessengerPicker: (com.example.data.model.DeviceContact) -> Unit,
    onShortcutClick: (com.example.data.model.AppShortcutItem) -> Unit,
    onDeleteCustomShortcut: (String) -> Unit
) {
    val androidCategories = remember {
        listOf(
            "all" to "TODOS",
            "apps" to "APPS",
            "contacts" to "CONTACTOS",
            "shortcuts" to "SHORTCUTS"
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 430.dp)
            .testTag("android_search_results_card"),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF1E293B).copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(androidCategories) { (key, label) ->
                    val isSelected = key == selectedCategory
                    FilterChip(
                        selected = isSelected,
                        onClick = { onCategorySelect(key) },
                        label = { Text(text = label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF16A34A),
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("android_tab_$key")
                    )
                }

                item {
                    AssistChip(
                        onClick = onOpenShortcutCreator,
                        label = { Text("+ Shortcut", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.AddLink,
                                contentDescription = "Importar shortcut",
                                modifier = Modifier.size(14.dp),
                                tint = Color(0xFF38BDF8)
                            )
                        },
                        modifier = Modifier.testTag("import_shortcut_btn")
                    )
                }
            }

            if (!hasContactsPermission && (selectedCategory == "all" || selectedCategory == "contacts" || selectedCategory == "shortcuts")) {
                Spacer(modifier = Modifier.height(6.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F3D2E)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Contacts,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Activa contactos para Telegram, WhatsApp y agenda",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        FilledTonalButton(
                            onClick = onRequestContactsPermission,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("grant_contacts_inline_btn")
                        ) {
                            Text("Permitir", fontSize = 11.sp)
                        }
                    }
                }
            }

            if (pinnedItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF3B2F1E).copy(alpha = 0.65f)
                    ),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("android_pinned_quick_access")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Fijados · Acceso rápido (${pinnedItems.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFFDE68A),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(
                                items = pinnedItems,
                                key = { "pinned_${it::class.simpleName}_${it.usageKey}_${if (it is AndroidSearchResult.ContactItem) it.contact.id else ""}" }
                            ) { pinnedItem ->
                                PinnedQuickAccessTile(
                                    item = pinnedItem,
                                    onClick = {
                                        when (pinnedItem) {
                                            is AndroidSearchResult.AppItem -> onAppClick(pinnedItem.app)
                                            is AndroidSearchResult.ContactItem -> onContactClick(pinnedItem.contact)
                                            is AndroidSearchResult.ShortcutItem -> onShortcutClick(pinnedItem.shortcut)
                                        }
                                    },
                                    onUnpin = { onTogglePin(pinnedItem) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (results.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (searchQuery.isBlank()) "Sin elementos disponibles" else "Sin resultados Android para '$searchQuery'",
                        color = Color(0xFF94A3B8),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(
                        items = results,
                        key = { "${it::class.simpleName}:${it.usageKey}:${if (it is AndroidSearchResult.ContactItem) it.contact.id else it.sortLabel}" }
                    ) { item ->
                        when (item) {
                            is AndroidSearchResult.AppItem -> {
                                AndroidAppResultRow(
                                    item = item,
                                    listConfig = listConfig,
                                    onClick = { onAppClick(item.app) },
                                    onTogglePin = { onTogglePin(item) }
                                )
                            }
                            is AndroidSearchResult.ContactItem -> {
                                AndroidContactResultRow(
                                    item = item,
                                    listConfig = listConfig,
                                    messengerApps = installedMessengerApps,
                                    onClick = { onContactClick(item.contact) },
                                    onDial = { onContactDial(item.contact) },
                                    onSms = { onContactSms(item.contact) },
                                    onOpenMessenger = { messenger ->
                                        onContactOpenMessenger(item.contact, messenger)
                                    },
                                    onOpenMessengerPicker = {
                                        onContactOpenMessengerPicker(item.contact)
                                    },
                                    onTogglePin = { onTogglePin(item) }
                                )
                            }
                            is AndroidSearchResult.ShortcutItem -> {
                                AndroidShortcutResultRow(
                                    item = item,
                                    listConfig = listConfig,
                                    onClick = { onShortcutClick(item.shortcut) },
                                    onTogglePin = { onTogglePin(item) },
                                    onDelete = if (item.shortcut.isImportedShortcut) {
                                        { onDeleteCustomShortcut(item.shortcut.id) }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinnedQuickAccessTile(
    item: AndroidSearchResult,
    onClick: () -> Unit,
    onUnpin: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .width(86.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .testTag("pinned_tile_${item.usageKey}"),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF1E293B).copy(alpha = 0.92f),
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f))
    ) {
        Box(modifier = Modifier.padding(6.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0F172A)),
                    contentAlignment = Alignment.Center
                ) {
                    when (item) {
                        is AndroidSearchResult.AppItem -> {
                            val bmp = remember(item.app.packageName) {
                                com.example.util.AndroidSystemHelper.getCachedAppBitmap(context, item.app.packageName)
                            }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = item.app.label,
                                    modifier = Modifier.size(36.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Android,
                                    contentDescription = item.app.label,
                                    tint = Color(0xFF22C55E),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        is AndroidSearchResult.ContactItem -> {
                            if (!item.contact.photoUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = item.contact.photoUri,
                                    contentDescription = item.contact.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                )
                            } else {
                                Text(
                                    text = item.contact.name.take(1).uppercase(),
                                    color = Color(0xFF38BDF8),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp
                                )
                            }
                        }
                        is AndroidSearchResult.ShortcutItem -> {
                            val bmp by produceState<android.graphics.Bitmap?>(
                                initialValue = com.example.util.AndroidSystemHelper.getCachedAppBitmap(context, item.shortcut.packageName),
                                key1 = item.shortcut.packageName,
                                key2 = item.shortcut.id
                            ) {
                                val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.example.util.AndroidSystemHelper.loadShortcutBitmap(context, item.shortcut)
                                }
                                if (loaded != null) value = loaded
                            }
                            if (!item.shortcut.contactPhotoUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = item.shortcut.contactPhotoUri,
                                    contentDescription = item.shortcut.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                )
                            } else if (bmp != null) {
                                Image(
                                    bitmap = bmp!!.asImageBitmap(),
                                    contentDescription = item.shortcut.label,
                                    modifier = Modifier.size(34.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = item.shortcut.label,
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.sortLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0F172A).copy(alpha = 0.85f))
                    .clickable { onUnpin() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Quitar de fijados",
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
private fun AndroidAppResultRow(
    item: AndroidSearchResult.AppItem,
    listConfig: com.example.data.model.AndroidListConfig,
    onClick: () -> Unit,
    onTogglePin: () -> Unit
) {
    val context = LocalContext.current
    val appIcon = remember(item.app.packageName) {
        com.example.util.AndroidSystemHelper.getCachedAppBitmap(context, item.app.packageName)
    }
    val iconDp = listConfig.iconSizeDp.dp
    val innerIconDp = (listConfig.iconSizeDp * 0.82f).dp
    val titleSp = (14f * listConfig.textScale).coerceIn(13f, 32f).sp
    val subtitleSp = (11f * listConfig.textScale).coerceIn(10f, 22f).sp

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("android_app_row_${item.app.packageName}"),
        shape = RoundedCornerShape(12.dp),
        border = if (item.isPinned) BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.75f)) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (item.isPinned) {
                Color(0xFF3B2F1E).copy(alpha = 0.72f)
            } else {
                Color(0xFF2A3648).copy(alpha = 0.6f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(iconDp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1E2430)),
                contentAlignment = Alignment.Center
            ) {
                if (appIcon != null) {
                    Image(
                        bitmap = appIcon.asImageBitmap(),
                        contentDescription = item.app.label,
                        modifier = Modifier.size(innerIconDp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Android,
                        contentDescription = null,
                        tint = Color(0xFF22C55E),
                        modifier = Modifier.size(innerIconDp * 0.75f)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.app.label,
                    fontSize = titleSp,
                    lineHeight = (titleSp.value * 1.15f).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (item.isPinned) "Aplicación · Fijada" else "Aplicación",
                    fontSize = subtitleSp,
                    lineHeight = (subtitleSp.value * 1.2f).sp,
                    color = if (item.isPinned) Color(0xFFFBBF24) else Color(0xFF94A3B8)
                )
            }
            UsageCountBadge(usageCount = item.usageCount)
            IconButton(
                onClick = onTogglePin,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("pin_app_${item.app.packageName}")
            ) {
                Icon(
                    imageVector = if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (item.isPinned) "Desfijar ${item.app.label}" else "Fijar ${item.app.label}",
                    tint = if (item.isPinned) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun AndroidContactResultRow(
    item: AndroidSearchResult.ContactItem,
    listConfig: com.example.data.model.AndroidListConfig,
    messengerApps: List<InstalledMessengerApp>,
    onClick: () -> Unit,
    onDial: () -> Unit,
    onSms: () -> Unit,
    onOpenMessenger: (InstalledMessengerApp) -> Unit,
    onOpenMessengerPicker: () -> Unit,
    onTogglePin: () -> Unit
) {
    val context = LocalContext.current
    val contact = item.contact
    val waApps = remember(messengerApps) { messengerApps.filter { it.platform == MessagingPlatform.WHATSAPP } }
    val tgApps = remember(messengerApps) { messengerApps.filter { it.platform == MessagingPlatform.TELEGRAM } }
    val hasPhoneOrProfiles = !contact.phoneNumber.isNullOrBlank() || contact.appProfiles.isNotEmpty()
    val hasWaProfile = contact.appProfiles.any { it.platform == MessagingPlatform.WHATSAPP }
    val hasTgProfile = contact.appProfiles.any { it.platform == MessagingPlatform.TELEGRAM }

    val iconDp = listConfig.iconSizeDp.dp
    val titleSp = (14f * listConfig.textScale).coerceIn(13f, 32f).sp
    val subtitleSp = (11f * listConfig.textScale).coerceIn(10f, 22f).sp
    val avatarInitialSp = (listConfig.iconSizeDp * 0.42f).coerceIn(14f, 44f).sp

    val showTg = tgApps.isNotEmpty() && (!contact.phoneNumber.isNullOrBlank() || hasTgProfile)
    val showWa = waApps.isNotEmpty() && (!contact.phoneNumber.isNullOrBlank() || hasWaProfile)
    val showDial = !contact.phoneNumber.isNullOrBlank()
    val showSms = showDial && (messengerApps.isEmpty() || !hasPhoneOrProfiles)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("android_contact_row_${contact.id}"),
        shape = RoundedCornerShape(12.dp),
        border = if (item.isPinned) BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.75f)) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (item.isPinned) {
                Color(0xFF3B2F1E).copy(alpha = 0.72f)
            } else {
                Color(0xFF2A3648).copy(alpha = 0.6f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(iconDp)
                        .clip(CircleShape)
                        .background(Color(0xFF0EA5E9).copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!contact.photoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = contact.photoUri,
                            contentDescription = contact.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = contact.name.take(1).uppercase(),
                            color = Color(0xFF38BDF8),
                            fontWeight = FontWeight.Bold,
                            fontSize = avatarInitialSp
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.name,
                        fontSize = titleSp,
                        lineHeight = (titleSp.value * 1.15f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(contact.phoneNumber?.takeIf { it.isNotBlank() } ?: "Contacto")
                            if (item.isPinned) append(" · Fijado")
                        },
                        fontSize = subtitleSp,
                        lineHeight = (subtitleSp.value * 1.2f).sp,
                        color = if (item.isPinned) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                UsageCountBadge(usageCount = item.usageCount)
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("pin_contact_${contact.id}")
                ) {
                    Icon(
                        imageVector = if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (item.isPinned) "Desfijar ${contact.name}" else "Fijar ${contact.name}",
                        tint = if (item.isPinned) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (showTg || showWa || showDial || showSms) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = iconDp + 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showTg) {
                        val primaryTg = tgApps.first()
                        val tgIcon = remember(primaryTg.packageName) {
                            com.example.util.AndroidSystemHelper.getCachedAppBitmap(context, primaryTg.packageName)
                        }
                        IconButton(
                            onClick = {
                                if (tgApps.size == 1) onOpenMessenger(primaryTg) else onOpenMessengerPicker()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("contact_telegram_${contact.id}")
                        ) {
                            if (tgIcon != null) {
                                Image(
                                    bitmap = tgIcon.asImageBitmap(),
                                    contentDescription = "Abrir en Telegram o forks",
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Abrir en Telegram",
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    if (showWa) {
                        val primaryWa = waApps.first()
                        val waIcon = remember(primaryWa.packageName) {
                            com.example.util.AndroidSystemHelper.getCachedAppBitmap(context, primaryWa.packageName)
                        }
                        IconButton(
                            onClick = {
                                if (waApps.size == 1) onOpenMessenger(primaryWa) else onOpenMessengerPicker()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("contact_whatsapp_${contact.id}")
                        ) {
                            if (waIcon != null) {
                                Image(
                                    bitmap = waIcon.asImageBitmap(),
                                    contentDescription = "Abrir en WhatsApp",
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Chat,
                                    contentDescription = "Abrir en WhatsApp",
                                    tint = Color(0xFF22C55E),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    if (showDial) {
                        IconButton(
                            onClick = onDial,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("contact_dial_${contact.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Llamar a ${contact.name}",
                                tint = Color(0xFF22C55E),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    if (showSms) {
                        IconButton(
                            onClick = onSms,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("contact_sms_${contact.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sms,
                                contentDescription = "Enviar SMS a ${contact.name}",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidShortcutResultRow(
    item: AndroidSearchResult.ShortcutItem,
    listConfig: com.example.data.model.AndroidListConfig,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val shortcut = item.shortcut
    val shortcutBitmap by produceState<android.graphics.Bitmap?>(
        initialValue = com.example.util.AndroidSystemHelper.getCachedAppBitmap(context, shortcut.packageName),
        key1 = shortcut.packageName,
        key2 = shortcut.id
    ) {
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.example.util.AndroidSystemHelper.loadShortcutBitmap(context, shortcut)
        }
        if (loaded != null) value = loaded
    }

    val iconDp = listConfig.iconSizeDp.dp
    val innerIconDp = (listConfig.iconSizeDp * 0.78f).dp
    val badgeDp = (listConfig.iconSizeDp * 0.36f).coerceIn(14f, 28f).dp
    val titleSp = (14f * listConfig.textScale).coerceIn(13f, 32f).sp
    val subtitleSp = (11f * listConfig.textScale).coerceIn(10f, 22f).sp

    val baseSubtitleText = when {
        shortcut.messagingPlatform == MessagingPlatform.WHATSAPP -> "Chat ${shortcut.appName}"
        shortcut.messagingPlatform == MessagingPlatform.TELEGRAM -> "Chat ${shortcut.appName}"
        shortcut.messagingPlatform == MessagingPlatform.SIGNAL -> "Chat ${shortcut.appName}"
        shortcut.isImportedShortcut -> "Shortcut · ${shortcut.appName}"
        else -> "Shortcut · ${shortcut.appName}"
    }
    val subtitleText = if (item.isPinned) "$baseSubtitleText · Fijado" else baseSubtitleText
    val subtitleColor = when {
        shortcut.messagingPlatform == MessagingPlatform.WHATSAPP -> Color(0xFF4ADE80)
        shortcut.messagingPlatform == MessagingPlatform.TELEGRAM -> Color(0xFF38BDF8)
        shortcut.messagingPlatform == MessagingPlatform.SIGNAL -> Color(0xFF818CF8)
        shortcut.isImportedShortcut -> Color(0xFFC084FC)
        else -> Color(0xFFFBBF24)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("android_shortcut_row_${shortcut.packageName}_${shortcut.id}"),
        shape = RoundedCornerShape(12.dp),
        border = if (item.isPinned) BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.75f)) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (item.isPinned) {
                Color(0xFF3B2F1E).copy(alpha = 0.72f)
            } else {
                Color(0xFF2A3648).copy(alpha = 0.6f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(iconDp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1E2430)),
                contentAlignment = Alignment.Center
            ) {
                if (!shortcut.contactPhotoUri.isNullOrBlank()) {
                    AsyncImage(
                        model = shortcut.contactPhotoUri,
                        contentDescription = shortcut.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                    if (shortcutBitmap != null) {
                        Image(
                            bitmap = shortcutBitmap!!.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(badgeDp)
                                .clip(CircleShape)
                        )
                    }
                } else if (shortcutBitmap != null) {
                    Image(
                        bitmap = shortcutBitmap!!.asImageBitmap(),
                        contentDescription = shortcut.label,
                        modifier = Modifier.size(innerIconDp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = subtitleColor,
                        modifier = Modifier.size(innerIconDp * 0.75f)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = shortcut.label,
                    fontSize = titleSp,
                    lineHeight = (titleSp.value * 1.15f).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleText,
                    fontSize = subtitleSp,
                    lineHeight = (subtitleSp.value * 1.2f).sp,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            UsageCountBadge(usageCount = item.usageCount)
            IconButton(
                onClick = onTogglePin,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("pin_shortcut_${shortcut.packageName}_${shortcut.id}")
            ) {
                Icon(
                    imageVector = if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (item.isPinned) "Desfijar ${shortcut.label}" else "Fijar ${shortcut.label}",
                    tint = if (item.isPinned) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                    modifier = Modifier.size(20.dp)
                )
            }
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Eliminar shortcut",
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ContactMessengerChooserDialog(
    contact: com.example.data.model.DeviceContact,
    messengerApps: List<InstalledMessengerApp>,
    onSelectMessenger: (InstalledMessengerApp) -> Unit,
    onDial: () -> Unit,
    onSms: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Abrir ${contact.name} con...",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(messengerApps, key = { it.packageName }) { app ->
                    val icon = remember(app.packageName) {
                        com.example.util.AndroidSystemHelper.getCachedAppBitmap(context, app.packageName)
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectMessenger(app) }
                            .testTag("messenger_choice_${app.packageName}"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (icon != null) {
                                Image(
                                    bitmap = icon.asImageBitmap(),
                                    contentDescription = app.label,
                                    modifier = Modifier.size(28.dp)
                                )
                            } else {
                                Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(24.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = app.label, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = when (app.platform) {
                                        MessagingPlatform.TELEGRAM -> "Telegram / Fork"
                                        MessagingPlatform.WHATSAPP -> "WhatsApp"
                                        MessagingPlatform.SIGNAL -> "Signal"
                                        MessagingPlatform.OTHER -> app.packageName
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (!contact.phoneNumber.isNullOrBlank()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(onClick = onDial, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Llamar")
                            }
                            OutlinedButton(onClick = onSms, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("SMS")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar")
            }
        }
    )
}

@Composable
fun ShortcutCreatorPickerDialog(
    creatorApps: List<com.example.data.model.InstalledApp>,
    onSelectCreator: (com.example.data.model.InstalledApp) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var filterText by remember { mutableStateOf("") }
    val filtered = remember(creatorApps, filterText) {
        val q = filterText.trim().lowercase()
        if (q.isEmpty()) creatorApps else creatorApps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importar Shortcut de app") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Elige una app (ej. Telegram, Nekogram, WhatsApp...) para añadir su acceso directo y sincronizarlo:",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = filterText,
                    onValueChange = { filterText = it },
                    placeholder = { Text("Filtrar apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    Text(
                        text = "No se encontraron apps con creación de shortcuts",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { "${it.packageName}/${it.activityName}" }) { app ->
                            val icon = remember(app.packageName) {
                                com.example.util.AndroidSystemHelper.getCachedAppBitmap(context, app.packageName)
                            }
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectCreator(app) },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (icon != null) {
                                        Image(
                                            bitmap = icon.asImageBitmap(),
                                            contentDescription = app.label,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    } else {
                                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(22.dp))
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun UsageCountBadge(usageCount: Int) {
    if (usageCount <= 0) return
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFF16A34A).copy(alpha = 0.25f),
        modifier = Modifier.padding(end = 4.dp)
    ) {
        Text(
            text = "★ $usageCount",
            color = Color(0xFF4ADE80),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun PendingShareChooserOverlay(
    payload: PendingSharePayload,
    onShareAsMessage: () -> Unit,
    onShareAsLink: (title: String, url: String, category: String, pinned: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(payload.suggestedTitle) }
    var titleEditedByUser by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf("") }
    var pinned by remember { mutableStateOf(false) }

    LaunchedEffect(payload.suggestedTitle) {
        if (!titleEditedByUser) {
            title = payload.suggestedTitle
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .testTag("pending_share_overlay")
    ) {
        Spacer(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF1E293B),
            tonalElevation = 10.dp,
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Guardar enlace compartido",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("pending_share_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancelar",
                            tint = Color(0xFF94A3B8)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF0F172A)
                ) {
                    Text(
                        text = payload.detectedUrl,
                        color = Color(0xFF38BDF8),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        titleEditedByUser = true
                    },
                    label = { Text("Título para enlace (F)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pending_share_title_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Categoría (F)") },
                        placeholder = { Text("ej. noticias") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pending_share_category_input")
                    )
                    FilterChip(
                        selected = pinned,
                        onClick = { pinned = !pinned },
                        label = { Text("Fijar") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = if (pinned) Color(0xFFFFB300) else Color(0xFF94A3B8),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("pending_share_pin_chip")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onShareAsMessage,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_mode_m_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ChatBubble,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("M · Mensajes", fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            onShareAsLink(title, payload.detectedUrl, category, pinned)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_mode_f_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("F · Enlace", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
