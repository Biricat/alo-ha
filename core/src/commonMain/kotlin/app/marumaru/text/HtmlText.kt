package app.marumaru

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
 * lines, tags go, entities are decoded. Used where the platform has no HTML parser of its own (iOS).
 */
fun htmlText(s: String): String {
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
fun graphemeCount(text: String): Int {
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

private class Node(val tag: String, val attrs: String, val children: MutableList<Any> = mutableListOf())

private val token = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9]*)([^>]*)>|<!--.*?-->|([^<]+)|<""", RegexOption.DOT_MATCHES_ALL)
private val voidTags = setOf("br", "img", "hr", "meta", "link", "input", "wbr")
private val blocks = setOf("p", "div", "blockquote", "pre", "ul", "ol", "li", "h1", "h2", "h3", "h4", "h5", "h6", "hr")
private val href = Regex("""\bhref\s*=\s*("([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)

private fun decode(s: String): String {
    var t = numeric.replace(s) { m ->
        val v = m.groupValues[1]
        val code = if (v.startsWith("x")) v.drop(1).toIntOrNull(16) else v.toIntOrNull()
        code?.let { c -> if (c in 0..0x10FFFF) buildString { appendCodePointCompat(c) } else m.value } ?: m.value
    }
    named.forEach { (k, v) -> t = t.replace(k, v) }
    return t
}

/** Writes through [out], remembering the last characters so blocks get exactly one blank line between them. */
private class Emitter(val out: RichSink) {
    var tail = ""
    fun text(s: String) { if (s.isNotEmpty()) { out.append(s); tail = (tail + s).takeLast(2) } }
    fun breakLines(n: Int) {
        if (tail.isEmpty()) return
        val have = tail.takeLastWhile { it == '\n' }.length
        if (have < n) text("\n".repeat(n - have))
    }
}

/**
 * HTML (Mastodon and friends) read into [RichSink]: links, bold, italic, struck-through, code, quotes, paragraphs,
 * line breaks and lists. Spaces collapse as a browser shows them; entities are decoded.
 */
fun RichSink.html(src: String) {
    val root = Node("", "")
    val stack = ArrayDeque<Node>().apply { addLast(root) }
    token.findAll(src).forEach { m ->
        val (close, name0, attrs, text) = m.destructured
        val name = name0.lowercase()
        when {
            text.isNotEmpty() -> stack.last().children += decode(text)
            name.isEmpty() -> if (m.value == "<") stack.last().children += "<"
            close.isNotEmpty() -> if (stack.any { it.tag == name }) while (stack.size > 1) { if (stack.removeLast().tag == name) break }
            else -> {
                val n = Node(name, attrs)
                stack.last().children += n
                if (name !in voidTags && !attrs.trimEnd().endsWith("/")) stack.addLast(n)
            }
        }
    }
    val e = Emitter(this)
    fun RichSink.emit(n: Node) {
        n.children.forEach { c ->
            if (c is String) {
                // Spaces collapse, and none at the start of a line.
                val t = c.replace(spaces, " ").let { if (e.tail.isEmpty() || e.tail.endsWith('\n')) it.trimStart() else it }
                e.text(t)
                return@forEach
            }
            val k = c as Node
            when (k.tag) {
                "br" -> e.text("\n")
                "a" -> {
                    val url = href.find(k.attrs)?.let { it.groupValues[2].ifEmpty { it.groupValues[3] } }?.let(::decode)
                    if (url != null) link(url) { emit(k) } else emit(k)
                }
                "b", "strong" -> styled(Mark.Bold) { emit(k) }
                "i", "em" -> styled(Mark.Italic) { emit(k) }
                "s", "del", "strike" -> styled(Mark.Strike) { emit(k) }
                "code" -> styled(Mark.Code) { emit(k) }
                "pre" -> { e.breakLines(2); styled(Mark.Code) { emitRaw(k, e) }; e.breakLines(2) }
                "blockquote" -> { e.breakLines(2); styled(Mark.Quote) { emit(k) }; e.breakLines(2) }
                "li" -> { e.breakLines(1); e.text("•  "); emit(k); e.breakLines(1) }
                "h1", "h2", "h3", "h4", "h5", "h6" -> { e.breakLines(2); styled(Mark.Bold) { emit(k) }; e.breakLines(2) }
                "img", "script", "style" -> Unit
                in blocks -> { e.breakLines(2); emit(k); e.breakLines(2) }
                else -> emit(k)
            }
        }
    }
    emit(root)
}

/** <pre>: text as written, line breaks kept. */
private fun RichSink.emitRaw(n: Node, e: Emitter) {
    n.children.forEach { c -> if (c is String) e.text(c) else emitRaw(c as Node, e) }
}
