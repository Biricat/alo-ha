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
            Network.PeerTube -> Sources.authed(a) { t -> peertube(h, t) }
            Network.Nostr -> nostr(a.token)
            Network.Loops -> Sources.authed(a) { t -> AccountBlocks(people = Loops.blocked(a.copy(token = t)).mapTo(HashSet()) { it.handle.removePrefix("@").lowercase() }) }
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

    /**
     * Nostr's public mute list (NIP-51, kind 10000): people, hashtags and words. Entries kept private (encrypted in
     * the list's content) aren't read. shortcut: public entries only; decrypt the content with the key when one is added.
     */
    private fun nostr(pubkey: String): AccountBlocks {
        val list = kotlinx.coroutines.runBlocking { nostrQuery("""{"kinds":[10000],"authors":["$pubkey"],"limit":1}""") }
            .maxByOrNull { it["created_at"].str?.toLongOrNull() ?: 0 } ?: return AccountBlocks()
        val tags = list["tags"].list
        fun values(kind: String) = tags.filter { it[0].str == kind }.mapNotNull { it[1].str?.takeIf { v -> v.isNotBlank() } }
        return AccountBlocks(
            people = values("p").mapTo(HashSet()) { it.lowercase() },
            words = values("t").map { listOf(AccountBlocks.word("#$it", false)) } + values("word").map { listOf(AccountBlocks.word(it, true)) },
        )
    }

    private fun peertube(h: String, t: String): AccountBlocks {
        fun all(path: String): List<JsonElement> {
            val out = mutableListOf<JsonElement>()
            repeat(PAGES) { i ->
                val page = get("$h/api/v1/users/me/blocklist/$path?count=100&start=${i * 100}", t)["data"].list
                out += page
                if (page.size < 100) return out
            }
            return out
        }
        val people = all("accounts").mapTo(HashSet()) { "${it["blockedAccount"]["name"].str}@${it["blockedAccount"]["host"].str}".lowercase() }
        val servers = all("servers").mapNotNullTo(HashSet()) { it["blockedServer"]["host"].str?.lowercase() }
        return AccountBlocks(people = people, servers = servers)
    }
}
