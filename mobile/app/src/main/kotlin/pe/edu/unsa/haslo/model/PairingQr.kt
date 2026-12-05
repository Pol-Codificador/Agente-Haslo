package pe.edu.unsa.haslo.model

import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class PairingQr(val url: String, val code: String) {
    companion object {
        fun parse(text: String): PairingQr {
            require(text.length <= 4096) { "El QR no es de Haslo." }
            val obj = Json.parseToJsonElement(text).jsonObject
            require(obj["app"]?.jsonPrimitive?.contentOrNull == "Haslo") { "Escanea un QR de Haslo Desktop." }
            val url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val uri = URI(url)
            require(uri.scheme == "https" && uri.host?.matches(Regex("[a-z0-9-]+\\.trycloudflare\\.com")) == true && uri.userInfo == null && uri.port == -1 && uri.query == null && uri.fragment == null && uri.path.orEmpty().isEmpty()) { "Este QR no contiene un enlace seguro de Haslo." }
            val code = obj["pair_code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            require(code.matches(Regex("HSL-[A-Z0-9]{6,24}"))) { "Código de vinculación inválido." }
            return PairingQr(url, code)
        }
    }
}
