package app.marumaru

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

/** How Markdown and MFM bodies are styled: links, accents, code, quotes. */
class RichStyles(val link: TextLinkStyles, val accent: SpanStyle, val code: SpanStyle, val quote: SpanStyle)

private val bold = SpanStyle(fontWeight = FontWeight.Bold)
private val italic = SpanStyle(fontStyle = FontStyle.Italic)
private val strike = SpanStyle(textDecoration = TextDecoration.LineThrough)

/** The Markdown/MFM reader's output as styled, linked text. */
private class AnnotatedSink(val b: AnnotatedString.Builder, val s: RichStyles) : RichSink {
    override fun append(text: String) { b.append(text) }
    override fun styled(mark: Mark, body: RichSink.() -> Unit) {
        val style = when (mark) {
            Mark.Bold -> bold
            Mark.Italic -> italic
            Mark.Strike -> strike
            Mark.Code -> s.code
            Mark.Quote -> s.quote
        }
        b.withStyle(style) { body() }
    }
    override fun link(url: String, body: RichSink.() -> Unit) { b.withLink(LinkAnnotation.Url(url, s.link)) { body() } }
}

/** Block-level Markdown: headings, quotes, lists, rules, fenced code, spoilers (see [RichSink.markdown]). */
fun AnnotatedString.Builder.markdown(src: String, s: RichStyles) = AnnotatedSink(this, s).markdown(src)

/** Inline formatting; with [markdown] false only links, mentions and hashtags are recognised. */
fun AnnotatedString.Builder.inline(src: String, s: RichStyles, markdown: Boolean = true) = AnnotatedSink(this, s).inline(src, markdown)

/** HTML (Mastodon and friends) as styled, linked text (see [RichSink.html]). */
fun AnnotatedString.Builder.html(src: String, s: RichStyles) = AnnotatedSink(this, s).html(src)
