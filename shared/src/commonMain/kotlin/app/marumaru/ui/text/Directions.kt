package app.marumaru.ui.text

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString

// Keep the leading @ and the host in the same directional run. Only use in display text.
internal fun isolateHandle(handle: String) = "\u2066$handle\u2069"

private val rtlScript = Regex("[\u0590-\u08ff\ufb1d-\ufdff\ufe70-\ufefc]")

/** Add directional isolates after resolving links, leaving the stored post and link destinations intact. */
internal fun isolateLinks(source: AnnotatedString): AnnotatedString {
    if (!rtlScript.containsMatchIn(source.text)) return source
    val links = source.getLinkAnnotations(0, source.length).sortedBy { it.start }
    if (links.isEmpty()) return source
    // Slicing paragraph styles into separate ranges would add line breaks inside a paragraph.
    val text = if (source.paragraphStyles.isEmpty()) source else buildAnnotatedString {
        append(source.text)
        source.spanStyles.forEach { addStyle(it.item, it.start, it.end) }
        for (link in links) {
            when (val item = link.item) {
                is LinkAnnotation.Url -> addLink(item, link.start, link.end)
                is LinkAnnotation.Clickable -> addLink(item, link.start, link.end)
            }
        }
    }
    return buildAnnotatedString {
        var cursor = 0
        val inserted = mutableListOf<Int>()
        for (link in links) {
            if (link.start < cursor || link.start >= link.end) continue
            val label = source.text.substring(link.start, link.end)
            if (!label.startsWith('@') && !label.startsWith("https://") && !label.startsWith("http://")) continue
            append(text, cursor, link.start)
            append('\u2066')
            append(text, link.start, link.end)
            append('\u2069')
            inserted.add(link.start)
            inserted.add(link.end - 1)
            cursor = link.end
        }
        append(text, cursor, source.length)
        fun shifted(offset: Int) = offset + inserted.count { it < offset }
        source.paragraphStyles.forEach { addStyle(it.item, shifted(it.start), shifted(it.end)) }
    }
}
