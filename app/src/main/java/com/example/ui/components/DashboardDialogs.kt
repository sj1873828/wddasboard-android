package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import com.example.data.model.Dashboard1Item
import com.example.data.model.Dashboard2Item
import com.example.data.model.InstalledApp
import com.example.data.model.SearchEngine
import com.example.data.model.SyncState
import com.example.data.model.WebDavConfig
import com.example.ui.DashboardUiState
import com.example.ui.DashboardViewModel

@Composable
fun SettingsDialog(
    uiState: DashboardUiState,
    viewModel: DashboardViewModel,
    onDismiss: () -> Unit
) {
    var serverUrl by remember { mutableStateOf(uiState.webDavConfig.serverUrl) }
    var username by remember { mutableStateOf(uiState.webDavConfig.username) }
    var password by remember { mutableStateOf(uiState.webDavConfig.password) }
    var autoSync by remember { mutableStateOf(uiState.webDavConfig.autoSyncOnStart) }
    var alwaysSync by remember { mutableStateOf(uiState.webDavConfig.alwaysSync) }
    var showPassword by remember { mutableStateOf(false) }
    var webDavValidationError by remember { mutableStateOf<String?>(null) }

    var columnsPerRow by remember { mutableStateOf(uiState.gridConfig.columnsPerRow) }
    var iconSizeDp by remember { mutableStateOf(uiState.gridConfig.iconSizeDp) }
    var androidIconSizeDp by remember { mutableStateOf(uiState.androidListConfig.iconSizeDp) }
    var androidTextScale by remember { mutableStateOf(uiState.androidListConfig.textScale) }
    var isLoggingEnabled by remember { mutableStateOf(uiState.isLoggingEnabled) }
    var isFloatingBubbleEnabled by remember { mutableStateOf(uiState.isFloatingBubbleEnabled) }
    var includeAndroidAppsInLinks by remember { mutableStateOf(uiState.includeAndroidAppsInLinks) }
    var useInternalBrowser by remember { mutableStateOf(uiState.useInternalBrowser) }
    var messagesPath by remember { mutableStateOf(uiState.messagesPath) }
    var metadataProxyUrl by remember { mutableStateOf(uiState.metadataProxyUrl) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showImportJsonDialog by remember { mutableStateOf(false) }

    // Keep local Settings fields synced if JSON import reloads configuration
    LaunchedEffect(uiState.webDavConfig, uiState.gridConfig, uiState.androidListConfig, uiState.messagesPath, uiState.metadataProxyUrl, uiState.isFloatingBubbleEnabled) {
        serverUrl = uiState.webDavConfig.serverUrl
        username = uiState.webDavConfig.username
        password = uiState.webDavConfig.password
        autoSync = uiState.webDavConfig.autoSyncOnStart
        alwaysSync = uiState.webDavConfig.alwaysSync
        columnsPerRow = uiState.gridConfig.columnsPerRow
        iconSizeDp = uiState.gridConfig.iconSizeDp
        androidIconSizeDp = uiState.androidListConfig.iconSizeDp
        androidTextScale = uiState.androidListConfig.textScale
        isLoggingEnabled = uiState.isLoggingEnabled
        isFloatingBubbleEnabled = uiState.isFloatingBubbleEnabled
        includeAndroidAppsInLinks = uiState.includeAndroidAppsInLinks
        useInternalBrowser = uiState.useInternalBrowser
        messagesPath = uiState.messagesPath
        metadataProxyUrl = uiState.metadataProxyUrl
    }

    fun trySaveWebDavConfig(context: android.content.Context, showSuccessToast: Boolean = false): WebDavConfig? {
        val candidate = WebDavConfig(serverUrl, username, password, autoSync, alwaysSync)
        val res = viewModel.saveValidatedWebDavConfig(candidate)
        return if (res.isSuccess) {
            webDavValidationError = null
            if (showSuccessToast) {
                android.widget.Toast.makeText(
                    context,
                    "Conexión WebDAV (${res.getOrThrow().protocolLabel}) guardada",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            res.getOrThrow()
        } else {
            val err = res.exceptionOrNull()?.message ?: "Configuración WebDAV inválida"
            webDavValidationError = err
            null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.85f)
                .testTag("settings_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CloudSync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Ajustes WebDAV",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }

                Divider(modifier = Modifier.padding(vertical = 12.dp))

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        val context = LocalContext.current
                        val trimmedLower = serverUrl.trim().lowercase()
                        val protocolBadge = when {
                            trimmedLower.startsWith("https://") -> "HTTPS" to Color(0xFF22C55E)
                            trimmedLower.startsWith("http://") -> "HTTP" to Color(0xFF38BDF8)
                            else -> "HTTP / HTTPS" to Color(0xFFF59E0B)
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("webdav_credentials_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val newState = !isFloatingBubbleEnabled
                                            isFloatingBubbleEnabled = newState
                                            viewModel.setFloatingBubbleEnabled(context, newState)
                                        }
                                        .testTag("floating_bubble_setting_row")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.BubbleChart,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Icono flotante",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Muestra un icono flotante que puedes mover por toda la pantalla sobre otras apps.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = isFloatingBubbleEnabled,
                                        onCheckedChange = { checked ->
                                            isFloatingBubbleEnabled = checked
                                            viewModel.setFloatingBubbleEnabled(context, checked)
                                        },
                                        modifier = Modifier.testTag("floating_bubble_switch")
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Dns,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Servidor WebDAV y Credenciales",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = protocolBadge.second.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = protocolBadge.first,
                                            color = protocolBadge.second,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                OutlinedTextField(
                                    value = serverUrl,
                                    onValueChange = {
                                        serverUrl = it
                                        webDavValidationError = null
                                    },
                                    label = { Text("Dirección del servidor WebDAV") },
                                    placeholder = { Text("https://tu-servidor.com/dav/ o http://192.168.1.50:8080/dav/") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("webdav_url_input"),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) }
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                OutlinedTextField(
                                    value = username,
                                    onValueChange = {
                                        username = it
                                        webDavValidationError = null
                                    },
                                    label = { Text("Usuario") },
                                    placeholder = { Text("Nombre de usuario") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("webdav_user_input"),
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) }
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                OutlinedTextField(
                                    value = password,
                                    onValueChange = {
                                        password = it
                                        webDavValidationError = null
                                    },
                                    label = { Text("Contraseña") },
                                    placeholder = { Text("Contraseña de acceso") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("webdav_pass_input"),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { showPassword = !showPassword },
                                            modifier = Modifier.testTag("toggle_password_visibility_btn")
                                        ) {
                                            Icon(
                                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (showPassword) "Ocultar contraseña" else "Mostrar contraseña"
                                            )
                                        }
                                    }
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { autoSync = !autoSync }
                                ) {
                                    Checkbox(
                                        checked = autoSync,
                                        onCheckedChange = { autoSync = it }
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Sincronizar automáticamente al abrir la app",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }

                                if (webDavValidationError != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("webdav_validation_error")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ErrorOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = webDavValidationError!!,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                }

                                if (uiState.testConnectionResult != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (uiState.testConnectionResult.startsWith("✓"))
                                                Color(0xFF1E3A2F) else Color(0xFF3E2020)
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = uiState.testConnectionResult,
                                            modifier = Modifier.padding(10.dp),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (uiState.testConnectionResult.startsWith("✓"))
                                                Color(0xFF81C784) else Color(0xFFE57373)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { trySaveWebDavConfig(context, showSuccessToast = true) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("save_webdav_config_btn")
                                    ) {
                                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Guardar", fontSize = 13.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val validConfig = trySaveWebDavConfig(context, showSuccessToast = false)
                                            if (validConfig != null) {
                                                viewModel.testWebDavConnection(validConfig)
                                            }
                                        },
                                        enabled = !uiState.isTestingConnection,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("test_connection_top_btn")
                                    ) {
                                        if (uiState.isTestingConnection) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Probando...", fontSize = 13.sp)
                                        } else {
                                            Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Probar", fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Ruta de Mensajes (messages.html) y Proxy de Metadatos
                    item {
                        val context = LocalContext.current
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.ChatBubble,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Mensajes HTML y Compartir",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Archivo HTML donde se guardan los mensajes del chat y lo compartido desde otras apps (formato SPA con data-date y previews).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = messagesPath,
                                    onValueChange = {
                                        messagesPath = it
                                        viewModel.saveMessagesPath(it)
                                    },
                                    label = { Text("Ruta archivo messages.html") },
                                    placeholder = { Text("/dav/Notas/html/notas/messages.html") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("messages_path_input"),
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = metadataProxyUrl,
                                    onValueChange = {
                                        metadataProxyUrl = it
                                        viewModel.saveMetadataProxyUrl(it)
                                    },
                                    label = { Text("Proxy de metadatos URL (opcional)") },
                                    placeholder = { Text("http://192.168.1.116:94/raw?url=") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("metadata_proxy_input"),
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Default.Public, contentDescription = null) }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            messagesPath = com.example.data.repository.DashboardRepository.DEFAULT_MESSAGES_PATH
                                            viewModel.saveMessagesPath(messagesPath)
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Restaurar ruta", fontSize = 12.sp)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            viewModel.saveMessagesPath(messagesPath)
                                            viewModel.saveMetadataProxyUrl(metadataProxyUrl)
                                            android.widget.Toast.makeText(context, "Ruta de mensajes guardada", android.widget.Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.weight(1f).testTag("save_messages_path_btn")
                                    ) {
                                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Guardar ruta", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Cuadrícula y Tamaño de Iconos
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.GridView,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Cuadrícula y Tamaño de Iconos",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))

                                // Iconos por fila (3, 4, 5, 6, 7)
                                Text(
                                    text = "Iconos por fila (Actual: $columnsPerRow):",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(3, 4, 5, 6, 7).forEach { cols ->
                                        FilterChip(
                                            selected = (columnsPerRow == cols),
                                            onClick = {
                                                columnsPerRow = cols
                                                viewModel.saveGridConfig(com.example.data.model.DashboardGridConfig(columnsPerRow = cols, iconSizeDp = iconSizeDp))
                                            },
                                            label = { Text("$cols") },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Tamaño en pixels / dp (48dp, 56dp, 64dp, 72dp, 80dp)
                                Text(
                                    text = "Tamaño de iconos en pantalla (Actual: ${iconSizeDp}dp):",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(48, 56, 64, 72, 80).forEach { size ->
                                        FilterChip(
                                            selected = (iconSizeDp == size),
                                            onClick = {
                                                iconSizeDp = size
                                                viewModel.saveGridConfig(com.example.data.model.DashboardGridConfig(columnsPerRow = columnsPerRow, iconSizeDp = size))
                                            },
                                            label = { Text("${size}dp") },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Tamaño en Listados de Android (Aplicaciones, Contactos, Shortcuts)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("android_list_size_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Android,
                                        contentDescription = null,
                                        tint = Color(0xFF22C55E)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Tamaño en Listados Android",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Personaliza el tamaño de iconos y texto para aplicaciones, contactos y shortcuts (se guarda en JSON).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = "Tamaño de icono Android (Actual: ${androidIconSizeDp}dp):",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(34, 52, 68, 84, 100).forEach { size ->
                                        FilterChip(
                                            selected = (androidIconSizeDp == size),
                                            onClick = {
                                                androidIconSizeDp = size
                                                viewModel.saveAndroidListConfig(
                                                    com.example.data.model.AndroidListConfig(
                                                        iconSizeDp = size,
                                                        textScale = androidTextScale
                                                    )
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = if (size == 68) "68*" else "${size}",
                                                    fontSize = 11.sp
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("android_icon_size_$size")
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = "Escala de texto Android (Actual: ${String.format("%.1f", androidTextScale)}x):",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(1.0f, 1.5f, 2.0f, 2.5f).forEach { scale ->
                                        FilterChip(
                                            selected = (kotlin.math.abs(androidTextScale - scale) < 0.05f),
                                            onClick = {
                                                androidTextScale = scale
                                                viewModel.saveAndroidListConfig(
                                                    com.example.data.model.AndroidListConfig(
                                                        iconSizeDp = androidIconSizeDp,
                                                        textScale = scale
                                                    )
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = if (scale == 2.0f) "2.0x*" else "${scale}x",
                                                    fontSize = 11.sp
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("android_text_scale_$scale")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Navegador Interno (WebView Pantalla Completa)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Language,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Utilizar Navegador Interno (WebView)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Al pulsar enlaces o buscar, abrirlos a pantalla completa en el navegador integrado con barra de controles.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = useInternalBrowser,
                                        onCheckedChange = {
                                            useInternalBrowser = it
                                            viewModel.setUseInternalBrowser(it)
                                        },
                                        modifier = Modifier.testTag("use_internal_browser_switch")
                                    )
                                }
                            }
                        }
                    }

                    // Integrar Aplicaciones Android en el Listado de Links
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Apps,
                                        contentDescription = null,
                                        tint = Color(0xFF22C55E)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Integrar Aplicaciones Android en Links",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Muestra las aplicaciones de tu teléfono en la lista de enlaces, pestaña 'apps' y en los filtros de búsqueda.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = includeAndroidAppsInLinks,
                                        onCheckedChange = {
                                            includeAndroidAppsInLinks = it
                                            viewModel.setIncludeAndroidAppsInLinks(it)
                                        },
                                        modifier = Modifier.testTag("include_apps_in_links_switch")
                                    )
                                }
                            }
                        }
                    }

                    // Registro de Diagnóstico y Rendimiento (Logs & Watchdog)
                    item {
                        val context = LocalContext.current
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isLoggingEnabled) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.BugReport,
                                        contentDescription = null,
                                        tint = if (isLoggingEnabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Registro de Diagnóstico (Logs)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (isLoggingEnabled) "Registrando congelaciones (>500ms), stack traces, memoria y errores."
                                            else "Logs desactivados por defecto. Activa el interruptor para comenzar.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = isLoggingEnabled,
                                        onCheckedChange = { enabled ->
                                            isLoggingEnabled = enabled
                                            viewModel.setLoggingEnabled(context, enabled)
                                        },
                                        modifier = Modifier.testTag("enable_logs_switch")
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = if (isLoggingEnabled)
                                        "• Watchdog activo: Monitoriza el hilo principal y registra retardos, ANR, stack traces y memoria sin guardar datos privados."
                                    else
                                        "• Al volver a habilitar los logs, se iniciará un nuevo registro de diagnóstico seguro.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { viewModel.copyLogsToClipboard(context) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("copy_logs_btn")
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Copiar logs")
                                    }

                                    OutlinedButton(
                                        onClick = { showClearConfirm = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("clear_logs_btn"),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) {
                                        Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Borrar logs")
                                    }
                                }
                            }
                        }
                    }

                    // Gestión de Parámetros (Exportar / Importar JSON)
                    item {
                        val context = LocalContext.current
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Code,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Gestión de Parámetros (JSON)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Exporta todos los parámetros de la app en formato JSON al portapapeles o importa un JSON existente respetando tipos y valores.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { viewModel.exportConfigToJson(context) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("export_json_btn"),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Exportar JSON")
                                    }

                                    OutlinedButton(
                                        onClick = { showImportJsonDialog = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("import_json_btn")
                                    ) {
                                        Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Importar JSON")
                                    }
                                }
                            }
                        }
                    }

                    // Opción: Sincronización permanente (A partir de entonces siempre sincronice)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Sync,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Sincronizar Siempre (Permanente)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "A partir de ahora, sincronizar siempre con el servidor WebDAV (descarga al abrir la app y sube cambios automáticamente).",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    val context = LocalContext.current
                                    Switch(
                                        checked = alwaysSync,
                                        onCheckedChange = {
                                            alwaysSync = it
                                            val saved = trySaveWebDavConfig(context, showSuccessToast = false)
                                            if (saved == null && it) {
                                                alwaysSync = false
                                            }
                                        },
                                        modifier = Modifier.testTag("always_sync_switch")
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                val context = LocalContext.current
                                Button(
                                    onClick = {
                                        alwaysSync = true
                                        val valid = trySaveWebDavConfig(context, showSuccessToast = false)
                                        if (valid != null) {
                                            viewModel.syncFromWebDav()
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("activate_always_sync_btn"),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                                ) {
                                    Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Activar Sincronización Permanente")
                                }
                            }
                        }
                    }

                    item {
                        val context = LocalContext.current
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CloudDownload,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Primera Sincronización (Servidor ➔ Local)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Descarga dashboard1.txt, dashboard2.txt, buscadores.txt, android.txt, notificacion.txt y todas las imágenes a la memoria local para replicar exactamente tu dashboard y funcionar sin internet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val valid = trySaveWebDavConfig(context, showSuccessToast = false)
                                            if (valid != null) {
                                                viewModel.testWebDavConnection(valid)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("test_connection_btn"),
                                        enabled = !uiState.isTestingConnection
                                    ) {
                                        if (uiState.isTestingConnection) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Probando...")
                                        } else {
                                            Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Probar")
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            val valid = trySaveWebDavConfig(context, showSuccessToast = false)
                                            if (valid != null) {
                                                viewModel.syncFromWebDav()
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .testTag("sync_server_to_local_btn"),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Servidor ➔ Local")
                                    }
                                }
                            }
                        }
                    }

                    // Permisos del Sistema (Permiso de Superposición / Mostrar sobre otras aplicaciones)
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Layers,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Permisos del Sistema (Lanzador Flotante)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))

                                val context = LocalContext.current
                                val hasOverlay = remember {
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                        Settings.canDrawOverlays(context)
                                    } else true
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (hasOverlay) Icons.Default.CheckCircle else Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = if (hasOverlay) Color(0xFF22C55E) else Color(0xFFF59E0B),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Mostrar sobre otras aplicaciones",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (hasOverlay) "Permiso concedido. La app puede flotar libremente sobre otras aplicaciones."
                                            else "Permiso requerido para que el dock flote por encima de otras aplicaciones.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (!hasOverlay) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    FilledTonalButton(
                                        onClick = {
                                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                                val intent = Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                                context.startActivity(intent)
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("enable_overlay_permission_btn")
                                    ) {
                                        Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Habilitar permiso flotante en Ajustes")
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Divider()
                                Spacer(modifier = Modifier.height(8.dp))

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Conexión de red HTTP y HTTPS habilitada", style = MaterialTheme.typography.bodySmall)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Reemplazo por aplicaciones Android habilitado", style = MaterialTheme.typography.bodySmall)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Búsqueda por voz con micrófono habilitada", style = MaterialTheme.typography.bodySmall)
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Divider()
                                Spacer(modifier = Modifier.height(10.dp))

                                val contactsPermissionLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.RequestPermission()
                                ) { granted ->
                                    viewModel.onContactsPermissionChanged(granted)
                                }
                                val hasContacts = uiState.hasContactsPermission ||
                                    com.example.util.AndroidSystemHelper.hasContactsPermission(context)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (hasContacts) Icons.Default.CheckCircle else Icons.Default.Contacts,
                                        contentDescription = null,
                                        tint = if (hasContacts) Color(0xFF22C55E) else Color(0xFFF59E0B),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Contactos de la agenda (Modo Android)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (hasContacts) "Permiso concedido. Puedes filtrar contactos desde el botón Android."
                                            else "Concede acceso para buscar contactos en el modo Android.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (!hasContacts) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    FilledTonalButton(
                                        onClick = {
                                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("enable_contacts_permission_btn")
                                    ) {
                                        Icon(Icons.Default.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Conceder permiso de Contactos")
                                    }
                                }
                            }
                        }
                    }

                    if (uiState.testConnectionResult != null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (uiState.testConnectionResult.startsWith("✓"))
                                        Color(0xFF1E3A2F) else Color(0xFF3E2020)
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = uiState.testConnectionResult,
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (uiState.testConnectionResult.startsWith("✓"))
                                        Color(0xFF81C784) else Color(0xFFE57373)
                                )
                            }
                        }
                    }

                    if (uiState.syncMessage.isNotBlank()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = when (uiState.syncState) {
                                        SyncState.SUCCESS -> Color(0xFF1E3A2F)
                                        SyncState.ERROR -> Color(0xFF3E2020)
                                        SyncState.SYNCING -> Color(0xFF1E2E4A)
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (uiState.syncState == SyncState.SYNCING) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = uiState.syncMessage,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "Archivos sincronizados:",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("• dashboard1.txt (Iconos y carpetas superiores)", style = MaterialTheme.typography.bodySmall)
                                Text("• dashboard2.txt (Lista enlaces y clics)", style = MaterialTheme.typography.bodySmall)
                                Text("• buscadores.txt (Motores de búsqueda)", style = MaterialTheme.typography.bodySmall)
                                Text("• android.txt (Sustitución por apps locales)", style = MaterialTheme.typography.bodySmall)
                                Text("• android_uso.json (Uso de apps, contactos y shortcuts entre dispositivos)", style = MaterialTheme.typography.bodySmall)
                                Text("• android_shortcuts.json (Shortcuts importados de Telegram, WhatsApp, etc.)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                // Footer Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    FilledTonalButton(onClick = onDismiss) {
                        Text("Cerrar")
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("¿Borrar registros de diagnóstico?") },
            text = { Text("Esta acción eliminará el archivo privado de logs de la aplicación de forma permanente.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        viewModel.clearLogs(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Confirmar Borrado")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showImportJsonDialog) {
        val context = LocalContext.current
        ImportJsonDialog(
            onImport = { jsonText, onComplete ->
                viewModel.importConfigFromJson(context, jsonText, onComplete)
            },
            onDismiss = { showImportJsonDialog = false }
        )
    }
}

@Composable
fun ImportJsonDialog(
    onImport: (String, (Boolean, String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var jsonText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isImporting by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.82f)
                .testTag("import_json_dialog"),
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
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Importar Parámetros JSON",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Pega a continuación el código JSON formateado con la configuración y parámetros a cargar en la aplicación.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = jsonText,
                    onValueChange = {
                        jsonText = it
                        errorMessage = null
                    },
                    placeholder = { Text("{\n  \"webdav\": { ... },\n  \"grid\": { \"columnsPerRow\": 5, \"iconSizeDp\": 64 }\n}") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("import_json_input"),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                    maxLines = 25
                )

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancelar")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (jsonText.isBlank()) {
                                errorMessage = "El contenido JSON no puede estar vacío."
                                return@Button
                            }
                            isImporting = true
                            onImport(jsonText) { success, msg ->
                                isImporting = false
                                if (success) {
                                    onDismiss()
                                } else {
                                    errorMessage = msg
                                }
                            }
                        },
                        enabled = !isImporting && jsonText.isNotBlank(),
                        modifier = Modifier.testTag("submit_import_json_btn")
                    ) {
                        if (isImporting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Validando...")
                        } else {
                            Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Importar")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppPickerDialog(
    item: Dashboard1Item,
    installedApps: List<InstalledApp>,
    onAppSelected: (InstalledApp) -> Unit,
    onRemoveMapping: () -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredApps = remember(searchQuery, installedApps) {
        if (searchQuery.isBlank()) installedApps
        else installedApps.filter {
            it.label.contains(searchQuery, ignoreCase = true) ||
                    it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    val context = LocalContext.current
    val pm = remember { context.packageManager }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.85f)
                .testTag("app_picker_dialog"),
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
                    Column {
                        Text(
                            text = "Sustituir por App Android",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Para: ${item.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }

                if (!item.mappedPackage.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onRemoveMapping,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Quitar asignación de App (${item.mappedAppName ?: item.mappedPackage})")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar aplicación instalada...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_installed_apps_input"),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = null)
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        val appIcon = remember(app.packageName) {
                            try {
                                pm.getApplicationIcon(app.packageName).toBitmap()
                            } catch (e: Exception) {
                                null
                            }
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAppSelected(app) }
                                .testTag("app_item_${app.packageName}"),
                            colors = CardDefaults.cardColors(
                                containerColor = if (item.mappedPackage == app.packageName)
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (appIcon != null) {
                                    Image(
                                        bitmap = appIcon.asImageBitmap(),
                                        contentDescription = app.label,
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = app.label.take(1).uppercase(),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (item.mappedPackage == app.packageName) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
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

@Composable
fun FolderDialog(
    folderItem: Dashboard1Item,
    allLinks: List<Dashboard2Item>,
    serverUrl: String = "",
    onLinkClick: (Dashboard2Item) -> Unit,
    onDismiss: () -> Unit
) {
    val tag = folderItem.folderTag
    val itemsInFolder = remember(tag, allLinks) {
        if (tag.isEmpty()) emptyList()
        else allLinks.filter { item ->
            item.category.split(" ").any { it.equals(tag, ignoreCase = true) }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight()
                .testTag("folder_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = folderItem.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (itemsInFolder.isEmpty()) {
                    Text(
                        text = "Carpeta vacía.\nPuedes asignar la categoría '${tag}' a enlaces desde el editor.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(itemsInFolder) { item ->
                            val context = LocalContext.current
                            val imageModel = remember(item.img, serverUrl) {
                                com.example.data.model.resolveImageModel(context, item.img, serverUrl)
                            }
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onLinkClick(item)
                                        onDismiss()
                                    }
                                    .padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .background(Color(0xFF23272F), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.img.isNotBlank()) {
                                        AsyncImage(
                                            model = imageModel,
                                            contentDescription = item.text,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                    } else {
                                        Text(
                                            text = item.text.take(1).uppercase(),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
