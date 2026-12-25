package com.example.parser

import java.util.Locale

data class ColoredTextSpan(
    val text: String,
    val colorInt: Int
)

object ColorSpanTextParser {

    // Matches [#RRGGBB]text[/] or [#AARRGGBB]text[/]
    private val COLOR_TAG_REGEX = Regex("""\[(#[0-9A-Fa-f]{6,8})](.*?)\[/]""")

    fun parseHexColor(hex: String?, fallbackColor: Int = 0xFFFFFFFF.toInt()): Int {
        val raw = hex?.trim()?.removePrefix("#") ?: return fallbackColor
        return try {
            when (raw.length) {
                6 -> (0xFF000000L or raw.toLong(16)).toInt()
                8 -> raw.toLong(16).toInt()
                else -> fallbackColor
            }
        } catch (_: Exception) {
            fallbackColor
        }
    }

    fun parse(input: String, defaultColor: Int = 0xFFFFFFFF.toInt()): List<ColoredTextSpan> {
        if (input.isEmpty()) return emptyList()
        val spans = mutableListOf<ColoredTextSpan>()
        var cursor = 0
        for (match in COLOR_TAG_REGEX.findAll(input)) {
            if (match.range.first > cursor) {
                spans += ColoredTextSpan(
                    text = input.substring(cursor, match.range.first),
                    colorInt = defaultColor
                )
            }
            val color = parseHexColor(match.groupValues[1], defaultColor)
            val inner = match.groupValues[2]
            if (inner.isNotEmpty()) {
                spans += ColoredTextSpan(text = inner, colorInt = color)
            }
            cursor = match.range.last + 1
        }
        if (cursor < input.length) {
            spans += ColoredTextSpan(
                text = input.substring(cursor),
                colorInt = defaultColor
            )
        }
        return spans
    }

    fun stripTags(input: String): String {
        return COLOR_TAG_REGEX.replace(input) { it.groupValues[2] }
    }

    fun formatColorHex(colorInt: Int): String {
        return String.format(Locale.US, "#%06X", colorInt and 0xFFFFFF)
    }
}
