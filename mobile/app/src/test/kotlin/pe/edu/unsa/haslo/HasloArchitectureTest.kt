package pe.edu.unsa.haslo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.edu.unsa.haslo.controller.HasloAppController
import pe.edu.unsa.haslo.controller.HasloCommand
import pe.edu.unsa.haslo.domain.AppearanceSettings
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
import pe.edu.unsa.haslo.domain.ToolCapability
import pe.edu.unsa.haslo.model.AuditedBackendDecorator
import pe.edu.unsa.haslo.model.HasloBackendPort
import pe.edu.unsa.haslo.model.HasloCacheSnapshot
import pe.edu.unsa.haslo.model.RemoteFileProxy
import pe.edu.unsa.haslo.ui.view.imageSampleSize
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class HasloArchitectureTest {

    private class InMemoryCache(
        var session: PairedSession = PairedSession(serverUrl = "http://100.64.0.5:8000", bearerToken = "token-test-1234567890"),
    ) : HasloCacheSnapshot {
        var appearance: AppearanceSettings = AppearanceSettings()
        var projects: List<ProjectItem> = emptyList()
        var chats: List<ChatSummary> = emptyList()
        val messages = mutableMapOf<String, List<ChatMessage>>()
        var activeId: String? = null
        var tools: List<ToolCapability> = listOf(
            ToolCapability("get_dutic_events", "Calendario DUTIC", "Académicas", prompt = "Consulta DUTIC"),
        )

        override fun loadSession() = session
        override fun loadActiveChatId() = activeId
        override fun saveActiveChatId(id: String?) { activeId = id.orEmpty() }
        override fun saveSession(session: PairedSession) { this.session = session }
        override fun loadAppearance() = appearance
        override fun saveAppearance(settings: AppearanceSettings) { this.appearance = settings }
        override fun loadCachedCatalog() = projects to chats
        override fun saveCachedCatalog(projects: List<ProjectItem>, chats: List<ChatSummary>) {
            this.projects = projects
            this.chats = chats
        }
        override fun loadCachedMessages(chatId: String) = messages[chatId].orEmpty()
        override fun saveCachedMessages(chatId: String, messages: List<ChatMessage>) { this.messages[chatId] = messages }
        override fun loadCachedTools() = tools
        override fun saveCachedTools(tools: List<ToolCapability>) { this.tools = tools }
    }

    private class FakeBackendPort(
        override val strategyName: String,
        override val connectionMode: ConnectionMode,
        var reachable: Boolean = true,
        val cache: InMemoryCache? = null,
    ) : HasloBackendPort {
        var disconnectCalled = false
        override suspend fun disconnect(): Boolean { disconnectCalled = true; return true }
        override suspend fun ping(): Boolean = reachable
        override suspend fun previewImage(path: String): ByteArray = byteArrayOf(1,2,3)
        override suspend fun pair(serverUrl: String, pairCode: String, deviceName: String) =
            PairedSession(serverUrl, "tok_paired_1234567890", "dev1", deviceName)
        override suspend fun fetchCatalog() =
            listOf(ProjectItem("p1", "Curso TO")) to listOf(ChatSummary("c1", "Arquitectura", "p1"))
        override suspend fun createChat(title: String, projectId: String?): ChatSummary {
            val chat = ChatSummary(if (connectionMode == ConnectionMode.PC_ONLINE) "c_new" else "offline_new", title, projectId)
            if (connectionMode != ConnectionMode.PC_ONLINE) cache?.let { it.chats = listOf(chat) + it.chats }
            return chat
        }
        override suspend fun fetchChatMessages(chatId: String) = emptyList<ChatMessage>()
        override suspend fun deleteChat(chatId: String) = true
        override suspend fun sendMessage(message: String, chatId: String?) =
            ChatReply(reply = "Respuesta [$strategyName]: $message", chatId = chatId ?: "c_new", model = "gemini-test")
        override suspend fun fetchTools() = listOf(ToolCapability("t1", "DUTIC", "Académicas"))
        override suspend fun fetchAlerts() = listOf(AutomationAlert(1, "timer", "10m", "Descanso"))
        override suspend fun createAlert(conditionType: String, targetValue: String, message: String) =
            AutomationAlert(2, conditionType, targetValue, message)
        override suspend fun cancelAlert(alertId: Int) = true
        override suspend fun fetchTelemetry() = PcTelemetry(cpuPercent = 24.5, ramPercent = 52.0)
        override suspend fun captureMonitor() = MonitorPreview("Monitor 1", 1920, 1080, byteArrayOf(1, 2, 3))
        override suspend fun fetchFileRoots() = listOf(RemoteFileRoot("projects", "Proyectos", "C:/Haslo/projects"))
        override suspend fun listDirectory(path: String) = RemoteDirectoryListing(path, "", emptyList())
        override suspend fun readTextFile(path: String) = "contenido"
        override suspend fun writeTextFile(path: String, content: String) = true
        override suspend fun downloadFile(path: String) = "hola".toByteArray()
        override suspend fun uploadFile(directory: String, fileName: String, bytes: ByteArray) = true
    }

    @Test
    fun strategySwitchesBetweenOnlinePcAndOfflineFallbackAndRecordsDecoratorMetrics() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = InMemoryCache()
        val remote = FakeBackendPort("RemotePc", ConnectionMode.PC_ONLINE, reachable = true)
        val offline = FakeBackendPort("OfflineCache", ConnectionMode.OFFLINE_CACHE, reachable = false, cache = cache)

        val controller = HasloAppController(
            cache = cache,
            remoteFactory = { _, onMetric -> AuditedBackendDecorator(remote, onMetric) },
            offlineFactory = { _, _, onMetric -> AuditedBackendDecorator(offline, onMetric) },
            scope = CoroutineScope(dispatcher),
        )

        controller.dispatch(HasloCommand.RefreshAll)
        advanceUntilIdle()
        assertEquals(ConnectionMode.PC_ONLINE, controller.uiState.value.connectionMode)
        assertTrue(controller.uiState.value.auditMetrics.isNotEmpty())

        // Without a Gemini key, the PC chat cannot start a temporary cloud turn.
        remote.reachable = false
        controller.dispatch(HasloCommand.SendPrompt("Hola sin laptop"))
        advanceUntilIdle()
        assertTrue(controller.uiState.value.statusBanner.orEmpty().contains("configura Gemini"))
        controller.dispatch(HasloCommand.SaveCloudFallbackKey("test-key"))
        controller.dispatch(HasloCommand.NewLocalChat)
        controller.dispatch(HasloCommand.SendPrompt("Hola sin laptop"))
        advanceUntilIdle()
        assertTrue(controller.uiState.value.messages.last().content.contains("OfflineCache"))
        assertTrue(controller.uiState.value.activeChatId.orEmpty().startsWith("offline_"))
    }

    @Test
    fun closingPendingImageDoesNotReopenViewer() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = HasloAppController(cache = InMemoryCache(), remoteFactory = { _, _ -> FakeBackendPort("Remote", ConnectionMode.PC_ONLINE) },
            offlineFactory = { _, _, _ -> FakeBackendPort("Offline", ConnectionMode.OFFLINE_CACHE) }, scope = CoroutineScope(dispatcher))
        controller.dispatch(HasloCommand.ViewImage("preview.png"))
        controller.dispatch(HasloCommand.CloseImage)
        advanceUntilIdle()
        assertFalse(controller.uiState.value.imageLoading)
        assertEquals(null, controller.uiState.value.chatImage)
    }

    @Test
    fun imageSamplingHandlesAndroidZeroDimensionsAndLargeCaptures() {
        assertEquals(1, imageSampleSize(0, 0))
        assertEquals(1, imageSampleSize(1920, 1080))
        assertEquals(2, imageSampleSize(3840, 2160))
    }

    @Test
    fun localChatRemainsOnPhoneAndUsesOfflineBackendEvenWhenPcReconnects() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = InMemoryCache(session = PairedSession(serverUrl = "https://example.trycloudflare.com", bearerToken = "token", fallbackGeminiApiKey = "test-key"))
        val remote = FakeBackendPort("RemotePc", ConnectionMode.PC_ONLINE)
        val offline = FakeBackendPort("OfflineCache", ConnectionMode.OFFLINE_CACHE, cache = cache)
        val controller = HasloAppController(cache, { _, _ -> remote }, { _, _, _ -> offline }, CoroutineScope(dispatcher))
        controller.dispatch(HasloCommand.NewLocalChat)
        controller.dispatch(HasloCommand.SendPrompt("Nota privada"))
        advanceUntilIdle()
        val localId = controller.uiState.value.activeChatId.orEmpty()
        assertTrue(localId.startsWith("offline_"))
        controller.dispatch(HasloCommand.RefreshAll)
        advanceUntilIdle()
        assertTrue(controller.uiState.value.chats.any { it.id == localId })
        controller.dispatch(HasloCommand.SendPrompt("Segunda nota"))
        advanceUntilIdle()
        assertTrue(controller.uiState.value.messages.last().content.contains("OfflineCache"))
        assertEquals(localId, controller.uiState.value.activeChatId)
        controller.dispatch(HasloCommand.DeleteChat(localId))
        advanceUntilIdle()
        assertFalse(controller.uiState.value.chats.any { it.id == localId })
    }

    @Test
    fun offlineContinuationOfPcChatIsDiscardedOnReconnect() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = InMemoryCache(session = PairedSession(serverUrl = "https://example.trycloudflare.com", bearerToken = "token", fallbackGeminiApiKey = "test-key"))
        cache.chats = listOf(ChatSummary("pc_chat", "Trabajo"))
        cache.activeId = "pc_chat"
        cache.messages["pc_chat"] = listOf(ChatMessage("m1", "user", "Antes de desconectar"))
        val remote = FakeBackendPort("PC", ConnectionMode.PC_ONLINE, reachable = false)
        val offline = FakeBackendPort("Gemini", ConnectionMode.CLOUD_FALLBACK, cache = cache)
        val controller = HasloAppController(cache, { _, _ -> remote }, { _, _, _ -> offline }, CoroutineScope(dispatcher))
        controller.dispatch(HasloCommand.SendPrompt("Mensaje temporal"))
        advanceUntilIdle()
        assertTrue(controller.uiState.value.messages.any { it.content.contains("Mensaje temporal") })
        assertTrue(controller.uiState.value.messages.last().content.contains("Gemini"))
        remote.reachable = true
        controller.dispatch(HasloCommand.RefreshAll)
        advanceUntilIdle()
        assertFalse(controller.uiState.value.messages.any { it.content.contains("Mensaje temporal") })
        assertEquals("pc_chat", controller.uiState.value.activeChatId)
    }

    @Test
    fun dictationOnlyPreparesDraftAndNeverSends() = runTest {
        val controller = HasloAppController(cache = InMemoryCache(), remoteFactory = { _, _ -> FakeBackendPort("Remote", ConnectionMode.PC_ONLINE) },
            offlineFactory = { _, _, _ -> FakeBackendPort("Offline", ConnectionMode.OFFLINE_CACHE) }, scope = backgroundScope)
        controller.setDraftPrompt("Hola")
        controller.applyDictation(" quiero revisar mis tareas ")
        assertEquals("Hola quiero revisar mis tareas", controller.uiState.value.draftPrompt)
        assertFalse(controller.uiState.value.isSending)
        assertTrue(controller.uiState.value.messages.isEmpty())
    }

    @Test
    fun disconnectRevokesAndClearsLocalCredentials() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = InMemoryCache()
        val remote = FakeBackendPort("Remote", ConnectionMode.PC_ONLINE)
        val controller = HasloAppController(cache = cache, remoteFactory = { _, _ -> remote },
            offlineFactory = { _, _, _ -> FakeBackendPort("Offline", ConnectionMode.OFFLINE_CACHE) }, scope = CoroutineScope(dispatcher))
        controller.dispatch(HasloCommand.PairWithPc("https://sample.trycloudflare.com", "HSL-0123456789ABCDEF", "Teléfono"))
        advanceUntilIdle()
        assertTrue(controller.uiState.value.session.isPaired)
        controller.dispatch(HasloCommand.DisconnectPc)
        advanceUntilIdle()
        assertTrue(remote.disconnectCalled)
        assertFalse(controller.uiState.value.session.isPaired)
        assertEquals("", cache.loadSession().bearerToken)
    }

    @Test
    fun protectionProxyBlocksSensitiveFilesAndOfflineAccess() = runTest {
        val online = FakeBackendPort("RemotePc", ConnectionMode.PC_ONLINE, reachable = true)
        val offline = FakeBackendPort("OfflineCache", ConnectionMode.OFFLINE_CACHE, reachable = false)

        val onlineProxy = RemoteFileProxy { online }
        val envBlocked = runCatching { onlineProxy.validateSafeTarget("C:/Users/Pol/Desktop/.env") }.isFailure
        val traversalBlocked = runCatching { onlineProxy.validateSafeTarget("C:/Users/Pol/../Windows/system.ini") }.isFailure
        val keyBlocked = runCatching { onlineProxy.validateSafeTarget("C:/Users/Pol/Desktop/private.pem") }.isFailure
        assertTrue(envBlocked)
        assertTrue(traversalBlocked)
        assertTrue(keyBlocked)

        val offlineProxy = RemoteFileProxy { offline }
        val offlineResult = runCatching { offlineProxy.roots() }
        assertFalse(offlineResult.isSuccess)
    }

    @Test
    fun customGlowColorAndThemePersistViaControllerCommands() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = InMemoryCache()
        val controller = HasloAppController(
            cache = cache,
            remoteFactory = { _, _ -> FakeBackendPort("Remote", ConnectionMode.PC_ONLINE) },
            offlineFactory = { _, _, _ -> FakeBackendPort("Offline", ConnectionMode.OFFLINE_CACHE) },
            scope = CoroutineScope(dispatcher),
        )

        val customEmerald = 0xFF10B981L
        controller.dispatch(HasloCommand.UpdateGlowColor(customEmerald))
        controller.dispatch(HasloCommand.UpdateGlowIntensity(0.8f))
        controller.dispatch(HasloCommand.SetDarkTheme(false))

        assertEquals(customEmerald, controller.uiState.value.appearance.glowColorArgb)
        assertEquals(0.8f, controller.uiState.value.appearance.glowIntensity, 0.001f)
        assertFalse(controller.uiState.value.appearance.darkTheme)
        assertEquals(customEmerald, cache.appearance.glowColorArgb)
    }
}
