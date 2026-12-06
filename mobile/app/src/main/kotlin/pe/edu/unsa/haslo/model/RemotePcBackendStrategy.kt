package pe.edu.unsa.haslo.model

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import pe.edu.unsa.haslo.domain.AutomationAlert
import pe.edu.unsa.haslo.domain.ChatMessage
import pe.edu.unsa.haslo.domain.ChatReply
import pe.edu.unsa.haslo.domain.ChatSummary
import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.domain.MonitorPreview
import pe.edu.unsa.haslo.domain.TaskPlanDetail
import pe.edu.unsa.haslo.domain.PairedSession
import pe.edu.unsa.haslo.domain.PcTelemetry
import pe.edu.unsa.haslo.domain.ProjectItem
import pe.edu.unsa.haslo.domain.RemoteDirectoryListing
import pe.edu.unsa.haslo.domain.RemoteFileEntry
import pe.edu.unsa.haslo.domain.RemoteFileRoot
import pe.edu.unsa.haslo.domain.ToolCapability
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Patrón Strategy + Adapter: implementa HasloBackendPort conectándose al backend FastAPI
 * de la laptop (vía Tailscale o Wi-Fi LAN) con Bearer Token y adaptando los DTOs JSON.
 */
class RemotePcBackendStrategy(
    private val sessionProvider: () -> PairedSession,
    private val client: OkHttpClient = defaultHttpClient(),
) : HasloBackendPort {

    override val strategyName: String = "RemotePcHttpStrategy"
    override val connectionMode: ConnectionMode = ConnectionMode.PC_ONLINE

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun baseUrl(): String {
        val raw = sessionProvider().serverUrl.trim().trimEnd('/')
        require(raw.startsWith("http://") || raw.startsWith("https://")) {
            "Configura la URL de tu laptop (ej. http://100.x.y.z:8000)."
        }
        return raw
    }

    private fun requestBuilder(path: String, query: Map<String, String> = emptyMap()): Request.Builder {
        val parsed = (baseUrl() + path).toHttpUrlOrNull()
            ?: throw IllegalArgumentException("URL de servidor inválida.")
        val urlBuilder = parsed.newBuilder()
        query.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
        val builder = Request.Builder().url(urlBuilder.build())
        val token = sessionProvider().bearerToken.trim()
        if (token.isNotEmpty()) {
            builder.header("Authorization", "Bearer $token")
        }
        return builder
    }

    suspend fun notebook(): List<NotebookEntry> =
        json.decodeFromString(executeJson(requestBuilder("/api/notebook").get().build()))

    suspend fun notebookTasks(): List<NotebookTask> =
        json.decodeFromString(executeJson(requestBuilder("/api/notebook/tasks").get().build()))

    suspend fun editNotebookEntry(entry: NotebookEntry) {
        executeJson(requestBuilder("/api/notebook/${entry.id}")
            .put(json.encodeToString(entry).toRequestBody(jsonMedia)).build())
    }

    suspend fun deleteNotebookEntry(id: String) {
        executeJson(requestBuilder("/api/notebook/$id").delete().build())
    }

    suspend fun formatNote(body: String): String {
        val payload = buildJsonObject { put("body", body) }.toString().toRequestBody(jsonMedia)
        val result = executeJson(requestBuilder("/api/notebook/format").post(payload).build())
        return json.parseToJsonElement(result).jsonObject.getValue("body").jsonPrimitive.content
    }

    private suspend fun executeJson(request: Request): String = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    json.parseToJsonElement(bodyText).jsonObject["detail"]?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                throw IllegalStateException(detail ?: "Error HTTP ${response.code} desde la laptop.")
            }
            bodyText
        }
    }

    override suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        val session = sessionProvider()
        if (session.serverUrl.isBlank()) return@withContext false
        runCatching {
            val req = requestBuilder("/api/mobile/ping").get().build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    override suspend fun disconnect(): Boolean = withContext(Dispatchers.IO) {
        val req = requestBuilder("/api/mobile/disconnect").post("{}".toRequestBody(jsonMedia)).build()
        client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build().newCall(req).execute().use { it.isSuccessful }
    }

    override suspend fun awaitChanges(revision: String): String {
        val req = requestBuilder("/api/sync", mapOf("after" to revision)).get().build()
        return json.parseToJsonElement(executeJson(req)).jsonObject.str("revision")
    }

    override suspend fun previewImage(path: String): ByteArray = withContext(Dispatchers.IO) {
        val req = requestBuilder("/api/chat-image", mapOf("path" to path)).get().build()
        client.newCall(req).execute().use { response ->
            check(response.isSuccessful) { "La imagen no está disponible en la PC." }
            val body = response.body ?: error("Imagen vacía")
            require(body.contentLength() <= 20 * 1024 * 1024) { "Imagen demasiado grande" }
            val bytes = body.byteStream().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) { val count = input.read(buffer); if (count < 0) break; require(output.size() + count <= 20 * 1024 * 1024); output.write(buffer, 0, count) }
                output.toByteArray()
            }
            require(bytes.size <= 20 * 1024 * 1024) { "Imagen demasiado grande" }
            bytes
        }
    }

    override suspend fun pair(serverUrl: String, pairCode: String, deviceName: String): PairedSession {
        val cleanUrl = serverUrl.trim().trimEnd('/')
        require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            "La dirección debe empezar con http:// o https://"
        }
        val payload = buildJsonObject {
            put("pair_code", pairCode.trim())
            put("device_name", deviceName.trim().ifEmpty { "Haslo Android" })
        }.toString()
        val req = Request.Builder()
            .url("$cleanUrl/api/mobile/pair/complete")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        val obj = json.parseToJsonElement(executeJson(req)).jsonObject
        return sessionProvider().copy(
            serverUrl = cleanUrl,
            bearerToken = obj["token"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            deviceId = obj["device_id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            deviceName = obj["device_name"]?.jsonPrimitive?.contentOrNull ?: deviceName,
        )
    }

    override suspend fun fetchCatalog(): Pair<List<ProjectItem>, List<ChatSummary>> {
        val req = requestBuilder("/api/chats/projects/catalog").get().build()
        val root = json.parseToJsonElement(executeJson(req)).jsonObject
        val projects = root["projects"]?.jsonArray.orEmpty().map { element ->
            val o = element.jsonObject
            ProjectItem(
                id = o.str("id"),
                title = o.str("title"),
                folderPath = o.str("folder_path"),
                chatsCount = o.int("chats"),
            )
        }
        val chats = root["chats"]?.jsonArray.orEmpty().map { element ->
            val o = element.jsonObject
            ChatSummary(
                id = o.str("id"),
                title = o.str("title"),
                projectId = o["project_id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                updated = o.str("updated"),
            )
        }
        return projects to chats
    }

    override suspend fun createChat(title: String, projectId: String?): ChatSummary {
        val payload = buildJsonObject {
            put("title", title.ifBlank { "Nuevo chat" })
            put("context", "")
            put("turns", 4)
            if (!projectId.isNullOrBlank()) put("project_id", projectId)
        }.toString()
        val req = requestBuilder("/api/chats").post(payload.toRequestBody(jsonMedia)).build()
        val o = json.parseToJsonElement(executeJson(req)).jsonObject
        return ChatSummary(
            id = o.str("id"),
            title = o.str("title").ifBlank { title },
            projectId = o["project_id"]?.jsonPrimitive?.contentOrNull,
            updated = o.str("updated"),
        )
    }

    override suspend fun fetchChatMessages(chatId: String): List<ChatMessage> {
        val req = requestBuilder("/api/chats/$chatId").get().build()
        val root = json.parseToJsonElement(executeJson(req)).jsonObject
        return root["messages"]?.jsonArray.orEmpty().mapIndexed { index, element ->
            val o = element.jsonObject
            val meta = (o["meta"] as? JsonObject) ?: runCatching { json.parseToJsonElement(o.str("meta")).jsonObject }.getOrNull()
            ChatMessage(
                id = o["id"]?.jsonPrimitive?.contentOrNull ?: "m_$index",
                role = o.str("role").ifBlank { "agent" },
                content = o.str("content"),
                model = meta?.str("model").orEmpty(),
                durationMs = meta?.get("duration_ms")?.jsonPrimitive?.intOrNull,
                images = meta?.get("images")?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull },
            )
        }
    }

    override suspend fun deleteChat(chatId: String): Boolean {
        val req = requestBuilder("/api/chats/$chatId").delete().build()
        executeJson(req)
        return true
    }

    override suspend fun sendMessage(message: String, chatId: String?): ChatReply {
        val payload = buildJsonObject {
            put("message", message)
            put("sender", "mobile")
            put("source", "mobile")
            if (!chatId.isNullOrBlank()) put("chat_id", chatId)
        }.toString()
        val req = requestBuilder("/chat").post(payload.toRequestBody(jsonMedia)).build()
        return parseChatReply(json.parseToJsonElement(executeJson(req)).jsonObject)
    }

    override suspend fun fetchTools(): List<ToolCapability> {
        val req = requestBuilder("/api/tools/catalog").get().build()
        val arr: JsonArray = json.parseToJsonElement(executeJson(req)).jsonArray
        return arr.map { element ->
            val o = element.jsonObject
            ToolCapability(
                id = o.str("id"),
                title = o.str("title"),
                category = o.str("category"),
                description = o.str("description"),
                prompt = o.str("prompt"),
            )
        }
    }

    override suspend fun fetchAlerts(): List<AutomationAlert> {
        val req = requestBuilder("/api/alerts").get().build()
        val root = json.parseToJsonElement(executeJson(req)).jsonObject
        return root["alerts"]?.jsonArray.orEmpty().map { element ->
            val o = element.jsonObject
            val meta = o["metadata"] as? JsonObject
            val parsedTaskId = meta?.int("task_id")?.takeIf { it > 0 }
            val workspaceDir = meta?.str("workspace_dir")?.ifBlank { null }
            val planPath = meta?.str("plan_path")?.ifBlank { null }
            val fileCount = (meta?.get("files") as? JsonArray)?.size ?: 0
            AutomationAlert(
                id = o.int("id"),
                conditionType = o.str("condition_type"),
                targetValue = o.str("target_value"),
                message = o.str("message"),
                status = o.str("status").ifBlank { "active" },
                detail = o.str("detail"),
                taskId = parsedTaskId,
                workspaceDir = workspaceDir,
                planPath = planPath,
                fileCount = fileCount,
            )
        }
    }

    override suspend fun createAlert(conditionType: String, targetValue: String, message: String): AutomationAlert {
        val payload = buildJsonObject {
            put("condition_type", conditionType)
            put("target_value", targetValue)
            put("message", message)
        }.toString()
        val req = requestBuilder("/api/alerts/create").post(payload.toRequestBody(jsonMedia)).build()
        val o = json.parseToJsonElement(executeJson(req)).jsonObject["alert"]?.jsonObject
            ?: throw IllegalStateException("Respuesta inválida al crear automatización.")
        return AutomationAlert(
            id = o.int("id"),
            conditionType = o.str("condition_type"),
            targetValue = o.str("target_value"),
            message = o.str("message"),
            status = o.str("status").ifBlank { "active" },
            detail = o.str("detail"),
        )
    }

    override suspend fun cancelAlert(alertId: Int): Boolean {
        val req = requestBuilder("/api/alerts/$alertId").delete().build()
        executeJson(req)
        return true
    }

    override suspend fun triggerAcademicRoutine(): String {
        val req = requestBuilder("/api/routines/run").post("{}".toRequestBody(jsonMedia)).build()
        val root = json.parseToJsonElement(executeJson(req)).jsonObject
        val resultObj = root["result"]?.jsonObject
        return resultObj?.str("summary")?.ifBlank { null } ?: "Piloto académico ejecutado."
    }

    override suspend fun preparePcWorkspace(taskId: Int): String {
        val payload = buildJsonObject { put("task_id", taskId) }.toString()
        val req = requestBuilder("/api/routines/prepare-workspace").post(payload.toRequestBody(jsonMedia)).build()
        val root = json.parseToJsonElement(executeJson(req)).jsonObject
        return root.str("workspace_dir").ifBlank { "Espacio de trabajo abierto en tu PC." }
    }

    override suspend fun fetchTaskPlan(taskId: Int): TaskPlanDetail {
        val req = requestBuilder("/api/routines/tasks/$taskId/plan").get().build()
        val root = json.parseToJsonElement(executeJson(req)).jsonObject
        return TaskPlanDetail(
            taskId = root.int("task_id").takeIf { it > 0 } ?: taskId,
            course = root.str("course"),
            title = root.str("title"),
            dueAt = root.str("due_at"),
            workspaceDir = root.str("workspace_dir"),
            files = root["files"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull },
            planMarkdown = root.str("plan_markdown"),
        )
    }

    override suspend fun fetchTelemetry(): PcTelemetry {
        val req = requestBuilder("/api/status").get().build()
        val root = json.parseToJsonElement(executeJson(req)).jsonObject
        val tel = root["telemetry"]?.jsonObject
        val bat = tel?.get("battery")?.jsonObject
        val lima = root["lima"]?.jsonObject
        val models = root["models"]?.jsonObject
        val monitors = root["monitors"]?.jsonObject?.get("detected")?.jsonArray
        return PcTelemetry(
            cpuPercent = tel?.get("cpu_percent")?.jsonPrimitive?.doubleOrNull ?: 0.0,
            ramPercent = tel?.get("ram_percent")?.jsonPrimitive?.doubleOrNull ?: 0.0,
            ramUsedGb = tel?.get("ram_used_gb")?.jsonPrimitive?.doubleOrNull ?: 0.0,
            ramTotalGb = tel?.get("ram_total_gb")?.jsonPrimitive?.doubleOrNull ?: 0.0,
            batteryAvailable = bat?.get("available")?.jsonPrimitive?.booleanOrNull ?: false,
            batteryPercent = bat?.get("percent")?.jsonPrimitive?.doubleOrNull,
            batteryPlugged = bat?.get("plugged")?.jsonPrimitive?.booleanOrNull ?: true,
            limaTime = lima?.str("time").orEmpty(),
            activeModel = models?.str("forced_mode").orEmpty().ifBlank { "Auto" },
            lastUsedModel = models?.str("last_used_model").orEmpty(),
            monitorsCount = monitors?.size ?: 1,
        )
    }

    override suspend fun captureMonitor(): MonitorPreview {
        val req = requestBuilder("/api/monitor/capture")
            .post("{}".toRequestBody(jsonMedia))
            .build()
        val o = json.parseToJsonElement(executeJson(req)).jsonObject
        val dataUrl = o.str("image_data_url")
        val base64Part = dataUrl.substringAfter("base64,", "")
        require(base64Part.isNotEmpty()) { o.str("error").ifBlank { "No se recibió captura de pantalla." } }
        return MonitorPreview(
            label = o.str("label").ifBlank { "Monitor principal" },
            width = o.int("width"),
            height = o.int("height"),
            imageBytes = Base64.getDecoder().decode(base64Part),
        )
    }

    override suspend fun fetchFileRoots(): List<RemoteFileRoot> {
        val req = requestBuilder("/api/mobile/files/roots").get().build()
        val arr = json.parseToJsonElement(executeJson(req)).jsonObject["roots"]?.jsonArray.orEmpty()
        return arr.map { el ->
            val o = el.jsonObject
            RemoteFileRoot(
                id = o.str("id"),
                label = o.str("label"),
                path = o.str("path"),
                exists = o["exists"]?.jsonPrimitive?.booleanOrNull ?: true,
            )
        }
    }

    override suspend fun listDirectory(path: String): RemoteDirectoryListing {
        val req = requestBuilder("/api/mobile/files/list", mapOf("path" to path)).get().build()
        val root = json.parseToJsonElement(executeJson(req)).jsonObject
        val items = root["items"]?.jsonArray.orEmpty().map { el ->
            val o = el.jsonObject
            RemoteFileEntry(
                name = o.str("name"),
                path = o.str("path"),
                isDir = o["is_dir"]?.jsonPrimitive?.booleanOrNull ?: false,
                sizeBytes = o["size_bytes"]?.jsonPrimitive?.longOrNull ?: 0L,
                extension = o.str("extension"),
                modifiedAt = o.str("modified_at"),
            )
        }
        return RemoteDirectoryListing(
            path = root.str("path"),
            parent = root.str("parent"),
            items = items,
        )
    }

    override suspend fun readTextFile(path: String): String {
        val req = requestBuilder("/api/mobile/files/read", mapOf("path" to path)).get().build()
        return json.parseToJsonElement(executeJson(req)).jsonObject.str("content")
    }

    override suspend fun writeTextFile(path: String, content: String): Boolean {
        val payload = buildJsonObject {
            put("path", path)
            put("content", content)
        }.toString()
        val req = requestBuilder("/api/mobile/files/content").put(payload.toRequestBody(jsonMedia)).build()
        executeJson(req)
        return true
    }

    override suspend fun downloadFile(path: String): ByteArray = withContext(Dispatchers.IO) {
        val req = requestBuilder("/api/mobile/files/download", mapOf("path" to path)).get().build()
        client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("No se pudo descargar el archivo (HTTP ${response.code}).")
            }
            response.body?.bytes() ?: ByteArray(0)
        }
    }

    override suspend fun uploadFile(directory: String, fileName: String, bytes: ByteArray): Boolean {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("directory", directory)
            .addFormDataPart("file", fileName, bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        val req = requestBuilder("/api/mobile/files/upload").post(body).build()
        executeJson(req)
        return true
    }

    private fun parseChatReply(obj: JsonObject): ChatReply = ChatReply(
        reply = obj.str("reply"),
        chatId = obj["chat_id"]?.jsonPrimitive?.contentOrNull,
        model = obj.str("model"),
        durationMs = obj["duration_ms"]?.jsonPrimitive?.intOrNull,
        imagePath = obj["image_path"]?.jsonPrimitive?.contentOrNull,
        files = obj["files"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull },
    )

    private fun JsonObject.str(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    private fun JsonObject.int(key: String): Int =
        this[key]?.jsonPrimitive?.intOrNull ?: 0

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
