package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode

private fun buildColorScheme(palette: StudioPalette): ColorScheme {
    return if (palette.isDark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.surfaceElevated,
            onPrimaryContainer = palette.primary,
            secondary = palette.secondary,
            onSecondary = palette.onSecondary,
            secondaryContainer = palette.surfaceElevated,
            onSecondaryContainer = palette.secondary,
            tertiary = palette.tertiary,
            onTertiary = palette.onPrimary,
            background = palette.background,
            onBackground = palette.onSurface,
            surface = palette.surface,
            onSurface = palette.onSurface,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.onSurfaceMuted,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surfaceElevated,
            surfaceContainerHigh = palette.surfaceHighest,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.error,
            onError = palette.onPrimary
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.surfaceElevated,
            onPrimaryContainer = palette.primaryText,
            secondary = palette.secondary,
            onSecondary = palette.onSecondary,
            secondaryContainer = palette.surfaceElevated,
            onSecondaryContainer = palette.secondary,
            tertiary = palette.tertiary,
            onTertiary = palette.onSecondary,
            background = palette.background,
            onBackground = palette.onSurface,
            surface = palette.surface,
            onSurface = palette.onSurface,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.onSurfaceMuted,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surfaceElevated,
            surfaceContainerHigh = palette.surfaceHighest,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.error,
            onError = palette.onSecondary
        )
    }
}

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun RhymeCutStudioTheme(
    themeMode: ThemeMode = ThemeMode.DARK_STUDIO,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK_STUDIO -> true
        ThemeMode.LIGHT_CLEAN -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkStudioPalette else LightStudioPalette
    CompositionLocalProvider(LocalStudioPalette provides palette) {
        MaterialTheme(
            colorScheme = buildColorScheme(palette),
            typography = Typography,
            shapes = StudioShapes,
            content = content
        )
    }
}
