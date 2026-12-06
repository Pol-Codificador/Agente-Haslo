package pe.edu.unsa.haslo.model

import pe.edu.unsa.haslo.domain.AuditMetric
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
import pe.edu.unsa.haslo.domain.TaskPlanDetail
import pe.edu.unsa.haslo.domain.ToolCapability
import java.io.File

/**
 * Puerto abstracto del servicio (equivalente a IBackend en desktop/backend.h).
 * Permite intercambiar estrategias (PC remota vs Nube/Caché offline) y pruebas unitarias limpias.
 */
interface HasloBackendPort {
    val strategyName: String
    val connectionMode: ConnectionMode

    suspend fun ping(): Boolean
    suspend fun awaitChanges(revision: String): String = revision
    suspend fun previewImage(path: String): ByteArray = error("No hay conexión con la PC")
    suspend fun disconnect(): Boolean = false
    suspend fun pair(serverUrl: String, pairCode: String, deviceName: String): PairedSession
    suspend fun fetchCatalog(): Pair<List<ProjectItem>, List<ChatSummary>>
    suspend fun createChat(title: String, projectId: String? = null): ChatSummary
    suspend fun fetchChatMessages(chatId: String): List<ChatMessage>
    suspend fun deleteChat(chatId: String): Boolean
    suspend fun sendMessage(message: String, chatId: String?): ChatReply
    suspend fun fetchTools(): List<ToolCapability>
    suspend fun fetchAlerts(): List<AutomationAlert>
    suspend fun createAlert(conditionType: String, targetValue: String, message: String): AutomationAlert
    suspend fun cancelAlert(alertId: Int): Boolean
    suspend fun triggerAcademicRoutine(): String = error("Conecta tu laptop para revisar tareas.")
    suspend fun preparePcWorkspace(taskId: Int): String = error("Conecta tu laptop para abrir el espacio de trabajo.")
    suspend fun fetchTaskPlan(taskId: Int): TaskPlanDetail = error("Conecta tu laptop para ver el plan.")
    suspend fun fetchTelemetry(): PcTelemetry
    suspend fun captureMonitor(): MonitorPreview
    suspend fun fetchFileRoots(): List<RemoteFileRoot>
    suspend fun listDirectory(path: String): RemoteDirectoryListing
    suspend fun readTextFile(path: String): String
    suspend fun writeTextFile(path: String, content: String): Boolean
    suspend fun downloadFile(path: String): ByteArray
    suspend fun uploadFile(directory: String, fileName: String, bytes: ByteArray): Boolean
}

/**
 * Patrón Decorator: envuelve cualquier HasloBackendPort para medir latencia y registrar auditoría
 * sin contaminar la vista, el controlador ni la capa HTTP (espejo de AuditedBackend en Qt).
 */
class AuditedBackendDecorator(
    private val delegate: HasloBackendPort,
    private val onMetric: (AuditMetric) -> Unit,
) : HasloBackendPort {
    override suspend fun awaitChanges(revision: String): String = delegate.awaitChanges(revision)
    override suspend fun previewImage(path: String): ByteArray = delegate.previewImage(path)
    override suspend fun disconnect(): Boolean = delegate.disconnect()

    override val strategyName: String get() = delegate.strategyName
    override val connectionMode: ConnectionMode get() = delegate.connectionMode

    private suspend fun <T> measure(operation: String, block: suspend () -> T): T {
        val start = System.currentTimeMillis()
        return try {
            val result = block()
            onMetric(
                AuditMetric(
                    operation = operation,
                    durationMs = System.currentTimeMillis() - start,
                    success = true,
                    strategyName = strategyName,
                ),
            )
            result
        } catch (error: Throwable) {
            onMetric(
                AuditMetric(
                    operation = operation,
                    durationMs = System.currentTimeMillis() - start,
                    success = false,
                    strategyName = strategyName,
                ),
            )
            throw error
        }
    }

    override suspend fun ping(): Boolean = measure("ping") { delegate.ping() }

    override suspend fun pair(serverUrl: String, pairCode: String, deviceName: String): PairedSession =
        measure("pair") { delegate.pair(serverUrl, pairCode, deviceName) }

    override suspend fun fetchCatalog(): Pair<List<ProjectItem>, List<ChatSummary>> =
        measure("chats.catalog") { delegate.fetchCatalog() }

    override suspend fun createChat(title: String, projectId: String?): ChatSummary =
        measure("chats.create") { delegate.createChat(title, projectId) }

    override suspend fun fetchChatMessages(chatId: String): List<ChatMessage> =
        measure("chats.messages") { delegate.fetchChatMessages(chatId) }

    override suspend fun deleteChat(chatId: String): Boolean =
        measure("chats.delete") { delegate.deleteChat(chatId) }

    override suspend fun sendMessage(message: String, chatId: String?): ChatReply =
        measure("chat.send") { delegate.sendMessage(message, chatId) }

    override suspend fun fetchTools(): List<ToolCapability> =
        measure("tools.catalog") { delegate.fetchTools() }

    override suspend fun fetchAlerts(): List<AutomationAlert> =
        measure("alerts.list") { delegate.fetchAlerts() }

    override suspend fun createAlert(conditionType: String, targetValue: String, message: String): AutomationAlert =
        measure("alerts.create") { delegate.createAlert(conditionType, targetValue, message) }

    override suspend fun cancelAlert(alertId: Int): Boolean =
        measure("alerts.cancel") { delegate.cancelAlert(alertId) }

    override suspend fun triggerAcademicRoutine(): String =
        measure("routines.run") { delegate.triggerAcademicRoutine() }

    override suspend fun preparePcWorkspace(taskId: Int): String =
        measure("routines.prepare") { delegate.preparePcWorkspace(taskId) }

    override suspend fun fetchTaskPlan(taskId: Int): TaskPlanDetail =
        measure("routines.plan") { delegate.fetchTaskPlan(taskId) }

    override suspend fun fetchTelemetry(): PcTelemetry =
        measure("pc.telemetry") { delegate.fetchTelemetry() }

    override suspend fun captureMonitor(): MonitorPreview =
        measure("pc.capture") { delegate.captureMonitor() }

    override suspend fun fetchFileRoots(): List<RemoteFileRoot> =
        measure("files.roots") { delegate.fetchFileRoots() }

    override suspend fun listDirectory(path: String): RemoteDirectoryListing =
        measure("files.list") { delegate.listDirectory(path) }

    override suspend fun readTextFile(path: String): String =
        measure("files.read") { delegate.readTextFile(path) }

    override suspend fun writeTextFile(path: String, content: String): Boolean =
        measure("files.write") { delegate.writeTextFile(path, content) }

    override suspend fun downloadFile(path: String): ByteArray =
        measure("files.download") { delegate.downloadFile(path) }

    override suspend fun uploadFile(directory: String, fileName: String, bytes: ByteArray): Boolean =
        measure("files.upload") { delegate.uploadFile(directory, fileName, bytes) }
}

/**
 * Patrón Factory Method: construye la estrategia de backend adecuada y la envuelve con auditoría.
 */
object HasloBackendFactory {
    fun createRemote(
        sessionProvider: () -> PairedSession,
        onMetric: (AuditMetric) -> Unit,
    ): HasloBackendPort = AuditedBackendDecorator(
        delegate = RemotePcBackendStrategy(sessionProvider),
        onMetric = onMetric,
    )

    fun createOfflineFallback(
        sessionProvider: () -> PairedSession,
        cacheStore: HasloCacheSnapshot,
        onMetric: (AuditMetric) -> Unit,
    ): HasloBackendPort = AuditedBackendDecorator(
        delegate = OfflineCloudBackendStrategy(sessionProvider, cacheStore),
        onMetric = onMetric,
    )
}
