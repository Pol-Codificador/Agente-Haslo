package pe.edu.unsa.haslo.model

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Comprueba la misma operación y modelo que utiliza el respaldo móvil. */
object GeminiKeyVerifier {
    private var catalogKey: String? = null
    private var catalogUntil: Long = 0
    private var catalog: List<String> = emptyList()
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun availableModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        if (apiKey == catalogKey && System.currentTimeMillis() < catalogUntil) return@withContext catalog
        discover(apiKey).also {
            catalogKey = apiKey
            catalog = it
            catalogUntil = System.currentTimeMillis() + 5 * 60_000
        }
    }

    suspend fun generate(apiKey: String, payload: String, preferredModel: String = "", prompt: String = ""): Pair<String, String> = withContext(Dispatchers.IO) {
        val models = availableModels(apiKey)
        val complex = Regex("(?i)\\b(c[oó]digo|program|analiz|razon|investig|proyecto|depur|arquitectura|explica.*paso|diseñ)\\w*").containsMatchIn(prompt) || prompt.length > 700
        val ordered = models.filter { "flash" in it }.sortedWith(compareBy<String> { if (complex) "lite" in it else "lite" !in it }
            .thenBy { "flash" !in it }.thenByDescending { it })
        val candidates = (listOfNotNull(preferredModel.takeIf(models::contains)) + ordered).distinct().take(12)
        if (candidates.isEmpty()) error("Esta clave no ofrece modelos de texto Gemini disponibles.")
        var lastCode = 404
        for (model in candidates) {
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                .header("x-goog-api-key", apiKey)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                lastCode = response.code
                if (response.isSuccessful) {
                    return@withContext model to response.body?.string().orEmpty()
                }
                if (response.code !in listOf(404, 429, 503)) error("Gemini respondió HTTP ${response.code}.")
            }
        }
        error("No hay un modelo Gemini disponible ahora (último HTTP $lastCode).")
    }

    private fun discover(apiKey: String): List<String> {
        val models = mutableListOf<String>()
        var pageToken: String? = null
        for (page in 0 until 5) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models" +
                (pageToken?.let { "?pageToken=$it" } ?: "")
            val request = Request.Builder().url(url).header("x-goog-api-key", apiKey).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("No se pudo consultar Gemini (HTTP ${response.code}).")
                val root = Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
                root["models"]?.jsonArray.orEmpty().forEach { element ->
                    val model = element.jsonObject
                    val name = model["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/") ?: return@forEach
                    val methods = model["supportedGenerationMethods"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }
                    if ("generateContent" in methods && name.startsWith("gemini-") && listOf("image", "video", "audio", "live", "tts", "embedding", "banana", "robotics").none { it in name }) models += name
                }
                pageToken = root["nextPageToken"]?.jsonPrimitive?.contentOrNull
            }
            if (pageToken.isNullOrBlank()) break
        }
        return models.distinct().sortedWith(compareBy<String> { "lite" !in it }.thenBy { "flash" !in it }.thenByDescending { it })
    }

    suspend fun verify(apiKey: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val (_, body) = generate(apiKey, """{"contents":[{"parts":[{"text":"Responde OK"}]}],"generationConfig":{"maxOutputTokens":16}}""")
            val candidates = Json.parseToJsonElement(body).jsonObject["candidates"]?.jsonArray
            if (candidates.isNullOrEmpty()) "Gemini respondió, pero no devolvió contenido."
            else "Funciona: Gemini respondió desde este teléfono."
        }.getOrElse { error -> error.message?.takeIf { it.startsWith("Gemini") || it.startsWith("No hay") || it.startsWith("Esta clave") || it.startsWith("No se pudo consultar") }
            ?: "No se pudo conectar con Gemini. Revisa internet y vuelve a comprobar." }
    }
}
