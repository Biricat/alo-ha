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
            Network.Bluesky -> Sources.authed(a) { t -> bluesky(h, t) }
            Network.Misskey -> Sources.authed(a) { t -> misskey(h, t) }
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

    /** Every page of a Bluesky list call ([key] holds the items; cursor paging). */
    private fun bskyPages(url: String, key: String, t: String): List<JsonElement> {
        val out = mutableListOf<JsonElement>()
        var cursor: String? = null
        repeat(PAGES) {
            val page = get(url + (cursor?.let { "&cursor=${enc(it)}" } ?: ""), t)
            out += page[key].list
            cursor = page["cursor"].str ?: return out
        }
        return out
    }

    private fun bluesky(h: String, t: String): AccountBlocks {
        fun person(p: JsonElement?) = listOfNotNull(p["did"].str, p["handle"].str).map { it.lowercase() }
        val people = HashSet<String>()
        bskyPages("$h/xrpc/app.bsky.graph.getBlocks?limit=100", "blocks", t).forEach { people += person(it) }
        bskyPages("$h/xrpc/app.bsky.graph.getMutes?limit=100", "mutes", t).forEach { people += person(it) }
        // Moderation lists you subscribed to, to block or mute everyone on them.
        val lists = runCatching {
            bskyPages("$h/xrpc/app.bsky.graph.getListBlocks?limit=100", "lists", t) + bskyPages("$h/xrpc/app.bsky.graph.getListMutes?limit=100", "lists", t)
        }.getOrDefault(emptyList())
        lists.mapNotNull { it["uri"].str }.distinct().forEach { uri ->
            runCatching { bskyPages("$h/xrpc/app.bsky.graph.getList?list=${enc(uri)}&limit=100", "items", t) }.getOrDefault(emptyList())
                .forEach { people += person(it["subject"]) }
        }
        val words = runCatching {
            get("$h/xrpc/app.bsky.actor.getPreferences", t)["preferences"].list
                .filter { it["\$type"].str == "app.bsky.actor.defs#mutedWordsPref" }
                .flatMap { it["items"].list }
                .filter { !expired(it["expiresAt"].str) }
                .mapNotNull { w -> w["value"].str?.takeIf { it.isNotBlank() }?.let { listOf(AccountBlocks.word(it.removePrefix("#"), true)) } }
        }.getOrDefault(emptyList())
        return AccountBlocks(people = people, words = words)
    }

    private fun misskey(h: String, t: String): AccountBlocks {
        fun user(u: JsonElement?) = "${u["username"].str}@${u["host"].str ?: h.removePrefix("https://")}".lowercase()
        /** Every page of a Misskey list, newest first (untilId paging). */
        fun all(path: String, key: String): List<JsonElement> {
            val out = mutableListOf<JsonElement>()
            var until: String? = null
            repeat(PAGES) {
                val page = post("$h/api/$path", buildJsonObject { put("i", t); put("limit", 100); until?.let { put("untilId", it) } }).list
                page.mapNotNullTo(out) { it[key] }
                until = page.lastOrNull()?.get("id")?.str ?: return out
                if (page.size < 100) return out
            }
            return out
        }
        val people = (all("blocking/list", "blockee") + all("mute/list", "mutee")).mapTo(HashSet()) { user(it) }
        val me = post("$h/api/i", buildJsonObject { put("i", t) })
        // Each muted word is a list of words that must all appear, or a "/regex/flags" string. Hard mutes too.
        val words = (me["mutedWords"].list + me["hardMutedWords"].list).mapNotNull { w ->
            w.str?.let { s -> Regex("^/(.+)/([a-z]*)$").find(s)?.groupValues?.get(1)?.let { listOf(it) } }
                ?: w.list.mapNotNull { it.str?.takeIf { s -> s.isNotBlank() }?.let { s -> Regex.escape(s) } }.takeIf { it.isNotEmpty() }
        }
        val servers = me["mutedInstances"].list.mapNotNullTo(HashSet()) { it.str?.lowercase() }
        // Renote mutes: their own notes still show, what they renote doesn't.
        val reposters = runCatching { all("renote-mute/list", "mutee").mapTo(HashSet()) { user(it) } }.getOrDefault(emptySet())
        return AccountBlocks(people = people, servers = servers, words = words, reposters = reposters)
    }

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
