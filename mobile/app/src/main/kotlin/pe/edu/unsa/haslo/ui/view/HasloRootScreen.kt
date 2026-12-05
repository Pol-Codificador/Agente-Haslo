package pe.edu.unsa.haslo.ui.view

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pe.edu.unsa.haslo.R
import pe.edu.unsa.haslo.controller.HasloCommand
import pe.edu.unsa.haslo.controller.HasloUiState
import pe.edu.unsa.haslo.domain.AppSection
import pe.edu.unsa.haslo.domain.AppearanceSettings
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.domain.RemoteFileEntry
import pe.edu.unsa.haslo.ui.theme.HasloTheme
import pe.edu.unsa.haslo.ui.theme.LocalHasloColors
import pe.edu.unsa.haslo.ui.theme.StatusCloud
import pe.edu.unsa.haslo.ui.theme.StatusOffline
import pe.edu.unsa.haslo.ui.theme.StatusOnline

@Composable
fun HasloRootScreen(
    state: HasloUiState,
    isRecordingVoice: Boolean,
    onDraftChange: (String) -> Unit,
    onCommand: (HasloCommand) -> Unit,
    onToggleVoice: () -> Unit,
    onDownloadFile: (RemoteFileEntry) -> Unit,
    onRequestUploadFile: (targetDirectory: String?) -> Unit,
) {
    val colors = LocalHasloColors.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showToolsSheet by remember { mutableStateOf(false) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            HasloDrawerContent(
                state = state,
                onSelectSection = { section ->
                    onCommand(HasloCommand.Navigate(section))
                    scope.launch { drawerState.close() }
                },
                onNewChat = {
                    onCommand(HasloCommand.NewChat)
                    scope.launch { drawerState.close() }
                },
                onOpenChat = { id ->
                    onCommand(HasloCommand.OpenChat(id))
                    scope.launch { drawerState.close() }
                },
                onDeleteChat = { id -> onCommand(HasloCommand.DeleteChat(id)) },
            )
        },
    ) {
        AmbientGlowBackground(isActiveThinking = state.isSending) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                HasloTopBar(
                    section = state.section,
                    connectionMode = state.connectionMode,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onSelectPrimaryTab = { onCommand(HasloCommand.Navigate(it)) },
                    onOpenConnection = { onCommand(HasloCommand.Navigate(AppSection.CONNECTION)) },
                    onNewChat = { onCommand(HasloCommand.NewChat) },
                )

                AnimatedVisibility(
                    visible = state.statusBanner != null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(160)),
                ) {
                    val banner = state.statusBanner.orEmpty()
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surfaceElevated,
                        border = BorderStroke(1.dp, colors.glowColor.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onCommand(HasloCommand.DismissBanner) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cerrar aviso", tint = colors.textMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Crossfade(
                    targetState = state.section,
                    animationSpec = tween(220),
                    label = "section_crossfade",
                    modifier = Modifier.weight(1f),
                ) { currentSection ->
                    when (currentSection) {
                        AppSection.CHAT -> ChatView(
                            state = state,
                            isRecordingVoice = isRecordingVoice,
                            onDraftChange = onDraftChange,
                            onSend = { onCommand(HasloCommand.SendPrompt(state.draftPrompt)) },
                            onToggleVoice = onToggleVoice,
                            onOpenToolsSheet = { showToolsSheet = true },
                            onOpenFiles = { onCommand(HasloCommand.Navigate(AppSection.FILES)) },
                            onCaptureScreen = { onCommand(HasloCommand.CaptureScreen) },
                            onUploadFileClick = { onRequestUploadFile(null) },
                            onQuickPrompt = { onCommand(HasloCommand.SendPrompt(it)) },
                        )

                        AppSection.AUTOMATIONS -> AutomationsView(
                            alerts = state.alerts,
                            connectionMode = state.connectionMode,
                            onCreateAlert = { type, target, msg ->
                                onCommand(HasloCommand.CreateAutomation(type, target, msg))
                            },
                            onCancelAlert = { onCommand(HasloCommand.CancelAutomation(it)) },
                            onActivateWorkspaceMode = { onCommand(HasloCommand.ActivateWorkspaceMode(it)) },
                        )

                        AppSection.TOOLS -> ToolsCatalogContent(
                            tools = state.tools,
                            onSelectTool = { onCommand(HasloCommand.PickTool(it)) },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 8.dp),
                        )

                        AppSection.FILES -> FilesExplorerView(
                            connectionMode = state.connectionMode,
                            roots = state.fileRoots,
                            listing = state.directoryListing,
                            editorState = state.fileEditor,
                            onOpenDirectory = { onCommand(HasloCommand.OpenDirectory(it)) },
                            onReadFile = { path, name -> onCommand(HasloCommand.ReadFilePreview(path, name)) },
                            onSaveFile = { path, content -> onCommand(HasloCommand.SaveFileContent(path, content)) },
                            onCloseEditor = { onCommand(HasloCommand.CloseFileEditor) },
                            onDownloadFile = onDownloadFile,
                            onUploadToDirectory = { dir -> onRequestUploadFile(dir) },
                        )

                        AppSection.PC_STATUS -> PcStatusView(
                            telemetry = state.telemetry,
                            monitorPreview = state.monitorPreview,
                            connectionMode = state.connectionMode,
                            onRefresh = { onCommand(HasloCommand.RefreshAll) },
                            onCaptureScreen = { onCommand(HasloCommand.CaptureScreen) },
                        )

                        AppSection.CONNECTION -> ConnectionView(
                            session = state.session,
                            connectionMode = state.connectionMode,
                            onPair = { url, code, name -> onCommand(HasloCommand.PairWithPc(url, code, name)) },
                            onSaveCloudKey = { onCommand(HasloCommand.SaveCloudFallbackKey(it)) },
                            onDisconnect = { onCommand(HasloCommand.DisconnectPc) },
                            onRefresh = { onCommand(HasloCommand.RefreshAll) },
                        )

                        AppSection.APPEARANCE -> AppearanceView(
                            appearance = state.appearance,
                            auditMetrics = state.auditMetrics,
                            onSetDarkTheme = { onCommand(HasloCommand.SetDarkTheme(it)) },
                            onUpdateGlowColor = { onCommand(HasloCommand.UpdateGlowColor(it)) },
                            onUpdateGlowIntensity = { onCommand(HasloCommand.UpdateGlowIntensity(it)) },
                        )
                    }
                }
            }
        }
    }

    if (showToolsSheet) {
        ToolsBottomSheet(
            tools = state.tools,
            onDismiss = { showToolsSheet = false },
            onSelectTool = { onCommand(HasloCommand.PickTool(it)) },
        )
    }
}

@Composable
private fun HasloTopBar(
    section: AppSection,
    connectionMode: ConnectionMode,
    onOpenDrawer: () -> Unit,
    onSelectPrimaryTab: (AppSection) -> Unit,
    onOpenConnection: () -> Unit,
    onNewChat: () -> Unit,
) {
    val colors = LocalHasloColors.current
    val statusDotColor = when (connectionMode) {
        ConnectionMode.PC_ONLINE -> StatusOnline
        ConnectionMode.CLOUD_FALLBACK -> StatusCloud
        ConnectionMode.OFFLINE_CACHE -> StatusOffline
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier.size(46.dp),
        ) {
            TwoLineMenuIcon(tint = colors.textPrimary)
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            if (section == AppSection.CHAT || section == AppSection.AUTOMATIONS) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surfaceCard.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, colors.border),
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        SegmentedPillTab(
                            label = "Chat",
                            selected = section == AppSection.CHAT,
                            onClick = { onSelectPrimaryTab(AppSection.CHAT) },
                        )
                        SegmentedPillTab(
                            label = "Automatizaciones",
                            selected = section == AppSection.AUTOMATIONS,
                            onClick = { onSelectPrimaryTab(AppSection.AUTOMATIONS) },
                        )
                    }
                }
            } else {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenConnection),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusDotColor),
                )
            }
            IconButton(
                onClick = onNewChat,
                modifier = Modifier.size(42.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Nuevo chat", tint = colors.textPrimary)
            }
        }
    }
}

@Composable
private fun SegmentedPillTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalHasloColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) colors.glowColor.copy(alpha = 0.22f) else Color.Transparent,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.textPrimary else colors.textMuted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/**
 * Icono minimalista de 2 líneas arriba a la izquierda (estilo Gemini nativo).
 */
@Composable
private fun TwoLineMenuIcon(tint: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val stroke = 2.4.dp.toPx()
        drawLine(
            color = tint,
            start = Offset(2f, size.height * 0.34f),
            end = Offset(size.width - 2f, size.height * 0.34f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(2f, size.height * 0.68f),
            end = Offset(size.width * 0.72f, size.height * 0.68f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun HasloDrawerContent(
    state: HasloUiState,
    onSelectSection: (AppSection) -> Unit,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onDeleteChat: (String) -> Unit,
) {
    val colors = LocalHasloColors.current
    val navItems: List<Pair<AppSection, ImageVector>> = listOf(
        AppSection.CHAT to Icons.Rounded.ChatBubbleOutline,
        AppSection.AUTOMATIONS to Icons.Rounded.Bolt,
        AppSection.TOOLS to Icons.Rounded.Build,
        AppSection.FILES to Icons.Rounded.FolderOpen,
        AppSection.PC_STATUS to Icons.Rounded.MonitorHeart,
        AppSection.CONNECTION to Icons.Rounded.Link,
        AppSection.APPEARANCE to Icons.Rounded.Palette,
    )

    ModalDrawerSheet(
        drawerContainerColor = colors.surfaceCard,
        modifier = Modifier
            .width(304.dp)
            .fillMaxHeight(),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 12.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.haslo_symbol),
                        contentDescription = "Haslo",
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Haslo", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                        Text(
                            text = when (state.connectionMode) {
                                ConnectionMode.PC_ONLINE -> "PC en línea"
                                ConnectionMode.CLOUD_FALLBACK -> "Respaldo nube"
                                ConnectionMode.OFFLINE_CACHE -> "Modo caché local"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                        )
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.glowColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, colors.glowColor.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNewChat),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.glowColor)
                        Spacer(Modifier.width(10.dp))
                        Text("Nuevo chat", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            items(navItems) { (section, icon) ->
                val selected = state.section == section
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) colors.surfaceElevated else Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSection(section) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = section.title,
                            tint = if (selected) colors.glowColor else colors.textMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) colors.textPrimary else colors.textMuted,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = colors.border)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "HISTORIAL DE CHATS",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            if (state.chats.isEmpty()) {
                item {
                    Text(
                        text = "Tus conversaciones sincronizadas con Haslo Desktop aparecerán aquí.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            } else {
                items(state.chats, key = { it.id }) { chat ->
                    val active = state.activeChatId == chat.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) colors.glowColor.copy(alpha = 0.14f) else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChat(chat.id) },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = chat.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (active) colors.textPrimary else colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onDeleteChat(chat.id) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Eliminar chat",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HasloRootPreview() {
    HasloTheme(appearance = AppearanceSettings(darkTheme = true, glowColorArgb = 0xFF3B82F6)) {
        HasloRootScreen(
            state = HasloUiState(connectionMode = ConnectionMode.PC_ONLINE),
            isRecordingVoice = false,
            onDraftChange = {},
            onCommand = {},
            onToggleVoice = {},
            onDownloadFile = {},
            onRequestUploadFile = {},
        )
    }
}
