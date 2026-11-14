package app.marumaru

import io.ktor.http.takeFrom
import kotlin.time.Instant

data class FeedItem(val title: String, val link: String, val at: Instant?, val html: String, val image: String?)
data class WebFeed(val title: String, val site: String, val items: List<FeedItem>)

/** Link previews from a page's Open Graph tags, and RSS/Atom feeds for reading sites in the app. */
object Web {

    private suspend fun fetch(url: String, limit: Long = AppConfig.LINK_PREVIEW_MAX_BYTES): Pair<String, String> {
        val r = request(Req(url).header("User-Agent", "${AppConfig.USER_AGENT} (link preview)").header("Accept", "text/html,application/xhtml+xml,application/rss+xml,application/atom+xml,*/*;q=0.5").apply { maxBytes = limit })
        if (!r.ok) error("HTTP ${r.code}")
        return r.url to r.body
    }

    // One pattern per attribute name (a handful), compiled once: this runs for every tag of every page read.
    private val attrPatterns = SafeMap<String, Regex>()
    private fun attr(tag: String, name: String) = attrPatterns.getOrPut(name) { Regex("""\b$name\s*=\s*("([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE) }.find(tag)?.let { it.groupValues[2].ifEmpty { it.groupValues[3] } }

    private fun decode(s: String) = html(s).trim()

    /** A card for [url]: its Open Graph (or plain) title, description and image, plus its feed if it advertises one. */
    suspend fun preview(url: String): LinkCard? {
        val (finalUrl, page) = fetch(url)
        val head = page.substringBefore("</head>", page)
        val metas = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(head).map { it.value }.toList()
        fun meta(vararg keys: String) = keys.firstNotNullOfOrNull { k ->
            metas.firstOrNull { m -> (attr(m, "property") ?: attr(m, "name"))?.equals(k, true) == true }?.let { attr(it, "content") }
        }?.let(::decode)?.ifBlank { null }
        val title = meta("og:title", "twitter:title") ?: titleTag.find(head)?.groupValues?.get(1)?.let(::decode)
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
    suspend fun article(url: String): FeedItem {
        val (finalUrl, page) = fetch(url, limit = AppConfig.ARTICLE_MAX_BYTES)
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
        val title = meta("og:title", "twitter:title") ?: titleTag.find(head)?.groupValues?.get(1)?.let(::decode).orEmpty()
        val at = meta("article:published_time", "og:published_time", "date")?.let { date(it) }
        return FeedItem(title, finalUrl, at, html, meta("og:image", "twitter:image")?.let { resolve(finalUrl, it) })
    }

    internal fun resolve(base: String, href: String) = runCatching { io.ktor.http.URLBuilder(base).takeFrom(href.trim()).buildString() }.getOrDefault(href)

    // Compiled once: these run on every post as feeds arrive.
    private val anyUrl = Regex("""https?://\S+""")
    private val urlInText = Regex("""https?://[^\s<>"')\]]+""")
    private val mediaFile = Regex("""\.(jpe?g|png|gif|webp|mp4|webm)(\?|$)""", RegexOption.IGNORE_CASE)
    private val youtube = Regex("""(?:youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|live/|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})""")

    /** The video id of a YouTube link, or null. */
    fun youtubeId(url: String): String? = youtube.find(url)?.groupValues?.get(1)

    /** The first YouTube link in [p]. */
    fun firstYoutube(p: Post): String? =
        (p.links.map { it.url } + listOfNotNull(p.card?.url) + anyUrl.findAll(p.body.ifEmpty { p.text }).map { it.value }.toList())
            .firstNotNullOfOrNull { youtubeId(it) }

    data class YoutubeInfo(val title: String, val channel: String)

    /** Title and channel from YouTube's oEmbed endpoint (no API key needed). */
    suspend fun youtubeInfo(id: String): YoutubeInfo {
        val r = get("https://www.youtube.com/oembed?" + query("url" to "https://www.youtube.com/watch?v=$id", "format" to "json"))
        return YoutubeInfo(r["title"].str.orEmpty(), r["author_name"].str.orEmpty())
    }

    data class WikiArticle(val title: String, val description: String, val html: String, val image: String?, val url: String)

    /** A Wikipedia article as simple HTML (headings, paragraphs, lists), via the MediaWiki API. */

    suspend fun wiki(host: String, title: String): WikiArticle {
        // Wikimedia refuses clients that don't name themselves with a contact (User-Agent policy), so this one does.
        val r = call(Req("https://$host/w/api.php?" + query(
            "action" to "query", "format" to "json", "formatversion" to "2", "redirects" to "1", "titles" to title.replace('_', ' '),
            "prop" to "extracts|pageimages|description|info", "inprop" to "url", "piprop" to "original",
        )).header("Api-User-Agent", AppConfig.WIKI_USER_AGENT).header("User-Agent", AppConfig.WIKI_USER_AGENT), null)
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
    suspend fun feed(url: String): WebFeed = parseFeed(fetch(url, AppConfig.WEB_FEED_MAX_BYTES).second)

    private val block = Regex("""<(item|entry)\b[^>]*>(.*?)</\1\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val linkTag = Regex("""<link\b([^>]*?)/?>""", RegexOption.IGNORE_CASE)
    private val mediaTag = Regex("""<(media:content|media:thumbnail|enclosure)\b([^>]*)>""", RegexOption.IGNORE_CASE)

    /** The text of the first <[tag]> in [xml]: CDATA as is, otherwise with XML escapes undone; null when absent. */
    private val leafPatterns = SafeMap<String, Regex>()
    private fun leaf(xml: String, tag: String): String? =
        leafPatterns.getOrPut(tag) { Regex("""<${Regex.escape(tag)}\b[^>]*?(?:/>|>(.*?)</${Regex.escape(tag)}\s*>)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)) }
            .find(xml)?.groupValues?.get(1)?.let(::xmlText)

    private val cdata = Regex("""<!\[CDATA\[(.*?)]]>""", RegexOption.DOT_MATCHES_ALL)

    private fun xmlText(s: String): String {
        // CDATA sections stay as written; the rest of the text has its escapes undone.
        return buildString {
            var at = 0
            cdata.findAll(s).forEach { m -> append(unescape(s.substring(at, m.range.first))); append(m.groupValues[1]); at = m.range.last + 1 }
            append(unescape(s.substring(at)))
        }.trim()
    }

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&")

    /** Atom links are attributes; rel="alternate" (or none) is the page. */
    private fun pageLink(xml: String) = linkTag.findAll(xml).map { it.groupValues[1] }
        .firstOrNull { a -> attr(a, "href") != null && (attr(a, "rel") ?: "alternate") == "alternate" }?.let { attr(it, "href") }

    internal fun parseFeed(xml: String): WebFeed {
        val first = block.find(xml)?.range?.first ?: xml.length
        val head = xml.substring(0, first)
        val items = block.findAll(xml).map { m ->
            val e = m.groupValues[2]
            val html = leaf(e, "content:encoded") ?: leaf(e, "content") ?: leaf(e, "description") ?: leaf(e, "summary") ?: ""
            val image = mediaTag.findAll(e).firstNotNullOfOrNull { t ->
                attr(t.groupValues[2], "url")?.takeIf { t.groupValues[1].lowercase() != "enclosure" || attr(t.groupValues[2], "type")?.startsWith("image") == true }
            }
            FeedItem(
                title = decode(leaf(e, "title").orEmpty()),
                link = (pageLink(e) ?: leaf(e, "link")?.ifBlank { null } ?: leaf(e, "guid")).orEmpty().trim(),
                at = (leaf(e, "pubDate") ?: leaf(e, "published") ?: leaf(e, "updated") ?: leaf(e, "dc:date"))?.let(::date),
                html = html,
                image = image ?: imgSrc.find(html)?.groupValues?.get(1),
            )
        }.toList()
        return WebFeed(leaf(head, "title").orEmpty(), (pageLink(head) ?: leaf(head, "link")).orEmpty().trim(), items)
    }

    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val rfc1123 = Regex("""(?:\w+,\s*)?(\d{1,2})\s+(\w{3})\w*\s+(\d{2,4})\s+(\d{1,2}):(\d{2})(?::(\d{2}))?\s*(.*)""")
    private val zones = mapOf("GMT" to 0, "UT" to 0, "UTC" to 0, "Z" to 0, "EST" to -5, "EDT" to -4, "CST" to -6, "CDT" to -5, "MST" to -7, "MDT" to -6, "PST" to -8, "PDT" to -7)

    /** ISO 8601 (Atom) or RFC 1123 (RSS: "Tue, 10 Jun 2025 04:00:00 GMT" or "+0200"). */
    internal fun date(s: String): Instant? {
        val t = s.trim()
        runCatching { return Instant.parse(t) }
        val m = rfc1123.matchEntire(t) ?: return null
        val (d, mon, y, h, min, sec, zone) = m.destructured
        val month = months.indexOf(mon.lowercase()).takeIf { it >= 0 }?.plus(1) ?: return null
        val year = y.toInt().let { if (it < 100) 2000 + it else it }
        val offset = zone.trim().let { z ->
            zoneOffset.matchEntire(z)?.let { o -> (if (o.groupValues[1] == "-") "-" else "+") + o.groupValues[2] + ":" + o.groupValues[3] }
                ?: zones[z.uppercase().ifEmpty { "GMT" }]?.let { hrs -> (if (hrs < 0) "-" else "+") + kotlin.math.abs(hrs).toString().padStart(2, '0') + ":00" }
                ?: return null
        }
        val iso = "$year-${month.toString().padStart(2, '0')}-${d.padStart(2, '0')}T${h.padStart(2, '0')}:$min:${sec.ifEmpty { "00" }}$offset"
        return runCatching { Instant.parse(iso) }.getOrNull()
    }

    /** Same page? Ignores scheme, "www.", trailing slashes, query and fragment. */
    fun samePage(a: String, b: String): Boolean {
        fun norm(u: String) = u.lowercase().substringBefore('#').substringBefore('?').removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
        return norm(a) == norm(b)
    }

    /** The first ordinary web link in [p] (not a post, profile, tag, image or the post's own address). */
    fun firstWebLink(p: Post): String? =
        (p.links.map { it.url } + urlInText.findAll(p.body.ifEmpty { p.text }).map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }.toList())
            .firstOrNull { u ->
                Links.parse(u) == null && !u.startsWith("marumaru://") && u != p.url &&
                    !mediaFile.containsMatchIn(u) &&
                    !(p.host.isNotEmpty() && cleanHost(u) == p.host && ("/tags/" in u || "/@" in u))
            }
}

// Compiled once, not on every call.
private val titleTag = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val imgSrc = Regex("""<img[^>]+src=["']([^"']+)""")
private val zoneOffset = Regex("""([+-])(\d{2}):?(\d{2})""")
