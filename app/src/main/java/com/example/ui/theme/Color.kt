package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class StudioPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceHighest: Color,
    val border: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val onSurfaceDim: Color,
    val primary: Color,
    val primaryText: Color,
    val onPrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val success: Color,
    val error: Color
)

val DarkStudioPalette = StudioPalette(
    isDark = true,
    background = Color(0xFF0B0E14),
    surface = Color(0xFF141923),
    surfaceElevated = Color(0xFF1A2130),
    surfaceHighest = Color(0xFF232B3A),
    border = Color(0xFF232B3A),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceMuted = Color(0xFF94A3B8),
    onSurfaceDim = Color(0xFF64748B),
    primary = Color(0xFFFACC15),
    primaryText = Color(0xFFFACC15),
    onPrimary = Color(0xFF0B0E14),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF0B0E14),
    tertiary = Color(0xFFFB7185),
    success = Color(0xFF22C55E),
    error = Color(0xFFEF4444)
)

val LightStudioPalette = StudioPalette(
    isDark = false,
    background = Color(0xFFF4F6FA),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFEEF2F8),
    surfaceHighest = Color(0xFFE2E8F0),
    border = Color(0xFFD5DCE6),
    onSurface = Color(0xFF0F172A),
    onSurfaceMuted = Color(0xFF475569),
    onSurfaceDim = Color(0xFF64748B),
    primary = Color(0xFFFACC15),
    primaryText = Color(0xFFB45309),
    onPrimary = Color(0xFF0B0E14),
    secondary = Color(0xFF0284C7),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFFE11D48),
    success = Color(0xFF16A34A),
    error = Color(0xFFDC2626)
)

val LocalStudioPalette = staticCompositionLocalOf { DarkStudioPalette }

object StudioTheme {
    val colors: StudioPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalStudioPalette.current
}

// Theme-reactive Studio tokens
val StudioBackground: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.background
val StudioSurface: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.surface
val StudioSurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.surfaceElevated
val StudioSurfaceHighest: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.surfaceHighest
val StudioBorder: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.border

val StudioOnSurface: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.onSurface
val StudioOnSurfaceMuted: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.onSurfaceMuted
val StudioOnSurfaceDim: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.onSurfaceDim

val StudioPrimary: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.primary
val StudioPrimaryText: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.primaryText
val StudioOnPrimary: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.onPrimary
val StudioSecondary: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.secondary
val StudioOnSecondary: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.onSecondary
val StudioTertiary: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.tertiary
val StudioSuccess: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.success
val StudioError: Color @Composable @ReadOnlyComposable get() = LocalStudioPalette.current.error

// Lyric Card Theme Palettes
val CardLightBg = Color(0xFFEAEAEA)
val CardLightText = Color(0xFF111111)
val CardLightBorder = Color(0xFFD4D4D8)

val CardDarkBg = Color(0xFF141821)
val CardDarkText = Color(0xFFF8FAFC)
val CardDarkBorder = Color(0xFF283044)

// 12 High-Contrast Deterministic Pill Colors ([1]-[12])
object RhymeColors {
    val palette: List<Int> = listOf(
        0xFFFACC15.toInt(), // 1: Electric Gold
        0xFF22D3EE.toInt(), // 2: Cyan
        0xFFFB7185.toInt(), // 3: Coral Rose
        0xFF4ADE80.toInt(), // 4: Mint Green
        0xFFC084FC.toInt(), // 5: Violet
        0xFFFB923C.toInt(), // 6: Tangerine
        0xFF60A5FA.toInt(), // 7: Sky Blue
        0xFFF43F5E.toInt(), // 8: Crimson Red
        0xFF2DD4BF.toInt(), // 9: Teal
        0xFFA3E635.toInt(), // 10: Lime
        0xFFE879F9.toInt(), // 11: Fuchsia
        0xFF93C5FD.toInt()  // 12: Periwinkle
    )

    val darkPalette: List<Int> = palette

    val textColors: List<Int> = listOf(
        0xFF0A0A0A.toInt(), // 1: Electric Gold
        0xFF0A0A0A.toInt(), // 2: Cyan
        0xFF0A0A0A.toInt(), // 3: Coral Rose
        0xFF0A0A0A.toInt(), // 4: Mint Green
        0xFF0A0A0A.toInt(), // 5: Violet
        0xFF0A0A0A.toInt(), // 6: Tangerine
        0xFF0A0A0A.toInt(), // 7: Sky Blue
        0xFFFFFFFF.toInt(), // 8: Crimson Red
        0xFF0A0A0A.toInt(), // 9: Teal
        0xFF0A0A0A.toInt(), // 10: Lime
        0xFF0A0A0A.toInt(), // 11: Fuchsia
        0xFF0A0A0A.toInt()  // 12: Periwinkle
    )

    val names: List<String> = listOf(
        "Electric Gold", "Cyan", "Coral Rose", "Mint Green",
        "Violet", "Tangerine", "Sky Blue", "Crimson Red",
        "Teal", "Lime", "Fuchsia", "Periwinkle"
    )

    fun colorIntForGroup(groupIndex: Int, isDarkCard: Boolean = false): Int {
        val idx = ((groupIndex - 1).coerceAtLeast(0)) % palette.size
        return palette[idx]
    }

    fun textColorIntForGroup(groupIndex: Int): Int {
        val idx = ((groupIndex - 1).coerceAtLeast(0)) % textColors.size
        return textColors[idx]
    }

    fun relativeLuminance(argb: Int): Double {
        fun linearize(channel: Int): Double {
            val srgb = (channel and 0xFF) / 255.0
            return if (srgb <= 0.03928) srgb / 12.92 else Math.pow((srgb + 0.055) / 1.055, 2.4)
        }
        val r = linearize(argb ushr 16)
        val g = linearize(argb ushr 8)
        val b = linearize(argb)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastInkForPill(bgArgb: Int): Int {
        val paletteIdx = palette.indexOf(bgArgb)
        if (paletteIdx >= 0) {
            return textColors[paletteIdx]
        }
        return if (relativeLuminance(bgArgb) < 0.34) {
            0xFFFFFFFF.toInt()
        } else {
            0xFF0A0A0A.toInt()
        }
    }

    fun composeColorForGroup(groupIndex: Int): Color {
        return Color(colorIntForGroup(groupIndex))
    }
}
