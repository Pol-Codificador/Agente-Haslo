package pe.edu.unsa.haslo

import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import pe.edu.unsa.haslo.controller.HasloAppController
import pe.edu.unsa.haslo.controller.HasloCommand
import pe.edu.unsa.haslo.domain.RemoteFileEntry
import pe.edu.unsa.haslo.model.LocalPreferencesStore
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import pe.edu.unsa.haslo.ui.theme.HasloTheme
import pe.edu.unsa.haslo.ui.view.HasloRootScreen

class MainActivity : ComponentActivity() {

    private lateinit var controller: HasloAppController

    private var isRecordingVoice by mutableStateOf(false)
    private var pendingUploadDirectory: String? = null
    private var pendingDownloadEntry: RemoteFileEntry? = null

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startDictation()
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
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) { val count = input.read(buffer); if (count < 0) break; require(output.size() + count <= 30 * 1024 * 1024) { "El archivo supera los 30 MB." }; output.write(buffer, 0, count) }
                        output.toByteArray()
                    } ?: error("No se pudo abrir el archivo.")
                }
            }.onSuccess { bytes -> controller.dispatch(HasloCommand.UploadFileToDirectory(directory, fileName, bytes)) }
                .onFailure { error -> Toast.makeText(this@MainActivity, error.message, Toast.LENGTH_LONG).show() }
        }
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

        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { controller.watchLive() } }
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

    private fun handleVoiceButtonClick() {
        val hasPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startDictation()
    }

    private val dictationLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        isRecordingVoice = false
        if (result.resultCode == RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(controller::applyDictation)
        }
    }

    private fun startDictation() {
        if (isRecordingVoice) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PE")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Dicta tu mensaje. Después podrás revisarlo antes de enviarlo.")
        }
        try { isRecordingVoice = true; dictationLauncher.launch(intent) }
        catch (_: Exception) { isRecordingVoice = false; Toast.makeText(this, "No hay un servicio de dictado disponible en este teléfono.", Toast.LENGTH_LONG).show() }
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
