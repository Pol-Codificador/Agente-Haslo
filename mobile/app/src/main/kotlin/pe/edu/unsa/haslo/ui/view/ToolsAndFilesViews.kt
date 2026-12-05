package pe.edu.unsa.haslo.ui.view

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pe.edu.unsa.haslo.controller.FileEditorState
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.domain.RemoteDirectoryListing
import pe.edu.unsa.haslo.domain.RemoteFileEntry
import pe.edu.unsa.haslo.domain.RemoteFileRoot
import pe.edu.unsa.haslo.domain.ToolCapability
import pe.edu.unsa.haslo.ui.theme.LocalHasloColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsBottomSheet(
    tools: List<ToolCapability>,
    onDismiss: () -> Unit,
    onSelectTool: (ToolCapability) -> Unit,
) {
    val colors = LocalHasloColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceCard,
    ) {
        ToolsCatalogContent(
            tools = tools,
            onSelectTool = {
                onDismiss()
                onSelectTool(it)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(520.dp),
        )
    }
}

@Composable
fun ToolsCatalogContent(
    tools: List<ToolCapability>,
    onSelectTool: (ToolCapability) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalHasloColors.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Todas") }

    val categories = remember(tools) {
        listOf("Todas") + tools.map { it.category }.distinct().sorted()
    }
    val filtered = remember(tools, query, selectedCategory) {
        tools.filter { tool ->
            val matchCat = selectedCategory == "Todas" || tool.category == selectedCategory
            val matchQuery = query.isBlank() ||
                tool.title.contains(query, ignoreCase = true) ||
                tool.category.contains(query, ignoreCase = true)
            matchCat && matchQuery
        }
    }

    Column(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .navigationBarsPadding(),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text("Buscar entre ${tools.size} herramientas…") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories) { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category },
                    label = { Text(category) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            items(filtered, key = { it.id }) { tool ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectTool(tool) },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colors.glowColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tool.title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            Text(
                                text = tool.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.glowColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilesExplorerView(
    connectionMode: ConnectionMode,
    roots: List<RemoteFileRoot>,
    listing: RemoteDirectoryListing?,
    editorState: FileEditorState?,
    onOpenDirectory: (String) -> Unit,
    onReadFile: (path: String, name: String) -> Unit,
    onSaveFile: (path: String, content: String) -> Unit,
    onCloseEditor: () -> Unit,
    onDownloadFile: (RemoteFileEntry) -> Unit,
    onUploadToDirectory: (String) -> Unit,
) {
    val colors = LocalHasloColors.current

    if (editorState != null) {
        var editedText by remember(editorState.path) { mutableStateOf(editorState.content) }
        AlertDialog(
            onDismissRequest = onCloseEditor,
            containerColor = colors.surfaceCard,
            title = { Text("Editar ${editorState.name}", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                )
            },
            confirmButton = {
                Button(
                    onClick = { onSaveFile(editorState.path, editedText) },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.glowColor),
                ) {
                    Text("Guardar en laptop", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = onCloseEditor) { Text("Cancelar") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (connectionMode != ConnectionMode.PC_ONLINE) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Enciende Haslo en tu laptop para explorar, descargar o modificar archivos remotos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
            return@LazyColumn
        }

        item {
            Text("Carpetas autorizadas de tu laptop", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(roots) { root ->
                    FilterChip(
                        selected = listing?.path == root.path,
                        onClick = { onOpenDirectory(root.path) },
                        label = { Text(root.label) },
                    )
                }
            }
        }

        if (listing != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (listing.parent.isNotBlank()) {
                            IconButton(onClick = { onOpenDirectory(listing.parent) }) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Subir carpeta", tint = colors.glowColor)
                            }
                        }
                        Text(
                            text = listing.path,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { onUploadToDirectory(listing.path) }) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = "Subir archivo aquí", tint = colors.glowColor)
                        }
                    }
                }
            }

            items(listing.items, key = { it.path }) { entry ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (entry.isDir) onOpenDirectory(entry.path) else onReadFile(entry.path, entry.name)
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (entry.isDir) Icons.Rounded.Folder else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = if (entry.isDir) colors.glowColor else colors.textMuted,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!entry.isDir) {
                                Text(
                                    text = formatBytes(entry.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted,
                                )
                            }
                        }
                        if (!entry.isDir) {
                            IconButton(onClick = { onReadFile(entry.path, entry.name) }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Ver o editar", tint = colors.textMuted)
                            }
                            IconButton(onClick = { onDownloadFile(entry) }) {
                                Icon(Icons.Rounded.Download, contentDescription = "Descargar", tint = colors.glowColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}
