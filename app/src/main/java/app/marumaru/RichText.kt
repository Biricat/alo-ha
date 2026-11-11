package app.marumaru

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import coil3.compose.AsyncImage

/** How a post's [Post.body] is written on its home network. */
enum class TextFormat { Plain, Html, Markdown }

/** A link over [start, end) of the plain text, e.g. a Bluesky facet. */
@kotlinx.serialization.Serializable
data class LinkSpan(val start: Int, val end: Int, val url: String)

class RichStyles(val link: TextLinkStyles, val accent: SpanStyle, val code: SpanStyle, val quote: SpanStyle)

@Composable
private fun richStyles(): RichStyles {
    val c = MaterialTheme.colorScheme
    return remember(c.tertiary) {
        RichStyles(
            link = TextLinkStyles(SpanStyle(color = c.tertiary)),
            accent = SpanStyle(color = c.tertiary),
            code = SpanStyle(fontFamily = FontFamily.Monospace, background = c.surfaceVariant),
            quote = SpanStyle(color = c.onSurfaceVariant, fontStyle = FontStyle.Italic),
        )
    }
}

/** Post body with links, formatting and custom emoji. Tapping a link opens it; tapping elsewhere falls through to the post. */
@Composable
fun PostBody(p: Post, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) {
    val vm = LocalPostEnv.current.vm
    if (vm != null) androidx.compose.runtime.LaunchedEffect(p.id, vm.autoTranslate) { vm.ensureLang(p); vm.autoTranslate(p) }
    // Shown translated once the translation exists; until then (or if it failed) as written — never a "translating" state.
    if (vm != null && vm.translations[p.id]?.isSuccess == true) return TranslatedBody(p, vm.translations[p.id], modifier, style, color)
    val s = richStyles()
    val (text, emoji) = remember(p.id, p.body, p.text, s) { withEmojis(richBody(p, s), emojiResolver(p)) }
    if (text.isBlank()) return
    Text(text, modifier, color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, inlineContent = emojiContent(emoji))
}

/** A display name with its custom emoji drawn inline. */
@Composable
fun RichName(name: String, p: Post, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified, fontWeight: FontWeight? = null) {
    val (text, emoji) = remember(name, p.id) { withEmojis(AnnotatedString(name), emojiResolver(p)) }
    Text(text, modifier, color = color, style = style, fontWeight = fontWeight, maxLines = 1, overflow = TextOverflow.Ellipsis, inlineContent = emojiContent(emoji))
}

private fun emojiContent(urls: Set<String>): Map<String, InlineTextContent> = urls.associate { url ->
    "e|$url" to InlineTextContent(Placeholder(1.25.em, 1.25.em, PlaceholderVerticalAlign.TextCenter)) { alt ->
        AsyncImage(url, contentDescription = alt)
    }
}

/** Maps a custom emoji shortcode to an image URL, or null if it isn't one. */
private fun emojiResolver(p: Post): (String) -> String? = when {
    p.emojis.isNotEmpty() -> p.emojis::get
    // Misskey serves every emoji it knows, local or remote (name@host), at /emoji/<name>.webp.
    p.network == Network.Misskey && p.host.isNotEmpty() -> { code -> if (code.any(Char::isLetter)) "https://${p.host}/emoji/$code.webp" else null }
    else -> { _ -> null }
}

private val shortcode = Regex(""":([A-Za-z0-9_+\-]+(?:@[A-Za-z0-9.\-]+)?):""")

/** Replaces :shortcode: with inline image placeholders, keeping every other span and link. */
internal fun withEmojis(src: AnnotatedString, resolve: (String) -> String?): Pair<AnnotatedString, Set<String>> {
    val used = mutableSetOf<String>()
    val out = buildAnnotatedString {
        var last = 0
        shortcode.findAll(src.text).forEach { m ->
            val url = resolve(m.groupValues[1]) ?: return@forEach
            append(src.subSequence(last, m.range.first))
            appendInlineContent("e|$url", m.value)
            used += url
            last = m.range.last + 1
        }
        append(src.subSequence(last, src.length))
    }
    return out to used
}

internal fun richBody(p: Post, s: RichStyles): AnnotatedString = retarget(richBodyRaw(p, s), p)

/**
 * Points mention and hashtag links (from HTML, Markdown or Bluesky facets) at MaruMaru's own screens:
 * `marumaru://tag/<tag>` and `marumaru://user/<network>/<host>/<handle>`. Other links are left alone.
 */
internal fun retarget(a: AnnotatedString, p: Post): AnnotatedString {
    val links = a.getLinkAnnotations(0, a.length)
    if (links.isEmpty()) return a
    return buildAnnotatedString {
        append(AnnotatedString(a.text, a.spanStyles, a.paragraphStyles))
        links.forEach { r ->
            val item = r.item
            if (item !is LinkAnnotation.Url) return@forEach addLink(item as LinkAnnotation.Clickable, r.start, r.end)
            addLink(LinkAnnotation.Url(appLink(a.text.substring(r.start, r.end), item.url, p), item.styles), r.start, r.end)
        }
    }
}

internal fun appLink(text: String, url: String, p: Post): String = when {
    text.startsWith("#") && text.length > 1 -> "marumaru://tag/" + enc(text.drop(1))
    text.startsWith("@") && text.length > 1 -> {
        val name = text.drop(1)
        // "@alice" in Mastodon HTML links to https://server/@alice: the link knows the server.
        val handle = if ('@' in name || p.network == Network.Bluesky) name
            else java.net.URI(url).host?.takeIf { url.startsWith("http") }?.let { "$name@$it" } ?: name
        "marumaru://user/${p.network.name}/${enc(p.host)}/${enc(handle)}"
    }
    else -> url
}

private fun richBodyRaw(p: Post, s: RichStyles): AnnotatedString {
    val raw = p.body.ifEmpty { p.text }
    return when (p.format) {
        TextFormat.Html -> AnnotatedString.fromHtml(cleanHtml(raw), linkStyles = s.link).trimEnd()
        TextFormat.Markdown -> buildAnnotatedString { markdown(raw, s) }.trimEnd()
        TextFormat.Plain -> if (p.links.isNotEmpty()) {
            buildAnnotatedString {
                append(raw)
                p.links.filter { it.start in 0..it.end && it.end <= raw.length }.forEach { addLink(LinkAnnotation.Url(it.url, s.link), it.start, it.end) }
            }
        } else {
            buildAnnotatedString { inline(raw, s, markdown = false) }
        }
    }
}

private fun AnnotatedString.trimEnd(): AnnotatedString {
    val end = text.indexOfLast { !it.isWhitespace() } + 1
    return if (end == length) this else subSequence(0, end)
}

/** Mastodon hides the long middle of links in `invisible` spans and marks the cut with `ellipsis`. */
private fun cleanHtml(html: String) = html
    .replace(Regex("""<span class="invisible">.*?</span>"""), "")
    .replace(Regex("""<span class="ellipsis">(.*?)</span>"""), "$1…")

// ---------------- Markdown (Lemmy, PeerTube) and MFM (Misskey) ----------------

private val heading = Regex("""^#{1,6}\s+""")
private val bullet = Regex("""^\s*[-*+]\s+""")
private val rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val blankRun = Regex("""\n{3,}""")

/** Block-level Markdown: headings, quotes, lists, rules, fenced code, spoilers. Inline formatting is handled per line. */
internal fun AnnotatedString.Builder.markdown(src: String, s: RichStyles) {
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
internal fun unwrapMfm(src: String): String {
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
internal fun AnnotatedString.Builder.inline(src0: String, s: RichStyles, markdown: Boolean = true) {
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
internal fun plainMarkdown(src: String): String =
    buildAnnotatedString { markdown(src, RichStyles(TextLinkStyles(), SpanStyle(), SpanStyle(), SpanStyle())) }.text

/** Image links inside a Markdown body, shown as the post's media. */
internal fun markdownImages(src: String): List<String> =
    Regex("""!\[[^\]]*]\((https?://[^)\s]+)[^)]*\)""").findAll(src).map { it.groupValues[1] }.toList()

/** A translated post body (Bergamot, on the device), labelled so it's never mistaken for the author's own words. */
@Composable
private fun TranslatedBody(p: Post, r: Result<String>?, modifier: Modifier, style: TextStyle, color: Color) {
    androidx.compose.foundation.layout.Column(modifier) {
        when {
            r?.isSuccess == true -> {
                // Rendered like any post: tags, mentions and links styled, custom emoji drawn.
                val s = richStyles()
                val shown = p.copy(body = r.getOrThrow(), text = r.getOrThrow(), format = TextFormat.Markdown, links = emptyList())
                val (text, emoji) = remember(r, s) { withEmojis(richBody(shown, s), emojiResolver(p)) }
                Text(text, style = style, color = color, inlineContent = emojiContent(emoji))
            }
            else -> Text(p.text, style = style, color = color)
        }
        Text(
            "Translated from ${(LocalPostEnv.current.vm?.langOf(p) ?: p.lang)?.let(Lang::name) ?: "another language"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Formatted text that isn't a post (a server's description): same HTML/Markdown rendering, links tappable. */
@Composable
fun RichBlock(raw: String, format: TextFormat, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current) {
    val s = richStyles()
    val text = remember(raw, format, s) {
        richBody(Post("about", Network.Mastodon, "", "", null, java.time.Instant.EPOCH, raw, body = raw, format = format), s)
    }
    Text(text, modifier, style = style)
}
