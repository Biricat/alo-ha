package app.marumaru

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * Reads what an account has blocked and muted on its own network (in its own app, or here), so MaruMaru hides those
 * people, servers and words everywhere, not just in the timelines that server filters itself.
 */
object AccountSync {
    // shortcut: at most this many pages per list (thousands of entries); enough for nearly everyone, raise if not.
    private const val PAGES = 25

    /** Null when the network keeps no such lists (Nostr, Hubzilla). Throws when the server can't be reached. */
    fun fetch(a: Account, renewed: Renewed): AccountBlocks? {
        val h = "https://${a.host}"
        return when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> Sources.authed(a, renewed) { t -> mastodon(h, a.host, t) }
            Network.Bluesky -> Sources.authed(a, renewed) { t -> bluesky(h, t) }
            Network.Misskey -> Sources.authed(a, renewed) { t -> misskey(h, t) }
            Network.Lemmy -> Sources.authed(a, renewed) { t -> lemmy(h, t) }
            Network.PeerTube -> Sources.authed(a, renewed) { t -> peertube(h, t) }
            Network.Loops -> Sources.authed(a, renewed) { t -> AccountBlocks(people = Loops.blocked(a.copy(token = t)).mapTo(HashSet()) { it.handle.removePrefix("@").lowercase() }) }
            else -> null
        }
    }

    private fun address(acct: String?, host: String) = acct.orEmpty().removePrefix("@").lowercase().let { if ('@' in it) it else "$it@$host" }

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

    private fun expired(at: String?) = at != null && runCatching { Instant.parse(at).isBefore(Instant.now()) }.getOrDefault(false)

    private fun mastodon(h: String, host: String, t: String): AccountBlocks {
        val people = (pages("$h/api/v1/blocks?limit=80", t) + pages("$h/api/v1/mutes?limit=80", t)).mapTo(HashSet()) { address(it["acct"].str, host) }
        val servers = runCatching { pages("$h/api/v1/domain_blocks?limit=200", t).mapNotNullTo(HashSet()) { it.str?.lowercase() } }.getOrDefault(emptySet())
        // Keyword filters: v2 on Mastodon 4+, v1 elsewhere (Pixelfed, Friendica, older servers). Warn-only ones too,
        // since a filtered post here would otherwise show with no warning at all.
        val words = runCatching {
            get("$h/api/v2/filters", t).list.filter { !expired(it["expires_at"].str) }.flatMap { f ->
                f["keywords"].list.mapNotNull { k -> k["keyword"].str?.takeIf { it.isNotBlank() }?.let { listOf(AccountBlocks.word(it, k["whole_word"].bool)) } }
            }
        }.recoverCatching {
            get("$h/api/v1/filters", t).list.filter { !expired(it["expires_at"].str) }.mapNotNull { f ->
                f["phrase"].str?.takeIf { it.isNotBlank() }?.let { listOf(AccountBlocks.word(it, f["whole_word"].bool)) }
            }
        }.getOrDefault(emptyList())
        return AccountBlocks(people = people, servers = servers, words = words)
    }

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
        // Each muted word is a list of words that must all appear, or a "/regex/flags" string.
        val words = me["mutedWords"].list.mapNotNull { w ->
            w.str?.let { s -> Regex("^/(.+)/([a-z]*)$").find(s)?.groupValues?.get(1)?.let { listOf(it) } }
                ?: w.list.mapNotNull { it.str?.takeIf { s -> s.isNotBlank() }?.let { s -> Regex.escape(s) } }.takeIf { it.isNotEmpty() }
        }
        val servers = me["mutedInstances"].list.mapNotNullTo(HashSet()) { it.str?.lowercase() }
        return AccountBlocks(people = people, servers = servers, words = words)
    }

    private fun lemmy(h: String, t: String): AccountBlocks {
        val me = get("$h/api/v3/site", t)["my_user"]
        val people = me["person_blocks"].list.mapTo(HashSet()) { b ->
            val p = b["target"] ?: b["person"]
            "${p["name"].str}@${cleanHost(p["actor_id"].str.orEmpty())}".lowercase()
        }
        val communities = me["community_blocks"].list.mapTo(HashSet()) { b ->
            val c = b["community"]
            "c/${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}".lowercase()
        }
        val servers = me["instance_blocks"].list.mapNotNullTo(HashSet()) { it["instance"]["domain"].str?.lowercase() }
        return AccountBlocks(people = people, servers = servers, communities = communities)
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
