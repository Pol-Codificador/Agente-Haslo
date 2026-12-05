package pe.edu.unsa.haslo.model

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import pe.edu.unsa.haslo.domain.AppearanceSettings
import pe.edu.unsa.haslo.domain.ChatMessage
import pe.edu.unsa.haslo.domain.ChatSummary
import pe.edu.unsa.haslo.domain.PairedSession
import pe.edu.unsa.haslo.domain.ProjectItem
import pe.edu.unsa.haslo.domain.ToolCapability

/**
 * Contrato de persistencia local desacoplado de Android para facilitar pruebas JVM.
 */
interface HasloCacheSnapshot {
    fun loadActiveChatId(): String? = null
    fun saveActiveChatId(id: String?) = Unit
    fun loadSession(): PairedSession
    fun saveSession(session: PairedSession)
    fun loadAppearance(): AppearanceSettings
    fun saveAppearance(settings: AppearanceSettings)
    fun loadCachedCatalog(): Pair<List<ProjectItem>, List<ChatSummary>>
    fun saveCachedCatalog(projects: List<ProjectItem>, chats: List<ChatSummary>)
    fun loadCachedMessages(chatId: String): List<ChatMessage>
    fun saveCachedMessages(chatId: String, messages: List<ChatMessage>)
    fun removeCachedMessages(chatId: String) = Unit
    fun loadCachedTools(): List<ToolCapability>
    fun saveCachedTools(tools: List<ToolCapability>)
}

class LocalPreferencesStore(context: Context) : HasloCacheSnapshot {
    private val prefs = context.getSharedPreferences("haslo_mobile_store", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override fun loadActiveChatId(): String? = prefs.getString("active_chat_id", null)
    override fun saveActiveChatId(id: String?) { prefs.edit().putString("active_chat_id", id.orEmpty()).apply() }

    override fun loadSession(): PairedSession {
        return runCatching {
            val encrypted = prefs.getString("session_secure", null)
            if (encrypted != null) {
                val parts = encrypted.split(":", limit = 2)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, sessionKey(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
                json.decodeFromString<PairedSession>(String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8))
            } else {
                val legacy = prefs.getString("session", null) ?: return PairedSession()
                json.decodeFromString<PairedSession>(legacy).also { saveSession(it) }
            }
        }.getOrDefault(PairedSession())
    }

    override fun saveSession(session: PairedSession) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, sessionKey())
        val encrypted = cipher.doFinal(json.encodeToString(session).toByteArray(Charsets.UTF_8))
        val value = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString("session_secure", value).remove("session").apply()
    }

    private fun sessionKey(): SecretKey {
        val alias = "haslo-mobile-session"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return generator.generateKey()
    }

    override fun loadAppearance(): AppearanceSettings {
        val raw = prefs.getString("appearance", null) ?: return AppearanceSettings()
        return runCatching { json.decodeFromString<AppearanceSettings>(raw) }.getOrDefault(AppearanceSettings())
    }

    override fun saveAppearance(settings: AppearanceSettings) {
        prefs.edit().putString("appearance", json.encodeToString(settings)).apply()
    }

    override fun loadCachedCatalog(): Pair<List<ProjectItem>, List<ChatSummary>> {
        val projectsRaw = prefs.getString("cache_projects", null)
        val chatsRaw = prefs.getString("cache_chats", null)
        val projects = projectsRaw?.let { runCatching { json.decodeFromString<List<ProjectItem>>(it) }.getOrNull() }.orEmpty()
        val chats = chatsRaw?.let { runCatching { json.decodeFromString<List<ChatSummary>>(it) }.getOrNull() }.orEmpty()
        return projects to chats
    }

    override fun saveCachedCatalog(projects: List<ProjectItem>, chats: List<ChatSummary>) {
        prefs.edit()
            .putString("cache_projects", json.encodeToString(projects))
            .putString("cache_chats", json.encodeToString(chats))
            .apply()
    }

    override fun loadCachedMessages(chatId: String): List<ChatMessage> {
        val raw = prefs.getString("cache_msgs_$chatId", null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ChatMessage>>(raw) }.getOrDefault(emptyList())
    }

    override fun saveCachedMessages(chatId: String, messages: List<ChatMessage>) {
        prefs.edit().putString("cache_msgs_$chatId", json.encodeToString(messages)).apply()
    }

    override fun removeCachedMessages(chatId: String) { prefs.edit().remove("cache_msgs_$chatId").apply() }

    override fun loadCachedTools(): List<ToolCapability> {
        val raw = prefs.getString("cache_tools", null) ?: return defaultToolsCatalog()
        return runCatching { json.decodeFromString<List<ToolCapability>>(raw) }.getOrDefault(defaultToolsCatalog())
    }

    override fun saveCachedTools(tools: List<ToolCapability>) {
        prefs.edit().putString("cache_tools", json.encodeToString(tools)).apply()
    }

    companion object {
        fun defaultToolsCatalog(): List<ToolCapability> = listOf(
            ToolCapability("get_classroom_pending", "Tareas de Classroom", "Académicas", "Consulta cursos y entregas pendientes.", "Revisa mis tareas pendientes en Classroom."),
            ToolCapability("get_dutic_events", "Calendario DUTIC", "Académicas", "Consulta entregas próximas del aula virtual UNSA.", "¿Qué entregas próximas tengo en DUTIC?"),
            ToolCapability("get_calendar_schedule", "Agenda de Google", "Académicas", "Revisa tu horario y huecos libres.", "Muéstrame mi agenda de hoy en Google Calendar."),
            ToolCapability("read_local_pdf_or_file", "Leer un archivo", "Archivos", "Lee documentos o PDFs de tu laptop.", "Busca y resume el PDF más reciente en mi laptop."),
            ToolCapability("take_screenshot", "Capturar pantalla", "Computadora", "Toma una captura actual de tu PC.", "Toma una captura de mi pantalla principal."),
            ToolCapability("get_system_status", "Estado de la computadora", "Computadora", "CPU, RAM, disco y batería.", "¿Cómo está el rendimiento de mi laptop?"),
            ToolCapability("save_to_second_brain", "Guardar una nota", "Memoria", "Guarda información en tu Segundo Cerebro.", "Guarda esta nota en mi Segundo Cerebro: "),
            ToolCapability("set_pc_or_task_alert", "Crear automatización", "Automatizaciones", "Programa temporizadores o vigilancia de procesos.", "Avísame en 20 minutos para retomar mi tarea."),
            ToolCapability("activate_workspace_mode", "Activar entorno de trabajo", "Automatizaciones", "Prepara tu PC en modo estudio o universidad.", "Activa el modo estudio en mi laptop."),
        )
    }
}
