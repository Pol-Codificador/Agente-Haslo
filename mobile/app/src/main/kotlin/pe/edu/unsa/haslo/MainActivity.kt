package pe.edu.unsa.haslo

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import pe.edu.unsa.haslo.controller.HasloAppController
import pe.edu.unsa.haslo.controller.HasloCommand
import pe.edu.unsa.haslo.domain.RemoteFileEntry
import pe.edu.unsa.haslo.model.LocalPreferencesStore
import pe.edu.unsa.haslo.model.VoiceNoteRecorder
import pe.edu.unsa.haslo.ui.theme.HasloTheme
import pe.edu.unsa.haslo.ui.view.HasloRootScreen

class MainActivity : ComponentActivity() {

    private lateinit var controller: HasloAppController
    private lateinit var recorder: VoiceNoteRecorder

    private var isRecordingVoice by mutableStateOf(false)
    private var pendingUploadDirectory: String? = null
    private var pendingDownloadEntry: RemoteFileEntry? = null

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) toggleVoiceRecording()
    }

    private val uploadPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val directory = pendingUploadDirectory
            ?: controller.uiState.value.directoryListing?.path
            ?: controller.uiState.value.fileRoots.firstOrNull()?.path
            ?: return@registerForActivityResult
        val fileName = resolveFileName(uri)
        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@registerForActivityResult
        controller.dispatch(HasloCommand.UploadFileToDirectory(directory, fileName, bytes))
    }

    private val downloadSaverLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { destinationUri: Uri? ->
        val entry = pendingDownloadEntry ?: return@registerForActivityResult
        pendingDownloadEntry = null
        if (destinationUri == null) return@registerForActivityResult
        lifecycleScope.launch {
            controller.downloadRemoteFileBytes(entry.path).onSuccess { bytes ->
                contentResolver.openOutputStream(destinationUri)?.use { it.write(bytes) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        controller = HasloAppController(
            cache = LocalPreferencesStore(applicationContext),
            scope = lifecycleScope,
        )
        recorder = VoiceNoteRecorder(applicationContext)

        setContent {
            val state by controller.uiState.collectAsState()

            LaunchedEffect(Unit) {
                controller.dispatch(HasloCommand.RefreshAll)
            }

            HasloTheme(appearance = state.appearance) {
                HasloRootScreen(
                    state = state,
                    isRecordingVoice = isRecordingVoice,
                    onDraftChange = controller::setDraftPrompt,
                    onCommand = controller::dispatch,
                    onToggleVoice = ::handleVoiceButtonClick,
                    onDownloadFile = { entry ->
                        pendingDownloadEntry = entry
                        downloadSaverLauncher.launch(entry.name)
                    },
                    onRequestUploadFile = { directory ->
                        pendingUploadDirectory = directory
                        uploadPickerLauncher.launch(arrayOf("*/*"))
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        recorder.stopSilently()
        super.onDestroy()
    }

    private fun handleVoiceButtonClick() {
        val hasPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        toggleVoiceRecording()
    }

    private fun toggleVoiceRecording() {
        if (!isRecordingVoice) {
            runCatching {
                recorder.startRecording()
                isRecordingVoice = true
            }
        } else {
            isRecordingVoice = false
            val audioFile = recorder.stopRecording() ?: return
            controller.dispatch(HasloCommand.SendVoice(audioFile))
        }
    }

    private fun resolveFileName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx) ?: "archivo_movil"
            }
        }
        return "archivo_movil"
    }
}
