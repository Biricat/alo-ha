package app.marumaru.platform

/** A small pull tokenizer giving XmlPullParser's events for feeds (iOS has no pull parser in Kotlin). */
private class Tokenizer(private val s: String) : XmlPull {
    private var i = 0
    private var attrs = emptyMap<String, String>()
    private var pendingEnd: String? = null
    private var text: String? = null
    override var eventType = 0 // START_DOCUMENT
        private set
    override var name: String? = null
        private set

    override fun getAttributeValue(namespace: String?, name: String): String? =
        if (eventType == XmlPull.START_TAG) attrs[name] else null

    override fun nextText(): String {
        check(eventType == XmlPull.START_TAG) { "not at a start tag" }
        var e = next()
        val t = if (e == XmlPull.TEXT) text.orEmpty().also { e = next() } else ""
        check(e == XmlPull.END_TAG) { "element holds other elements" }
        return t
    }

    override fun next(): Int {
        pendingEnd?.let { pendingEnd = null; name = it; attrs = emptyMap(); text = null; eventType = XmlPull.END_TAG; return eventType }
        val sb = StringBuilder()
        while (i < s.length) {
            when {
                s.startsWith("<![CDATA[", i) -> {
                    val end = s.indexOf("]]>", i).let { if (it < 0) s.length else it }
                    sb.append(s, i + 9, end); i = minOf(s.length, end + 3)
                }
                s.startsWith("<!--", i) -> i = s.indexOf("-->", i).let { if (it < 0) s.length else it + 3 }
                s[i] == '<' && sb.isNotEmpty() -> break
                s.startsWith("<?", i) || s.startsWith("<!", i) -> i = s.indexOf('>', i).let { if (it < 0) s.length else it + 1 }
                s[i] == '<' -> return tag()
                else -> {
                    val end = s.indexOf('<', i).let { if (it < 0) s.length else it }
                    sb.append(decodeEntities(s.substring(i, end))); i = end
                }
            }
        }
        if (sb.isNotEmpty()) { text = sb.toString(); name = null; eventType = XmlPull.TEXT; return eventType }
        name = null; eventType = XmlPull.END_DOCUMENT; return eventType
    }

    private fun tag(): Int {
        val end = s.indexOf('>', i).let { if (it < 0) s.length else it }
        var body = s.substring(i + 1, end); i = minOf(s.length, end + 1)
        text = null
        if (body.startsWith("/")) { name = body.drop(1).trim(); attrs = emptyMap(); eventType = XmlPull.END_TAG; return eventType }
        val selfClosing = body.endsWith("/")
        if (selfClosing) body = body.dropLast(1)
        val n = body.takeWhile { !it.isWhitespace() }
        name = n
        attrs = attribute.findAll(body.drop(n.length)).associate { m -> m.groupValues[1] to decodeEntities(m.groupValues[3].ifEmpty { m.groupValues[4] }) }
        if (selfClosing) pendingEnd = n
        eventType = XmlPull.START_TAG
        return eventType
    }
}

private val attribute = Regex("""([\w:.-]+)\s*=\s*("([^"]*)"|'([^']*)')""")
private val entity = Regex("""&(#x[0-9a-fA-F]+|#\d+|amp|lt|gt|quot|apos);""")

private fun decodeEntities(t: String): String = if ('&' !in t) t else entity.replace(t) { m ->
    when (val e = m.groupValues[1]) {
        "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"
        else -> (if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull())
            ?.takeIf { it in 0..0x10FFFF }?.let { c ->
                if (c < 0x10000) c.toChar().toString()
                else (c - 0x10000).let { v -> "${(0xD800 + (v shr 10)).toChar()}${(0xDC00 + (v and 0x3FF)).toChar()}" }
            } ?: m.value
    }
}

actual fun xmlPull(xml: String): XmlPull = Tokenizer(xml)
