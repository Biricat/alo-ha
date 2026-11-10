package app.marumaru

import kotlinx.coroutines.async
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One ingredient of a custom feed. */
@Serializable
data class CustomSource(val kind: Kind, val value: String) {
    enum class Kind(val label: String, val hint: String) {
        Person("Person", "@user@server, a Bluesky handle, or an npub"),
        Tag("Hashtag", "#photography"),
        Server("Server", "mastodon.art"),
        Keyword("Keyword", "solar eclipse"),
        Community("Community", "technology@lemmy.world"),
    }

    val title get() = when (kind) {
        Kind.Tag -> "#" + value.removePrefix("#")
        Kind.Person -> "@" + value.removePrefix("@")
        Kind.Community -> "c/" + value.removePrefix("c/").removePrefix("!")
        else -> value
    }
}

/** A feed you build from people, hashtags, servers and keywords on any network. */
@Serializable
data class CustomFeed(val id: String, val name: String, val sources: List<CustomSource>) {
    /** How it rides along as a Home tab. */
    fun asSource() = FeedSource(CUSTOM, Network.Mastodon, "custom", id, name, "${sources.size} sources")

    companion object { const val CUSTOM = "custom" }
}

/** Loads custom feed sources from whichever networks they live on. Suspend/blocking; run on Dispatchers.IO. */
object CustomFeeds {

    /** What software a server runs, from its NodeInfo. */
    fun software(host: String): Network {
        val links = get("https://$host/.well-known/nodeinfo")["links"].list
        // Servers can list other links too (PeerTube adds its ActivityPub actor); take the newest NodeInfo schema.
        val href = links.filter { it["rel"].str.orEmpty().contains("nodeinfo.diaspora.software/ns/schema") }.maxByOrNull { it["rel"].str.orEmpty() }?.get("href").str
        val info = get(href ?: error("$host doesn't say what it runs."))
        val name = info["software"]["name"].str.orEmpty().lowercase()
        return when {
            name in setOf("misskey", "sharkey", "firefish", "iceshrimp", "cherrypick", "foundkey", "calckey") -> Network.Misskey
            name == "lemmy" -> Network.Lemmy
            name == "peertube" -> Network.PeerTube
            name == "pixelfed" -> Network.Pixelfed
            name in setOf("mastodon", "gotosocial", "akkoma", "pleroma", "hometown", "glitch-soc", "friendica", "snac") -> Network.Mastodon
            else -> error("$host runs ${name.ifBlank { "something" }} MaruMaru can't read yet.")
        }
    }

    /** "@user@server" on any software, a Bluesky handle, or a Nostr npub/key: who it is. Blocking. */
    fun resolvePerson(value: String, accounts: List<Account>): ProfileRef {
        val v = value.trim().removePrefix("@")
        return when {
            v.startsWith("npub") || (v.length == 64 && v.all { it.isLetterOrDigit() }) -> Links.profile(Network.Nostr, "relays", v, accounts)
            '@' !in v -> Links.profile(Network.Bluesky, "bsky.app", v, accounts) // a Bluesky handle is a domain
            else -> {
                val host = v.substringAfter('@')
                Links.profile(if (host in threadsDomains) null else runCatching { software(host) }.getOrNull(), host, v, accounts)
            }
        }
    }

    /** One paged job per source, labelled for errors. */
    fun jobs(feed: CustomFeed, accounts: List<Account>, renewed: Renewed): List<Job> = feed.sources.map { s ->
        job(s.title) { cursor -> load(s, accounts, renewed, cursor) }
    }

    private fun joinCursors(m: Map<String, String>) = m.entries.joinToString("\n") { "${it.key}\t${it.value}" }.ifEmpty { null }

    /** The next page from every source in [cursor] at once; sources that run out drop out. */
    private suspend fun morePages(cursor: String, load: suspend (key: String, cursor: String) -> Page): Page = kotlinx.coroutines.coroutineScope {
        val pages = cursor.lines().mapNotNull { l -> l.split('\t', limit = 2).takeIf { it.size == 2 } }.map { (key, c) ->
            async(kotlinx.coroutines.Dispatchers.IO) { key to runCatching { load(key, c) }.getOrNull()?.takeIf { it.next != c } }
        }.let { kotlinx.coroutines.awaitAll(*it.toTypedArray()) }
        Page(pages.flatMap { it.second?.posts.orEmpty() }.sortedByDescending { it.createdAt }, joinCursors(pages.mapNotNull { (k, p) -> p?.next?.let { k to it } }.toMap()))
    }

    private suspend fun load(s: CustomSource, accounts: List<Account>, renewed: Renewed, cursor: String?): Page = when (s.kind) {
        // Tags and keywords come from several sources at once; the cursor carries each one's own.
        CustomSource.Kind.Tag -> if (cursor == null) {
            val next = java.util.concurrent.ConcurrentHashMap<String, String>()
            val posts = Links.tag(s.value, accounts, renewed) { key, page -> page.next?.let { next[key] = it } }.first
            Page(posts, joinCursors(next))
        } else morePages(cursor) { key, c -> Links.tagPage(key, s.value, accounts, renewed, c) }
        CustomSource.Kind.Keyword -> if (cursor == null) {
            val r = Social.search(s.value, accounts, renewed)
            Page(r.posts, joinCursors(r.next.mapKeys { it.key.name }))
        } else morePages(cursor) { key, c -> val n = Network.valueOf(key); Social.searchPosts(n, accounts.firstOrNull { it.network == n }, s.value, renewed, c) }
        CustomSource.Kind.Person -> {
            val ref = resolvePerson(s.value, accounts)
            val a = accounts.firstOrNull { it.network == ref.network && it.host == ref.host } ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }
            Social.profilePosts(ref, a, renewed, cursor)
        }
        CustomSource.Kind.Community -> {
            val name = s.value.removePrefix("c/").removePrefix("!")
            val a = accounts.firstOrNull { it.network == Network.Lemmy }
            Paged.lemmy(a?.host ?: name.substringAfter('@'), "community_name=${enc(name)}&sort=New", a?.token, a?.key, cursor)
        }
        CustomSource.Kind.Server -> {
            val host = cleanHost(s.value)
            when (val n = software(host)) {
                Network.Mastodon, Network.Pixelfed -> Paged.mastodon(n, host, "/api/v1/timelines/public?local=true&limit=30", null, null, cursor)
                Network.Misskey -> Paged.misskey(host, "notes/local-timeline", buildJsonObject { put("limit", 30) }, null, cursor)
                Network.Lemmy -> Paged.lemmy(host, "type_=Local&sort=New", null, null, cursor)
                Network.PeerTube -> Paged.peertube(host, "videos?isLocal=true&sort=-publishedAt", null, null, cursor)
                else -> Page(emptyList(), null)
            }
        }
    }
}
