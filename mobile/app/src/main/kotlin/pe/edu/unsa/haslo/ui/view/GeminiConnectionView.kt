package pe.edu.unsa.haslo.ui.view

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.ui.theme.LocalHasloColors

@Composable
fun GeminiConnectionView(
    apiKey: String,
    checking: Boolean,
    checkResult: String?,
    models: List<String>,
    preferredModel: String,
    connectionMode: ConnectionMode,
    onSave: (String) -> Unit,
    onCheck: (String) -> Unit,
    onSelectModel: (String) -> Unit,
) {
    val colors = LocalHasloColors.current
    var draft by remember(apiKey) { mutableStateOf(apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Eliminar clave de Gemini") },
        text = { Text("La app dejará de usar Gemini cuando la PC no esté disponible.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; draft = ""; onSave("") }) { Text("Eliminar") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("IA PARA TU MÓVIL", style = MaterialTheme.typography.labelSmall, color = colors.glowColor)
                Text("Conectar una IA", style = MaterialTheme.typography.headlineLarge, color = colors.textPrimary)
                Text("Haslo usa primero la IA de tu PC. Si la PC está desconectada, puede consultar Gemini directamente desde este teléfono.",
                    style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
            }
        }
        item {
            Surface(
                shape = RoundedCornerShape(20.dp), color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.border), modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Google Gemini", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text(if (apiKey.isBlank()) "Sin clave configurada" else "Clave guardada de forma cifrada en este teléfono",
                        style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
                    OutlinedTextField(
                        value = draft, onValueChange = { draft = it },
                        label = { Text("API key de Gemini") },
                        visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Ocultar clave" else "Mostrar clave") }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onSave(draft) }, enabled = draft.isNotBlank() && draft != apiKey,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.glowColor),
                            modifier = Modifier.weight(1f)) { Text("Guardar", color = Color.White) }
                        OutlinedButton(onClick = { onCheck(draft) }, enabled = draft.isNotBlank() && !checking,
                            modifier = Modifier.weight(1f)) { Text(if (checking) "Comprobando…" else "Comprobar") }
                    }
                    if (apiKey.isNotBlank()) TextButton(onClick = { confirmDelete = true }) { Text("Eliminar clave") }
                    checkResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary) }
                    Text("Modelo para conversaciones", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    androidx.compose.foundation.layout.Box {
                        OutlinedButton(onClick = { modelMenuOpen = true }, enabled = models.isNotEmpty()) {
                            Text(if (preferredModel.isBlank()) "Automático · modelos Flash" else preferredModel)
                        }
                        DropdownMenu(expanded = modelMenuOpen, onDismissRequest = { modelMenuOpen = false }) {
                            DropdownMenuItem(text = { Text("Automático · modelos Flash") }, onClick = { onSelectModel(""); modelMenuOpen = false })
                            models.forEach { model ->
                                DropdownMenuItem(text = { Text(model) }, onClick = { onSelectModel(model); modelMenuOpen = false })
                            }
                        }
                    }
                    if (models.isEmpty() && apiKey.isNotBlank()) Text("Pulsa Comprobar para cargar los modelos de esta clave.", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(18.dp), color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.border), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cómo funciona", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text("1. PC conectada: usa la IA y herramientas de Haslo Desktop.\n2. PC desconectada: usa Gemini con internet si guardaste una clave.\n3. Sin internet: puedes consultar los chats guardados.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
                    Text(if (connectionMode == ConnectionMode.PC_ONLINE) "Ahora: PC conectada" else if (apiKey.isNotBlank()) "Ahora: Gemini disponible con internet" else "Ahora: solo historial local",
                        style = MaterialTheme.typography.labelLarge, color = colors.glowColor)
                    Text("Gemini es un servicio en línea; esta opción no instala un modelo dentro del teléfono. El modo automático prioriza Flash. Elige otro modelo solo si conoces su cuota y posible costo. La comprobación hace una consulta breve y puede consumir cuota.",
                        style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                }
            }
        }
    }
}
