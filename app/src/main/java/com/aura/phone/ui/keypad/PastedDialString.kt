package com.aura.phone.ui.keypad

internal const val MAX_KEYPAD_LENGTH = 32

/** Clipboard text represents one complete dial target. Validate before the permissive vanity-number sanitizer. */
internal fun parsePastedDialString(text: CharSequence?): String? {
    if (text == null || text.length !in 1..128) return null
    val formatted = buildString {
        text.codePoints().forEach { code ->
            when {
                Character.isDigit(code) -> append(Character.forDigit(Character.digit(code, 10), 10))
                Character.getType(code) == Character.SPACE_SEPARATOR.toInt() -> append(' ')
                else -> appendCodePoint(code)
            }
        }
    }.trim { it == ' ' || it == '\t' || it == '\r' || it == '\n' }
    if (formatted.any { it !in "0123456789+*#,; ()-" }) return null

    // Separately formatted targets and comma-separated lists are unsafe to join.
    if (Regex("""[,;] | [,;]|# +[*#+0-9]""").containsMatchIn(formatted)) return null
    val digits = formatted.count(Char::isDigit)
    var seen = 0
    var inParentheses = false
    for (ch in formatted) {
        when (ch) {
            in '0'..'9' -> seen++
            '(' -> if (inParentheses) return null else inParentheses = true
            ')' -> if (!inParentheses) return null else inParentheses = false
            ' ', '-', ',', ';' -> if (seen >= 7 && digits - seen >= 7) return null
        }
    }
    if (inParentheses) return null
    val target = formatted.filterNot { it in " ()-" }
    if (target.length !in 1..MAX_KEYPAD_LENGTH || target.none { it.isDigit() || it in "*#" }) return null
    if ('+' in target.drop(1) || target.first() in ",;" || target.last() in ",;") return null
    return sanitizeDialedInput(target)
}
