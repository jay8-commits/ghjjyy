package com.example.parser

/**
 * Splits text into contiguous plain-text vs emoji grapheme runs so Canvas renderers
 * can apply dark Paint.Style.STROKE outlines to text without turning Android color
 * emojis into solid black silhouettes.
 */
object EmojiRunSplitter {

    data class TextRun(
        val text: String,
        val isEmoji: Boolean
    )

    fun splitRuns(input: String): List<TextRun> {
        if (input.isEmpty()) return emptyList()
        val runs = mutableListOf<TextRun>()
        val current = StringBuilder()
        var currentIsEmoji: Boolean? = null

        var i = 0
        while (i < input.length) {
            val cp = Character.codePointAt(input, i)
            val charCount = Character.charCount(cp)

            // Look ahead for combining emoji cluster modifiers (VS16 FE0F, keycap 20E3, ZWJ 200D)
            val nextIdx = i + charCount
            val nextCp = if (nextIdx < input.length) Character.codePointAt(input, nextIdx) else -1
            val isKeycapBase = (cp in '0'.code..'9'.code || cp == '#'.code || cp == '*'.code) &&
                (nextCp == 0x20E3 || (nextCp == 0xFE0F && nextIdx + 1 < input.length &&
                    Character.codePointAt(input, nextIdx + 1) == 0x20E3))

            val cpIsEmoji = when {
                isKeycapBase -> true
                cp == 0x200D || cp == 0xFE0F || cp == 0xFE0E || cp == 0x20E3 -> currentIsEmoji == true
                cp in 0x1F3FB..0x1F3FF -> true // Skin tone modifier
                else -> isEmojiCodePoint(cp)
            }

            // Consume trailing ZWJ / variation selector / skin-tone modifiers into the same emoji cluster
            var clusterEnd = i + charCount
            if (cpIsEmoji) {
                while (clusterEnd < input.length) {
                    val modCp = Character.codePointAt(input, clusterEnd)
                    val modCount = Character.charCount(modCp)
                    if (modCp == 0xFE0F || modCp == 0xFE0E || modCp == 0x20E3 || modCp in 0x1F3FB..0x1F3FF) {
                        clusterEnd += modCount
                    } else if (modCp == 0x200D && clusterEnd + modCount < input.length) {
                        // ZWJ + next base emoji codepoint
                        clusterEnd += modCount
                        val joinedCp = Character.codePointAt(input, clusterEnd)
                        clusterEnd += Character.charCount(joinedCp)
                    } else {
                        break
                    }
                }
            }

            val tokenText = input.substring(i, clusterEnd)
            if (currentIsEmoji == null) {
                currentIsEmoji = cpIsEmoji
                current.append(tokenText)
            } else if (currentIsEmoji == cpIsEmoji) {
                current.append(tokenText)
            } else {
                runs += TextRun(current.toString(), currentIsEmoji)
                current.clear()
                current.append(tokenText)
                currentIsEmoji = cpIsEmoji
            }
            i = clusterEnd
        }

        if (current.isNotEmpty() && currentIsEmoji != null) {
            runs += TextRun(current.toString(), currentIsEmoji)
        }
        return runs
    }

    fun containsEmoji(input: String): Boolean {
        var i = 0
        while (i < input.length) {
            val cp = Character.codePointAt(input, i)
            if (isEmojiCodePoint(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun isEmojiCodePoint(cp: Int): Boolean {
        if (cp in 0x1F000..0x1FAFF) return true // Misc Symbols/Pictographs, Emoticons, Transport, Supplemental, Symbols & Pictographs Ext-A
        if (cp in 0x2600..0x27BF) return true   // Misc Symbols & Dingbats (✅, ❌, ⚡, ✨, ❤️)
        if (cp in 0x2300..0x23FF) return true   // Misc Technical (⏰, ⏳, ⏩)
        if (cp in 0x2B00..0x2BFF) return true   // Misc Symbols & Arrows (⭐, ⬛)
        if (cp in 0x2194..0x21AA) return true
        if (cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139 ||
            cp == 0x25AA || cp == 0x25AB || cp == 0x25B6 || cp == 0x25C0 ||
            cp in 0x25FB..0x25FE || cp == 0x2934 || cp == 0x2935 ||
            cp == 0x3030 || cp == 0x303D || cp == 0x3297 || cp == 0x3299 ||
            cp == 0x00A9 || cp == 0x00AE
        ) return true
        return false
    }
}
