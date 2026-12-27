package app.marumaru.ui.text

import app.marumaru.config.Brand
import app.marumaru.ui.platform.htmlAnnotated
import app.marumaru.platform.urlHost
import app.marumaru.model.Epoch
import app.marumaru.features.Lang
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.TextFormat
import app.marumaru.net.enc
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.post
import app.marumaru.net.time
import app.marumaru.text.RichStyles
import app.marumaru.text.inline
import app.marumaru.text.markdown
import app.marumaru.ui.screens.LocalPostEnv
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDirection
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage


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
    val (text, emoji) = remember(p.id, p.body, p.text, s) { withEmojis(isolateLinks(richBody(p, s)), emojiResolver(p)) }
    if (text.isBlank()) return
    Text(text, modifier, color = color, style = style.copy(textDirection = TextDirection.Content), maxLines = maxLines, overflow = TextOverflow.Ellipsis, inlineContent = emojiContent(emoji))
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
 * Points mention and hashtag links (from HTML, Markdown or Bluesky facets) at Alo-ha's own screens:
 * `alo-ha://tag/<tag>` and `alo-ha://user/<network>/<host>/<handle>`. Other links are left alone.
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
    text.startsWith("#") && text.length > 1 -> "${Brand.SCHEME}://tag/" + enc(text.drop(1))
    text.startsWith("@") && text.length > 1 -> {
        val name = text.drop(1)
        // "@alice" in Mastodon HTML links to https://server/@alice: the link knows the server.
        val handle = if ('@' in name || p.network == Network.Bluesky) name
            else urlHost(url)?.takeIf { url.startsWith("http") }?.let { "$name@$it" } ?: name
        "${Brand.SCHEME}://user/${p.network.name}/${enc(p.host)}/${enc(handle)}"
    }
    else -> url
}

private fun richBodyRaw(p: Post, s: RichStyles): AnnotatedString {
    val raw = p.body.ifEmpty { p.text }
    return when (p.format) {
        TextFormat.Html -> htmlAnnotated(cleanHtml(raw), linkStyles = s.link).trimEnd()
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

/** A translated post body (Bergamot, on the device), labelled so it's never mistaken for the author's own words. */
@Composable
private fun TranslatedBody(p: Post, r: Result<String>?, modifier: Modifier, style: TextStyle, color: Color) {
    androidx.compose.foundation.layout.Column(modifier) {
        when {
            r?.isSuccess == true -> {
                // Rendered like any post: tags, mentions and links styled, custom emoji drawn.
                val s = richStyles()
                val shown = p.copy(body = r.getOrThrow(), text = r.getOrThrow(), format = TextFormat.Markdown, links = emptyList())
                val (text, emoji) = remember(r, s) { withEmojis(isolateLinks(richBody(shown, s)), emojiResolver(p)) }
                Text(text, style = style.copy(textDirection = TextDirection.Content), color = color, inlineContent = emojiContent(emoji))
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
        richBody(Post("about", Network.Mastodon, "", "", null, Epoch, raw, body = raw, format = format), s)
    }
    Text(text, modifier, style = style)
}
