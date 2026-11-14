package app.marumaru

/**
 * FediBuzz (fedi.buzz) follows public posts from across the whole fediverse, not one server: what's trending
 * everywhere right now, and every server's posts for a hashtag (a Mastodon-compatible tag timeline).
 */
object FediBuzz {
    /** Hashtags trending across the fediverse, most surging first, in [lang] when FediBuzz has that language. */
    suspend fun trendingTags(lang: String): List<String> {
        val page = runCatching { fetchHtml("https://fedi.buzz/in/$lang") }.getOrNull() ?: fetchHtml("https://fedi.buzz/")
        return heading3.findAll(page).map { html(it.groupValues[1]).replace(" ", "") }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.toList()
    }

    private suspend fun fetchHtml(url: String): String = fetchText(Req(url))

    private val mastodonUrl = Regex("""^https://([^/]+)/@[^/]+/(\d+)$""")

    /** Recent public posts with #[tag] from every server FediBuzz sees. */
    suspend fun tagPosts(tag: String, via: String? = null): List<Post> = tagPage(tag, via, null).posts

    /** A page of [tagPosts]: [cursor] null for the newest, then each page's [Page.next] (FediBuzz's own ids). */
    suspend fun tagPage(tag: String, via: String?, cursor: String?): Page {
        val raw = get("https://fedi.buzz/api/v1/timelines/tag/${enc(tag.removePrefix("#"))}?limit=40" + (cursor?.let { "&max_id=${enc(it)}" } ?: "")).list
        return Page(raw.map { s -> fromBuzz(s, via) }, raw.lastOrNull()?.get("id").str)
    }

    private fun fromBuzz(s: kotlinx.serialization.json.JsonElement, via: String?): Post = s.let { s ->
            // Point each post at its own server (and its id there) so threads and actions work; others stay on FediBuzz.
            val m = mastodonUrl.find(s["url"].str.orEmpty())
            if (m != null) {
                val own = kotlinx.serialization.json.JsonObject((s as kotlinx.serialization.json.JsonObject) + ("id" to kotlinx.serialization.json.JsonPrimitive(m.groupValues[2])))
                mastodonPost(Network.Mastodon, m.groupValues[1], own, via)
            } else mastodonPost(Network.Mastodon, "fedi.buzz", s, via)
        }
}

// Compiled once, not on every call.
private val heading3 = Regex("""<h3>([^<]+)</h3>""")
