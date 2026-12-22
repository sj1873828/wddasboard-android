package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.Dashboard1Item
import com.example.data.model.Dashboard2Item
import com.example.data.model.SearchEngine
import com.example.ui.DashboardUiState
import com.example.ui.DashboardViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardEditorDialog(
    uiState: DashboardUiState,
    viewModel: DashboardViewModel,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) } // 0: Dashboard 1, 1: Dashboard 2, 2: Buscadores

    var editingD1Item by remember { mutableStateOf<Dashboard1Item?>(null) }
    var editingD2Item by remember { mutableStateOf<Dashboard2Item?>(null) }
    var editingEngine by remember { mutableStateOf<SearchEngine?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .testTag("dashboard_editor_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Top Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Editor del Dashboard",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row {
                        Button(
                            onClick = {
                                viewModel.uploadToWebDav()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.testTag("save_and_upload_webdav_btn")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Guardar en WebDAV")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar")
                        }
                    }
                }

                // Tabs
                TabRow(
                    selectedTabIndex = selectedTab,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Iconos Superiores (D1)") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Lista Enlaces (D2)") }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Buscadores") }
                    )
                }

                // Tab Content
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (selectedTab) {
                        0 -> Dashboard1Editor(
                            items = uiState.dashboard1Items,
                            serverUrl = uiState.webDavConfig.serverUrl,
                            onEdit = { editingD1Item = it },
                            onDelete = { viewModel.deleteDashboard1Item(it) },
                            onMoveUp = { idx -> if (idx > 0) viewModel.moveDashboard1Item(idx, idx - 1) },
                            onMoveDown = { idx -> if (idx < uiState.dashboard1Items.size - 1) viewModel.moveDashboard1Item(idx, idx + 1) },
                            onAssignApp = { item -> viewModel.openAppPickerFor(item) },
                            onAddNew = {
                                editingD1Item = Dashboard1Item(
                                    url = "https://",
                                    img = "",
                                    name = "Nuevo Enlace"
                                )
                            }
                        )
                        1 -> Dashboard2Editor(
                            items = uiState.dashboard2Items,
                            serverUrl = uiState.webDavConfig.serverUrl,
                            onEdit = { editingD2Item = it },
                            onDelete = { viewModel.deleteDashboard2Item(it) },
                            onAddNew = {
                                editingD2Item = Dashboard2Item(
                                    url = "https://",
                                    img = "",
                                    text = "Nuevo Enlace",
                                    count = 0,
                                    category = "",
                                    pinned = false
                                )
                            }
                        )
                        2 -> SearchEnginesEditor(
                            engines = uiState.searchEngines,
                            onEdit = { editingEngine = it },
                            onDelete = { viewModel.deleteSearchEngine(it.prefix) },
                            onAddNew = {
                                editingEngine = SearchEngine(
                                    prefix = "x",
                                    name = "Buscador",
                                    baseUrl = "https://",
                                    queryParam = "q",
                                    byPath = false
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    // Sub-dialog for editing D1 item
    if (editingD1Item != null) {
        EditD1ItemDialog(
            item = editingD1Item!!,
            onSave = { updated ->
                viewModel.saveDashboard1Item(updated)
                editingD1Item = null
            },
            onDismiss = { editingD1Item = null }
        )
    }

    // Sub-dialog for editing D2 item
    if (editingD2Item != null) {
        EditD2ItemDialog(
            item = editingD2Item!!,
            onSave = { updated ->
                viewModel.saveDashboard2Item(updated)
                editingD2Item = null
            },
            onDismiss = { editingD2Item = null }
        )
    }

    // Sub-dialog for editing Search engine
    if (editingEngine != null) {
        EditEngineDialog(
            engine = editingEngine!!,
            onSave = { updated ->
                viewModel.saveSearchEngine(updated)
                editingEngine = null
            },
            onDismiss = { editingEngine = null }
        )
    }
}

@Composable
fun Dashboard1Editor(
    items: List<Dashboard1Item>,
    serverUrl: String = "",
    onEdit: (Dashboard1Item) -> Unit,
    onDelete: (Dashboard1Item) -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onAssignApp: (Dashboard1Item) -> Unit,
    onAddNew: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${items.size} elementos en el dock superior",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalButton(onClick = onAddNew) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Nuevo")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                val context = LocalContext.current
                val imageModel = remember(item.img, serverUrl) {
                    com.example.data.model.resolveImageModel(context, item.img, serverUrl)
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Reorder controls
                        Column {
                            IconButton(
                                onClick = { onMoveUp(index) },
                                enabled = index > 0,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir")
                            }
                            IconButton(
                                onClick = { onMoveDown(index) },
                                enabled = index < items.size - 1,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Bajar")
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Icon preview
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color(0xFF23272F), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (item.img.isNotBlank()) {
                                AsyncImage(
                                    model = imageModel,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            } else if (item.isFolder) {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Text(
                                    text = item.name.take(1).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (item.mappedAppName != null) {
                                Text(
                                    text = "📱 App: ${item.mappedAppName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else if (item.isFolder) {
                                Text(
                                    text = "📁 Carpeta [${item.folderTag}]",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF4CAF50)
                                )
                            } else {
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Action buttons
                        IconButton(onClick = { onAssignApp(item) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Android, contentDescription = "Asignar App Android", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { onEdit(item) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onDelete(item) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Dashboard2Editor(
    items: List<Dashboard2Item>,
    serverUrl: String = "",
    onEdit: (Dashboard2Item) -> Unit,
    onDelete: (Dashboard2Item) -> Unit,
    onAddNew: () -> Unit
) {
    var filterText by remember { mutableStateOf("") }
    val filtered = remember(filterText, items) {
        if (filterText.isBlank()) items
        else items.filter { it.text.contains(filterText, ignoreCase = true) || it.url.contains(filterText, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = filterText,
                onValueChange = { filterText = it },
                placeholder = { Text("Filtrar lista...") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }
            )
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(onClick = onAddNew) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Nuevo")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { item ->
                val context = LocalContext.current
                val imageModel = remember(item.img, serverUrl) {
                    com.example.data.model.resolveImageModel(context, item.img, serverUrl)
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.pinned) {
                            Icon(Icons.Default.Star, contentDescription = "Fijado", tint = Color(0xFFFFB300), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                        }

                        if (item.img.isNotBlank()) {
                            AsyncImage(
                                model = imageModel,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.text,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "${item.count} clics • Cat: ${if (item.category.isBlank()) "ninguna" else item.category}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(onClick = { onEdit(item) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onDelete(item) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchEnginesEditor(
    engines: List<SearchEngine>,
    onEdit: (SearchEngine) -> Unit,
    onDelete: (SearchEngine) -> Unit,
    onAddNew: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${engines.size} buscadores configurados",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalButton(onClick = onAddNew) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Nuevo")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(engines, key = { it.prefix }) { engine ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "!${engine.prefix}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = engine.name,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = engine.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(onClick = { onEdit(engine) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onDelete(engine) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

// Dialog for editing single Dashboard1 Item
@Composable
fun EditD1ItemDialog(
    item: Dashboard1Item,
    onSave: (Dashboard1Item) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(item.name) }
    var url by remember { mutableStateOf(item.url) }
    var img by remember { mutableStateOf(item.img) }
    var isFolder by remember { mutableStateOf(item.isFolder) }
    var folderTag by remember { mutableStateOf(if (item.isFolder) item.folderTag else "social") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item.name.isBlank()) "Nuevo Elemento Dock" else "Editar Elemento Dock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre / Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = isFolder,
                        onCheckedChange = { isFolder = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Es una Carpeta (Colección)")
                }

                if (isFolder) {
                    OutlinedTextField(
                        value = folderTag,
                        onValueChange = { folderTag = it },
                        label = { Text("Etiqueta de Carpeta (Tag)") },
                        placeholder = { Text("ej: social, dev, tools") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL de Destino") },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = img,
                    onValueChange = { img = it },
                    label = { Text("URL del Icono (opcional)") },
                    placeholder = { Text("https://... o icono") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalUrl = if (isFolder) "CATEGORY:$folderTag" else url
                    onSave(
                        item.copy(
                            name = name,
                            url = finalUrl,
                            img = img,
                            isFolder = isFolder,
                            folderTag = if (isFolder) folderTag else ""
                        )
                    )
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

// Dialog for editing single Dashboard2 Item
@Composable
fun EditD2ItemDialog(
    item: Dashboard2Item,
    onSave: (Dashboard2Item) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(item.text) }
    var url by remember { mutableStateOf(item.url) }
    var img by remember { mutableStateOf(item.img) }
    var category by remember { mutableStateOf(item.category) }
    var pinned by remember { mutableStateOf(item.pinned) }
    var count by remember { mutableStateOf(item.count.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item.text.isBlank()) "Nuevo Enlace" else "Editar Enlace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = img,
                    onValueChange = { img = it },
                    label = { Text("URL Imagen / Favicon") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Categorías (separadas por espacio)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = pinned, onCheckedChange = { pinned = it })
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Fijado ★")
                    }

                    OutlinedTextField(
                        value = count,
                        onValueChange = { count = it },
                        label = { Text("Clics") },
                        singleLine = true,
                        modifier = Modifier.width(100.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        item.copy(
                            text = text,
                            url = url,
                            img = img,
                            category = category,
                            pinned = pinned,
                            count = count.toIntOrNull() ?: 0
                        )
                    )
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

// Dialog for editing single Search engine
@Composable
fun EditEngineDialog(
    engine: SearchEngine,
    onSave: (SearchEngine) -> Unit,
    onDismiss: () -> Unit
) {
    var prefix by remember { mutableStateOf(engine.prefix) }
    var name by remember { mutableStateOf(engine.name) }
    var baseUrl by remember { mutableStateOf(engine.baseUrl) }
    var queryParam by remember { mutableStateOf(engine.queryParam) }
    var byPath by remember { mutableStateOf(engine.byPath) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar Buscador") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { prefix = it },
                    label = { Text("Prefijo (ej: g, yt, ddg)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre del Buscador") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("URL Base") },
                    placeholder = { Text("https://www.google.com/search") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = queryParam,
                    onValueChange = { queryParam = it },
                    label = { Text("Parámetro Query (ej: q)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = byPath, onCheckedChange = { byPath = it })
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Búsqueda por Ruta (path/query)")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        engine.copy(
                            prefix = prefix.trim(),
                            name = name.trim(),
                            baseUrl = baseUrl.trim(),
                            queryParam = queryParam.trim(),
                            byPath = byPath
                        )
                    )
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
