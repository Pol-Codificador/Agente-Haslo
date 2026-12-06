package pe.edu.unsa.haslo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import pe.edu.unsa.haslo.model.formatNotebookDraft

class NotebookAiTest {
    @Test
    fun disconnectedNotebookUsesOnlyMobileGemini() = runBlocking {
        val result = formatNotebookDraft(false, { throw AssertionError("Consultó la PC") }, { "Texto corregido" })
        assertEquals("Texto corregido", result)
    }

    @Test
    fun notebookUsesMobileGeminiIfDesktopFails() = runBlocking {
        val result = formatNotebookDraft(true, { error("PC no disponible") }, { "Texto corregido" })
        assertEquals("Texto corregido", result)
    }
}
