package pe.edu.unsa.haslo.ui.view

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import pe.edu.unsa.haslo.domain.AutomationAlert
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.ui.theme.LocalHasloColors
import pe.edu.unsa.haslo.ui.theme.StatusDanger

/**
 * Zona de Automatizaciones al lado del Chat (equivalente a "Tareas" en Gemini).
 * Controla alertas proactivas del Watchdog y modos de entorno de trabajo en la laptop.
 */
@Composable
fun AutomationsView(
    alerts: List<AutomationAlert>,
    connectionMode: ConnectionMode,
    onCreateAlert: (conditionType: String, targetValue: String, message: String) -> Unit,
    onCancelAlert: (Int) -> Unit,
    onActivateWorkspaceMode: (String) -> Unit,
) {
    val colors = LocalHasloColors.current
    val modes = remember { listOf("Estudio", "Universidad", "Concentración", "Cine") }
    val alertTypes = remember {
        listOf(
            "timer" to "Temporizador",
            "battery" to "Batería",
            "process" to "Proceso PC",
            "dutic" to "DUTIC",
        )
    }

    var selectedType by remember { mutableStateOf("timer") }
    var targetValue by remember { mutableStateOf("15m") }
    var message by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Modos de trabajo en la laptop",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(modes) { mode ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.border),
                            onClick = { onActivateWorkspaceMode(mode) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = colors.glowColor,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(mode, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Alarm, contentDescription = null, tint = colors.glowColor)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Nueva automatización",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(alertTypes) { (key, label) ->
                            FilterChip(
                                selected = selectedType == key,
                                onClick = {
                                    selectedType = key
                                    targetValue = when (key) {
                                        "timer" -> "15m"
                                        "battery" -> "20"
                                        "process" -> "code.exe"
                                        else -> "60m"
                                    }
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = targetValue,
                        onValueChange = { targetValue = it },
                        label = { Text("Objetivo (ej. 15m, 20%, nombre.exe)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Recordatorio o aviso") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onCreateAlert(selectedType, targetValue.trim(), message.trim().ifEmpty { "Aviso de Haslo" })
                            message = ""
                        },
                        enabled = connectionMode == ConnectionMode.PC_ONLINE && targetValue.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.glowColor),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (connectionMode == ConnectionMode.PC_ONLINE) "Programar en mi laptop" else "Conecta tu laptop para programar",
                            color = Color.White,
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Automatizaciones activas (${alerts.size})",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
        }

        if (alerts.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No hay alertas activas en el vigilante de tu PC.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(alerts, key = { it.id }) { alert ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = colors.glowColor,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = alert.message.ifBlank { "${alert.conditionType}: ${alert.targetValue}" },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = "${alert.conditionType.uppercase()} · ${alert.detail.ifBlank { alert.status }}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textMuted,
                            )
                        }
                        IconButton(onClick = { onCancelAlert(alert.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Cancelar", tint = StatusDanger)
                        }
                    }
                }
            }
        }
    }
}
