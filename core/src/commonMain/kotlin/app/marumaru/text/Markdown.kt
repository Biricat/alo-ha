package app.marumaru

/** Text styles the Markdown/MFM reader marks; the UI decides how each looks. */
enum class Mark { Bold, Italic, Strike, Code, Quote }

/** Where the Markdown/MFM reader writes: the UI's styled text, or [PlainSink] for plain text. */
interface RichSink {
    fun append(text: String)
    fun styled(mark: Mark, body: RichSink.() -> Unit)
    fun link(url: String, body: RichSink.() -> Unit)
}

/** Just the words: for search, filters and notifications. */
class PlainSink : RichSink {
    private val sb = StringBuilder()
    val text get() = sb.toString()
    override fun append(text: String) { sb.append(text) }
    override fun styled(mark: Mark, body: RichSink.() -> Unit) = body()
    override fun link(url: String, body: RichSink.() -> Unit) = body()
}

private fun RichSink.append(c: Char) = append(c.toString())

/** 1234 -> "1.2K", 12345 -> "12K", 1234567 -> "1.2M". */
fun compact(n: Int): String = when {
    n >= 1_000_000 -> oneDecimal(n / 1_000_000f) + "M"
    n >= 10_000 -> "${n / 1000}K"
    n >= 1_000 -> oneDecimal(n / 1000f) + "K"
    else -> n.toString()
}

private fun oneDecimal(f: Float): String = kotlin.math.floor(f * 10 + 0.5f).toInt().let { "${it / 10}.${it % 10}" }

private val heading = Regex("""^#{1,6}\s+""")
private val bullet = Regex("""^\s*[-*+]\s+""")
private val rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val blankRun = Regex("""\n{3,}""")

/** Block-level Markdown: headings, quotes, lists, rules, fenced code, spoilers. Inline formatting is handled per line. */
fun RichSink.markdown(src: String) {
    var inCode = false
    src.replace("\r\n", "\n").replace(blankRun, "\n\n").lines().forEachIndexed { i, line ->
        val t = line.trim()
        if (t.startsWith("```")) {
            inCode = !inCode
            return@forEachIndexed
        }
        if (i > 0) append('\n')
        when {
            inCode -> styled(Mark.Code) { append(line) }
            heading.containsMatchIn(line) -> styled(Mark.Bold) { inline(line.replace(heading, "")) }
            t.startsWith(">") -> styled(Mark.Quote) { append("▎ "); inline(t.trimStart('>').trim()) }
            rule.matches(line) -> append("───")
            bullet.containsMatchIn(line) -> { append("•  "); inline(line.replace(bullet, "")) }
            // Lemmy spoilers: ":::spoiler Title" … ":::"
            t.startsWith(":::") -> t.removePrefix(":::").trim().removePrefix("spoiler").trim().takeIf { it.isNotEmpty() }?.let {
                styled(Mark.Bold) { append("Spoiler: $it") }
            }
            else -> inline(line)
        }
    }
}

private class Rule(val re: Regex, val markdownOnly: Boolean, val apply: RichSink.(MatchResult) -> Unit)

// Order matters: earlier rules win when two match at the same position.
private val rules = listOf(
    Rule(Regex("""\\([\\`*_{}\[\]()#+\-.!~>|])"""), true) { m -> append(m.groupValues[1]) }, // backslash escapes: \# -> #
    Rule(Regex("`([^`\n]+)`"), true) { m -> styled(Mark.Code) { append(m.groupValues[1]) } },
    // A badge image wrapped in a link, [![Matrix](badge.svg)](https://matrix.to/...): keep the link, labelled with the image's alt text.
    Rule(Regex("""\[!\[([^\]]*)]\([^)]*\)]\((https?://[^)\s]+)[^)]*\)"""), true) { m -> link(m.groupValues[2]) { append(m.groupValues[1].ifBlank { m.groupValues[2] }) } },
    Rule(Regex("""!\[[^\]]*]\([^)\s]+[^)]*\)"""), true) { }, // images are shown as media instead
    Rule(Regex("""\[([^\]]+)]\((https?://[^)\s]+)[^)]*\)"""), true) { m -> link(m.groupValues[2]) { inline(m.groupValues[1]) } },
    Rule(Regex("""<(https?://[^>\s]+)>"""), true) { m -> link(m.groupValues[1]) { append(m.groupValues[1]) } },
    Rule(Regex("""\*\*(.+?)\*\*|__(.+?)__"""), true) { m -> styled(Mark.Bold) { inline(m.groupValues[1].ifEmpty { m.groupValues[2] }) } },
    Rule(Regex("""~~(.+?)~~"""), true) { m -> styled(Mark.Strike) { inline(m.groupValues[1]) } },
    Rule(Regex("""(?<![\w*])\*(?![\s*])(.+?)(?<![\s*])\*(?![\w*])|(?<![\w_])_(?![\s_])(.+?)(?<![\s_])_(?![\w_])"""), true) { m ->
        styled(Mark.Italic) { inline(m.groupValues[1].ifEmpty { m.groupValues[2] }) }
    },
    // MFM / HTML-ish tags: <plain>, <small>, <center>, <b>, <i>, <s>.
    Rule(Regex("""<(plain|small|center|b|i|s|sup|sub)>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL), true) { m ->
        when (m.groupValues[1]) {
            "b" -> styled(Mark.Bold) { inline(m.groupValues[2]) }
            "i" -> styled(Mark.Italic) { inline(m.groupValues[2]) }
            "s" -> styled(Mark.Strike) { inline(m.groupValues[2]) }
            "plain" -> append(m.groupValues[2])
            else -> inline(m.groupValues[2])
        }
    },
    Rule(Regex("""https?://[^\s<>"'()\[\]]+[^\s<>"'()\[\].,;:!?]"""), false) { m -> link(m.value) { append(m.value) } },
    Rule(Regex("""nostr:(npub|note|nevent|nprofile)1[02-9ac-hj-np-z]+"""), false) { m -> link("https://njump.me/${m.value.removePrefix("nostr:")}") { append(m.value.removePrefix("nostr:").take(16) + "…") } },
    // Mentions and hashtags become links; [retarget] points them at the in-app profile or tag page.
    Rule(Regex("""(?<![\w@/])@[\w.\-]*\w(?:@[\w\-]+(?:\.[\w\-]+)+)?"""), false) { m -> link("marumaru://raw") { append(m.value) } },
    Rule(Regex("""(?<![\w#&/])#[\p{L}\p{N}_]*\p{L}[\p{L}\p{N}_]*"""), false) { m -> link("marumaru://raw") { append(m.value) } },
)

private val imageLink = Regex("""!\[[^\]]*]\((https?://[^)\s]+)[^)]*\)""")
private val mfmOpen = Regex("""\$\[[\w.,=\-]+\s""")

/** MFM effects, nested or not ($[x2 $[bg.color=fff text]]): keeps the text, drops the effects and their brackets. */
fun unwrapMfm(src: String): String {
    if ("$[" !in src) return src
    val out = StringBuilder()
    val open = ArrayDeque<Boolean>() // true: an MFM bracket, false: an ordinary one
    var i = 0
    while (i < src.length) {
        val m = if (src[i] == '$') mfmOpen.matchAt(src, i) else null
        when {
            m != null -> { open.addLast(true); i = m.range.last + 1; continue }
            src[i] == '[' -> open.addLast(false)
            src[i] == ']' && open.isNotEmpty() -> if (open.removeLast()) { i++; continue }
        }
        out.append(src[i]); i++
    }
    return out.toString()
}

/** Inline formatting. With [markdown] false only links, mentions and hashtags are recognised. */
fun RichSink.inline(src0: String, markdown: Boolean = true) {
    val src = if (markdown) unwrapMfm(src0) else src0
    val active = if (markdown) rules else rules.filterNot { it.markdownOnly }
    var pos = 0
    while (pos < src.length) {
        var best: Pair<Rule, MatchResult>? = null
        for (r in active) {
            val m = r.re.find(src, pos) ?: continue
            if (best == null || m.range.first < best.second.range.first) best = r to m
        }
        if (best == null) break
        val (rule, m) = best
        append(src.substring(pos, m.range.first))
        rule.apply(this, m)
        pos = m.range.last + 1
    }
    if (pos < src.length) append(src.substring(pos))
}

/** Plain text of a Markdown/MFM body, for search, filters and notifications. */
fun plainMarkdown(src: String): String = PlainSink().apply { markdown(src) }.text

/** Image links inside a Markdown body, shown as the post's media. */
fun markdownImages(src: String): List<String> =
    imageLink.findAll(src).map { it.groupValues[1] }.toList()

