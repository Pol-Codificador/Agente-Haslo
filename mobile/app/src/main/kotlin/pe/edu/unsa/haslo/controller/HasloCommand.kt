package pe.edu.unsa.haslo.controller

import pe.edu.unsa.haslo.domain.AppSection
import java.io.File

/**
 * Patrón Command: encapsula cada intención del usuario emitida por la Vista hacia el Controlador MVC.
 */
sealed interface HasloCommand {
    data class Navigate(val section: AppSection) : HasloCommand
    data object RefreshAll : HasloCommand
    data class ViewImage(val path: String) : HasloCommand
    data object CloseImage : HasloCommand
    data object NewChat : HasloCommand
    data object NewLocalChat : HasloCommand
    data object NewPcChat : HasloCommand
    data class OpenChat(val chatId: String) : HasloCommand
    data class DeleteChat(val chatId: String) : HasloCommand
    data class SendPrompt(val text: String) : HasloCommand
    data class CreateAutomation(val conditionType: String, val targetValue: String, val message: String) : HasloCommand
    data class CancelAutomation(val alertId: Int) : HasloCommand
    data object TriggerAcademicRoutine : HasloCommand
    data class PreparePcWorkspace(val taskId: Int) : HasloCommand
    data class ViewTaskPlan(val taskId: Int) : HasloCommand
    data object CloseTaskPlan : HasloCommand
    data class ActivateWorkspaceMode(val modeName: String) : HasloCommand
    data object LoadFileRoots : HasloCommand
    data class OpenDirectory(val path: String) : HasloCommand
    data class ReadFilePreview(val path: String, val name: String) : HasloCommand
    data class SaveFileContent(val path: String, val content: String) : HasloCommand
    data class UploadFileToDirectory(val directory: String, val fileName: String, val bytes: ByteArray) : HasloCommand
    data object CaptureScreen : HasloCommand
    data class PairWithPc(val serverUrl: String, val pairCode: String, val deviceName: String) : HasloCommand
    data class SaveCloudFallbackKey(val apiKey: String) : HasloCommand
    data class VerifyGeminiKey(val apiKey: String) : HasloCommand
    data object LoadGeminiModels : HasloCommand
    data class SelectGeminiModel(val model: String) : HasloCommand
    data object DisconnectPc : HasloCommand
    data class UpdateGlowColor(val colorArgb: Long) : HasloCommand
    data class UpdateGlowIntensity(val intensity: Float) : HasloCommand
    data class SetDarkTheme(val dark: Boolean) : HasloCommand
    data object DismissBanner : HasloCommand
    data object CloseFileEditor : HasloCommand
}
