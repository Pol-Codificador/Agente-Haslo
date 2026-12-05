package pe.edu.unsa.haslo.controller

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.edu.unsa.haslo.domain.AppSection
import pe.edu.unsa.haslo.domain.AppearanceSettings
import pe.edu.unsa.haslo.domain.AuditMetric
import pe.edu.unsa.haslo.domain.AutomationAlert
import pe.edu.unsa.haslo.domain.ChatMessage
import pe.edu.unsa.haslo.domain.ChatSummary
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.domain.MonitorPreview
import pe.edu.unsa.haslo.domain.PairedSession
import pe.edu.unsa.haslo.domain.PcTelemetry
import pe.edu.unsa.haslo.domain.ProjectItem
import pe.edu.unsa.haslo.domain.RemoteDirectoryListing
import pe.edu.unsa.haslo.domain.RemoteFileRoot
import pe.edu.unsa.haslo.domain.ToolCapability
import pe.edu.unsa.haslo.model.HasloBackendFactory
import pe.edu.unsa.haslo.model.HasloBackendPort
import pe.edu.unsa.haslo.model.HasloCacheSnapshot
import pe.edu.unsa.haslo.model.RemoteFileProxy
import java.io.File
import java.util.UUID

data class FileEditorState(
    val path: String,
    val name: String,
    val content: String,
)

data class HasloUiState(
    val section: AppSection = AppSection.CHAT,
    val connectionMode: ConnectionMode = ConnectionMode.OFFLINE_CACHE,
    val session: PairedSession = PairedSession(),
    val appearance: AppearanceSettings = AppearanceSettings(),
    val projects: List<ProjectItem> = emptyList(),
    val chats: List<ChatSummary> = emptyList(),
    val activeChatId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val draftPrompt: String = "",
    val isSending: Boolean = false,
    val isSyncing: Boolean = false,
    val tools: List<ToolCapability> = emptyList(),
    val alerts: List<AutomationAlert> = emptyList(),
    val telemetry: PcTelemetry = PcTelemetry(),
    val monitorPreview: MonitorPreview? = null,
    val fileRoots: List<RemoteFileRoot> = emptyList(),
    val directoryListing: RemoteDirectoryListing? = null,
    val fileEditor: FileEditorState? = null,
    val auditMetrics: List<AuditMetric> = emptyList(),
    val statusBanner: String? = null,
)

/**
 * Controlador MVC principal de Haslo Android.
 * Coordina Modelo (estrategias remota/offline + Proxy de archivos + Caché) y Vista (Observer vía StateFlow).
 */
class HasloAppController(
    private val cache: HasloCacheSnapshot,
    private val remoteFactory: (() -> PairedSession, (AuditMetric) -> Unit) -> HasloBackendPort =
        HasloBackendFactory::createRemote,
    private val offlineFactory: (() -> PairedSession, HasloCacheSnapshot, (AuditMetric) -> Unit) -> HasloBackendPort =
        HasloBackendFactory::createOfflineFallback,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _uiState = MutableStateFlow(
        HasloUiState(
            session = cache.loadSession(),
            appearance = cache.loadAppearance(),
            projects = cache.loadCachedCatalog().first,
            chats = cache.loadCachedCatalog().second,
            tools = cache.loadCachedTools(),
        ),
    )
    val uiState: StateFlow<HasloUiState> = _uiState.asStateFlow()

    private val remoteBackend: HasloBackendPort = remoteFactory({ _uiState.value.session }, ::recordMetric)
    private val offlineBackend: HasloBackendPort = offlineFactory({ _uiState.value.session }, cache, ::recordMetric)
    private var activeBackend: HasloBackendPort = offlineBackend

    val fileProxy: RemoteFileProxy = RemoteFileProxy { activeBackend }

    fun setDraftPrompt(text: String) {
        _uiState.update { it.copy(draftPrompt = text) }
    }

    fun dispatch(command: HasloCommand) {
        when (command) {
            is HasloCommand.Navigate -> handleNavigate(command.section)
            is HasloCommand.RefreshAll -> scope.launch { refreshAll() }
            is HasloCommand.NewChat -> startNewChat()
            is HasloCommand.OpenChat -> scope.launch { openChat(command.chatId) }
            is HasloCommand.DeleteChat -> scope.launch { deleteChat(command.chatId) }
            is HasloCommand.SendPrompt -> scope.launch { sendPrompt(command.text) }
            is HasloCommand.SendVoice -> scope.launch { sendVoice(command.audioFile) }
            is HasloCommand.PickTool -> handlePickTool(command.tool)
            is HasloCommand.CreateAutomation -> scope.launch { createAutomation(command) }
            is HasloCommand.CancelAutomation -> scope.launch { cancelAutomation(command.alertId) }
            is HasloCommand.ActivateWorkspaceMode -> scope.launch {
                _uiState.update { it.copy(section = AppSection.CHAT) }
                sendPrompt("Activa el modo de trabajo ${command.modeName} en mi laptop.")
            }
            is HasloCommand.LoadFileRoots -> scope.launch { loadFileRoots() }
            is HasloCommand.OpenDirectory -> scope.launch { openDirectory(command.path) }
            is HasloCommand.ReadFilePreview -> scope.launch { readFile(command.path, command.name) }
            is HasloCommand.SaveFileContent -> scope.launch { saveFile(command.path, command.content) }
            is HasloCommand.UploadFileToDirectory -> scope.launch { uploadFile(command) }
            is HasloCommand.CaptureScreen -> scope.launch { captureScreen() }
            is HasloCommand.PairWithPc -> scope.launch { pairWithPc(command) }
            is HasloCommand.SaveCloudFallbackKey -> saveCloudKey(command.apiKey)
            is HasloCommand.DisconnectPc -> disconnectPc()
            is HasloCommand.UpdateGlowColor -> updateAppearance { it.copy(glowColorArgb = command.colorArgb) }
            is HasloCommand.UpdateGlowIntensity -> updateAppearance { it.copy(glowIntensity = command.intensity.coerceIn(0.15f, 1f)) }
            is HasloCommand.SetDarkTheme -> updateAppearance { it.copy(darkTheme = command.dark) }
            is HasloCommand.DismissBanner -> _uiState.update { it.copy(statusBanner = null) }
            is HasloCommand.CloseFileEditor -> _uiState.update { it.copy(fileEditor = null) }
        }
    }

    suspend fun downloadRemoteFileBytes(path: String): Result<ByteArray> = runCatching {
        fileProxy.download(path)
    }

    private fun recordMetric(metric: AuditMetric) {
        _uiState.update { state ->
            state.copy(auditMetrics = (listOf(metric) + state.auditMetrics).take(20))
        }
    }

    private fun handleNavigate(section: AppSection) {
        _uiState.update { it.copy(section = section) }
        when (section) {
            AppSection.AUTOMATIONS -> scope.launch { refreshAlerts() }
            AppSection.FILES -> scope.launch { loadFileRoots() }
            AppSection.PC_STATUS -> scope.launch { refreshTelemetry() }
            else -> Unit
        }
    }

    private fun startNewChat() {
        _uiState.update {
            it.copy(
                section = AppSection.CHAT,
                activeChatId = null,
                messages = emptyList(),
                draftPrompt = "",
            )
        }
    }

    private fun handlePickTool(tool: ToolCapability) {
        val text = tool.prompt.ifBlank { "Quiero usar «${tool.title}»." }
        _uiState.update { it.copy(section = AppSection.CHAT, draftPrompt = text) }
    }

    private suspend fun selectActiveStrategy(): HasloBackendPort {
        val reachable = _uiState.value.session.isPaired && remoteBackend.ping()
        activeBackend = if (reachable) remoteBackend else offlineBackend
        _uiState.update { it.copy(connectionMode = activeBackend.connectionMode) }
        return activeBackend
    }

    suspend fun refreshAll() {
        _uiState.update { it.copy(isSyncing = true) }
        try {
            val backend = selectActiveStrategy()
            val (projects, chats) = runCatching { backend.fetchCatalog() }.getOrElse { cache.loadCachedCatalog() }
            val tools = runCatching { backend.fetchTools() }.getOrElse { cache.loadCachedTools() }
            val alerts = runCatching { backend.fetchAlerts() }.getOrDefault(emptyList())
            val telemetry = runCatching { backend.fetchTelemetry() }.getOrDefault(PcTelemetry())
            if (backend.connectionMode == ConnectionMode.PC_ONLINE) {
                cache.saveCachedCatalog(projects, chats)
                if (tools.isNotEmpty()) cache.saveCachedTools(tools)
            }
            _uiState.update {
                it.copy(
                    projects = projects,
                    chats = chats,
                    tools = tools.ifEmpty { cache.loadCachedTools() },
                    alerts = alerts,
                    telemetry = telemetry,
                    isSyncing = false,
                )
            }
        } catch (error: Exception) {
            _uiState.update {
                it.copy(
                    isSyncing = false,
                    statusBanner = error.message ?: "No se pudo sincronizar con Haslo.",
                )
            }
        }
    }

    private suspend fun openChat(chatId: String) {
        _uiState.update { it.copy(section = AppSection.CHAT, activeChatId = chatId, isSyncing = true) }
        val loaded = runCatching { activeBackend.fetchChatMessages(chatId) }
            .getOrElse { cache.loadCachedMessages(chatId) }
        cache.saveCachedMessages(chatId, loaded)
        _uiState.update { it.copy(messages = loaded, isSyncing = false) }
    }

    private suspend fun deleteChat(chatId: String) {
        runCatching { activeBackend.deleteChat(chatId) }
        _uiState.update { state ->
            val remaining = state.chats.filterNot { it.id == chatId }
            val resetActive = state.activeChatId == chatId
            state.copy(
                chats = remaining,
                activeChatId = if (resetActive) null else state.activeChatId,
                messages = if (resetActive) emptyList() else state.messages,
            )
        }
    }

    private suspend fun sendPrompt(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _uiState.value.isSending) return

        val userMessage = ChatMessage(
            id = "u_${UUID.randomUUID().toString().take(8)}",
            role = "user",
            content = text,
        )
        _uiState.update {
            it.copy(
                draftPrompt = "",
                isSending = true,
                messages = it.messages + userMessage,
            )
        }

        try {
            val backend = selectActiveStrategy()
            var chatId = _uiState.value.activeChatId
            if (chatId == null) {
                val created = runCatching {
                    backend.createChat(text.take(42))
                }.getOrNull()
                if (created != null) {
                    chatId = created.id
                    _uiState.update { it.copy(activeChatId = chatId, chats = listOf(created) + it.chats) }
                }
            }
            val reply = backend.sendMessage(text, chatId)
            val resolvedChatId = reply.chatId ?: chatId
            val assistantMsg = ChatMessage(
                id = "a_${UUID.randomUUID().toString().take(8)}",
                role = "agent",
                content = reply.reply,
                model = reply.model,
                durationMs = reply.durationMs,
            )
            _uiState.update { state ->
                val updatedMessages = state.messages + assistantMsg
                if (!resolvedChatId.isNullOrBlank()) {
                    cache.saveCachedMessages(resolvedChatId, updatedMessages)
                }
                state.copy(
                    activeChatId = resolvedChatId,
                    messages = updatedMessages,
                    isSending = false,
                )
            }
        } catch (error: Exception) {
            val failMsg = ChatMessage(
                id = "e_${UUID.randomUUID().toString().take(8)}",
                role = "agent",
                content = "No se pudo completar la solicitud: ${error.message ?: "error de red"}",
                model = "error",
            )
            _uiState.update {
                it.copy(
                    messages = it.messages + failMsg,
                    isSending = false,
                    statusBanner = error.message,
                )
            }
        }
    }

    private suspend fun sendVoice(audioFile: File) {
        if (_uiState.value.isSending) return
        val voiceBubble = ChatMessage(
            id = "v_${UUID.randomUUID().toString().take(8)}",
            role = "user",
            content = "Nota de voz enviada (${audioFile.name})",
        )
        _uiState.update { it.copy(isSending = true, messages = it.messages + voiceBubble) }
        try {
            val backend = selectActiveStrategy()
            val reply = backend.sendVoiceNote(audioFile, _uiState.value.activeChatId)
            val assistantMsg = ChatMessage(
                id = "a_${UUID.randomUUID().toString().take(8)}",
                role = "agent",
                content = reply.reply,
                model = reply.model,
                durationMs = reply.durationMs,
            )
            _uiState.update { it.copy(messages = it.messages + assistantMsg, isSending = false) }
        } catch (error: Exception) {
            _uiState.update {
                it.copy(
                    isSending = false,
                    statusBanner = error.message ?: "No se pudo enviar la nota de voz.",
                )
            }
        } finally {
            audioFile.delete()
        }
    }

    private suspend fun refreshAlerts() {
        val alerts = runCatching { selectActiveStrategy().fetchAlerts() }.getOrDefault(emptyList())
        _uiState.update { it.copy(alerts = alerts) }
    }

    private suspend fun createAutomation(cmd: HasloCommand.CreateAutomation) {
        runCatching {
            selectActiveStrategy().createAlert(cmd.conditionType, cmd.targetValue, cmd.message)
        }.onSuccess { created ->
            _uiState.update {
                it.copy(
                    alerts = listOf(created) + it.alerts,
                    statusBanner = "Automatización #${created.id} creada en tu laptop.",
                )
            }
        }.onFailure { err ->
            _uiState.update { it.copy(statusBanner = err.message ?: "No se pudo crear la automatización.") }
        }
    }

    private suspend fun cancelAutomation(alertId: Int) {
        runCatching { selectActiveStrategy().cancelAlert(alertId) }.onSuccess {
            _uiState.update { state ->
                state.copy(alerts = state.alerts.filterNot { it.id == alertId })
            }
        }
    }

    private suspend fun refreshTelemetry() {
        val telemetry = runCatching { selectActiveStrategy().fetchTelemetry() }.getOrDefault(PcTelemetry())
        _uiState.update { it.copy(telemetry = telemetry) }
    }

    private suspend fun captureScreen() {
        _uiState.update { it.copy(isSyncing = true) }
        runCatching { selectActiveStrategy().captureMonitor() }
            .onSuccess { preview ->
                _uiState.update {
                    it.copy(
                        monitorPreview = preview,
                        section = AppSection.PC_STATUS,
                        isSyncing = false,
                    )
                }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(isSyncing = false, statusBanner = err.message ?: "No se pudo capturar pantalla.")
                }
            }
    }

    private suspend fun loadFileRoots() {
        _uiState.update { it.copy(isSyncing = true) }
        selectActiveStrategy()
        runCatching { fileProxy.roots() }
            .onSuccess { roots ->
                _uiState.update { it.copy(fileRoots = roots, isSyncing = false) }
            }
            .onFailure { err ->
                _uiState.update { it.copy(isSyncing = false, statusBanner = err.message) }
            }
    }

    private suspend fun openDirectory(path: String) {
        _uiState.update { it.copy(isSyncing = true) }
        runCatching { fileProxy.list(path) }
            .onSuccess { listing ->
                _uiState.update { it.copy(directoryListing = listing, isSyncing = false) }
            }
            .onFailure { err ->
                _uiState.update { it.copy(isSyncing = false, statusBanner = err.message) }
            }
    }

    private suspend fun readFile(path: String, name: String) {
        runCatching { fileProxy.readText(path) }
            .onSuccess { content ->
                _uiState.update { it.copy(fileEditor = FileEditorState(path, name, content)) }
            }
            .onFailure { err ->
                _uiState.update { it.copy(statusBanner = err.message ?: "Este archivo debe descargarse para abrirlo.") }
            }
    }

    private suspend fun saveFile(path: String, content: String) {
        runCatching { fileProxy.writeText(path, content) }
            .onSuccess {
                _uiState.update {
                    it.copy(
                        fileEditor = null,
                        statusBanner = "Archivo guardado en tu laptop (con respaldo .bak).",
                    )
                }
            }
            .onFailure { err ->
                _uiState.update { it.copy(statusBanner = err.message) }
            }
    }

    private suspend fun uploadFile(cmd: HasloCommand.UploadFileToDirectory) {
        runCatching { fileProxy.upload(cmd.directory, cmd.fileName, cmd.bytes) }
            .onSuccess {
                _uiState.update { it.copy(statusBanner = "Archivo «${cmd.fileName}» subido a tu laptop.") }
                openDirectory(cmd.directory)
            }
            .onFailure { err ->
                _uiState.update { it.copy(statusBanner = err.message) }
            }
    }

    private suspend fun pairWithPc(cmd: HasloCommand.PairWithPc) {
        _uiState.update { it.copy(isSyncing = true) }
        runCatching { remoteBackend.pair(cmd.serverUrl, cmd.pairCode, cmd.deviceName) }
            .onSuccess { newSession ->
                cache.saveSession(newSession)
                _uiState.update {
                    it.copy(
                        session = newSession,
                        isSyncing = false,
                        statusBanner = "Teléfono vinculado con Haslo Desktop.",
                    )
                }
                refreshAll()
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(isSyncing = false, statusBanner = err.message ?: "No se pudo vincular con la laptop.")
                }
            }
    }

    private fun saveCloudKey(apiKey: String) {
        val updated = _uiState.value.session.copy(fallbackGeminiApiKey = apiKey.trim())
        cache.saveSession(updated)
        _uiState.update {
            it.copy(
                session = updated,
                connectionMode = if (activeBackend === remoteBackend) ConnectionMode.PC_ONLINE else offlineBackend.connectionMode,
                statusBanner = if (apiKey.isBlank()) "Clave de respaldo nube eliminada." else "Modo nube guardado para cuando la laptop esté apagada.",
            )
        }
    }

    private fun disconnectPc() {
        val updated = _uiState.value.session.copy(serverUrl = "", bearerToken = "", deviceId = "")
        cache.saveSession(updated)
        activeBackend = offlineBackend
        _uiState.update {
            it.copy(
                session = updated,
                connectionMode = offlineBackend.connectionMode,
                statusBanner = "Laptop desvinculada de este teléfono.",
            )
        }
    }

    private fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings) {
        val next = transform(_uiState.value.appearance)
        cache.saveAppearance(next)
        _uiState.update { it.copy(appearance = next) }
    }
}
