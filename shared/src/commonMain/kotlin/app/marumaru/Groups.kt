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
    fun hubzilla(q: String?, page: Int = 1): List<Showcase> {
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
    suspend fun hubzillaPublic(cursor: String?): Page = kotlinx.coroutines.coroutineScope {
        val page = cursor?.toIntOrNull() ?: 1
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
     * ActivityPub's manuallyApprovesFollowers, or a Hubzilla forum's channel role. Blocking; cached.
     */
    fun isLocked(s: Showcase): Boolean = s.locked || (s.kind == "group" && lockedCache.getOrPut(s.param) {
        runCatching { Ap.actor(s.param)["manuallyApprovesFollowers"].bool }.getOrDefault(false) ||
            (s.network == Network.Hubzilla && runCatching {
                call(Req(s.param).header("Accept", "application/x-zot+json"), null)["channel_role"].str.orEmpty().let { "restricted" in it || "private" in it }
            }.getOrDefault(false))
    })

    /** Accounts that can join [s], best first: one on the group's own server, then its network, then any that follows groups. */
    fun joiners(s: Showcase, accounts: List<Account>): List<Account> = accounts
        .filter { it.network in setOf(Network.Mastodon, Network.Friendica, Network.Misskey) || (it.network == Network.Lemmy && s.network == Network.Lemmy) ||
            (it.network == Network.Hubzilla && s.kind == "group") }
        .sortedWith(compareBy({ it.host != s.host }, { it.network != s.network }))

    private fun misskeyId(a: Account, s: Showcase): String {
        val id = if (s.kind == "group") post("https://${a.host}/api/ap/show", buildJsonObject { put("i", a.token); put("uri", s.param) })["object"]["id"].str
            else lemmyName(s).split('@').let { (user, host) -> post("https://${a.host}/api/users/show", buildJsonObject { put("i", a.token); put("username", user); put("host", host) })["id"].str }
        return id ?: error("${a.host} couldn't find ${s.title}.")
    }

    enum class Joined { No, Requested, Yes }

    /** Whether [a] is in [s]. */
    suspend fun joined(a: Account, s: Showcase): Joined = a.network.client?.groups?.joined(a, s) ?: when (a.network) {
        Network.Misskey -> post("https://${a.host}/api/users/relation", buildJsonObject { put("i", a.token); put("userId", misskeyId(a, s)) }).let {
            if (it["isFollowing"].bool) Joined.Yes else if (it["hasPendingFollowRequestFromYou"].bool) Joined.Requested else Joined.No
        }
        Network.Hubzilla -> if (Hubzilla.connection(a, s.param, s.name) != null) Joined.Yes else Joined.No
        else -> Joined.No
    }

    /** Which accounts can join [s], in words: "a Mastodon, Friendica, Misskey or Hubzilla account". */
    fun joinableFrom(s: Showcase): String = listOfNotNull("Mastodon", "Friendica", "Misskey", "Lemmy".takeIf { s.network == Network.Lemmy }, "Hubzilla".takeIf { s.kind == "group" })
        .let { it.dropLast(1).joinToString(", ") + " or " + it.last() }

    /** Joins (or leaves) [s] as [a]. Closed groups first have to accept you: then it's [Joined.Requested]. */
    suspend fun join(a: Account, s: Showcase, on: Boolean): Joined = a.network.client?.groups?.join(a, s, on) ?: when (a.network) {
        Network.Misskey -> {
            post("https://${a.host}/api/following/${if (on) "create" else "delete"}", buildJsonObject { put("i", a.token); put("userId", misskeyId(a, s)) })
            if (on) Joined.Yes else Joined.No
        }
        Network.Hubzilla -> {
            val have = Hubzilla.connection(a, s.param, s.name)
            if (on && have == null) Hubzilla.connect(a, s.name.ifBlank { s.param })
            if (!on && have != null) Hubzilla.disconnect(a, have)
            // A private forum's admins still have to accept you; Hubzilla's API doesn't say when they have.
            if (!on) Joined.No else if (have == null && isLocked(s)) Joined.Requested else Joined.Yes
        }
        else -> error("Join ${s.title} from a ${joinableFrom(s)} account.")
    }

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
