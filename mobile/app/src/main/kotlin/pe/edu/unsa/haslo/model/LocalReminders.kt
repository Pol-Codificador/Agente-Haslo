package pe.edu.unsa.haslo.model

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import pe.edu.unsa.haslo.MainActivity
import java.util.UUID

@Serializable
data class LocalReminder(
    val title: String,
    val at: Long,
    val id: String = UUID.randomUUID().toString(),
    val sound: Boolean = true,
)

class LocalReminders(private val context: Context) {
    private val prefs = context.getSharedPreferences("local_reminders", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun list(): List<LocalReminder> =
        Json.decodeFromString<List<LocalReminder>>(prefs.getString("items", "[]") ?: "[]").sortedBy { it.at }

    private fun persist(items: List<LocalReminder>) {
        check(prefs.edit().putString("items", Json.encodeToString(items)).commit())
    }

    fun save(reminder: LocalReminder) {
        require(reminder.title.isNotBlank() && reminder.at > System.currentTimeMillis())
        persist(list().filterNot { it.id == reminder.id } + reminder)
        schedule(reminder)
    }

    fun remove(id: String) {
        persist(list().filterNot { it.id == id })
        alarms.cancel(alarmIntent(id))
    }

    fun exactAllowed(): Boolean =
        Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    private fun alarmIntent(id: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction("pe.edu.unsa.haslo.REMINDER")
            .setData(Uri.fromParts("haslo-reminder", id, null))
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    @SuppressLint("ScheduleExactAlarm")
    fun schedule(reminder: LocalReminder) {
        val intent = alarmIntent(reminder.id)
        if (exactAllowed()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.at, intent)
                return
            } catch (_: SecurityException) {
                // Permission can change between the check and scheduling.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.at, intent)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val store = LocalReminders(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        ) {
            store.list().forEach(store::schedule)
            return
        }
        val reminder = store.list().firstOrNull { it.id == intent.data?.schemeSpecificPart } ?: return
        if (reminder.at > System.currentTimeMillis()) {
            store.schedule(reminder)
            return
        }
        store.remove(reminder.id)
        val notifications = context.getSystemService(NotificationManager::class.java)
        if (!notifications.areNotificationsEnabled()) return
        val channel = if (reminder.sound) "local_reminders" else "local_reminders_silent"
        notifications.createNotificationChannel(
            if (reminder.sound) {
                NotificationChannel(channel, "Recordatorios con sonido", NotificationManager.IMPORTANCE_HIGH)
            } else {
                NotificationChannel(channel, "Recordatorios silenciosos", NotificationManager.IMPORTANCE_LOW)
            },
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        notifications.notify(
            reminder.id, 0, NotificationCompat.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Recordatorio de Haslo")
                .setContentText(reminder.title)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.title))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
