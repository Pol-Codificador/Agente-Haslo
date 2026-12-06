package pe.edu.unsa.haslo.ui.view

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import pe.edu.unsa.haslo.model.LocalReminder
import pe.edu.unsa.haslo.model.LocalReminders
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
internal fun LocalRemindersPanel() {
    val context = LocalContext.current
    val store = remember(context) { LocalReminders(context.applicationContext) }
    var reminders by remember { mutableStateOf(store.list()) }
    var editor by remember { mutableStateOf<LocalReminder?>(null) }
    var deleting by remember { mutableStateOf<LocalReminder?>(null) }
    var notificationsAllowed by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var exactAllowed by remember { mutableStateOf(store.exactAllowed()) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        exactAllowed = store.exactAllowed()
    }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Recordatorios en este móvil", style = MaterialTheme.typography.titleMedium)
        Button(onClick = { editor = LocalReminder("", System.currentTimeMillis() + 3_600_000) }) {
            Text("Nuevo recordatorio")
        }
        if (!notificationsAllowed) {
            Text("Activa las notificaciones para recibir los avisos.")
            TextButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    settings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            }) { Text("Activar notificaciones") }
            TextButton(onClick = {
                settings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }) { Text("Abrir ajustes de notificaciones") }
        }
        if (!exactAllowed && Build.VERSION.SDK_INT >= 31) {
            Text("Sin permiso de alarmas exactas, Android puede retrasar el aviso.")
            TextButton(onClick = {
                settings.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.fromParts("package", context.packageName, null)))
            }) { Text("Permitir alarmas exactas") }
        }
        reminders.forEach { reminder ->
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(reminder.title)
                    Text(format.format(Date(reminder.at)), style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { editor = reminder }) { Text("Editar") }
                        TextButton(onClick = { deleting = reminder }) { Text("Eliminar") }
                    }
                }
            }
        }
    }
    deleting?.let { reminder ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Eliminar recordatorio") },
            text = { Text(reminder.title) },
            confirmButton = {
                TextButton(onClick = {
                    store.remove(reminder.id)
                    reminders = store.list()
                    deleting = null
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
    editor?.let { draft ->
        var error by remember(draft.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editor = null },
            title = { Text("Programar recordatorio") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(draft.title, { editor = draft.copy(title = it) }, label = { Text("Tarea o aviso") })
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Switch(checked = draft.sound, onCheckedChange = { editor = draft.copy(sound = it) })
                        Text("Sonido")
                    }
                    OutlinedButton(onClick = {
                        val date = Calendar.getInstance().apply { timeInMillis = draft.at }
                        DatePickerDialog(context, { _, year, month, day ->
                            date.set(year, month, day)
                            TimePickerDialog(context, { _, hour, minute ->
                                date.set(Calendar.HOUR_OF_DAY, hour)
                                date.set(Calendar.MINUTE, minute)
                                date.set(Calendar.SECOND, 0)
                                date.set(Calendar.MILLISECOND, 0)
                                editor = draft.copy(at = date.timeInMillis)
                            }, date.get(Calendar.HOUR_OF_DAY), date.get(Calendar.MINUTE), true).show()
                        }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH)).show()
                    }) { Text(format.format(Date(draft.at))) }
                    if (error) Text("Escribe un aviso y elige una fecha futura.", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (draft.title.isBlank() || draft.at <= System.currentTimeMillis()) {
                        error = true
                    } else {
                        store.save(draft.copy(title = draft.title.trim()))
                        reminders = store.list()
                        editor = null
                    }
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editor = null }) { Text("Cancelar") } },
        )
    }
}
