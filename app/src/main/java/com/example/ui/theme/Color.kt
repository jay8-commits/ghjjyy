package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Studio Dark Surfaces
val StudioBackground = Color(0xFF0A0C10)
val StudioSurface = Color(0xFF12151C)
val StudioSurfaceElevated = Color(0xFF1A1E28)
val StudioSurfaceHighest = Color(0xFF232836)
val StudioBorder = Color(0xFF2A3142)

// Studio Text
val StudioOnSurface = Color(0xFFF8FAFC)
val StudioOnSurfaceMuted = Color(0xFF94A3B8)
val StudioOnSurfaceDim = Color(0xFF64748B)

// Studio Accents
val StudioPrimary = Color(0xFFFDE047)       // Electric Highlighter Yellow
val StudioOnPrimary = Color(0xFF0A0C10)
val StudioSecondary = Color(0xFF67E8F9)     // Electric Cyan
val StudioOnSecondary = Color(0xFF062028)
val StudioTertiary = Color(0xFFFCA5A5)      // Coral Red
val StudioSuccess = Color(0xFF86EFAC)
val StudioError = Color(0xFFF87171)

// Lyric Card Theme Palettes
val CardLightBg = Color(0xFFEAEAEA)
val CardLightText = Color(0xFF111111)
val CardLightBorder = Color(0xFFD4D4D8)

val CardDarkBg = Color(0xFF141821)
val CardDarkText = Color(0xFFF8FAFC)
val CardDarkBorder = Color(0xFF283044)

// 12 High-Contrast Marker Highlight Colors ([1]-[12])
object RhymeColors {
    val palette: List<Int> = listOf(
        0xFFFDE047.toInt(), // 1: Yellow
        0xFF67E8F9.toInt(), // 2: Cyan
        0xFFFCA5A5.toInt(), // 3: Coral Red
        0xFF86EFAC.toInt(), // 4: Mint Green
        0xFFD8B4FE.toInt(), // 5: Lavender
        0xFFFDBA74.toInt(), // 6: Orange
        0xFFF9A8D4.toInt(), // 7: Pink
        0xFF5EEAD4.toInt(), // 8: Teal
        0xFF93C5FD.toInt(), // 9: Sky Blue
        0xFFBEF264.toInt(), // 10: Lime
        0xFFFCD34D.toInt(), // 11: Amber Gold
        0xFFC7D2FE.toInt()  // 12: Periwinkle
    )

    val darkPalette: List<Int> = listOf(
        0xFFFACC15.toInt(), // 1: Electric Gold (bright -> #111827)
        0xFF22D3EE.toInt(), // 2: Electric Cyan (bright -> #111827)
        0xFFDC2626.toInt(), // 3: Crimson (dark -> #FFFFFF)
        0xFFA3E635.toInt(), // 4: Lime (bright -> #111827)
        0xFF7C3AED.toInt(), // 5: Vivid Purple (dark -> #FFFFFF)
        0xFFFB923C.toInt(), // 6: Tangerine Orange (bright -> #111827)
        0xFFF472B6.toInt(), // 7: Hot Pink (bright -> #111827)
        0xFF2563EB.toInt(), // 8: Royal Blue (dark -> #FFFFFF)
        0xFF4F46E5.toInt(), // 9: Deep Indigo (dark -> #FFFFFF)
        0xFF34D399.toInt(), // 10: Emerald Mint (bright -> #111827)
        0xFF1E3A8A.toInt(), // 11: Deep Navy (dark -> #FFFFFF)
        0xFF38BDF8.toInt()  // 12: Sky Blue (bright -> #111827)
    )

    val names: List<String> = listOf(
        "Yellow", "Cyan", "Coral", "Mint",
        "Lavender", "Orange", "Pink", "Teal",
        "Sky", "Lime", "Amber", "Periwinkle"
    )

    fun colorIntForGroup(groupIndex: Int, isDarkCard: Boolean = false): Int {
        val list = if (isDarkCard) darkPalette else palette
        val idx = (groupIndex - 1).coerceIn(0, list.lastIndex)
        return list[idx]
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
        return if (relativeLuminance(bgArgb) < 0.34) {
            0xFFFFFFFF.toInt()
        } else {
            0xFF111827.toInt()
        }
    }

    fun composeColorForGroup(groupIndex: Int): Color {
        return Color(colorIntForGroup(groupIndex, isDarkCard = false))
    }
}
