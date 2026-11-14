package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.coroutines.async
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Groups across the fediverse: Lemmy communities, Friendica groups and Hubzilla forums. Finding them, joining them
 * from your accounts, reading them, and moderating the ones you run. Blocking; run on Dispatchers.IO.
 */
object Groups {
    /** Pinned groups belong to no account: anyone can read a group, so its Home tab works signed out too. */
    const val GROUP = "group"

    /** Hubzilla directory servers, asked in turn. */
    private val hubDirectories = listOf("hub.netzgemeinde.eu", "hub.hubzilla.de")

    /** Hubzilla's public forums whose name or keywords match [q]; with [q] null, the forums the directory lists first. */
    suspend fun hubzilla(q: String?, page: Int = 1): List<Showcase> {
        val filters = if (q == null) listOf("") else listOf("name=${enc(q)}&", "keywords=${enc(q)}&")
        var failed: Throwable? = null
        for (h in hubDirectories) {
            val found = runCatching { filters.flatMap { f -> get("https://$h/dirsearch?${f}pubforums=1&n=30&p=$page")["results"].list } }.onFailure { failed = it }.getOrNull() ?: continue
            return found.filter { it["public_forum"].int == 1 && it["censored"].int != 1 }.mapNotNull { r ->
                val url = r["url"].str ?: return@mapNotNull null
                val addr = r["address"].str.orEmpty()
                Showcase(Network.Hubzilla, "group", url, Ap.host(url), r["name"].str ?: addr,
                    listOf("@$addr", r["description"].str.orEmpty().take(80)).filter { it.isNotBlank() }.joinToString(" · "), r["photo_l"].str ?: r["photo"].str, addr)
            }.distinctBy { it.param }
        }
        // Every directory failed: say why rather than "no forums".
        throw failed ?: return emptyList()
    }

    /** Public posts on Hubzilla, which has no public timeline: the newest from its busiest public forums. */
    suspend fun hubzillaPublic(cursor: String?): Page {
        val page = cursor?.toIntOrNull() ?: 1
        hubzillaSeen[page]?.takeIf { nowMillis() - it.first < AppConfig.TRENDING_CACHE_MS }?.let { return it.second }
        // All, For you, custom feeds and Discover ask for the same pages: one crawl between them.
        // Only a page that brought posts is kept: offline, or with every forum failing, the next ask tries again.
        return hubzillaAsked.run(page) { hubzillaCrawl(page).also { if (it.posts.isNotEmpty()) hubzillaSeen[page] = nowMillis() to it } }
    }

    private val hubzillaSeen = SafeMap<Int, Pair<Long, Page>>()
    private val hubzillaAsked = InFlight<Int, Page>()

    private suspend fun hubzillaCrawl(page: Int): Page = kotlinx.coroutines.coroutineScope {
        val forums = hubzilla(null, page).take(12)
        val posts: List<Post> = forums.map { f ->
            async(kotlinx.coroutines.Dispatchers.IO) { kotlinx.coroutines.withTimeoutOrNull(8_000) { runCatching { Ap.hubzillaForum(f.param, null).posts.take(8) }.getOrNull() }.orEmpty() }
        }.flatMap { it.await() }
        Page(posts.sortedByDescending { it.createdAt }, (page + 1).toString().takeIf { forums.isNotEmpty() })
    }

    /** A pinned group tab as something to read. Lemmy communities are read from your Lemmy server, or their own. */
    fun showcase(f: FeedSource, accounts: List<Account>): Showcase {
        val host = if (f.kind == "group") Ap.host(f.param)
            else accounts.firstOrNull { it.network == Network.Lemmy }?.host ?: f.param.substringAfter('@')
        return Showcase(f.network, f.kind, f.param, host, f.title, f.subtitle, null, f.param.takeIf { f.kind != "group" }.orEmpty())
    }

    /** [s] as a Home tab that needs no account. */
    fun source(s: Showcase): FeedSource = FeedSource(GROUP, s.network, s.kind, if (s.kind == "group") s.param else lemmyName(s), s.title, s.subtitle)

    /** A Lemmy community's name@server, however the showcase holds it. */
    fun lemmyName(s: Showcase) = s.name.ifBlank { s.param }.removePrefix("c/").removePrefix("!")

    // ---------- joining ----------

    private val lockedCache = SafeMap<String, Boolean>()

    /** Known without asking: whether [s] is private, if it was looked up already. */
    fun lockedKnown(s: Showcase): Boolean = s.locked || lockedCache[s.param] == true

    /**
     * Whether [s] is private (its admins approve who joins). Directories don't say; the group's own profile does:
     * ActivityPub's manuallyApprovesFollowers, or a Hubzilla forum's channel role. Cached.
     */
    suspend fun isLocked(s: Showcase): Boolean = s.locked || (s.kind == "group" && (lockedCache[s.param] ?: (
        runCatching { Ap.actor(s.param)["manuallyApprovesFollowers"].bool }.getOrDefault(false) ||
            (s.network == Network.Hubzilla && runCatching {
                call(Req(s.param).header("Accept", "application/x-zot+json"), null)["channel_role"].str.orEmpty().let { "restricted" in it || "private" in it }
            }.getOrDefault(false))
        ).also { lockedCache[s.param] = it }))

    /** Accounts that can join [s], best first: one on the group's own server, then its network, then any that follows groups. */
    fun joiners(s: Showcase, accounts: List<Account>): List<Account> = accounts
        .filter { it.network in setOf(Network.Mastodon, Network.Friendica, Network.Misskey) || (it.network == Network.Lemmy && s.network == Network.Lemmy) ||
            (it.network == Network.Hubzilla && s.kind == "group") }
        .sortedWith(compareBy({ it.host != s.host }, { it.network != s.network }))

    enum class Joined { No, Requested, Yes }

    /** Whether [a] is in [s]. */
    suspend fun joined(a: Account, s: Showcase): Joined = a.network.client.groups?.joined(a, s) ?: Joined.No

    /** Which accounts can join [s], in words: "a Mastodon, Friendica, Misskey or Hubzilla account". */
    fun joinableFrom(s: Showcase): String = listOfNotNull("Mastodon", "Friendica", "Misskey", "Lemmy".takeIf { s.network == Network.Lemmy }, "Hubzilla".takeIf { s.kind == "group" })
        .let { it.dropLast(1).joinToString(", ") + " or " + it.last() }

    /** Joins (or leaves) [s] as [a]. Closed groups first have to accept you: then it's [Joined.Requested]. */
    suspend fun join(a: Account, s: Showcase, on: Boolean): Joined = (a.network.client.groups ?: error("Join ${s.title} from a ${joinableFrom(s)} account.")).join(a, s, on)

    /** How to post in [s]: Lemmy takes a community; Friendica groups and Hubzilla forums share posts that mention them. */
    fun mention(s: Showcase) = if (s.kind == "group") "@${s.name} " else ""

    // ---------- running a group ----------

    /** A Lemmy community [account] moderates. [name] is name@server. */
    data class Moderated(val account: String, val id: Int, val name: String)

    /** Someone reported [post] (or one of its comments, then [comment] is its text). */
    data class Report(val id: Int, val isComment: Boolean, val reason: String, val by: String, val post: Post, val comment: String?)

    data class Settings(val title: String, val description: String, val nsfw: Boolean, val modsOnly: Boolean)

    /** A community's settings, its moderators (as name@server) and who is banned from it. */
    data class Community(val settings: Settings, val moderators: List<String>, val banned: List<String>)

    // ---------- Friendica groups you run ----------

    /** Your account that is the group [s] itself (a Friendica group is an account you sign in to). */
    fun ownAccount(s: Showcase, accounts: List<Account>) = accounts.firstOrNull { it.handle.removePrefix("@").equals(s.name, ignoreCase = true) && s.kind == "group" }
}
