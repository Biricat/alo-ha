package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One page of a feed and the cursor for the next, or null when the source has nothing older. */
data class Page(val posts: List<Post>, val next: String?)

/** A labelled source that loads a page given the previous page's cursor (null for the first page). */
typealias Job = Pair<String, suspend (String?) -> Page>

fun job(label: String, load: suspend (String?) -> Page): Job = label to load

/** A cursor starting with this pages a server's whole-fediverse timeline after its trending posts ran out. */
const val TIMELINE = "tl:"

/** A timeline page whose cursor keeps the [TIMELINE] prefix; a server that won't share its timeline just ends the feed. */
suspend fun continuing(first: Boolean = false, load: suspend () -> Page): Page =
    // After trends it just ends the list; as the first page, the reason (sign-in needed, say) is passed on.
    runCatching { load() }.getOrElse { if (it is kotlinx.coroutines.CancellationException || first) throw it else Page(emptyList(), null) }
        .let { p -> p.copy(next = p.next?.let { TIMELINE + it }) }

/** Each network pages differently; these hide that behind a string cursor. Blocking; run on Dispatchers.IO. */
object Paged {
    fun join(url: String, param: String?) = if (param == null) url else url + (if ('?' in url) "&" else "?") + param

    /** Misskey: older notes via untilId = the last note id. */
    fun misskey(host: String, endpoint: String, body: JsonObject, via: String?, cursor: String?): Page {
        val withCursor = if (cursor == null) body else JsonObject(body + ("untilId" to JsonPrimitive(cursor)))
        val list = post("https://$host/api/$endpoint", withCursor).list
        return Page(list.map { misskeyPost(it, host, via) }, list.lastOrNull()?.get("id").str)
    }

    /** PeerTube: offset via start. */
    fun peertube(host: String, path: String, token: String?, via: String?, cursor: String?): Page {
        val start = cursor?.toIntOrNull() ?: 0
        val list = get(join("https://$host/api/v1/$path", "start=$start&count=20"), token)["data"].list
        return Page(list.map { peertubePost(host, it, via) }, if (list.isEmpty()) null else (start + list.size).toString())
    }

    /** Bluesky: the server hands back an opaque cursor. */
    fun bluesky(base: String, path: String, token: String?, via: String?, cursor: String?, keep: (kotlinx.serialization.json.JsonElement) -> Boolean = { true }): Page {
        val r = get(join("$base/xrpc/$path", cursor?.let { "cursor=${enc(it)}" }), token)
        val feed = r["feed"].list
        return Page(feed.filter(keep).map { blueskyPost(it, via) }, r["cursor"].str?.takeIf { feed.isNotEmpty() })
    }

    /** Nostr: older notes via until = just before the oldest note seen. */
    suspend fun nostr(filter: String, via: String?, skipBots: Boolean, cursor: String?): Page {
        val f = if (cursor == null) filter else filter.trimEnd().dropLast(1) + ""","until":$cursor}"""
        val posts = nostrFeed(f, via, skipBots)
        return Page(posts, posts.minOfOrNull { it.createdAt.epochSeconds }?.let { (it - 1).toString() })
    }
}
