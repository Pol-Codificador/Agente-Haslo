package pe.edu.unsa.haslo.model

import pe.edu.unsa.haslo.domain.ConnectionMode
import pe.edu.unsa.haslo.domain.RemoteDirectoryListing
import pe.edu.unsa.haslo.domain.RemoteFileRoot

/**
 * Patrón Proxy (Remote + Protection Proxy): protege operaciones sobre archivos de la laptop,
 * validando conectividad, nombres sensibles y límites de tamaño antes de invocar al backend.
 */
class RemoteFileProxy(
    private val backendProvider: () -> HasloBackendPort,
) {
    companion object {
        private val BLOCKED_NAMES = setOf(
            ".env",
            ".provider_keys.json",
            "credentials.json",
            "token.json",
            "google_connection.json",
        )
        private val BLOCKED_EXTENSIONS = setOf(".key", ".pem", ".pfx", ".p12", ".jks", ".keystore")
        const val MAX_UPLOAD_BYTES = 30 * 1024 * 1024
        const val MAX_TEXT_CHARS = 500_000
    }

    private fun requireOnlineBackend(): HasloBackendPort {
        val backend = backendProvider()
        if (backend.connectionMode != ConnectionMode.PC_ONLINE) {
            throw IllegalStateException("Tu laptop debe estar encendida y conectada para acceder a sus archivos.")
        }
        return backend
    }

    fun validateSafeTarget(pathOrName: String) {
        val normalized = pathOrName.trim().lowercase()
        require(normalized.isNotEmpty()) { "La ruta del archivo no puede estar vacía." }
        require(!normalized.contains("..")) { "Ruta rechazada por seguridad." }
        val fileName = normalized.substringAfterLast('/').substringAfterLast('\\')
        require(fileName !in BLOCKED_NAMES && !fileName.startsWith(".env.")) {
            "Archivo protegido: no puede modificarse ni descargarse desde el móvil."
        }
        require(BLOCKED_EXTENSIONS.none { fileName.endsWith(it) }) {
            "Extensión privada protegida por seguridad."
        }
    }

    suspend fun roots(): List<RemoteFileRoot> = requireOnlineBackend().fetchFileRoots()

    suspend fun list(path: String): RemoteDirectoryListing {
        validateSafeTarget(path)
        return requireOnlineBackend().listDirectory(path)
    }

    suspend fun readText(path: String): String {
        validateSafeTarget(path)
        return requireOnlineBackend().readTextFile(path)
    }

    suspend fun writeText(path: String, content: String): Boolean {
        validateSafeTarget(path)
        require(content.length <= MAX_TEXT_CHARS) { "El contenido supera el tamaño permitido." }
        return requireOnlineBackend().writeTextFile(path, content)
    }

    suspend fun download(path: String): ByteArray {
        validateSafeTarget(path)
        return requireOnlineBackend().downloadFile(path)
    }

    suspend fun upload(directory: String, fileName: String, bytes: ByteArray): Boolean {
        validateSafeTarget(directory)
        validateSafeTarget(fileName)
        require(bytes.isNotEmpty()) { "El archivo seleccionado está vacío." }
        require(bytes.size <= MAX_UPLOAD_BYTES) { "El archivo supera el límite de 30 MB." }
        return requireOnlineBackend().uploadFile(directory, fileName, bytes)
    }
}
