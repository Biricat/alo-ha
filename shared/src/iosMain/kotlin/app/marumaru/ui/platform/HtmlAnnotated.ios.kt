package app.marumaru.ui.platform

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

// iOS has no HTML reader for Compose: a small one for what servers send in posts (from the next branch's HtmlText).
private class Node(val tag: String, val attrs: String, val children: MutableList<Any> = mutableListOf())

private val token = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9]*)([^>]*)>|<!--.*?-->|([^<]+)|<""", RegexOption.DOT_MATCHES_ALL)
private val voidTags = setOf("br", "img", "hr", "meta", "link", "input", "wbr")
private val blocks = setOf("p", "div", "blockquote", "pre", "ul", "ol", "li", "h1", "h2", "h3", "h4", "h5", "h6", "hr")
private val href = Regex("""\bhref\s*=\s*("([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
private val spaces = Regex("\\s+")
private val numeric = Regex("""&#(x[0-9a-fA-F]+|\d+);""")
private val named = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&#39;" to "'", "&nbsp;" to " ")

private fun decode(s: String): String {
    var t = numeric.replace(s) { m ->
        val v = m.groupValues[1]
        val code = if (v.startsWith("x")) v.drop(1).toIntOrNull(16) else v.toIntOrNull()
        code?.takeIf { it in 0..0x10FFFF }?.let { c ->
            if (c < 0x10000) c.toChar().toString() else (c - 0x10000).let { x -> "${(0xD800 + (x shr 10)).toChar()}${(0xDC00 + (x and 0x3FF)).toChar()}" }
        } ?: m.value
    }
    named.forEach { (k, v) -> t = t.replace(k, v) }
    return t
}

actual fun htmlAnnotated(html: String, linkStyles: TextLinkStyles?): AnnotatedString = buildAnnotatedString {
    val root = Node("", "")
    val stack = ArrayDeque<Node>().apply { addLast(root) }
    token.findAll(html).forEach { m ->
        val (close, name0, attrs, text) = m.destructured
        val name = name0.lowercase()
        when {
            text.isNotEmpty() -> stack.last().children += decode(text)
            name.isEmpty() -> if (m.value == "<") stack.last().children += "<"
            close.isNotEmpty() -> if (stack.any { it.tag == name }) while (stack.size > 1) { if (stack.removeLast().tag == name) break }
            else -> Node(name, attrs).also { n ->
                stack.last().children += n
                if (name !in voidTags && !attrs.trimEnd().endsWith("/")) stack.addLast(n)
            }
        }
    }
    var tail = ""
    fun text(s: String) { if (s.isNotEmpty()) { append(s); tail = (tail + s).takeLast(2) } }
    fun breakLines(n: Int) {
        if (tail.isEmpty()) return
        val have = tail.takeLastWhile { it == '\n' }.length
        if (have < n) text("\n".repeat(n - have))
    }
    fun raw(n: Node) { n.children.forEach { c -> if (c is String) text(c) else raw(c as Node) } }
    fun emit(n: Node) {
        n.children.forEach { c ->
            if (c is String) {
                // Spaces collapse, and none at the start of a line.
                text(c.replace(spaces, " ").let { if (tail.isEmpty() || tail.endsWith('\n')) it.trimStart() else it })
                return@forEach
            }
            val k = c as Node
            when (k.tag) {
                "br" -> text("\n")
                "a" -> {
                    val url = href.find(k.attrs)?.let { it.groupValues[2].ifEmpty { it.groupValues[3] } }?.let(::decode)
                    if (url != null) withLink(LinkAnnotation.Url(url, linkStyles)) { emit(k) } else emit(k)
                }
                "b", "strong" -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { emit(k) }
                "i", "em" -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { emit(k) }
                "s", "del", "strike" -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { emit(k) }
                "code" -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { emit(k) }
                "pre" -> { breakLines(2); withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { raw(k) }; breakLines(2) }
                "blockquote" -> { breakLines(2); withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { emit(k) }; breakLines(2) }
                "li" -> { breakLines(1); text("•  "); emit(k); breakLines(1) }
                "h1", "h2", "h3", "h4", "h5", "h6" -> { breakLines(2); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { emit(k) }; breakLines(2) }
                "img", "script", "style" -> Unit
                in blocks -> { breakLines(2); emit(k); breakLines(2) }
                else -> emit(k)
            }
        }
    }
    emit(root)
}
