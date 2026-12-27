package app.marumaru

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.buildAnnotatedString
import app.marumaru.ui.text.isolateHandle
import app.marumaru.ui.text.isolateLinks
import app.marumaru.ui.theme.Ix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingDirectionTest {
    @Test fun onlyNavigationIconsMirror() {
        assertTrue(Ix.ArrowLeft.autoMirror)
        assertTrue(Ix.ArrowRight.autoMirror)
        assertFalse(Ix.PlayBold.autoMirror)
        assertFalse(Ix.Mark.autoMirror)
    }

    @Test fun mixedParagraphKeepsHandleAndLinkTargets() {
        val handle = "@mira@example.org"
        val url = "https://example.org/1?lang=en"
        val author = "https://example.org/@mira"
        val source = buildAnnotatedString {
            append("مرحباً ")
            val start = length
            append(handle)
            addLink(LinkAnnotation.Url(author), start, length)
            append(" هنا ")
            val next = length
            append(url)
            addLink(LinkAnnotation.Url(url), next, length)
            append("!")
            addStyle(ParagraphStyle(), 0, length)
        }
        val shown = isolateLinks(source)
        assertEquals("مرحباً ${isolateHandle(handle)} هنا \u2066$url\u2069!", shown.text)
        val links = shown.getLinkAnnotations(0, shown.length)
        assertEquals(listOf(author, url), links.map { (it.item as LinkAnnotation.Url).url })
        assertEquals(listOf(handle, url), links.map { shown.text.substring(it.start, it.end) })
        assertEquals(shown.length, shown.paragraphStyles.single().end)
        assertEquals("مرحباً $handle هنا $url!", source.text)
    }

    @Test fun plainTextAvoidsRebuildingThePost() {
        val plain = AnnotatedString("A short post")
        assertSame(plain, isolateLinks(plain))
    }
}
