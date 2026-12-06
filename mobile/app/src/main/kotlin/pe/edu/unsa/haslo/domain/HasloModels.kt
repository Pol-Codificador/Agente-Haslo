package pe.edu.unsa.haslo.domain

import kotlinx.serialization.Serializable

enum class ConnectionMode {
    PC_ONLINE,
    CLOUD_FALLBACK,
    OFFLINE_CACHE,
}

enum class AppSection(val title: String) {
    CHAT("Chat"),
    AUTOMATIONS("Automatizaciones"),
    NOTES("Apuntes"),
    FILES("Archivos de la PC"),
    PC_STATUS("Estado de la PC"),
    CONNECTION("Conexión"),
    GEMINI("Conectar una IA"),
    APPEARANCE("Resplandor y Tema"),
}

data class GlowPreset(
    val name: String,
    val colorArgb: Long,
)

object HasloGlowPresets {
    val defaults: List<GlowPreset> = listOf(
        GlowPreset("Azul Haslo", 0xFF3B82F6),
        GlowPreset("Índigo Gemini", 0xFF6366F1),
        GlowPreset("Violeta Aurora", 0xFFA855F7),
        GlowPreset("Cian Neón", 0xFF06B6D4),
        GlowPreset("Esmeralda", 0xFF10B981),
        GlowPreset("Ámbar Solar", 0xFFF59E0B),
        GlowPreset("Coral Vivo", 0xFFF43F5E),
        GlowPreset("Blanco Lunar", 0xFFE2E8F0),
    )
}

@Serializable
data class AppearanceSettings(
    val darkTheme: Boolean = true,
    val glowColorArgb: Long = 0xFF3B82F6,
    val glowIntensity: Float = 0.55f,
)

@Serializable
data class PairedSession(
    val serverUrl: String = "",
    val bearerToken: String = "",
    val deviceId: String = "",
    val deviceName: String = "Haslo Android",
    val fallbackGeminiApiKey: String = "",
    val preferredGeminiModel: String = "",
) {
    val isPaired: Boolean
        get() = serverUrl.isNotBlank() && bearerToken.isNotBlank()
}

@Serializable
data class ProjectItem(
    val id: String,
    val title: String,
    val folderPath: String = "",
    val chatsCount: Int = 0,
)

@Serializable
data class ChatSummary(
    val id: String,
    val title: String,
    val projectId: String? = null,
    val updated: String = "",
)

@Serializable
data class ChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val model: String = "",
    val durationMs: Int? = null,
    val timestamp: String = "",
    val images: List<String> = emptyList(),
) {
    val isUser: Boolean get() = role == "user"
}

data class ChatReply(
    val reply: String,
    val chatId: String? = null,
    val model: String = "",
    val durationMs: Int? = null,
    val imagePath: String? = null,
    val files: List<String> = emptyList(),
)

@Serializable
data class ToolCapability(
    val id: String,
    val title: String,
    val category: String,
    val description: String = "",
    val prompt: String = "",
)

@Serializable
data class AutomationAlert(
    val id: Int,
    val conditionType: String,
    val targetValue: String = "",
    val message: String = "",
    val status: String = "active",
    val detail: String = "",
    val taskId: Int? = null,
    val workspaceDir: String? = null,
    val planPath: String? = null,
    val fileCount: Int = 0,
)

data class TaskPlanDetail(
    val taskId: Int,
    val course: String = "",
    val title: String = "",
    val dueAt: String = "",
    val workspaceDir: String = "",
    val files: List<String> = emptyList(),
    val planMarkdown: String = "",
)

@Serializable
data class RemoteFileRoot(
    val id: String,
    val label: String,
    val path: String,
    val exists: Boolean = true,
)

@Serializable
data class RemoteFileEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val sizeBytes: Long = 0L,
    val extension: String = "",
    val modifiedAt: String = "",
)

data class RemoteDirectoryListing(
    val path: String,
    val parent: String,
    val items: List<RemoteFileEntry>,
)

data class PcTelemetry(
    val cpuPercent: Double = 0.0,
    val ramPercent: Double = 0.0,
    val ramUsedGb: Double = 0.0,
    val ramTotalGb: Double = 0.0,
    val batteryAvailable: Boolean = false,
    val batteryPercent: Double? = null,
    val batteryPlugged: Boolean = true,
    val limaTime: String = "",
    val activeModel: String = "Auto",
    val lastUsedModel: String = "",
    val monitorsCount: Int = 1,
)

data class MonitorPreview(
    val label: String,
    val width: Int,
    val height: Int,
    val imageBytes: ByteArray,
)

data class AuditMetric(
    val operation: String,
    val durationMs: Long,
    val success: Boolean,
    val strategyName: String,
)
