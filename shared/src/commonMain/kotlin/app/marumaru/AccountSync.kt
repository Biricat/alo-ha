package app.marumaru

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

/**
 * Reads what an account has blocked and muted on its own network (in its own app, or here), so MaruMaru hides those
 * people, servers and words everywhere, not just in the timelines that server filters itself.
 */
object AccountSync {
    // shortcut: at most this many pages per list (thousands of entries); enough for nearly everyone, raise if not.
    const val PAGES = 25

    /** Null when the network keeps no such lists (Hubzilla, private networks). Throws when the server can't be reached. */
    suspend fun fetch(a: Account): AccountBlocks? {
        a.network.client?.moderation?.let { return it.synced(a) }
        val h = "https://${a.host}"
        return when (a.network) {
            else -> null
        }
    }

    fun address(acct: String?, host: String) = acct.orEmpty().removePrefix("@").lowercase().let { if ('@' in it) it else "$it@$host" }

    /** Every page of a Mastodon-style list (Link header paging). */
    private fun pages(first: String, t: String): List<JsonElement> {
        val out = mutableListOf<JsonElement>()
        var url: String? = first
        repeat(PAGES) {
            val u = url ?: return out
            val (page, next) = getPaged(u, t)
            out += page.list
            url = next
        }
        return out
    }

    private fun expired(at: String?) = at != null && runCatching { Instant.parse(at) < kotlin.time.Clock.System.now() }.getOrDefault(false)


}
