package pe.edu.unsa.haslo.ui.view

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Previsualización en RAM: no crea archivos ni guarda imágenes en la galería. */
internal fun imageSampleSize(width: Int, height: Int): Int {
    val longest = maxOf(width, height)
    var sample = 1
    while (longest > 0 && longest / sample > 2048) sample *= 2
    return sample
}

@Composable
fun ChatImageViewer(bytes: ByteArray?, loading: Boolean, onClose: () -> Unit) {
    if (bytes == null && !loading) return
    var zoom by remember(bytes) { mutableFloatStateOf(1f) }
    var pan by remember(bytes) { mutableStateOf(Offset.Zero) }
    val gesture = rememberTransformableState { factor, offset, _ -> zoom = (zoom * factor).coerceIn(1f, 5f); pan += offset }
    val bitmap = remember(bytes) {
        bytes?.let { runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(it, 0, it.size, bounds)
            val options = BitmapFactory.Options().apply { inSampleSize = imageSampleSize(bounds.outWidth, bounds.outHeight) }
            val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
            if (longestSide > 0) {
                BitmapFactory.decodeByteArray(it, 0, it.size, options)?.asImageBitmap()
            } else null
        }.getOrNull() }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF080D16)).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Imagen del chat", color = Color.White, modifier = Modifier.weight(1f))
                TextButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Text("Restablecer") }
                TextButton(onClick = onClose) { Text("Cerrar") }
            }
            Box(Modifier.weight(1f).fillMaxWidth().transformable(gesture), contentAlignment = Alignment.Center) {
                if (loading) CircularProgressIndicator()
                else if (bitmap != null) Image(bitmap, "Imagen compartida en el chat", contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y })
                else Text("No se pudo mostrar la imagen", color = Color.White)
            }
            Text("Se visualiza desde tu PC · Pellizca para ampliar", color = Color.LightGray, modifier = Modifier.padding(16.dp))
        }
    }
}
