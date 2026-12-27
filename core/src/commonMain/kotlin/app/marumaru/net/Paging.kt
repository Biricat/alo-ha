package app.marumaru.net

import kotlinx.coroutines.IO
import app.marumaru.platform.nowMillis
import app.marumaru.platform.parseHttpDate
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.networks.bluesky.blueskyPost
import app.marumaru.networks.lemmy.lemmyPost
import app.marumaru.networks.mastodon.mastodonPost
import app.marumaru.networks.misskey.misskeyPost
import app.marumaru.networks.nostr.nostrFeed
import app.marumaru.networks.peertube.peertubePost
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

fun hostRetryDelay(error: Throwable): Long {
    val retry = (error as? HttpError)?.retryAfter?.trim() ?: return 0L
    return retry.toLongOrNull()?.coerceIn(0L, 86_400L)?.times(1000)
        ?: parseHttpDate(retry)?.let { (it.toEpochMilliseconds() - nowMillis()).coerceAtLeast(0L) } ?: 0L
}

/** Input is the bare authority of an HTTPS request. Never key a reading by a URL or credentials. */
fun normalizedServer(host: String): String {
    val value = host.trim().lowercase()
    if (value.any { it.isWhitespace() || it.isISOControl() || it in "/\\@?#" }) return ""
    // Colons inside an IPv6 literal are part of its address.
    val hasPort = value.lastIndexOf(':') > value.lastIndexOf(']')
    val name = (if (hasPort) value.substringBeforeLast(':') else value).trimEnd('.')
    if (name.isEmpty()) return ""
    if (name.startsWith('[')) {
        if (!name.endsWith(']') || ':' !in name) return ""
    } else if (name.any { it in ":[]" }) return ""
    if (!hasPort) return name
    val digits = value.substringAfterLast(':')
    if (digits.any { it !in '0'..'9' }) return ""
    val port = digits.toIntOrNull()?.takeIf { it in 1..65535 } ?: return ""
    return if (port == 443) name else "$name:$port"
}

/** One page of a feed and the cursor for the next, or null when the source has nothing older. */
data class Page(
    val posts: List<Post>, val next: String?,
    /** Raw timeline ID for a later check. A boost and its original post have different IDs. */
    val newest: String? = null,
    /** Partial aggregate response. Keep the server's delay without retaining any errors or headers. */
    val retryAfterMs: Long = 0L,
)

/** A cursor belongs to a particular timeline. Neither the display label nor the serving host
 * alone identifies it. Multi-host sources have no single latency to attribute. */
class Job(
    val key: String, val load: suspend (String?) -> Page, val label: String,
    val host: String?, val operation: String,
    val newer: (suspend (String) -> Page)? = null,
) {
    operator fun component1() = key
    operator fun component2() = load
}

fun job(
    label: String, host: String? = null, operation: String = "feed", key: String = label,
    newer: (suspend (String) -> Page)? = null,
    load: suspend (String?) -> Page,
): Job = Job(key, load, label, host, operation, newer)

/** Each network pages differently; these hide that behind a string cursor. Blocking; run on Dispatchers.IO. */
object Paged {
    private fun join(url: String, param: String?) = if (param == null) url else url + (if ('?' in url) "&" else "?") + param

    /** Mastodon API timelines: older pages via max_id = the last status id. */
    fun mastodon(
        n: Network, host: String, path: String, token: String?, via: String?, cursor: String?, since: String? = null, reader: kotlinx.coroutines.Job? = null,
    ): Page {
        val list = get(join("https://$host$path", timelineParameter(cursor, since)), token, reader = reader).list
        return Page(list.map { mastodonPost(n, host, it, via) }, list.lastOrNull()?.get("id").str,
            newest = if (cursor == null) list.firstOrNull()?.get("id").str else null)
    }

    internal fun timelineParameter(cursor: String?, since: String?): String? {
        require(cursor == null || since == null)
        return cursor?.let { "max_id=${enc(it)}" } ?: since?.let { "since_id=${enc(it)}" }
    }

    /** Mastodon trends page by offset instead. */
    fun mastodonOffset(n: Network, host: String, path: String, token: String?, via: String?, cursor: String?): Page {
        val offset = cursor?.toIntOrNull() ?: 0
        val list = get(join("https://$host$path", "offset=$offset"), token).list
        return Page(list.map { mastodonPost(n, host, it, via) }, if (list.isEmpty()) null else (offset + list.size).toString())
    }

    /** Misskey: older notes via untilId = the last note id. */
    fun misskey(
        host: String, endpoint: String, body: JsonObject, via: String?, cursor: String?, since: String? = null, reader: kotlinx.coroutines.Job? = null,
    ): Page {
        val list = post("https://$host/api/$endpoint", timelineBody(body, cursor, since), reader = reader).list
        return Page(list.map { misskeyPost(it, host, via) }, list.lastOrNull()?.get("id").str,
            newest = if (cursor == null) list.firstOrNull()?.get("id").str else null)
    }

    internal fun timelineBody(body: JsonObject, cursor: String?, since: String?): JsonObject {
        require(cursor == null || since == null)
        val id = cursor ?: since ?: return body
        val key = if (cursor == null) "sinceId" else "untilId"
        return JsonObject(body + (key to JsonPrimitive(id)))
    }

    /** Lemmy: numbered pages, starting at 1. */
    fun lemmy(host: String, query: String, token: String?, via: String?, cursor: String?, reader: kotlinx.coroutines.Job? = null): Page {
        val page = cursor?.toIntOrNull() ?: 1
        val list = get("https://$host/api/v3/post/list?$query&limit=25&page=$page", token, reader = reader)["posts"].list
        return Page(list.map { lemmyPost(it, host, via) }, if (list.isEmpty()) null else (page + 1).toString())
    }

    /** PeerTube: offset via start. */
    fun peertube(host: String, path: String, token: String?, via: String?, cursor: String?, reader: kotlinx.coroutines.Job? = null): Page {
        val start = cursor?.toIntOrNull() ?: 0
        val list = get(join("https://$host/api/v1/$path", "start=$start&count=20"), token, reader = reader)["data"].list
        return Page(list.map { peertubePost(host, it, via) }, if (list.isEmpty()) null else (start + list.size).toString())
    }

    /** Bluesky: the server hands back an opaque cursor. */
    fun bluesky(base: String, path: String, token: String?, via: String?, cursor: String?, reader: kotlinx.coroutines.Job? = null, keep: (kotlinx.serialization.json.JsonElement) -> Boolean = { true }): Page {
        val r = get(join("$base/xrpc/$path", cursor?.let { "cursor=${enc(it)}" }), token, reader = reader)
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

/** What Pixelfed shows people who aren't signed in: its own API refuses them, its discover pages don't. */
object Pixelfed {
    fun tagPage(host: String, tag: String, cursor: String?): Page {
        val page = cursor?.toIntOrNull() ?: 1
        val list = get("https://$host/api/pixelfed/v2/discover/tag?${query("hashtag" to tag, "page" to "$page")}")["tags"].list.mapNotNull { it["status"] }
        return Page(list.map { mastodonPost(Network.Pixelfed, host, it, null) }, if (list.isEmpty()) null else (page + 1).toString())
    }

    /** The server's popular posts today: the closest a signed-out app gets to its timeline. */
    fun trending(host: String): Page =
        Page(get("https://$host/api/pixelfed/v2/discover/posts/trending?range=daily").list.map { mastodonPost(Network.Pixelfed, host, it, null) }, null)
}
