package pe.edu.unsa.haslo.controller

import pe.edu.unsa.haslo.domain.AppSection
import pe.edu.unsa.haslo.domain.ToolCapability
import java.io.File

/**
 * Patrón Command: encapsula cada intención del usuario emitida por la Vista hacia el Controlador MVC.
 */
sealed interface HasloCommand {
    data class Navigate(val section: AppSection) : HasloCommand
    data object RefreshAll : HasloCommand
    data object NewChat : HasloCommand
    data class OpenChat(val chatId: String) : HasloCommand
    data class DeleteChat(val chatId: String) : HasloCommand
    data class SendPrompt(val text: String) : HasloCommand
    data class SendVoice(val audioFile: File) : HasloCommand
    data class PickTool(val tool: ToolCapability) : HasloCommand
    data class CreateAutomation(val conditionType: String, val targetValue: String, val message: String) : HasloCommand
    data class CancelAutomation(val alertId: Int) : HasloCommand
    data class ActivateWorkspaceMode(val modeName: String) : HasloCommand
    data object LoadFileRoots : HasloCommand
    data class OpenDirectory(val path: String) : HasloCommand
    data class ReadFilePreview(val path: String, val name: String) : HasloCommand
    data class SaveFileContent(val path: String, val content: String) : HasloCommand
    data class UploadFileToDirectory(val directory: String, val fileName: String, val bytes: ByteArray) : HasloCommand
    data object CaptureScreen : HasloCommand
    data class PairWithPc(val serverUrl: String, val pairCode: String, val deviceName: String) : HasloCommand
    data class SaveCloudFallbackKey(val apiKey: String) : HasloCommand
    data object DisconnectPc : HasloCommand
    data class UpdateGlowColor(val colorArgb: Long) : HasloCommand
    data class UpdateGlowIntensity(val intensity: Float) : HasloCommand
    data class SetDarkTheme(val dark: Boolean) : HasloCommand
    data object DismissBanner : HasloCommand
    data object CloseFileEditor : HasloCommand
}
