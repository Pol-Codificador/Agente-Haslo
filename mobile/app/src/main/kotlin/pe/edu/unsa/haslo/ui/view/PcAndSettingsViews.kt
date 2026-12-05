package pe.edu.unsa.haslo.ui.view

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import pe.edu.unsa.haslo.domain.AppearanceSettings
import pe.edu.unsa.haslo.domain.AuditMetric
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.domain.HasloGlowPresets
import pe.edu.unsa.haslo.domain.MonitorPreview
import pe.edu.unsa.haslo.domain.PairedSession
import pe.edu.unsa.haslo.domain.PcTelemetry
import pe.edu.unsa.haslo.ui.theme.LocalHasloColors
import pe.edu.unsa.haslo.ui.theme.StatusDanger
import pe.edu.unsa.haslo.ui.theme.StatusOnline

@Composable
fun PcStatusView(
    telemetry: PcTelemetry,
    monitorPreview: MonitorPreview?,
    connectionMode: ConnectionMode,
    onRefresh: () -> Unit,
    onCaptureScreen: () -> Unit,
) {
    val colors = LocalHasloColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("CPU", "${telemetry.cpuPercent}%", Modifier.weight(1f))
                MetricTile("RAM", "${telemetry.ramPercent}%", Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                val batteryText = if (telemetry.batteryAvailable && telemetry.batteryPercent != null) {
                    "${telemetry.batteryPercent.toInt()}%"
                } else {
                    "Corriente"
                }
                MetricTile("Batería", batteryText, Modifier.weight(1f))
                MetricTile("Modelo IA", telemetry.lastUsedModel.ifBlank { telemetry.activeModel }, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onCaptureScreen,
                    enabled = connectionMode == ConnectionMode.PC_ONLINE,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.glowColor),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.ScreenshotMonitor, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Capturar pantalla", color = Color.White)
                }
                OutlinedButton(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar")
                }
            }
        }
        if (monitorPreview != null) {
            item {
                val bitmap = remember(monitorPreview.imageBytes) {
                    BitmapFactory.decodeByteArray(monitorPreview.imageBytes, 0, monitorPreview.imageBytes.size)
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "${monitorPreview.label} (${monitorPreview.width}×${monitorPreview.height})",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(10.dp))
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Captura de laptop",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalHasloColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary, maxLines = 1)
        }
    }
}

@Composable
fun ConnectionView(
    session: PairedSession,
    connectionMode: ConnectionMode,
    onPair: (serverUrl: String, pairCode: String, deviceName: String) -> Unit,
    onSaveCloudKey: (String) -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = LocalHasloColors.current
    var serverUrl by remember(session.serverUrl) { mutableStateOf(session.serverUrl.ifBlank { "http://192.168.1.10:8000" }) }
    var pairCode by remember { mutableStateOf("") }
    var deviceName by remember(session.deviceName) { mutableStateOf(session.deviceName.ifBlank { "Mi Android" }) }
    var cloudKey by remember(session.fallbackGeminiApiKey) { mutableStateOf(session.fallbackGeminiApiKey) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Link, contentDescription = null, tint = colors.glowColor)
                        Spacer(Modifier.width(8.dp))
                        Text("Vincular con Haslo Desktop", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    }
                    Text(
                        text = "Estado actual: ${connectionMode.name} · Usa tu IP de Tailscale (100.x.y.z) o Wi-Fi local.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                    )
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("URL de la laptop (ej. http://100.x.y.z:8000)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pairCode,
                        onValueChange = { pairCode = it },
                        label = { Text("Código de emparejamiento (HSL-XXXXXX)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = deviceName,
                        onValueChange = { deviceName = it },
                        label = { Text("Nombre de este teléfono") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onPair(serverUrl, pairCode, deviceName) },
                            enabled = serverUrl.isNotBlank() && pairCode.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.glowColor),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Vincular", color = Color.White)
                        }
                        OutlinedButton(onClick = onRefresh, shape = RoundedCornerShape(14.dp)) {
                            Text("Probar")
                        }
                    }
                    if (session.isPaired) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Desvincular laptop", color = StatusDanger)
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
                    Text("Modo respaldo cuando la laptop está apagada", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text(
                        text = "Opcional: guarda una clave de Gemini para seguir conversando en la nube si tu PC está apagada (Strategy Fallback).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                    )
                    OutlinedTextField(
                        value = cloudKey,
                        onValueChange = { cloudKey = it },
                        label = { Text("API Key Gemini (opcional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { onSaveCloudKey(cloudKey) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.glowColor),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Guardar respaldo nube", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun AppearanceView(
    appearance: AppearanceSettings,
    auditMetrics: List<AuditMetric>,
    onSetDarkTheme: (Boolean) -> Unit,
    onUpdateGlowColor: (Long) -> Unit,
    onUpdateGlowIntensity: (Float) -> Unit,
) {
    val colors = LocalHasloColors.current
    val initialHsv = remember(appearance.glowColorArgb) {
        val arr = FloatArray(3)
        android.graphics.Color.colorToHSV(Color(appearance.glowColorArgb).toArgb(), arr)
        arr
    }
    var hue by remember(appearance.glowColorArgb) { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember(appearance.glowColorArgb) { mutableFloatStateOf(initialHsv[1].coerceAtLeast(0.35f)) }
    var value by remember(appearance.glowColorArgb) { mutableFloatStateOf(initialHsv[2].coerceAtLeast(0.55f)) }

    fun pushCustomHsv(h: Float, s: Float, v: Float) {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
        onUpdateGlowColor(argb.toLong() and 0xFFFFFFFFL)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tema oscuro", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        Text("Agradable a la vista con contraste calibrado", style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
                    }
                    Switch(checked = appearance.darkTheme, onCheckedChange = onSetDarkTheme)
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.glowColor.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = colors.glowColor)
                        Spacer(Modifier.width(8.dp))
                        Text("Color del resplandor inferior", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    }
                    Text(
                        text = "Ajusta la luz ambiental inferior del chat a cualquier color que prefieras.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(HasloGlowPresets.defaults) { preset ->
                            val selected = preset.colorArgb == appearance.glowColorArgb
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.colorArgb))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) Color.White else colors.border,
                                        shape = CircleShape,
                                    )
                                    .clickable { onUpdateGlowColor(preset.colorArgb) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = preset.name, tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }

                    Text("Matiz libre (${hue.toInt()}°)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Slider(
                        value = hue,
                        onValueChange = {
                            hue = it
                            pushCustomHsv(hue, sat, value)
                        },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(thumbColor = colors.glowColor, activeTrackColor = colors.glowColor),
                    )

                    Text("Saturación (${(sat * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Slider(
                        value = sat,
                        onValueChange = {
                            sat = it
                            pushCustomHsv(hue, sat, value)
                        },
                        valueRange = 0.1f..1f,
                        colors = SliderDefaults.colors(thumbColor = colors.glowColor, activeTrackColor = colors.glowColor),
                    )

                    Text("Intensidad del resplandor (${(appearance.glowIntensity * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Slider(
                        value = appearance.glowIntensity,
                        onValueChange = onUpdateGlowIntensity,
                        valueRange = 0.15f..1f,
                        colors = SliderDefaults.colors(thumbColor = colors.glowColor, activeTrackColor = colors.glowColor),
                    )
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Auditoría de transporte (Decorator)", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    if (auditMetrics.isEmpty()) {
                        Text("Aún no se han registrado operaciones.", style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
                    } else {
                        auditMetrics.take(6).forEach { metric ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (metric.success) StatusOnline else StatusDanger),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${metric.operation} · ${metric.strategyName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text("${metric.durationMs} ms", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}
