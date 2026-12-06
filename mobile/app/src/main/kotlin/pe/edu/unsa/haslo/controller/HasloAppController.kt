package pe.edu.unsa.haslo.controller

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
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
import pe.edu.unsa.haslo.domain.TaskPlanDetail
import pe.edu.unsa.haslo.domain.ToolCapability
import pe.edu.unsa.haslo.model.HasloBackendFactory
import pe.edu.unsa.haslo.model.HasloBackendPort
import pe.edu.unsa.haslo.model.HasloCacheSnapshot
import pe.edu.unsa.haslo.model.RemoteFileProxy
import pe.edu.unsa.haslo.model.GeminiKeyVerifier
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
    val taskPlan: TaskPlanDetail? = null,
    val telemetry: PcTelemetry = PcTelemetry(),
    val monitorPreview: MonitorPreview? = null,
    val fileRoots: List<RemoteFileRoot> = emptyList(),
    val directoryListing: RemoteDirectoryListing? = null,
    val fileEditor: FileEditorState? = null,
    val auditMetrics: List<AuditMetric> = emptyList(),
    val statusBanner: String? = null,
    val chatImage: ByteArray? = null,
    val imageLoading: Boolean = false,
    val geminiChecking: Boolean = false,
    val geminiCheckResult: String? = null,
    val geminiAvailableModels: List<String> = emptyList(),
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
            activeChatId = cache.loadActiveChatId()?.let { saved ->
                cache.loadCachedCatalog().second.firstOrNull { it.id == saved }?.id
            } ?: if (cache.loadActiveChatId() == null) cache.loadCachedCatalog().second.firstOrNull()?.id else null,
            messages = (cache.loadActiveChatId()?.takeIf(String::isNotBlank)
                ?: if (cache.loadActiveChatId() == null) cache.loadCachedCatalog().second.firstOrNull()?.id else null)
                ?.let(cache::loadCachedMessages).orEmpty(),
            tools = cache.loadCachedTools(),
        ),
    )
    val uiState: StateFlow<HasloUiState> = _uiState.asStateFlow()

    private val remoteBackend: HasloBackendPort = remoteFactory({ _uiState.value.session }, ::recordMetric)
    private val offlineBackend: HasloBackendPort = offlineFactory({ _uiState.value.session }, cache, ::recordMetric)
    private var activeBackend: HasloBackendPort = offlineBackend
    private var imageGeneration = 0
    private var localDraft = false
    private var explicitBlankChat = cache.loadActiveChatId() == ""

    val fileProxy: RemoteFileProxy = RemoteFileProxy { activeBackend }

    fun setDraftPrompt(text: String) {
        _uiState.update { it.copy(draftPrompt = text) }
    }

    fun applyDictation(text: String) {
        val recognized = text.trim()
        if (recognized.isEmpty()) return
        _uiState.update { it.copy(draftPrompt = listOf(it.draftPrompt.trim(), recognized).filter(String::isNotEmpty).joinToString(" "), statusBanner = "Revisa el dictado y pulsa Enviar cuando esté listo.") }
    }

    fun dispatch(command: HasloCommand) {
        when (command) {
            is HasloCommand.ViewImage -> {
                val generation = ++imageGeneration
                scope.launch {
                    if (generation != imageGeneration) return@launch
                    _uiState.update { it.copy(imageLoading = true, chatImage = null) }
                    runCatching { remoteBackend.previewImage(command.path) }
                        .onSuccess { bytes -> if (generation == imageGeneration) _uiState.update { it.copy(imageLoading = false, chatImage = bytes) } }
                        .onFailure { error -> if (generation == imageGeneration) _uiState.update { it.copy(imageLoading = false, statusBanner = error.message) } }
                }
            }
            is HasloCommand.CloseImage -> { imageGeneration++; _uiState.update { it.copy(chatImage = null, imageLoading = false) } }
            is HasloCommand.Navigate -> handleNavigate(command.section)
            is HasloCommand.RefreshAll -> scope.launch { refreshAll() }
            is HasloCommand.NewChat -> startNewChat(local = _uiState.value.connectionMode != ConnectionMode.PC_ONLINE)
            is HasloCommand.NewLocalChat -> startNewChat(local = true)
            is HasloCommand.NewPcChat -> startNewChat(local = false)
            is HasloCommand.OpenChat -> scope.launch { openChat(command.chatId) }
            is HasloCommand.DeleteChat -> scope.launch { deleteChat(command.chatId) }
            is HasloCommand.SendPrompt -> scope.launch { sendPrompt(command.text) }
            is HasloCommand.CreateAutomation -> scope.launch { createAutomation(command) }
            is HasloCommand.CancelAutomation -> scope.launch { cancelAutomation(command.alertId) }
            is HasloCommand.TriggerAcademicRoutine -> scope.launch { triggerAcademicRoutine() }
            is HasloCommand.PreparePcWorkspace -> scope.launch { preparePcWorkspace(command.taskId) }
            is HasloCommand.ViewTaskPlan -> scope.launch { viewTaskPlan(command.taskId) }
            is HasloCommand.CloseTaskPlan -> _uiState.update { it.copy(taskPlan = null) }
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
            is HasloCommand.VerifyGeminiKey -> scope.launch { verifyGeminiKey(command.apiKey) }
            is HasloCommand.LoadGeminiModels -> scope.launch { loadGeminiModels() }
            is HasloCommand.SelectGeminiModel -> selectGeminiModel(command.model)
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
            AppSection.GEMINI -> scope.launch { loadGeminiModels() }
            else -> Unit
        }
    }

    private fun startNewChat(local: Boolean) {
        localDraft = local
        explicitBlankChat = true
        cache.saveActiveChatId(null)
        _uiState.update {
            it.copy(
                section = AppSection.CHAT,
                activeChatId = null,
                messages = emptyList(),
                draftPrompt = "",
            )
        }
    }

    private suspend fun selectActiveStrategy(): HasloBackendPort {
        val reachable = _uiState.value.session.isPaired && remoteBackend.ping()
        activeBackend = if (reachable) remoteBackend else offlineBackend
        _uiState.update { it.copy(connectionMode = activeBackend.connectionMode) }
        return activeBackend
    }

    suspend fun watchLive() {
        var revision = ""
        while (currentCoroutineContext().isActive) {
            if (!_uiState.value.session.isPaired) { revision = ""; delay(1000); continue }
            try {
                val next = remoteBackend.awaitChanges(revision)
                if (next != revision) { revision = next; refreshLive() }
                delay(150)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { if (!_uiState.value.isSending) { activeBackend = offlineBackend; _uiState.update { it.copy(connectionMode = offlineBackend.connectionMode) } }; delay(2500) }
        }
    }

    private suspend fun refreshLive() {
        val (projects, remoteChats) = remoteBackend.fetchCatalog()
        val chats = remoteChats + cache.loadCachedCatalog().second.filter { it.id.startsWith("offline_") }
        val snapshot = _uiState.value
        val id = snapshot.activeChatId?.takeIf { chosen -> chats.any { it.id == chosen } }
        val chosen = id ?: if (!explicitBlankChat && snapshot.activeChatId == null) remoteChats.firstOrNull()?.id else null
        val messages = if (chosen != null && !snapshot.isSending)
            (if (chosen.startsWith("offline_")) cache.loadCachedMessages(chosen) else remoteBackend.fetchChatMessages(chosen)) else null
        val alerts = remoteBackend.fetchAlerts()
        if (_uiState.value.session != snapshot.session) return
        activeBackend = remoteBackend
        cache.saveCachedCatalog(projects, chats)
        if (chosen != null && messages != null) cache.saveCachedMessages(chosen, messages)
        _uiState.update { state ->
            state.copy(projects = projects, chats = chats, alerts = alerts, connectionMode = ConnectionMode.PC_ONLINE,
                activeChatId = if (!state.isSending && state.activeChatId == snapshot.activeChatId) chosen else state.activeChatId,
                messages = if (!state.isSending && state.activeChatId == snapshot.activeChatId) messages ?: if (snapshot.activeChatId != null && id == null) emptyList() else state.messages else state.messages)
        }
        if (chosen != null && !snapshot.isSending) cache.saveActiveChatId(chosen)
    }

    suspend fun refreshAll() {
        _uiState.update { it.copy(isSyncing = true) }
        try {
            val backend = selectActiveStrategy()
            val (projects, fetched) = runCatching { backend.fetchCatalog() }.getOrElse { cache.loadCachedCatalog() }
            val chats = if (backend.connectionMode == ConnectionMode.PC_ONLINE)
                fetched + cache.loadCachedCatalog().second.filter { it.id.startsWith("offline_") }
                else fetched
            val tools = runCatching { backend.fetchTools() }.getOrElse { cache.loadCachedTools() }
            val alerts = runCatching { backend.fetchAlerts() }.getOrDefault(emptyList())
            val telemetry = runCatching { backend.fetchTelemetry() }.getOrDefault(PcTelemetry())
            if (backend.connectionMode == ConnectionMode.PC_ONLINE) {
                cache.saveCachedCatalog(projects, chats)
                if (tools.isNotEmpty()) cache.saveCachedTools(tools)
            }
            val activeId = _uiState.value.activeChatId
            val pcMessages = if (backend.connectionMode == ConnectionMode.PC_ONLINE && activeId != null && !activeId.startsWith("offline_") && !_uiState.value.isSending)
                runCatching { backend.fetchChatMessages(activeId) }.getOrNull() else null
            if (activeId != null && pcMessages != null) cache.saveCachedMessages(activeId, pcMessages)
            _uiState.update {
                it.copy(
                    projects = projects,
                    chats = chats,
                    tools = tools.ifEmpty { cache.loadCachedTools() },
                    alerts = alerts,
                    telemetry = telemetry,
                    messages = if (it.activeChatId == activeId && pcMessages != null) pcMessages else it.messages,
                    isSyncing = false,
                )
            }
            if (!explicitBlankChat && _uiState.value.activeChatId == null && chats.isNotEmpty()) {
                openChat(chats.first().id)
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
        explicitBlankChat = false
        cache.saveActiveChatId(chatId)
        _uiState.update { it.copy(section = AppSection.CHAT, activeChatId = chatId, isSyncing = true) }
        val backend = if (chatId.startsWith("offline_")) offlineBackend else activeBackend
        val loaded = runCatching { backend.fetchChatMessages(chatId) }
            .getOrElse { cache.loadCachedMessages(chatId) }
        cache.saveCachedMessages(chatId, loaded)
        _uiState.update { it.copy(messages = loaded, isSyncing = false) }
    }

    private suspend fun deleteChat(chatId: String) {
        val backend = if (chatId.startsWith("offline_")) offlineBackend else remoteBackend
        val deleted = runCatching { backend.deleteChat(chatId) }.getOrElse { error ->
            _uiState.update { it.copy(statusBanner = error.message ?: "No se pudo eliminar el chat.") }
            return
        }
        if (!deleted) return
        cache.removeCachedMessages(chatId)
        val (projects, cachedChats) = cache.loadCachedCatalog()
        cache.saveCachedCatalog(projects, cachedChats.filterNot { it.id == chatId })
        if (_uiState.value.activeChatId == chatId) cache.saveActiveChatId(null)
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
        val selectedId = _uiState.value.activeChatId
        val useLocal = selectedId?.startsWith("offline_") ?: localDraft
        val pcBackend = if (useLocal) null else selectActiveStrategy()
        val temporaryPcTurn = !useLocal && pcBackend?.connectionMode != ConnectionMode.PC_ONLINE && selectedId != null
        if (!useLocal && pcBackend?.connectionMode != ConnectionMode.PC_ONLINE && !temporaryPcTurn) {
            _uiState.update { it.copy(statusBanner = "La PC está desconectada. Crea un chat local para conversar desde el móvil.") }
            return
        }
        if ((temporaryPcTurn || useLocal) && _uiState.value.session.fallbackGeminiApiKey.isBlank()) {
            _uiState.update { it.copy(statusBanner = "Para conversar sin la PC, configura Gemini en Conectar una IA.") }
            return
        }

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
            val backend = if (useLocal || temporaryPcTurn) offlineBackend else pcBackend ?: error("PC no disponible")
            var chatId = _uiState.value.activeChatId
            if (chatId == null) {
                val created = runCatching {
                    backend.createChat(text.take(42))
                }.getOrNull()
                if (created != null) {
                    chatId = created.id
                    _uiState.update { it.copy(activeChatId = chatId, chats = listOf(created) + it.chats) }
                    cache.saveActiveChatId(chatId)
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
                images = listOfNotNull(reply.imagePath),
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
            if (resolvedChatId != null) cache.saveActiveChatId(resolvedChatId)
            if (temporaryPcTurn) _uiState.update { it.copy(statusBanner = "Conversación temporal en este móvil. Al reconectar la PC, se quitarán estos mensajes.") }
            if (temporaryPcTurn && remoteBackend.ping()) runCatching { refreshLive() }
            if (backend.connectionMode == ConnectionMode.PC_ONLINE) runCatching { refreshLive() }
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

    private suspend fun triggerAcademicRoutine() {
        _uiState.update { it.copy(isSyncing = true) }
        runCatching { selectActiveStrategy().triggerAcademicRoutine() }
            .onSuccess { summary ->
                val alerts = runCatching { selectActiveStrategy().fetchAlerts() }.getOrDefault(_uiState.value.alerts)
                _uiState.update { it.copy(isSyncing = false, alerts = alerts, statusBanner = summary) }
            }
            .onFailure { err ->
                _uiState.update { it.copy(isSyncing = false, statusBanner = err.message ?: "No se pudo revisar tareas.") }
            }
    }

    private suspend fun preparePcWorkspace(taskId: Int) {
        runCatching { selectActiveStrategy().preparePcWorkspace(taskId) }
            .onSuccess { dir ->
                _uiState.update { it.copy(statusBanner = "Carpeta y plan abiertos en tu PC: $dir") }
            }
            .onFailure { err ->
                _uiState.update { it.copy(statusBanner = err.message ?: "No se pudo preparar la PC.") }
            }
    }

    private suspend fun viewTaskPlan(taskId: Int) {
        _uiState.update { it.copy(isSyncing = true) }
        runCatching { selectActiveStrategy().fetchTaskPlan(taskId) }
            .onSuccess { detail ->
                _uiState.update { it.copy(isSyncing = false, taskPlan = detail) }
            }
            .onFailure { err ->
                _uiState.update { it.copy(isSyncing = false, statusBanner = err.message ?: "No se pudo cargar el plan.") }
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
        val updated = _uiState.value.session.copy(fallbackGeminiApiKey = apiKey.trim(), preferredGeminiModel = if (apiKey.trim() == _uiState.value.session.fallbackGeminiApiKey) _uiState.value.session.preferredGeminiModel else "")
        cache.saveSession(updated)
        _uiState.update {
            it.copy(
                session = updated,
                connectionMode = if (activeBackend === remoteBackend) ConnectionMode.PC_ONLINE else offlineBackend.connectionMode,
                geminiCheckResult = null,
                geminiAvailableModels = if (apiKey.trim() == it.session.fallbackGeminiApiKey) it.geminiAvailableModels else emptyList(),
                statusBanner = if (apiKey.isBlank()) "Clave de Gemini eliminada." else "Clave guardada en este teléfono para usar Gemini cuando la PC no esté disponible.",
            )
        }
    }

    private suspend fun verifyGeminiKey(apiKey: String) {
        val candidate = apiKey.trim()
        if (candidate.isEmpty()) {
            _uiState.update { it.copy(geminiCheckResult = "Introduce una clave para comprobarla.") }
            return
        }
        _uiState.update { it.copy(geminiChecking = true, geminiCheckResult = null) }
        val models = runCatching { GeminiKeyVerifier.availableModels(candidate) }.getOrDefault(emptyList())
        val result = GeminiKeyVerifier.verify(candidate)
        _uiState.update { it.copy(geminiChecking = false, geminiCheckResult = result, geminiAvailableModels = models) }
    }

    private suspend fun loadGeminiModels() {
        val key = _uiState.value.session.fallbackGeminiApiKey
        if (key.isBlank()) return
        val models = runCatching { GeminiKeyVerifier.availableModels(key) }.getOrDefault(emptyList())
        _uiState.update { it.copy(geminiAvailableModels = models) }
    }

    private fun selectGeminiModel(model: String) {
        if (model.isNotEmpty() && model !in _uiState.value.geminiAvailableModels) return
        val updated = _uiState.value.session.copy(preferredGeminiModel = model)
        cache.saveSession(updated)
        _uiState.update { it.copy(session = updated) }
    }


    private fun disconnectPc() {
        scope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val revoked = runCatching { remoteBackend.disconnect() }.getOrDefault(false)
            val updated = _uiState.value.session.copy(serverUrl = "", bearerToken = "", deviceId = "")
            cache.saveSession(updated)
            activeBackend = offlineBackend
            _uiState.update {
                it.copy(session = updated, connectionMode = offlineBackend.connectionMode, isSyncing = false,
                    statusBanner = if (revoked) "Desconectado. Acceso revocado en la PC." else "Desconectado de este teléfono. Si la PC estaba sin conexión, puedes revocar el dispositivo desde el escritorio.")
            }
        }
    }

    private fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings) {
        val next = transform(_uiState.value.appearance)
        cache.saveAppearance(next)
        _uiState.update { it.copy(appearance = next) }
    }
}
