package pe.edu.unsa.haslo.ui.view

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import pe.edu.unsa.haslo.ui.theme.LocalHasloColors

/**
 * Fondo con resplandor radial inferior personalizable estilo Gemini nativo.
 * Respira suavemente en GPU sin provocar recomposiciones de layout.
 */
@Composable
fun AmbientGlowBackground(
    modifier: Modifier = Modifier,
    isActiveThinking: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalHasloColors.current
    val pulseTransition = rememberInfiniteTransition(label = "ambient_glow_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = if (isActiveThinking) 1.18f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isActiveThinking) 1600 else 4400,
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_scale",
    )

    val baseAlpha = (if (colors.isDark) 0.34f else 0.18f) * colors.glowIntensity
    val activeBoost = if (isActiveThinking) 1.25f else 1.0f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.98f)
            val radius = size.width * 0.95f * pulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.glowColor.copy(alpha = (baseAlpha * activeBoost).coerceAtMost(0.58f)),
                        colors.glowColor.copy(alpha = (baseAlpha * 0.42f * activeBoost).coerceAtMost(0.28f)),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius.coerceAtLeast(1f),
                ),
                center = center,
                radius = radius,
            )

            // Halo secundario lateral muy sutil para profundidad estilo Gemini
            val sideCenter = Offset(size.width * 0.82f, size.height * 0.94f)
            val sideRadius = size.width * 0.52f * pulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.glowColor.copy(alpha = (baseAlpha * 0.30f).coerceAtMost(0.22f)),
                        Color.Transparent,
                    ),
                    center = sideCenter,
                    radius = sideRadius.coerceAtLeast(1f),
                ),
                center = sideCenter,
                radius = sideRadius,
            )
        }
        content()
    }
}
