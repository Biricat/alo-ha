package app.marumaru.text

import app.marumaru.i18n.uiText
import app.marumaru.platform.localizedInteger
import app.marumaru.platform.oneDecimal

fun compact(n: Int): String = when {
    n >= 1_000_000 -> uiText.compactMillion(oneDecimal(n / 1_000_000f))
    n >= 10_000 -> uiText.compactThousand(localizedInteger(n / 1000))
    n >= 1_000 -> uiText.compactThousand(oneDecimal(n / 1000f))
    else -> localizedInteger(n)
}

private val codePointEscape = Regex("""\\x\{([0-9A-Fa-f]+)\}""")

/**
 * [pattern] with each \x{…} written as the character itself: Java's regex reads both the same, Kotlin/Native's
 * (iOS) only the character.
 */
fun literalCodePoints(pattern: String): String = codePointEscape.replace(pattern) { m ->
    val c = m.groupValues[1].toInt(16)
    if (c < 0x10000) c.toChar().toString()
    else (c - 0x10000).let { v -> "${(0xD800 + (v shr 10)).toChar()}${(0xDC00 + (v and 0x3FF)).toChar()}" }
}
