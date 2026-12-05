package pe.edu.unsa.haslo.model

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import pe.edu.unsa.haslo.domain.AutomationAlert
import pe.edu.unsa.haslo.domain.ChatMessage
import pe.edu.unsa.haslo.domain.ChatReply
import pe.edu.unsa.haslo.domain.ChatSummary
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.domain.MonitorPreview
import pe.edu.unsa.haslo.domain.PairedSession
import pe.edu.unsa.haslo.domain.PcTelemetry
import pe.edu.unsa.haslo.domain.ProjectItem
import pe.edu.unsa.haslo.domain.RemoteDirectoryListing
import pe.edu.unsa.haslo.domain.RemoteFileRoot
import pe.edu.unsa.haslo.domain.ToolCapability
import java.util.UUID

/**
 * Patrón Strategy (Modo Híbrido / Offline): cuando la laptop está apagada o inalcanzable,
 * sirve el caché local y, si el usuario configuró una clave opcional de Gemini, permite
 * continuar conversando directo en la nube sin perder continuidad.
 */
class OfflineCloudBackendStrategy(
    private val sessionProvider: () -> PairedSession,
    private val cache: HasloCacheSnapshot,
) : HasloBackendPort {

    private val json = Json { ignoreUnknownKeys = true }

    override val strategyName: String
        get() = if (hasCloudKey()) "CloudFallbackStrategy" else "OfflineCacheStrategy"

    override val connectionMode: ConnectionMode
        get() = if (hasCloudKey()) ConnectionMode.CLOUD_FALLBACK else ConnectionMode.OFFLINE_CACHE

    private fun hasCloudKey(): Boolean = sessionProvider().fallbackGeminiApiKey.isNotBlank()

    override suspend fun ping(): Boolean = false

    override suspend fun pair(serverUrl: String, pairCode: String, deviceName: String): PairedSession =
        RemotePcBackendStrategy(sessionProvider).pair(serverUrl, pairCode, deviceName)

    override suspend fun fetchCatalog(): Pair<List<ProjectItem>, List<ChatSummary>> =
        cache.loadCachedCatalog()

    override suspend fun createChat(title: String, projectId: String?): ChatSummary {
        val (projects, chats) = cache.loadCachedCatalog()
        val created = ChatSummary(
            id = "offline_${UUID.randomUUID().toString().take(8)}",
            title = title.ifBlank { "Chat sin PC" },
            projectId = projectId,
            updated = "local",
        )
        cache.saveCachedCatalog(projects, listOf(created) + chats)
        return created
    }

    override suspend fun fetchChatMessages(chatId: String): List<ChatMessage> =
        cache.loadCachedMessages(chatId)

    override suspend fun deleteChat(chatId: String): Boolean {
        val (projects, chats) = cache.loadCachedCatalog()
        cache.saveCachedCatalog(projects, chats.filterNot { it.id == chatId })
        return true
    }

    override suspend fun sendMessage(message: String, chatId: String?): ChatReply {
        val apiKey = sessionProvider().fallbackGeminiApiKey.trim()
        if (apiKey.isEmpty()) {
            return ChatReply(
                reply = "Tu PC está desconectada. Puedes revisar tus chats guardados, vincular la PC o agregar una clave de Gemini en Conectar una IA para conversar con internet.",
                chatId = chatId,
                model = "offline-cache",
            )
        }
        return callGeminiDirect(apiKey, message, chatId)
    }

    private suspend fun callGeminiDirect(apiKey: String, message: String, chatId: String?): ChatReply =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put(
                    "system_instruction",
                    buildJsonObject {
                        put(
                            "parts",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put(
                                            "text",
                                            "Eres Haslo Móvil en modo nube (la laptop del usuario está apagada). Responde en español, claro y breve. Si pide controlar archivos o apps de la PC, indícale que encienda Haslo en su laptop.",
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
                put("contents", buildJsonArray {
                    val history = chatId?.let(cache::loadCachedMessages).orEmpty()
                        .filter { it.role == "user" || it.role == "agent" }
                        .takeLast(8)
                    history.forEach { prior ->
                        add(buildJsonObject {
                            put("role", if (prior.role == "user") "user" else "model")
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", prior.content.take(2000)) })
                            })
                        })
                    }
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", message) })
                        })
                    })
                })
            }.toString()

            val start = System.currentTimeMillis()
            val (model, text) = GeminiKeyVerifier.generate(apiKey, payload, sessionProvider().preferredGeminiModel, message)
                val root = json.parseToJsonElement(text).jsonObject
                val replyText = root["candidates"]?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("parts")?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("text")?.jsonPrimitive?.contentOrNull
                    ?: "Sin respuesta en modo nube."
                ChatReply(
                    reply = replyText,
                    chatId = chatId,
                    model = "$model (nube)",
                    durationMs = (System.currentTimeMillis() - start).toInt(),
                )
        }

    override suspend fun fetchTools(): List<ToolCapability> = cache.loadCachedTools()

    override suspend fun fetchAlerts(): List<AutomationAlert> = emptyList()

    override suspend fun createAlert(conditionType: String, targetValue: String, message: String): AutomationAlert =
        throw IllegalStateException("Las automatizaciones del PC requieren tu laptop encendida.")

    override suspend fun cancelAlert(alertId: Int): Boolean = false

    override suspend fun fetchTelemetry(): PcTelemetry = PcTelemetry(activeModel = "Sin PC")

    override suspend fun captureMonitor(): MonitorPreview =
        throw IllegalStateException("No se puede capturar la pantalla mientras la laptop está apagada.")

    override suspend fun fetchFileRoots(): List<RemoteFileRoot> = emptyList()

    override suspend fun listDirectory(path: String): RemoteDirectoryListing =
        throw IllegalStateException("Los archivos locales requieren conexión con la laptop.")

    override suspend fun readTextFile(path: String): String =
        throw IllegalStateException("Requiere conexión con la laptop.")

    override suspend fun writeTextFile(path: String, content: String): Boolean =
        throw IllegalStateException("Requiere conexión con la laptop.")

    override suspend fun downloadFile(path: String): ByteArray =
        throw IllegalStateException("Requiere conexión con la laptop.")

    override suspend fun uploadFile(directory: String, fileName: String, bytes: ByteArray): Boolean =
        throw IllegalStateException("Requiere conexión con la laptop.")
}
