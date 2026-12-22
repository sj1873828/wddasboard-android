package com.example.ui.components

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.ChatLinkPreview
import com.example.data.model.ChatMessage
import com.example.data.model.Dashboard2Item
import com.example.data.model.SharedAttachment
import com.example.data.model.WebDavConfig
import com.example.data.model.resolveMessageRelativeUrl
import com.example.ui.DashboardUiState
import com.example.ui.DashboardViewModel
import com.example.util.ChatHtmlHelper
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun NotesDialog(
    initialContent: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var content by remember { mutableStateOf(initialContent) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.8f)
                .testTag("notes_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Nota Rápida",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("note_text_input"),
                    placeholder = { Text("Escribe una nota rápida aquí...") }
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancelar")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(content)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag("save_note_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Guardar y Sincronizar")
                    }
                }
            }
        }
    }
}

internal sealed class ChatTimelineEntry {
    data class DateSeparator(val isoDate: String, val label: String) : ChatTimelineEntry()
    data class Bubble(val message: ChatMessage, val index: Int, val total: Int) : ChatTimelineEntry()
}

internal object ChatTimelineHelper {
    fun formatSeparatorLabel(isoDate: String): String {
        val today = ChatHtmlHelper.formatIsoDate(Date())
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterday = ChatHtmlHelper.formatIsoDate(cal.time)
        return when (isoDate) {
            today -> "Hoy"
            yesterday -> "Ayer"
            else -> {
                try {
                    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(isoDate)
                    if (parsed != null) SimpleDateFormat("EEE, dd MMM yyyy", Locale("es", "ES")).format(parsed)
                    else isoDate
                } catch (_: Exception) {
                    isoDate
                }
            }
        }
    }

    fun formatDateJumpLabel(isoDate: String): String {
        val today = ChatHtmlHelper.formatIsoDate(Date())
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterday = ChatHtmlHelper.formatIsoDate(cal.time)
        return when (isoDate) {
            today -> "Hoy ($isoDate)"
            yesterday -> "Ayer ($isoDate)"
            else -> {
                try {
                    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(isoDate)
                    if (parsed != null) SimpleDateFormat("EEE, dd/MM/yyyy", Locale("es", "ES")).format(parsed)
                    else isoDate
                } catch (_: Exception) {
                    isoDate
                }
            }
        }
    }

    fun buildChronologicalTimeline(messages: List<ChatMessage>): List<ChatTimelineEntry> {
        val entries = mutableListOf<ChatTimelineEntry>()
        var lastDate: String? = null
        val total = messages.size
        messages.forEachIndexed { idx, msg ->
            if (msg.dataDate != lastDate) {
                entries.add(ChatTimelineEntry.DateSeparator(msg.dataDate, formatSeparatorLabel(msg.dataDate)))
                lastDate = msg.dataDate
            }
            entries.add(ChatTimelineEntry.Bubble(msg, idx, total))
        }
        return entries
    }

    /**
     * With LazyColumn(reverseLayout = true), index 0 is the bottommost (newest) entry.
     * Jumping to the newest bubble of [isoDate] places that day's bubbles and its
     * preceding DateSeparator visibly inside the viewport.
     */
    fun findDateJumpTargetIndexInReversed(
        reversedTimeline: List<ChatTimelineEntry>,
        isoDate: String
    ): Int {
        val newestBubbleIdx = reversedTimeline.indexOfFirst {
            it is ChatTimelineEntry.Bubble && it.message.dataDate == isoDate
        }
        if (newestBubbleIdx >= 0) return newestBubbleIdx
        return reversedTimeline.indexOfFirst {
            it is ChatTimelineEntry.DateSeparator && it.isoDate == isoDate
        }
    }

    fun toggleMessageSelection(selectedIds: Set<String>, messageId: String): Set<String> {
        return if (messageId in selectedIds) selectedIds - messageId else selectedIds + messageId
    }

    fun pruneSelection(selectedIds: Set<String>, messages: List<ChatMessage>): Set<String> {
        if (selectedIds.isEmpty()) return emptySet()
        val existingIds = messages.map { it.id }.toSet()
        return selectedIds.intersect(existingIds)
    }
}

private data class ChatThemePalette(
    val isDark: Boolean,
    val canvasBg: Color,
    val outerBorder: Color,
    val headerDivider: Color,
    val headerBtnBg: Color,
    val headerBtnBorder: Color,
    val headerIconTint: Color,
    val headerTitleColor: Color,
    val headerSubtitleColor: Color,
    val separatorBg: Color,
    val separatorBorder: Color,
    val separatorText: Color,
    val bubbleBg: Color,
    val bubbleBorder: Color,
    val selectedBubbleBg: Color,
    val selectedBubbleBorder: Color,
    val bubbleText: Color,
    val linkText: Color,
    val subCardBg: Color,
    val subCardBorder: Color,
    val subCardTitle: Color,
    val subCardSubtitle: Color,
    val domainBadgeBg: Color,
    val domainBadgeText: Color,
    val accentPrimary: Color,
    val accentPrimaryDisabled: Color,
    val onAccentPrimary: Color,
    val metaText: Color,
    val composerBg: Color,
    val composerBorder: Color,
    val composerActionBg: Color,
    val composerActionTint: Color,
    val composerPlaceholder: Color,
    val chipBg: Color,
    val chipBorder: Color,
    val chipText: Color,
    val menuBg: Color,
    val dialogBg: Color,
    val errorBg: Color,
    val errorText: Color,
    val deleteBg: Color,
    val deleteContent: Color
)

private fun chatPaletteFor(isDark: Boolean): ChatThemePalette = if (isDark) {
    ChatThemePalette(
        isDark = true,
        canvasBg = Color(0xFF1E293B).copy(alpha = 0.96f),
        outerBorder = Color(0xFF334155),
        headerDivider = Color(0xFF334155).copy(alpha = 0.7f),
        headerBtnBg = Color(0xFF28344B),
        headerBtnBorder = Color(0xFF3D4D6B),
        headerIconTint = Color(0xFFE2E8F0),
        headerTitleColor = Color(0xFFF8FAFC),
        headerSubtitleColor = Color(0xFF94A3B8),
        separatorBg = Color(0xFF172133),
        separatorBorder = Color(0xFF334155),
        separatorText = Color(0xFFCBD5E1),
        bubbleBg = Color(0xFF293552),
        bubbleBorder = Color(0xFF3E4E75),
        selectedBubbleBg = Color(0xFF374772),
        selectedBubbleBorder = Color(0xFF818CF8),
        bubbleText = Color(0xFFF1F5F9),
        linkText = Color(0xFF93C5FD),
        subCardBg = Color(0xFF1F2A44),
        subCardBorder = Color(0xFF37476B),
        subCardTitle = Color(0xFFF8FAFC),
        subCardSubtitle = Color(0xFF94A3B8),
        domainBadgeBg = Color(0xFF172036),
        domainBadgeText = Color(0xFFA5B4FC),
        accentPrimary = Color(0xFF5E6CE6),
        accentPrimaryDisabled = Color(0xFF334155),
        onAccentPrimary = Color.White,
        metaText = Color(0xFF94A3B8),
        composerBg = Color(0xFF24314A),
        composerBorder = Color(0xFF3B4C6E),
        composerActionBg = Color(0xFF303F5E),
        composerActionTint = Color(0xFFC7D2FE),
        composerPlaceholder = Color(0xFF94A3B8),
        chipBg = Color(0xFF293552),
        chipBorder = Color(0xFF445580),
        chipText = Color(0xFFE0E7FF),
        menuBg = Color(0xFF232F46),
        dialogBg = Color(0xFF1E293B),
        errorBg = Color(0xFF3F1D28),
        errorText = Color(0xFFFCA5A5),
        deleteBg = Color(0xFFEF4444),
        deleteContent = Color.White
    )
} else {
    ChatThemePalette(
        isDark = false,
        canvasBg = Color(0xFF1E293B).copy(alpha = 0.96f),
        outerBorder = Color(0xFF334155),
        headerDivider = Color(0xFF384760).copy(alpha = 0.7f),
        headerBtnBg = Color(0xFF2B3854),
        headerBtnBorder = Color(0xFF425478),
        headerIconTint = Color(0xFFE0E7FF),
        headerTitleColor = Color(0xFFF8FAFC),
        headerSubtitleColor = Color(0xFFA5B4FC).copy(alpha = 0.78f),
        separatorBg = Color(0xFF26334D),
        separatorBorder = Color(0xFF3D4E70),
        separatorText = Color(0xFFE2E8F0),
        bubbleBg = Color(0xFF2E3C5E),
        bubbleBorder = Color(0xFF455785),
        selectedBubbleBg = Color(0xFF3E4F7D),
        selectedBubbleBorder = Color(0xFF818CF8),
        bubbleText = Color(0xFFF8FAFC),
        linkText = Color(0xFFA5B4FC),
        subCardBg = Color(0xFF222D48),
        subCardBorder = Color(0xFF3A4A70),
        subCardTitle = Color(0xFFF8FAFC),
        subCardSubtitle = Color(0xFFCBD5E1),
        domainBadgeBg = Color(0xFF1A233A),
        domainBadgeText = Color(0xFFC7D2FE),
        accentPrimary = Color(0xFF6366F1),
        accentPrimaryDisabled = Color(0xFF334155),
        onAccentPrimary = Color.White,
        metaText = Color(0xFFAAB6CC),
        composerBg = Color(0xFF27344E),
        composerBorder = Color(0xFF3E5073),
        composerActionBg = Color(0xFF344466),
        composerActionTint = Color(0xFFE0E7FF),
        composerPlaceholder = Color(0xFF94A3B8),
        chipBg = Color(0xFF2E3C5E),
        chipBorder = Color(0xFF4D6091),
        chipText = Color(0xFFE0E7FF),
        menuBg = Color(0xFF243049),
        dialogBg = Color(0xFF1E293B),
        errorBg = Color(0xFF451A25),
        errorText = Color(0xFFFCA5A5),
        deleteBg = Color(0xFFEF4444),
        deleteContent = Color.White
    )
}

private fun chatColorScheme(palette: ChatThemePalette): ColorScheme = darkColorScheme(
    primary = palette.accentPrimary,
    onPrimary = palette.onAccentPrimary,
    surface = palette.dialogBg,
    onSurface = palette.bubbleText,
    surfaceVariant = palette.subCardBg,
    onSurfaceVariant = palette.metaText,
    outline = palette.composerBorder
)

private fun extractDomainLabel(rawUrl: String): String {
    return try {
        Uri.parse(rawUrl).host?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: ""
    } catch (_: Exception) {
        ""
    }
}

private fun buildWebDavImageRequest(
    context: Context,
    rawSrc: String,
    messagesPath: String,
    webDavConfig: WebDavConfig
): Any {
    val resolvedUrl = resolveMessageRelativeUrl(rawSrc, messagesPath, webDavConfig.serverUrl)
    if (resolvedUrl.startsWith("./chat_attachments/") || !webDavConfig.isConfigured) {
        val cleanName = rawSrc.substringAfterLast("/")
        val localFile = File(File(context.filesDir, "chat_attachments"), cleanName)
        if (localFile.exists()) return localFile
    }
    val builder = ImageRequest.Builder(context).data(resolvedUrl)
    if (webDavConfig.username.isNotBlank() && webDavConfig.isConfigured) {
        val serverHost = try { java.net.URI(webDavConfig.serverUrl).host } catch (_: Exception) { null }
        val targetHost = try { java.net.URI(resolvedUrl).host } catch (_: Exception) { null }
        if (serverHost != null && targetHost != null && serverHost.equals(targetHost, ignoreCase = true)) {
            val token = Base64.encodeToString(
                "${webDavConfig.username}:${webDavConfig.password}".toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP
            )
            builder.addHeader("Authorization", "Basic $token")
        }
    }
    return builder.build()
}

private fun readSharedAttachmentFromUri(context: Context, uri: Uri): SharedAttachment? {
    return try {
        val cr = context.contentResolver
        val mime = cr.getType(uri) ?: "application/octet-stream"
        var fileName = "adjunto_${System.currentTimeMillis()}"
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                }
            }
        }
        val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return null
        SharedAttachment(fileName = fileName, mimeType = mime, bytes = bytes)
    } catch (_: Exception) {
        null
    }
}

@Composable
fun MessagesDialog(
    uiState: DashboardUiState,
    viewModel: DashboardViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isDark = isSystemInDarkTheme()
    val palette = remember(isDark) { chatPaletteFor(isDark) }

    var messageText by remember { mutableStateOf("") }
    var pendingAttachments by remember { mutableStateOf<List<SharedAttachment>>(emptyList()) }
    var showDateJumpDialog by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var hasAnchoredAfterServerLoad by remember { mutableStateOf(false) }
    var selectedMessageIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    val isSelectionMode = selectedMessageIds.isNotEmpty()

    LaunchedEffect(uiState.chatMessages) {
        selectedMessageIds = ChatTimelineHelper.pruneSelection(selectedMessageIds, uiState.chatMessages)
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            readSharedAttachmentFromUri(context, uri)?.let { att ->
                pendingAttachments = pendingAttachments + att
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            readSharedAttachmentFromUri(context, uri)?.let { att ->
                pendingAttachments = pendingAttachments + att
            }
        }
    }

    // Dynamically compute timeline with date separators (UI-only, never persisted)
    val timeline = remember(uiState.chatMessages) {
        ChatTimelineHelper.buildChronologicalTimeline(uiState.chatMessages)
    }
    // Reversed for LazyColumn(reverseLayout = true) so index 0 is ALWAYS anchored at the chat end
    val reversedTimeline = remember(timeline) {
        timeline.asReversed()
    }

    val availableDates = remember(uiState.chatMessages) {
        uiState.chatMessages.map { it.dataDate }.distinct().reversed()
    }

    // Ensure opening "M" lands directly at the end of chat, including right after WebDAV load finishes
    val newestMessageId = (reversedTimeline.firstOrNull() as? ChatTimelineEntry.Bubble)?.message?.id
    LaunchedEffect(newestMessageId, reversedTimeline.size, uiState.isChatLoading) {
        if (reversedTimeline.isNotEmpty() && (!hasAnchoredAfterServerLoad || listState.firstVisibleItemIndex <= 1)) {
            listState.scrollToItem(0)
            if (!uiState.isChatLoading) {
                hasAnchoredAfterServerLoad = true
            }
        }
    }

    MaterialTheme(colorScheme = chatColorScheme(palette)) {
        Dialog(
            onDismissRequest = {
                if (isSelectionMode) {
                    selectedMessageIds = emptySet()
                } else {
                    onDismiss()
                }
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BackHandler(enabled = isSelectionMode) {
                selectedMessageIds = emptySet()
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.96f)
                    .fillMaxHeight(0.92f)
                    .testTag("messages_dialog"),
                shape = RoundedCornerShape(28.dp),
                color = palette.canvasBg,
                border = BorderStroke(1.dp, palette.outerBorder),
                shadowElevation = 12.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    // Top floating minimal header (switches to contextual selection bar when active)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isSelectionMode) {
                            Surface(
                                onClick = { selectedMessageIds = emptySet() },
                                shape = CircleShape,
                                color = palette.headerBtnBg,
                                border = BorderStroke(0.8.dp, palette.headerBtnBorder),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("chat_cancel_selection_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Cancelar selección",
                                        tint = palette.headerIconTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp)
                            ) {
                                val count = selectedMessageIds.size
                                Text(
                                    text = "$count seleccionado${if (count == 1) "" else "s"}",
                                    fontSize = 17.sp,
                                    letterSpacing = (-0.3).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.headerTitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Toca mensajes para añadir o quitar",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.headerSubtitleColor,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val allSelected = uiState.chatMessages.isNotEmpty() &&
                                    selectedMessageIds.size == uiState.chatMessages.size
                                Surface(
                                    onClick = {
                                        selectedMessageIds = if (allSelected) {
                                            emptySet()
                                        } else {
                                            uiState.chatMessages.map { it.id }.toSet()
                                        }
                                    },
                                    shape = CircleShape,
                                    color = palette.headerBtnBg,
                                    border = BorderStroke(0.8.dp, palette.headerBtnBorder),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("chat_select_all_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.SelectAll,
                                            contentDescription = if (allSelected) "Deseleccionar todo" else "Seleccionar todo",
                                            tint = if (allSelected) palette.accentPrimary else palette.headerIconTint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { showBulkDeleteConfirm = true },
                                    shape = CircleShape,
                                    color = palette.deleteBg,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("chat_bulk_delete_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Eliminar seleccionados",
                                            tint = palette.deleteContent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(
                                onClick = onDismiss,
                                shape = CircleShape,
                                color = palette.headerBtnBg,
                                border = BorderStroke(0.8.dp, palette.headerBtnBorder),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("chat_close_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Cerrar",
                                        tint = palette.headerIconTint,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp)
                            ) {
                                Text(
                                    text = "Mensajes",
                                    fontSize = 17.sp,
                                    letterSpacing = (-0.3).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.headerTitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = uiState.messagesPath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.headerSubtitleColor,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (availableDates.isNotEmpty()) {
                                    Surface(
                                        onClick = { showDateJumpDialog = true },
                                        shape = CircleShape,
                                        color = palette.headerBtnBg,
                                        border = BorderStroke(0.8.dp, palette.headerBtnBorder),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("chat_calendar_jump_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.CalendarMonth,
                                                contentDescription = "Saltar a fecha",
                                                tint = palette.headerIconTint,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    onClick = {
                                        if (!uiState.isChatLoading) {
                                            viewModel.refreshChatMessages()
                                        }
                                    },
                                    enabled = !uiState.isChatLoading,
                                    shape = CircleShape,
                                    color = palette.headerBtnBg,
                                    border = BorderStroke(0.8.dp, palette.headerBtnBorder),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("chat_refresh_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (uiState.isChatLoading) {
                                            CircularProgressIndicator(
                                                color = palette.accentPrimary,
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = "Recargar mensajes",
                                                tint = palette.headerIconTint,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = palette.headerDivider
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    if (uiState.chatErrorMessage != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            color = palette.errorBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.chatErrorMessage,
                                color = palette.errorText,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    // Message Timeline (bottom-anchored via reverseLayout = true)
                    if (reversedTimeline.isEmpty() && !uiState.isChatLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = palette.bubbleBg,
                                    border = BorderStroke(1.dp, palette.bubbleBorder),
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Forum,
                                            contentDescription = null,
                                            tint = palette.accentPrimary,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No hay mensajes aún.\nEscribe uno o comparte desde cualquier app Android.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.headerSubtitleColor
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            reverseLayout = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(top = 6.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(
                                items = reversedTimeline,
                                key = { _, entry ->
                                    when (entry) {
                                        is ChatTimelineEntry.DateSeparator -> "sep_${entry.isoDate}"
                                        is ChatTimelineEntry.Bubble -> entry.message.id
                                    }
                                }
                            ) { _, entry ->
                                when (entry) {
                                    is ChatTimelineEntry.DateSeparator -> {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = palette.separatorBg,
                                                border = BorderStroke(0.8.dp, palette.separatorBorder)
                                            ) {
                                                Text(
                                                    text = entry.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = palette.separatorText,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }

                                    is ChatTimelineEntry.Bubble -> {
                                        val isSelected = entry.message.id in selectedMessageIds
                                        ChatBubbleCard(
                                            message = entry.message,
                                            palette = palette,
                                            isSelectionMode = isSelectionMode,
                                            isSelected = isSelected,
                                            canMoveUp = entry.index > 0,
                                            canMoveDown = entry.index < entry.total - 1,
                                            messagesPath = uiState.messagesPath,
                                            webDavConfig = uiState.webDavConfig,
                                            onToggleSelect = {
                                                selectedMessageIds = ChatTimelineHelper.toggleMessageSelection(
                                                    selectedMessageIds,
                                                    entry.message.id
                                                )
                                            },
                                            onLongPressSelect = {
                                                selectedMessageIds = selectedMessageIds + entry.message.id
                                            },
                                            onOpenUrl = { url -> viewModel.openUrl(context, url) },
                                            onEdit = { editingMessage = entry.message },
                                            onDelete = { viewModel.deleteChatMessage(context, entry.message.id) },
                                            onMoveUp = { viewModel.moveChatMessage(context, entry.message.id, true) },
                                            onMoveDown = { viewModel.moveChatMessage(context, entry.message.id, false) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Pending Attachments Chips (shown when not in selection mode)
                    if (!isSelectionMode && pendingAttachments.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pendingAttachments.forEachIndexed { idx, att ->
                                Surface(
                                    onClick = {
                                        pendingAttachments = pendingAttachments.toMutableList().also { it.removeAt(idx) }
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = palette.chipBg,
                                    border = BorderStroke(1.dp, palette.chipBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = att.fileName,
                                            color = palette.chipText,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 120.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Quitar",
                                            tint = palette.chipText,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Bottom bar: contextual bulk-delete pill in selection mode, or floating composer pill
                    if (isSelectionMode) {
                        Surface(
                            shape = RoundedCornerShape(30.dp),
                            color = palette.composerBg,
                            border = BorderStroke(1.dp, palette.composerBorder),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_selection_bottom_bar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { selectedMessageIds = emptySet() },
                                    shape = RoundedCornerShape(22.dp),
                                    border = BorderStroke(1.dp, palette.composerBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("chat_selection_cancel_bottom_btn")
                                ) {
                                    Text(
                                        text = "Cancelar",
                                        color = palette.bubbleText,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                Button(
                                    onClick = { showBulkDeleteConfirm = true },
                                    shape = RoundedCornerShape(22.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.deleteBg,
                                        contentColor = palette.deleteContent
                                    ),
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(48.dp)
                                        .testTag("chat_selection_delete_bottom_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Eliminar (${selectedMessageIds.size})",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = palette.composerBg,
                            border = BorderStroke(0.8.dp, palette.composerBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = {
                                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    shape = CircleShape,
                                    color = palette.composerActionBg,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .padding(5.dp)
                                        .testTag("chat_attach_image_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Image,
                                            contentDescription = "Adjuntar imagen",
                                            tint = palette.composerActionTint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { filePicker.launch(arrayOf("*/*")) },
                                    shape = CircleShape,
                                    color = palette.composerActionBg,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .padding(5.dp)
                                        .testTag("chat_attach_file_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.AttachFile,
                                            contentDescription = "Adjuntar archivo",
                                            tint = palette.composerActionTint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                TextField(
                                    value = messageText,
                                    onValueChange = { messageText = it },
                                    placeholder = {
                                        Text(
                                            text = "Mensaje...",
                                            color = palette.composerPlaceholder,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("chat_input"),
                                    maxLines = 4,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        disabledContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                        focusedTextColor = palette.bubbleText,
                                        unfocusedTextColor = palette.bubbleText,
                                        cursorColor = palette.accentPrimary
                                    )
                                )

                                Spacer(modifier = Modifier.width(4.dp))

                                val canSend = !uiState.isSendingChatMessage &&
                                    (messageText.isNotBlank() || pendingAttachments.isNotEmpty())
                                Surface(
                                    onClick = {
                                        if (canSend) {
                                            val textToSend = messageText
                                            val attsToSend = pendingAttachments
                                            messageText = ""
                                            pendingAttachments = emptyList()
                                            viewModel.sendChatMessage(context, textToSend, attsToSend)
                                            scope.launch { listState.scrollToItem(0) }
                                        }
                                    },
                                    enabled = canSend,
                                    shape = CircleShape,
                                    color = if (canSend) palette.accentPrimary else palette.accentPrimaryDisabled,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .padding(4.dp)
                                        .testTag("send_msg_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (uiState.isSendingChatMessage) {
                                            CircularProgressIndicator(
                                                color = palette.onAccentPrimary,
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.ArrowUpward,
                                                contentDescription = "Enviar",
                                                tint = palette.onAccentPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bulk Delete Confirmation Dialog
        if (showBulkDeleteConfirm && selectedMessageIds.isNotEmpty()) {
            val count = selectedMessageIds.size
            AlertDialog(
                onDismissRequest = { showBulkDeleteConfirm = false },
                containerColor = palette.dialogBg,
                title = {
                    Text(
                        text = if (count == 1) "¿Eliminar mensaje?" else "¿Eliminar $count mensajes?",
                        color = palette.bubbleText,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Text(
                        text = if (count == 1) {
                            "Se eliminará el mensaje seleccionado y se sincronizará con WebDAV."
                        } else {
                            "Se eliminarán los $count mensajes seleccionados y se sincronizará con WebDAV."
                        },
                        color = palette.metaText
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val idsToDelete = selectedMessageIds
                            showBulkDeleteConfirm = false
                            selectedMessageIds = emptySet()
                            viewModel.deleteChatMessages(context, idsToDelete)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.deleteBg,
                            contentColor = palette.deleteContent
                        ),
                        modifier = Modifier.testTag("confirm_bulk_delete_btn")
                    ) {
                        Text("Eliminar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBulkDeleteConfirm = false }) {
                        Text("Cancelar", color = palette.metaText)
                    }
                }
            )
        }

        // Calendar Date Jump Dialog
        if (showDateJumpDialog) {
            AlertDialog(
                onDismissRequest = { showDateJumpDialog = false },
                containerColor = palette.dialogBg,
                title = {
                    Text(
                        text = "Saltar a Fecha",
                        color = palette.bubbleText,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(availableDates) { _, isoDate ->
                            Surface(
                                onClick = {
                                    showDateJumpDialog = false
                                    val targetIdx = ChatTimelineHelper.findDateJumpTargetIndexInReversed(
                                        reversedTimeline,
                                        isoDate
                                    )
                                    if (targetIdx >= 0) {
                                        scope.launch { listState.animateScrollToItem(targetIdx) }
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = palette.bubbleBg,
                                border = BorderStroke(1.dp, palette.bubbleBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Event,
                                        contentDescription = null,
                                        tint = palette.accentPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = ChatTimelineHelper.formatDateJumpLabel(isoDate),
                                        color = palette.bubbleText,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showDateJumpDialog = false }) {
                        Text("Cerrar", color = palette.accentPrimary)
                    }
                }
            )
        }

        // Edit Message Dialog
        if (editingMessage != null) {
            var editedText by remember(editingMessage) { mutableStateOf(editingMessage!!.text) }
            AlertDialog(
                onDismissRequest = { editingMessage = null },
                containerColor = palette.dialogBg,
                title = {
                    Text(
                        text = "Editar Mensaje",
                        color = palette.bubbleText,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 6
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val msgId = editingMessage!!.id
                            editingMessage = null
                            viewModel.editChatMessage(context, msgId, editedText)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accentPrimary,
                            contentColor = palette.onAccentPrimary
                        )
                    ) {
                        Text("Guardar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editingMessage = null }) {
                        Text("Cancelar", color = palette.metaText)
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubbleCard(
    message: ChatMessage,
    palette: ChatThemePalette,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    messagesPath: String,
    webDavConfig: WebDavConfig,
    onToggleSelect: () -> Unit,
    onLongPressSelect: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    val bubbleShape = RoundedCornerShape(
        topStart = 22.dp,
        topEnd = 22.dp,
        bottomStart = 22.dp,
        bottomEnd = 6.dp
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chat_bubble_${message.id}"),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(48.dp)
                    .combinedClickable(
                        onClick = onToggleSelect,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPressSelect()
                        }
                    )
                    .testTag("chat_select_checkbox_${message.id}"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isSelected) palette.accentPrimary else Color.Transparent,
                    border = BorderStroke(
                        width = 1.8.dp,
                        color = if (isSelected) palette.accentPrimary else palette.headerSubtitleColor
                    ),
                    modifier = Modifier.size(23.dp)
                ) {
                    if (isSelected) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Seleccionado",
                                tint = palette.onAccentPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .then(if (isSelectionMode) Modifier.weight(1f) else Modifier.fillMaxWidth(0.92f))
                .clip(bubbleShape)
                .combinedClickable(
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelect()
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPressSelect()
                    }
                ),
            shape = bubbleShape,
            color = if (isSelected) palette.selectedBubbleBg else palette.bubbleBg,
            border = BorderStroke(
                width = if (isSelected) 1.6.dp else 0.8.dp,
                color = if (isSelected) palette.selectedBubbleBorder else palette.bubbleBorder
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp)
            ) {
                if (message.text.isNotBlank()) {
                    val annotated = remember(message.text, palette.linkText) {
                        buildAnnotatedString {
                            append(message.text)
                            ChatHtmlHelper.extractUrls(message.text).forEach { url ->
                                var start = message.text.indexOf(url)
                                while (start >= 0) {
                                    val end = start + url.length
                                    addStyle(
                                        style = SpanStyle(
                                            color = palette.linkText,
                                            textDecoration = TextDecoration.Underline,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        start = start,
                                        end = end
                                    )
                                    addStringAnnotation(tag = "URL", annotation = url, start = start, end = end)
                                    start = message.text.indexOf(url, end)
                                }
                            }
                        }
                    }

                    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = palette.bubbleText,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            letterSpacing = (-0.15).sp
                        ),
                        onTextLayout = { textLayoutResult = it },
                        modifier = Modifier.pointerInput(annotated, isSelectionMode) {
                            detectTapGestures(
                                onLongPress = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressSelect()
                                },
                                onTap = { offset ->
                                    if (isSelectionMode) {
                                        onToggleSelect()
                                    } else {
                                        val layout = textLayoutResult ?: return@detectTapGestures
                                        val charOffset = layout.getOffsetForPosition(offset)
                                        annotated.getStringAnnotations("URL", charOffset, charOffset)
                                            .firstOrNull()?.let { onOpenUrl(it.item) }
                                    }
                                }
                            )
                        }
                    )
                }

                // Attachments (./chat_attachments/...)
                message.attachments.forEach { att ->
                    Spacer(modifier = Modifier.height(8.dp))
                    val resolvedUrl = resolveMessageRelativeUrl(att.href, messagesPath, webDavConfig.serverUrl)
                    if (att.isImage) {
                        val imgModel = remember(att.href, messagesPath, webDavConfig.serverUrl) {
                            buildWebDavImageRequest(context, att.href, messagesPath, webDavConfig)
                        }
                        AsyncImage(
                            model = imgModel,
                            contentDescription = att.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 210.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectionMode) onToggleSelect() else onOpenUrl(resolvedUrl)
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onLongPressSelect()
                                    }
                                )
                        )
                    } else {
                        Surface(
                            color = palette.subCardBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.subCardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectionMode) onToggleSelect() else onOpenUrl(resolvedUrl)
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onLongPressSelect()
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = palette.composerActionBg,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.AttachFile,
                                            contentDescription = null,
                                            tint = palette.composerActionTint,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = att.name,
                                    color = palette.subCardTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = palette.accentPrimary,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.CallMade,
                                            contentDescription = null,
                                            tint = palette.onAccentPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Persisted Link Previews (.msg-link-preview) styled like crisp embedded cards
                message.linkPreviews.forEach { preview ->
                    Spacer(modifier = Modifier.height(8.dp))
                    LinkPreviewCard(
                        preview = preview,
                        palette = palette,
                        onClick = {
                            if (isSelectionMode) {
                                onToggleSelect()
                            } else if (preview.url.isNotBlank()) {
                                onOpenUrl(preview.url)
                            }
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPressSelect()
                        }
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Footer: Timestamp + Edit/Reorder/Delete Menu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = message.timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.metaText,
                        fontSize = 11.sp
                    )
                    if (!isSelectionMode) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreHoriz,
                                    contentDescription = "Opciones del mensaje",
                                    tint = palette.metaText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                containerColor = palette.menuBg
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Editar", color = palette.bubbleText) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Edit, contentDescription = null, tint = palette.bubbleText)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onEdit()
                                    }
                                )
                                if (canMoveUp) {
                                    DropdownMenuItem(
                                        text = { Text("Subir", color = palette.bubbleText) },
                                        leadingIcon = {
                                            Icon(Icons.Default.ArrowUpward, contentDescription = null, tint = palette.bubbleText)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onMoveUp()
                                        }
                                    )
                                }
                                if (canMoveDown) {
                                    DropdownMenuItem(
                                        text = { Text("Bajar", color = palette.bubbleText) },
                                        leadingIcon = {
                                            Icon(Icons.Default.ArrowDownward, contentDescription = null, tint = palette.bubbleText)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onMoveDown()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Seleccionar varios", color = palette.bubbleText) },
                                    leadingIcon = {
                                        Icon(Icons.Default.CheckCircleOutline, contentDescription = null, tint = palette.bubbleText)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onLongPressSelect()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDelete()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LinkPreviewCard(
    preview: ChatLinkPreview,
    palette: ChatThemePalette,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val domain = remember(preview.url) { extractDomainLabel(preview.url) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.subCardBg,
        border = BorderStroke(0.8.dp, palette.subCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = preview.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.subCardTitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (domain.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.domainBadgeBg
                        ) {
                            Text(
                                text = domain,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.domainBadgeText,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Surface(
                    shape = CircleShape,
                    color = palette.accentPrimary,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.CallMade,
                            contentDescription = "Abrir enlace",
                            tint = palette.onAccentPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            if (preview.imageUrl.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.domainBadgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = preview.imageUrl,
                        contentDescription = preview.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (preview.isYoutube) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(0xD9DC2626)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "YouTube Video",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddLinkDialog(
    onAdd: (Dashboard2Item) -> Unit,
    onDismiss: () -> Unit
) {
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var pinned by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AddLink, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Añadir Nuevo Enlace")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { inputUrl ->
                        url = inputUrl
                        if (title.isBlank() && inputUrl.contains(".")) {
                            try {
                                val domain = inputUrl
                                    .replace("https://", "")
                                    .replace("http://", "")
                                    .replace("www.", "")
                                    .substringBefore("/")
                                    .substringBefore(".")
                                if (domain.isNotBlank()) {
                                    title = domain.replaceFirstChar { it.uppercase() }
                                }
                            } catch (_: Exception) {}
                        }
                    },
                    label = { Text("URL *") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_url_input")
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_title_input")
                )

                OutlinedTextField(
                    value = imageUrl,
                    onValueChange = { imageUrl = it },
                    label = { Text("URL de Imagen / Icono (opcional)") },
                    placeholder = { Text("Se generará favicon automático si está vacío") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Categoría (opcional)") },
                    placeholder = { Text("ej: social dev media") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = pinned, onCheckedChange = { pinned = it })
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Fijar al principio ★")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        val finalUrl = if (!url.startsWith("http://") && !url.startsWith("https://")) {
                            "https://$url"
                        } else url

                        val finalTitle = if (title.isBlank()) {
                            finalUrl.replace("https://", "").replace("http://", "").replace("www.", "").substringBefore("/")
                        } else title

                        val finalImg = if (imageUrl.isBlank()) {
                            "https://www.google.com/s2/favicons?sz=64&domain_url=${java.net.URLEncoder.encode(finalUrl, "UTF-8")}"
                        } else imageUrl

                        onAdd(
                            Dashboard2Item(
                                url = finalUrl,
                                img = finalImg,
                                text = finalTitle,
                                count = 0,
                                category = category.trim(),
                                pinned = pinned
                            )
                        )
                    }
                },
                modifier = Modifier.testTag("confirm_add_link_btn")
            ) {
                Text("Añadir")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
