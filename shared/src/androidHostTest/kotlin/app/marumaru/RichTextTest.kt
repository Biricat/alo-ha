package app.marumaru

import app.marumaru.net.call
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.networks.bluesky.blueskyFacets
import app.marumaru.text.RichStyles
import app.marumaru.text.inline
import app.marumaru.text.markdown
import app.marumaru.text.markdownImages
import app.marumaru.ui.text.withEmojis
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class RichTextTest {
    private val s = RichStyles(TextLinkStyles(), SpanStyle(), SpanStyle(), SpanStyle())
    private fun md(src: String) = buildAnnotatedString { markdown(src, s) }
    private fun plain(src: String) = buildAnnotatedString { inline(src, s, markdown = false) }
    private fun AnnotatedString.urls() = getLinkAnnotations(0, length).map { (it.item as LinkAnnotation.Url).url }

    @Test fun inlineMarkdown() {
        val a = md("**bold** and [docs](https://kotlinlang.org) and `code`")
        assertEquals("bold and docs and code", a.text)
        assertEquals(listOf("https://kotlinlang.org"), a.urls())
    }

    @Test fun backslashEscapes() = assertEquals("#Cat *not italic*", md("\\#Cat \\*not italic\\*").text)

    @Test fun snakeCaseIsNotItalic() = assertEquals("call some_long_name now", md("call some_long_name now").text)

    @Test fun blocks() = assertEquals("Title\n•  one\n▎ quoted", md("## Title\n- one\n> quoted").text)

    @Test fun imagesMoveToMedia() {
        val src = "look ![a cat](https://img.example/cat.png) here"
        assertEquals("look  here", md(src).text)
        assertEquals(listOf("https://img.example/cat.png"), markdownImages(src))
    }

    @Test fun mfmEffectsAndPlain() = assertEquals("hi **raw**", md("$[x2 hi] <plain>**raw**</plain>").text)

    @Test fun bareLinksStopBeforePunctuation() {
        val a = plain("see https://example.com/a. ok")
        assertEquals(listOf("https://example.com/a"), a.urls())
        assertEquals("see https://example.com/a. ok", a.text)
    }

    @Test fun emojiShortcodesBecomeInlineContent() {
        val (a, used) = withEmojis(AnnotatedString("hi :blob: at 12:30:00"), mapOf("blob" to "https://e/blob.png")::get)
        assertEquals(setOf("https://e/blob.png"), used)
        assertEquals(1, a.getStringAnnotations(0, a.length).count { it.item == "e|https://e/blob.png" })
        assertEquals(true, a.text.endsWith("at 12:30:00"))
    }

    @Test fun blueskyFacetsUseByteOffsets() {
        // "🦋 " is 5 UTF-8 bytes but 3 UTF-16 chars, so the link must shift left by 2.
        val text = "🦋 go https://bsky.app now"
        val facets = Json.parseToJsonElement(
            """[{"index":{"byteStart":8,"byteEnd":24},"features":[{"${'$'}type":"app.bsky.richtext.facet#link","uri":"https://bsky.app"}]}]""",
        )
        val span = blueskyFacets(text, facets).single()
        assertEquals("https://bsky.app", text.substring(span.start, span.end))
    }
}
