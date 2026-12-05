package pe.edu.unsa.haslo.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import pe.edu.unsa.haslo.domain.AppearanceSettings

@Immutable
data class HasloExtendedColors(
    val canvas: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val glowColor: Color,
    val glowIntensity: Float,
    val isDark: Boolean,
)

val LocalHasloColors = staticCompositionLocalOf {
    HasloExtendedColors(
        canvas = DarkCanvas,
        surfaceCard = DarkSurface,
        surfaceElevated = DarkSurfaceElevated,
        border = DarkBorder,
        textPrimary = DarkTextPrimary,
        textMuted = DarkTextMuted,
        glowColor = Color(0xFF3B82F6),
        glowIntensity = 0.55f,
        isDark = true,
    )
}

@Composable
fun HasloTheme(
    appearance: AppearanceSettings,
    content: @Composable () -> Unit,
) {
    val animatedGlow by animateColorAsState(
        targetValue = Color(appearance.glowColorArgb),
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "haslo_glow_color",
    )

    val extended = if (appearance.darkTheme) {
        HasloExtendedColors(
            canvas = DarkCanvas,
            surfaceCard = DarkSurface,
            surfaceElevated = DarkSurfaceElevated,
            border = DarkBorder,
            textPrimary = DarkTextPrimary,
            textMuted = DarkTextMuted,
            glowColor = animatedGlow,
            glowIntensity = appearance.glowIntensity,
            isDark = true,
        )
    } else {
        HasloExtendedColors(
            canvas = LightCanvas,
            surfaceCard = LightSurface,
            surfaceElevated = LightSurfaceElevated,
            border = LightBorder,
            textPrimary = LightTextPrimary,
            textMuted = LightTextMuted,
            glowColor = animatedGlow,
            glowIntensity = appearance.glowIntensity,
            isDark = false,
        )
    }

    val colorScheme = if (appearance.darkTheme) {
        darkColorScheme(
            primary = animatedGlow,
            onPrimary = Color.White,
            background = DarkCanvas,
            onBackground = DarkTextPrimary,
            surface = DarkSurface,
            onSurface = DarkTextPrimary,
            surfaceVariant = DarkSurfaceElevated,
            onSurfaceVariant = DarkTextMuted,
            outline = DarkBorder,
            error = StatusDanger,
        )
    } else {
        lightColorScheme(
            primary = animatedGlow,
            onPrimary = Color.White,
            background = LightCanvas,
            onBackground = LightTextPrimary,
            surface = LightSurface,
            onSurface = LightTextPrimary,
            surfaceVariant = LightSurfaceElevated,
            onSurfaceVariant = LightTextMuted,
            outline = LightBorder,
            error = StatusDanger,
        )
    }

    CompositionLocalProvider(LocalHasloColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HasloTypography,
            content = content,
        )
    }
}
