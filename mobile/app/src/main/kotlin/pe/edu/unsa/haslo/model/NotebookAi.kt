package pe.edu.unsa.haslo.model

import kotlinx.coroutines.CancellationException

internal suspend fun formatNotebookDraft(
    pcOnline: Boolean,
    fromPc: suspend () -> String,
    fromMobile: (suspend () -> String)?,
): String {
    if (pcOnline) {
        try {
            return fromPc()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (fromMobile == null) throw error
        }
    }
    return fromMobile?.invoke()
        ?: error("Agrega una clave Gemini en Conectar una IA para mejorar apuntes sin la PC.")
}
