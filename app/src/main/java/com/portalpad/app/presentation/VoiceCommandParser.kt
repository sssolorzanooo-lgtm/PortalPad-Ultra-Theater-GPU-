package com.portalpad.app.presentation

/**
 * Parses recognized speech for trailing submission commands ("enter" or "send")
 * so saying e.g. "weather tomorrow enter" or "hello send" submits the remaining
 * text and triggers Enter without appending the command word itself.
 */
object VoiceCommandParser {

    data class ParseResult(
        val text: String,
        val shouldSubmit: Boolean,
    )

    private val trailingPunctuationRegex = Regex("""[\p{Punct}\s]+$""")
    private val trailingCommandRegex = Regex("""(?i)(?:^|[\s,.;:!?]+)(enter|send|sent)[\p{Punct}\s]*$""")

    fun parse(spoken: String): ParseResult {
        val trimmed = spoken.trim()
        if (trimmed.isEmpty()) return ParseResult(text = "", shouldSubmit = false)

        val match = trailingCommandRegex.find(trimmed) ?: return ParseResult(
            text = trimmed,
            shouldSubmit = false,
        )

        val beforeCommand = trimmed.substring(0, match.range.first)
            .replace(trailingPunctuationRegex, "")
            .trim()
        return ParseResult(text = beforeCommand, shouldSubmit = true)
    }

    /**
     * Merges an existing preview buffer with newly recognized [addition].
     * When [addition] is blank (e.g. user said only "enter" or "send" after
     * an earlier dictation), preserves [existing] untouched.
     */
    fun combinePreview(existing: String, addition: String): String {
        val left = existing.trim()
        val right = addition.trim()
        return when {
            left.isEmpty() -> right
            right.isEmpty() -> left
            else -> "$left $right"
        }
    }
}
