package app.marumaru.text

import app.marumaru.net.get
import app.marumaru.net.post
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em

class RichStyles(val link: TextLinkStyles, val accent: SpanStyle, val code: SpanStyle, val quote: SpanStyle)

// ---------------- Markdown (Lemmy, PeerTube) and MFM (Misskey) ----------------

private val heading = Regex("""^#{1,6}\s+""")
private val bullet = Regex("""^\s*[-*+]\s+""")
private val rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val blankRun = Regex("""\n{3,}""")

/** Block-level Markdown: headings, quotes, lists, rules, fenced code, spoilers. Inline formatting is handled per line. */
fun AnnotatedString.Builder.markdown(src: String, s: RichStyles) {
    var inCode = false
    src.replace("\r\n", "\n").replace(blankRun, "\n\n").lines().forEachIndexed { i, line ->
        val t = line.trim()
        if (t.startsWith("```")) {
            inCode = !inCode
            return@forEachIndexed
        }
        if (i > 0) append('\n')
        when {
            inCode -> withStyle(s.code) { append(line) }
            heading.containsMatchIn(line) -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(line.replace(heading, ""), s) }
            t.startsWith(">") -> withStyle(s.quote) { append("▎ "); inline(t.trimStart('>').trim(), s) }
            rule.matches(line) -> append("───")
            bullet.containsMatchIn(line) -> { append("•  "); inline(line.replace(bullet, ""), s) }
            // Lemmy spoilers: ":::spoiler Title" … ":::"
            t.startsWith(":::") -> t.removePrefix(":::").trim().removePrefix("spoiler").trim().takeIf { it.isNotEmpty() }?.let {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Spoiler: $it") }
            }
            else -> inline(line, s)
        }
    }
}

private class Rule(val re: Regex, val markdownOnly: Boolean, val apply: AnnotatedString.Builder.(MatchResult, RichStyles) -> Unit)

private val bold = SpanStyle(fontWeight = FontWeight.Bold)
private val italic = SpanStyle(fontStyle = FontStyle.Italic)
private val strike = SpanStyle(textDecoration = TextDecoration.LineThrough)

private fun AnnotatedString.Builder.link(url: String, s: RichStyles, text: AnnotatedString.Builder.() -> Unit) = withLink(LinkAnnotation.Url(url, s.link)) { text() }

// Order matters: earlier rules win when two match at the same position.
private val rules = listOf(
    Rule(Regex("""\\([\\`*_{}\[\]()#+\-.!~>|])"""), true) { m, _ -> append(m.groupValues[1]) }, // backslash escapes: \# -> #
    Rule(Regex("`([^`\n]+)`"), true) { m, s -> withStyle(s.code) { append(m.groupValues[1]) } },
    // A badge image wrapped in a link, [![Matrix](badge.svg)](https://matrix.to/...): keep the link, labelled with the image's alt text.
    Rule(Regex("""\[!\[([^\]]*)]\([^)]*\)]\((https?://[^)\s]+)[^)]*\)"""), true) { m, s -> link(m.groupValues[2], s) { append(m.groupValues[1].ifBlank { m.groupValues[2] }) } },
    Rule(Regex("""!\[[^\]]*]\([^)\s]+[^)]*\)"""), true) { _, _ -> }, // images are shown as media instead
    Rule(Regex("""\[([^\]]+)]\((https?://[^)\s]+)[^)]*\)"""), true) { m, s -> link(m.groupValues[2], s) { inline(m.groupValues[1], s) } },
    Rule(Regex("""<(https?://[^>\s]+)>"""), true) { m, s -> link(m.groupValues[1], s) { append(m.groupValues[1]) } },
    Rule(Regex("""\*\*(.+?)\*\*|__(.+?)__"""), true) { m, s -> withStyle(bold) { inline(m.groupValues[1].ifEmpty { m.groupValues[2] }, s) } },
    Rule(Regex("""~~(.+?)~~"""), true) { m, s -> withStyle(strike) { inline(m.groupValues[1], s) } },
    Rule(Regex("""(?<![\w*])\*(?![\s*])(.+?)(?<![\s*])\*(?![\w*])|(?<![\w_])_(?![\s_])(.+?)(?<![\s_])_(?![\w_])"""), true) { m, s ->
        withStyle(italic) { inline(m.groupValues[1].ifEmpty { m.groupValues[2] }, s) }
    },
    // MFM / HTML-ish tags: <plain>, <small>, <center>, <b>, <i>, <s>.
    Rule(Regex("""<(plain|small|center|b|i|s|sup|sub)>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL), true) { m, s ->
        when (m.groupValues[1]) {
            "b" -> withStyle(bold) { inline(m.groupValues[2], s) }
            "i" -> withStyle(italic) { inline(m.groupValues[2], s) }
            "s" -> withStyle(strike) { inline(m.groupValues[2], s) }
            "plain" -> append(m.groupValues[2])
            else -> inline(m.groupValues[2], s)
        }
    },
    Rule(Regex("""https?://[^\s<>"'()\[\]]+[^\s<>"'()\[\].,;:!?]"""), false) { m, s -> link(m.value, s) { append(m.value) } },
    Rule(Regex("""nostr:(npub|note|nevent|nprofile)1[02-9ac-hj-np-z]+"""), false) { m, s -> link("https://njump.me/${m.value.removePrefix("nostr:")}", s) { append(m.value.removePrefix("nostr:").take(16) + "…") } },
    // Mentions and hashtags become links; [retarget] points them at the in-app profile or tag page.
    Rule(Regex("""(?<![\w@/])@[\w.\-]*\w(?:@[\w\-]+(?:\.[\w\-]+)+)?"""), false) { m, s -> link("marumaru://raw", s) { append(m.value) } },
    Rule(Regex("""(?<![\w#&/])#[\p{L}\p{N}_]*\p{L}[\p{L}\p{N}_]*"""), false) { m, s -> link("marumaru://raw", s) { append(m.value) } },
)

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
fun AnnotatedString.Builder.inline(src0: String, s: RichStyles, markdown: Boolean = true) {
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
        rule.apply(this, m, s)
        pos = m.range.last + 1
    }
    if (pos < src.length) append(src.substring(pos))
}

/** Plain text of a Markdown/MFM body, for search, filters and notifications. */
fun plainMarkdown(src: String): String =
    buildAnnotatedString { markdown(src, RichStyles(TextLinkStyles(), SpanStyle(), SpanStyle(), SpanStyle())) }.text

/** Image links inside a Markdown body, shown as the post's media. */
fun markdownImages(src: String): List<String> =
    Regex("""!\[[^\]]*]\((https?://[^)\s]+)[^)]*\)""").findAll(src).map { it.groupValues[1] }.toList()
