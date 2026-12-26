package app.marumaru.text

private val breaks = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val blockEnds = Regex("""</(p|div|li|h[1-6]|blockquote|pre)>""", RegexOption.IGNORE_CASE)
private val tags = Regex("""<[^>]*>""")
// Compiled once: these run for every post's text.
private val blankLines = Regex("\n{3,}")
private val spaces = Regex("\\s+")
private val numeric = Regex("""&#(x[0-9a-fA-F]+|\d+);""")
private val named = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&#39;" to "'", "&nbsp;" to " ")

/**
 * HTML as plain text, the way Android's Html.fromHtml (compact) reads it: line breaks and block ends become new
 * lines, tags go, entities are decoded. iOS has no HTML parser for this; Android uses Html.fromHtml.
 */
internal fun htmlText(s: String): String {
    var t = s.replace(breaks, "\n").replace(blockEnds, "\n").replace(tags, "")
    t = numeric.replace(t) { m ->
        val v = m.groupValues[1]
        val code = if (v.startsWith("x")) v.drop(1).toIntOrNull(16) else v.toIntOrNull()
        code?.let { c -> if (c in 0..0x10FFFF) buildString { appendCodePointCompat(c) } else m.value } ?: m.value
    }
    named.forEach { (k, v) -> t = t.replace(k, v) }
    return t.replace(blankLines, "\n\n").trim()
}

private fun StringBuilder.appendCodePointCompat(c: Int) {
    if (c < 0x10000) append(c.toChar()) else {
        val v = c - 0x10000
        append((0xD800 + (v shr 10)).toChar()); append((0xDC00 + (v and 0x3FF)).toChar())
    }
}

/**
 * Characters as people see them, counted in plain Kotlin (iOS; Android uses its BreakIterator): accents, variation
 * selectors, skin tones and tags join the character before; a zero-width joiner joins the next one (family emoji);
 * flags are pairs of regional indicators.
 */
internal fun graphemeCountKotlin(text: String): Int {
    var n = 0
    var i = 0
    var joinNext = false
    var openFlag = false
    while (i < text.length) {
        val c = text[i]
        val cp = if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
            ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00) + 0x10000
        } else c.code
        i += if (cp > 0xFFFF) 2 else 1
        val extends = cp == 0x200D || cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF || cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F ||
            (cp <= 0xFFFF && cp.toChar().category.let { it == CharCategory.NON_SPACING_MARK || it == CharCategory.ENCLOSING_MARK || it == CharCategory.COMBINING_SPACING_MARK })
        val regional = cp in 0x1F1E6..0x1F1FF
        when {
            n > 0 && (extends || joinNext) -> {}
            regional && openFlag -> openFlag = false
            else -> { n++; openFlag = regional }
        }
        if (!regional) openFlag = false
        joinNext = cp == 0x200D
    }
    return n
}
