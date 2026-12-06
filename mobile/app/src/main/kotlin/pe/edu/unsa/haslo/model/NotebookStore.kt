package pe.edu.unsa.haslo.model

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class NotebookEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val body: String = "",
    val date: Long = System.currentTimeMillis(),
    val reminder: Long = 0,
    val sound: Boolean = false,
)

@Serializable
data class NotebookTask(val id: Int, val source: String, val course: String, val title: String, val due: Long)

class NotebookStore(context: Context) {
    private val prefs = context.getSharedPreferences("notebook", Context.MODE_PRIVATE)
    private val alarms = LocalReminders(context)

    fun local(): List<NotebookEntry> = read("local")
    fun desktop(): List<NotebookEntry> = read("desktop")
    fun tasks(): List<NotebookTask> = Json.decodeFromString(prefs.getString("tasks", "[]") ?: "[]")
    fun saveTasks(tasks: List<NotebookTask>) {
        if (tasks != tasks()) prefs.edit().putString("tasks", Json.encodeToString(tasks)).apply()
    }

    private fun read(key: String): List<NotebookEntry> =
        Json.decodeFromString(prefs.getString(key, "[]") ?: "[]")

    private fun write(key: String, entries: List<NotebookEntry>) {
        check(prefs.edit().putString(key, Json.encodeToString(entries)).commit())
    }

    fun save(entry: NotebookEntry) {
        write("local", local().filterNot { it.id == entry.id } + entry)
        updateAlarm(entry, "note-local-")
    }

    fun delete(id: String) {
        write("local", local().filterNot { it.id == id })
        alarms.remove("note-local-$id")
    }

    fun sync(entries: List<NotebookEntry>) {
        val old = desktop().associateBy { it.id }
        if (old == entries.associateBy { it.id }) return
        val current = entries.map { it.id }.toSet()
        old.keys.filterNot(current::contains).forEach { alarms.remove("note-pc-$it") }
        entries.filter { old[it.id] != it }.forEach { updateAlarm(it, "note-pc-") }
        write("desktop", entries)
    }

    private fun updateAlarm(entry: NotebookEntry, prefix: String) {
        val id = prefix + entry.id
        if (entry.reminder > System.currentTimeMillis()) {
            alarms.save(LocalReminder(entry.title.ifBlank { entry.body.take(100) }, entry.reminder, id, entry.sound))
        } else {
            alarms.remove(id)
        }
    }
}
