package pe.edu.unsa.haslo.ui.view

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pe.edu.unsa.haslo.R
import pe.edu.unsa.haslo.controller.HasloUiState
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.domain.ChatMessage
import pe.edu.unsa.haslo.ui.theme.LocalHasloColors
import pe.edu.unsa.haslo.ui.theme.StatusDanger

@Composable
fun ChatView(
    state: HasloUiState,
    isRecordingVoice: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onToggleVoice: () -> Unit,
    onOpenToolsSheet: () -> Unit,
    onOpenFiles: () -> Unit,
    onCaptureScreen: () -> Unit,
    onUploadFileClick: () -> Unit,
    onQuickPrompt: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    var plusMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(state.messages.size, state.isSending) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (state.messages.isEmpty()) {
                GeminiEmptyGreeting(
                    connectionMode = state.connectionMode,
                    onQuickPrompt = onQuickPrompt,
                    onOpenToolsSheet = onOpenToolsSheet,
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(state.messages, key = { it.id }) { message ->
                        ChatBubbleRow(message = message)
                    }
                    if (state.isSending) {
                        item(key = "thinking") {
                            ThinkingPulseRow()
                        }
                    }
                }
            }
        }

        AnimatedPlusActionTray(
            visible = plusMenuExpanded,
            onTools = {
                plusMenuExpanded = false
                onOpenToolsSheet()
            },
            onFiles = {
                plusMenuExpanded = false
                onOpenFiles()
            },
            onCapture = {
                plusMenuExpanded = false
                onCaptureScreen()
            },
            onUpload = {
                plusMenuExpanded = false
                onUploadFileClick()
            },
        )

        FloatingGeminiComposer(
            draft = state.draftPrompt,
            isSending = state.isSending,
            isRecordingVoice = isRecordingVoice,
            plusExpanded = plusMenuExpanded,
            onDraftChange = onDraftChange,
            onTogglePlus = { plusMenuExpanded = !plusMenuExpanded },
            onToggleVoice = onToggleVoice,
            onSend = {
                plusMenuExpanded = false
                onSend()
            },
        )
    }
}

@Composable
private fun GeminiEmptyGreeting(
    connectionMode: ConnectionMode,
    onQuickPrompt: (String) -> Unit,
    onOpenToolsSheet: () -> Unit,
) {
    val colors = LocalHasloColors.current
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(60)
        visible = true
    }

    val quickChips = remember {
        listOf(
            "Tareas de Classroom y DUTIC" to "¿Qué tareas tengo pendientes en Classroom y DUTIC esta semana?",
            "Estado de mi laptop" to "Dame el estado actual de mi laptop (CPU, RAM y batería).",
            "Resumen de PDF" to "Busca el PDF más reciente en mis descargas y resúmelo.",
            "Modo estudio" to "Activa el modo estudio en mi computadora.",
        )
    }

    val subtitle = when (connectionMode) {
        ConnectionMode.PC_ONLINE -> "Conectado a tu laptop · 37 herramientas disponibles"
        ConnectionMode.CLOUD_FALLBACK -> "Laptop apagada · Conversando en modo nube"
        ConnectionMode.OFFLINE_CACHE -> "Sin conexión a la laptop · Vincula tu PC en Conexión"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(420)) + scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.glowColor.copy(alpha = 0.14f))
                    .border(1.dp, colors.glowColor.copy(alpha = 0.35f), RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.haslo_symbol),
                    contentDescription = "Haslo",
                    modifier = Modifier.size(46.dp),
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(480, delayMillis = 80)) + expandVertically(),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Hola, ¿qué hacemos hoy?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(520, delayMillis = 160)),
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) {
                items(quickChips) { (label, prompt) ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceCard.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier.clickable { onQuickPrompt(prompt) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = colors.glowColor,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                            )
                        }
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.glowColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, colors.glowColor.copy(alpha = 0.35f)),
                        modifier = Modifier.clickable { onOpenToolsSheet() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Build,
                                contentDescription = null,
                                tint = colors.glowColor,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Explorar herramientas",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleRow(message: ChatMessage) {
    val colors = LocalHasloColors.current
    if (message.isUser) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
                color = colors.glowColor.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
                border = BorderStroke(1.dp, colors.glowColor.copy(alpha = 0.35f)),
                modifier = Modifier.widthIn(max = 310.dp),
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                )
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.glowColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Haslo",
                    tint = colors.glowColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary,
                )
                if (message.model.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    val latency = message.durationMs?.let { " · ${it} ms" }.orEmpty()
                    Text(
                        text = "${message.model}$latency",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ThinkingPulseRow() {
    val colors = LocalHasloColors.current
    val transition = rememberInfiniteTransition(label = "thinking")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "thinking_alpha",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(colors.glowColor.copy(alpha = alpha * 0.3f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = colors.glowColor.copy(alpha = alpha),
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "Haslo está trabajando…",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textMuted.copy(alpha = alpha),
        )
    }
}

@Composable
private fun AnimatedPlusActionTray(
    visible: Boolean,
    onTools: () -> Unit,
    onFiles: () -> Unit,
    onCapture: () -> Unit,
    onUpload: () -> Unit,
) {
    val colors = LocalHasloColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy)),
        exit = fadeOut(tween(150)) + shrinkVertically(),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceCard.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, colors.glowColor.copy(alpha = 0.32f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                PlusQuickTile(Icons.Rounded.Build, "Herramientas", onTools)
                PlusQuickTile(Icons.Rounded.FolderOpen, "Archivos PC", onFiles)
                PlusQuickTile(Icons.Rounded.ScreenshotMonitor, "Captura PC", onCapture)
                PlusQuickTile(Icons.Rounded.UploadFile, "Subir a PC", onUpload)
            }
        }
    }
}

@Composable
private fun PlusQuickTile(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalHasloColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.glowColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = colors.glowColor, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textPrimary,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun FloatingGeminiComposer(
    draft: String,
    isSending: Boolean,
    isRecordingVoice: Boolean,
    plusExpanded: Boolean,
    onDraftChange: (String) -> Unit,
    onTogglePlus: () -> Unit,
    onToggleVoice: () -> Unit,
    onSend: () -> Unit,
) {
    val colors = LocalHasloColors.current
    val plusRotation by animateFloatAsState(
        targetValue = if (plusExpanded) 45f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "plus_rotation",
    )
    val canSend = draft.isNotBlank() && !isSending
    val sendScale by animateFloatAsState(
        targetValue = if (canSend) 1f else 0.85f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "send_scale",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        shape = RoundedCornerShape(28.dp),
        color = colors.surfaceElevated.copy(alpha = 0.94f),
        border = BorderStroke(
            width = 1.dp,
            color = if (plusExpanded || isRecordingVoice) colors.glowColor.copy(alpha = 0.65f) else colors.border,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onTogglePlus,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (plusExpanded) colors.glowColor.copy(alpha = 0.22f) else Color.Transparent),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Herramientas y acciones",
                    tint = if (plusExpanded) colors.glowColor else colors.textPrimary,
                    modifier = Modifier.rotate(plusRotation),
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = if (isRecordingVoice) "Grabando nota de voz…" else "Pregúntale a Haslo…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isRecordingVoice) StatusDanger else colors.textMuted,
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.glowColor),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            IconButton(
                onClick = onToggleVoice,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (isRecordingVoice) StatusDanger.copy(alpha = 0.2f) else Color.Transparent),
            ) {
                Icon(
                    imageVector = if (isRecordingVoice) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (isRecordingVoice) "Detener grabación" else "Nota de voz",
                    tint = if (isRecordingVoice) StatusDanger else colors.textMuted,
                )
            }

            AnimatedVisibility(
                visible = canSend,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.7f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.7f),
            ) {
                IconButton(
                    onClick = onSend,
                    modifier = Modifier
                        .size(42.dp)
                        .scale(sendScale)
                        .clip(CircleShape)
                        .background(colors.glowColor),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = "Enviar",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}
