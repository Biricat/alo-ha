package app.marumaru.net

import app.marumaru.features.Links
import app.marumaru.features.updated
import app.marumaru.model.LinkCard
import app.marumaru.model.Post
import app.marumaru.model.cleanHost
import android.util.Xml
import java.io.StringReader
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser

data class FeedItem(val title: String, val link: String, val at: Instant?, val html: String, val image: String?)
data class WebFeed(val title: String, val site: String, val items: List<FeedItem>)

/** Link previews from a page's Open Graph tags, and RSS/Atom feeds for reading sites in the app. Blocking; run on Dispatchers.IO. */
object Web {

    private fun fetch(url: String, limit: Long = 512 * 1024): Pair<String, String> {
        val req = Request.Builder().url(url).header("User-Agent", "Hiroba/0.1 (Android; link preview)").header("Accept", "text/html,application/xhtml+xml,application/rss+xml,application/atom+xml,*/*;q=0.5").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val src = r.body.source()
            src.request(limit)
            val bytes = src.buffer.snapshot().toByteArray().let { if (it.size > limit) it.copyOf(limit.toInt()) else it }
            return r.request.url.toString() to String(bytes, Charsets.UTF_8)
        }
    }

    private fun attr(tag: String, name: String) = Regex("""\b$name\s*=\s*("([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE).find(tag)?.let { it.groupValues[2].ifEmpty { it.groupValues[3] } }

    private fun decode(s: String) = html(s).trim()

    /** A card for [url]: its Open Graph (or plain) title, description and image, plus its feed if it advertises one. */
    fun preview(url: String): LinkCard? {
        val (finalUrl, page) = fetch(url)
        val head = page.substringBefore("</head>", page)
        val metas = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(head).map { it.value }.toList()
        fun meta(vararg keys: String) = keys.firstNotNullOfOrNull { k ->
            metas.firstOrNull { m -> (attr(m, "property") ?: attr(m, "name"))?.equals(k, true) == true }?.let { attr(it, "content") }
        }?.let(::decode)?.ifBlank { null }
        val title = meta("og:title", "twitter:title") ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(head)?.groupValues?.get(1)?.let(::decode)
        val description = meta("og:description", "twitter:description", "description")
        val image = meta("og:image", "twitter:image", "og:image:url")?.let { resolve(finalUrl, it) }
        val feed = Regex("""<link\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(head).map { it.value }
            .firstOrNull { l -> attr(l, "rel")?.contains("alternate", true) == true && attr(l, "type")?.let { it.contains("rss", true) || it.contains("atom", true) } == true }
            ?.let { attr(it, "href") }?.let { resolve(finalUrl, it) }
        if (title == null && description == null && image == null) return null
        return LinkCard(url, title.orEmpty(), description.orEmpty(), image, feed)
    }

    private val dropBlocks = Regex("""<(script|style|noscript|nav|header|footer|aside|form|svg|iframe|button)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val textBlock = Regex("""<(p|h2|h3|h4|blockquote|li)\b[^>]*>(.*?)</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /**
     * The article on a web page, for sites whose feed doesn't carry it: its title, date and lead image from the page's
     * tags, and the text of the main column (the `<article>`, else `<main>`, else the whole page) as simple HTML.
     * shortcut: paragraph heuristics, not a full readability port; good on news and blog layouts, rougher elsewhere.
     */
    fun article(url: String): FeedItem {
        val (finalUrl, page) = fetch(url, limit = 3 * 1024 * 1024)
        val head = page.substringBefore("</head>", page)
        val metas = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(head).map { it.value }.toList()
        fun meta(vararg keys: String) = keys.firstNotNullOfOrNull { k ->
            metas.firstOrNull { m -> (attr(m, "property") ?: attr(m, "name"))?.equals(k, true) == true }?.let { attr(it, "content") }
        }?.let(::decode)?.ifBlank { null }
        val clean = dropBlocks.replace(page.substringAfter("<body", page), "")
        fun largest(tag: String) = Regex("""<$tag\b[^>]*>(.*?)</$tag>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(clean).map { it.groupValues[1] }.maxByOrNull { b -> textBlock.findAll(b).sumOf { it.groupValues[2].length } }
        val body = largest("article")?.takeIf { textBlock.containsMatchIn(it) } ?: largest("main")?.takeIf { textBlock.containsMatchIn(it) } ?: clean
        val html = textBlock.findAll(body).mapNotNull { m ->
            val tag = m.groupValues[1].lowercase()
            val inner = m.groupValues[2].trim()
            val plain = html(inner)
            when {
                plain.isBlank() -> null
                // Short paragraphs are usually bylines, captions, share prompts and ads.
                tag == "p" && plain.length < 40 && !plain.endsWith('.') -> null
                tag == "li" && plain.length < 30 -> null
                tag.startsWith("h") -> "<h3>$plain</h3>"
                else -> "<$tag>$inner</$tag>"
            }
        }.joinToString("\n")
        if (html(html).length < 200) error("Couldn't find the article on this page.")
        val title = meta("og:title", "twitter:title") ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(head)?.groupValues?.get(1)?.let(::decode).orEmpty()
        val at = meta("article:published_time", "og:published_time", "date")?.let { runCatching { Instant.parse(it) }.getOrNull() ?: runCatching { ZonedDateTime.parse(it).toInstant() }.getOrNull() }
        return FeedItem(title, finalUrl, at, html, meta("og:image", "twitter:image")?.let { resolve(finalUrl, it) })
    }

    private fun resolve(base: String, href: String) = runCatching { java.net.URI(base).resolve(href.trim()).toString() }.getOrDefault(href)

    private val youtube = Regex("""(?:youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|live/|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})""")

    /** The video id of a YouTube link, or null. */
    fun youtubeId(url: String): String? = youtube.find(url)?.groupValues?.get(1)

    /** The first YouTube link in [p]. */
    fun firstYoutube(p: Post): String? =
        (p.links.map { it.url } + listOfNotNull(p.card?.url) + Regex("""https?://\S+""").findAll(p.body.ifEmpty { p.text }).map { it.value }.toList())
            .firstNotNullOfOrNull { youtubeId(it) }

    data class YoutubeInfo(val title: String, val channel: String)

    /** Title and channel from YouTube's oEmbed endpoint (no API key needed). */
    fun youtubeInfo(id: String): YoutubeInfo {
        val r = get("https://www.youtube.com/oembed?" + query("url" to "https://www.youtube.com/watch?v=$id", "format" to "json"))
        return YoutubeInfo(r["title"].str.orEmpty(), r["author_name"].str.orEmpty())
    }

    data class WikiArticle(val title: String, val description: String, val html: String, val image: String?, val url: String)

    /** A Wikipedia article as simple HTML (headings, paragraphs, lists), via the MediaWiki API. */
    // shortcut: Wikimedia's User-Agent policy wants a contact (site or email) here; add Hiroba's once it has one.
    private const val WIKI_UA = "Hiroba/0.1 (Android app)"

    fun wiki(host: String, title: String): WikiArticle {
        // Wikimedia refuses clients that don't name themselves with a contact (User-Agent policy), so this one does.
        val r = call(okhttp3.Request.Builder().header("Api-User-Agent", WIKI_UA).header("User-Agent", WIKI_UA).url("https://$host/w/api.php?" + query(
            "action" to "query", "format" to "json", "formatversion" to "2", "redirects" to "1", "titles" to title.replace('_', ' '),
            "prop" to "extracts|pageimages|description|info", "inprop" to "url", "piprop" to "original",
        )), null)
        val page = r["query"]["pages"][0] ?: error("Wikipedia has no article called $title.")
        if (page["missing"].bool) error("Wikipedia has no article called ${title.replace('_', ' ')}.")
        return WikiArticle(
            title = page["title"].str ?: title,
            description = page["description"].str.orEmpty(),
            html = page["extract"].str.orEmpty(),
            image = page["original"]["source"].str,
            url = page["fullurl"].str ?: "https://$host/wiki/${enc(title)}",
        )
    }

    /** Parses an RSS 2.0 or Atom feed. */
    fun feed(url: String): WebFeed {
        val (_, xml) = fetch(url, 4 * 1024 * 1024)
        val p = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(StringReader(xml)) }
        var feedTitle = ""
        var site = ""
        val items = mutableListOf<FeedItem>()
        var inItem = false
        var cur = mutableMapOf<String, String>()
        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val name = p.name?.lowercase()
            when (event) {
                XmlPullParser.START_TAG -> when {
                    name == "item" || name == "entry" -> { inItem = true; cur = mutableMapOf() }
                    // Atom links are attributes; prefer rel="alternate" (or no rel).
                    name == "link" && p.getAttributeValue(null, "href") != null -> {
                        val rel = p.getAttributeValue(null, "rel")
                        if (rel == null || rel == "alternate") { if (inItem) cur.putIfAbsent("link", p.getAttributeValue(null, "href")) else if (site.isEmpty()) site = p.getAttributeValue(null, "href") }
                    }
                    inItem && (name == "media:content" || name == "media:thumbnail" || name == "enclosure") ->
                        p.getAttributeValue(null, "url")?.takeIf { name != "enclosure" || p.getAttributeValue(null, "type")?.startsWith("image") == true }?.let { cur.putIfAbsent("image", it) }
                    name in leaves -> {
                        val tag = name ?: ""
                        val text = runCatching { p.nextText() }.getOrNull()
                        if (text != null) {
                            if (inItem) { if (tag !in cur || tag == "content:encoded") cur[tag] = text }
                            else if (tag == "title" && feedTitle.isEmpty()) feedTitle = text.trim()
                            else if (tag == "link" && site.isEmpty()) site = text.trim()
                        }
                    }
                }
                XmlPullParser.END_TAG -> if (name == "item" || name == "entry") {
                    inItem = false
                    val html = cur["content:encoded"] ?: cur["content"] ?: cur["description"] ?: cur["summary"] ?: ""
                    items += FeedItem(
                        title = decode(cur["title"].orEmpty()),
                        link = (cur["link"] ?: cur["guid"]).orEmpty().trim(),
                        at = (cur["pubdate"] ?: cur["published"] ?: cur["updated"] ?: cur["dc:date"])?.let(::date),
                        html = html,
                        image = cur["image"] ?: Regex("""<img[^>]+src=["']([^"']+)""").find(html)?.groupValues?.get(1),
                    )
                }
            }
            event = p.next()
        }
        return WebFeed(feedTitle, site, items)
    }

    private val leaves = setOf("title", "link", "guid", "description", "content:encoded", "content", "summary", "pubdate", "published", "updated", "dc:date")

    private fun date(s: String): Instant? = s.trim().let { t ->
        runCatching { ZonedDateTime.parse(t, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }.getOrNull()
            ?: runCatching { java.time.OffsetDateTime.parse(t).toInstant() }.getOrNull()
    }

    /** Same page? Ignores scheme, "www.", trailing slashes, query and fragment. */
    fun samePage(a: String, b: String): Boolean {
        fun norm(u: String) = u.lowercase().substringBefore('#').substringBefore('?').removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
        return norm(a) == norm(b)
    }

    /** The first ordinary web link in [p] (not a post, profile, tag, image or the post's own address). */
    fun firstWebLink(p: Post): String? =
        (p.links.map { it.url } + Regex("""https?://[^\s<>"')\]]+""").findAll(p.body.ifEmpty { p.text }).map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }.toList())
            .firstOrNull { u ->
                Links.parse(u) == null && !u.startsWith("marumaru://") && u != p.url &&
                    !Regex("""\.(jpe?g|png|gif|webp|mp4|webm)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(u) &&
                    !(p.host.isNotEmpty() && cleanHost(u) == p.host && ("/tags/" in u || "/@" in u))
            }
}
