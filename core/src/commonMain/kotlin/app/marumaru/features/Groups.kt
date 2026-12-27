package app.marumaru.features

import kotlinx.coroutines.IO
import app.marumaru.net.toRequestBody
import app.marumaru.net.toMediaType
import app.marumaru.net.execute
import app.marumaru.net.Request
import app.marumaru.platform.ConcurrentHashMap
import app.marumaru.platform.htmlToText
import app.marumaru.model.Showcase
import app.marumaru.config.AppConfig
import app.marumaru.model.Account
import app.marumaru.model.FeedSource
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.cleanHost
import app.marumaru.net.Page
import app.marumaru.net.Pixelfed
import app.marumaru.net.bool
import app.marumaru.net.call
import app.marumaru.net.delete
import app.marumaru.net.enc
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.postForm
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.networks.activitypub.Ap
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.lemmy.lemmyComment
import app.marumaru.networks.lemmy.lemmyPost
import app.marumaru.networks.mastodon.mastodonPerson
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

    /** Friendica groups matching [q], from the Friendica directory (it covers every Friendica server that lists itself). */
    fun friendica(q: String): List<Showcase> =
        call(Request.Builder().url("https://dir.friendica.social/search/Group?${query("q" to q)}").header("Accept", "application/json"), null)["profiles"].list.mapNotNull { p ->
            val url = p["profile_url"].str ?: return@mapNotNull null
            val addr = p["addr"].str.orEmpty()
            val tags = p["tags"].str.orEmpty().split(' ').filter { it.isNotBlank() }.take(4).joinToString(" ") { "#$it" }
            Showcase(Network.Friendica, "group", url, Ap.host(url), p["name"].str?.ifBlank { null } ?: addr, listOf("@$addr", tags).filter { it.isNotBlank() }.joinToString(" · "), p["photo"].str, addr)
        }

    /** Friendica groups as the Friendica directory lists them (its group page, newest activity first). */
    fun friendicaListed(page: Int = 1): List<Showcase> {
        val html = execute(Request.Builder().url("https://dir.friendica.social/Group?page=$page").header("User-Agent", AppConfig.USER_AGENT).build()).use { it.body.string() }
        fun unescape(s: String) = s.replace("&#x3A;", ":").replace("&#x2F;", "/").replace("&amp;", "&").replace("&#x3F;", "?").replace("&#x3D;", "=").trim()
        return Regex("""<figure id="profile-\d+".*?</figure>""", RegexOption.DOT_MATCHES_ALL).findAll(html).mapNotNull { m ->
            val card = m.value
            val url = Regex("""href="([^"]*profile[^"]*)"""").find(card)?.groupValues?.get(1)?.let(::unescape) ?: return@mapNotNull null
            val name = Regex("""<h5 class="name">.*?<a href="[^"]*profile[^"]*">\s*(.*?)\s*</a>""", RegexOption.DOT_MATCHES_ALL).find(card)?.groupValues?.get(1)?.let(::unescape)
            val addr = Regex("""<p class="url">\s*<a[^>]*>\s*(.*?)\s*</a>""", RegexOption.DOT_MATCHES_ALL).find(card)?.groupValues?.get(1)?.let(::unescape).orEmpty()
            val photo = Regex("""<img class="mr-3 rounded" src="([^"]+)"""").find(card)?.groupValues?.get(1)?.let { "https://dir.friendica.social/$it" }
            Showcase(Network.Friendica, "group", url, Ap.host(url), htmlToText(name ?: addr, compact = false), "@$addr", photo, addr)
        }.toList()
    }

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
            async(kotlinx.coroutines.Dispatchers.IO) { kotlinx.coroutines.withTimeoutOrNull(AppConfig.FORUM_TIMEOUT_MS) { runCatching { Ap.hubzillaForum(f.param, null).posts.take(8) }.getOrNull() }.orEmpty() }
        }.flatMap { it.await() }
        Page(posts.sortedByDescending { it.createdAt }, (page + 1).toString().takeIf { forums.isNotEmpty() })
    }

    /** A pinned group tab as something to read. Lemmy communities are read from your Lemmy server, or their own. */
    fun showcase(f: FeedSource, accounts: List<Account>): Showcase {
        val host = if (f.kind == "group") Ap.host(f.param)
            else accounts.firstOrNull { it.network == Network.Lemmy }?.host ?: f.param.substringAfter('@')
        // Pinned actor groups store the actor URL in param and the address first in the subtitle.
        val name = if (f.kind != "group") f.param else f.subtitle.substringBefore(' ')
            .takeIf { it.startsWith('@') && '@' in it.drop(1) }?.drop(1).orEmpty()
        return Showcase(f.network, f.kind, f.param, host, f.title, f.subtitle, null, name)
    }

    /** [s] as a Home tab that needs no account. */
    fun source(s: Showcase): FeedSource {
        val address = mention(s).trimEnd()
        val subtitle = if (address.isEmpty() || s.subtitle.substringBefore(' ') == address) s.subtitle
            else listOf(address, s.subtitle).filter(String::isNotBlank).joinToString(" · ")
        return FeedSource(GROUP, s.network, s.kind, if (s.kind == "group") s.param else lemmyName(s), s.title, subtitle)
    }

    private fun lemmyName(s: Showcase) = s.name.ifBlank { s.param }.removePrefix("c/").removePrefix("!")

    // ---------- joining ----------

    private val lockedCache = ConcurrentHashMap<String, Boolean>()

    /** Known without asking: whether [s] is private, if it was looked up already. */
    fun lockedKnown(s: Showcase): Boolean = s.locked || lockedCache[s.param] == true

    /**
     * Whether [s] is private (its admins approve who joins). Directories don't say; the group's own profile does:
     * ActivityPub's manuallyApprovesFollowers, or a Hubzilla forum's channel role. Blocking; cached.
     */
    fun isLocked(s: Showcase): Boolean = s.locked || (s.kind == "group" && lockedCache.getOrPut(s.param) {
        runCatching { Ap.actor(s.param)["manuallyApprovesFollowers"].bool }.getOrDefault(false) ||
            (s.network == Network.Hubzilla && runCatching {
                call(Request.Builder().url(s.param).header("Accept", "application/x-zot+json"), null)["channel_role"].str.orEmpty().let { "restricted" in it || "private" in it }
            }.getOrDefault(false))
    })

    /** Accounts that can join [s], best first: one on the group's own server, then its network, then any that follows groups. */
    fun joiners(s: Showcase, accounts: List<Account>): List<Account> = accounts
        .filter { it.network in setOf(Network.Mastodon, Network.Friendica, Network.Misskey) || (it.network == Network.Lemmy && s.network == Network.Lemmy) ||
            (it.network == Network.Hubzilla && s.kind == "group") }
        .sortedWith(compareBy({ it.host != s.host }, { it.network != s.network }))

    private fun mastodonId(a: Account, s: Showcase): String {
        val q = if (s.kind == "group") s.param else "@" + lemmyName(s)
        return get("https://${a.host}/api/v2/search?${query("q" to q, "resolve" to "true", "type" to "accounts", "limit" to "1")}", a.token)["accounts"][0]["id"].str
            ?: error("${a.host} couldn't find ${s.title}.")
    }

    private fun misskeyId(a: Account, s: Showcase): String {
        val id = if (s.kind == "group") post("https://${a.host}/api/ap/show", buildJsonObject { put("i", a.token); put("uri", s.param) })["object"]["id"].str
            else lemmyName(s).split('@').let { (user, host) -> post("https://${a.host}/api/users/show", buildJsonObject { put("i", a.token); put("username", user); put("host", host) })["id"].str }
        return id ?: error("${a.host} couldn't find ${s.title}.")
    }

    enum class Joined { No, Requested, Yes }

    /** Whether [a] is in [s]. */
    fun joined(a: Account, s: Showcase): Joined = when (a.network) {
        Network.Mastodon, Network.Pixelfed, Network.Friendica -> get("https://${a.host}/api/v1/accounts/relationships?${query("id[]" to mastodonId(a, s))}", a.token)[0].let {
            if (it["following"].bool) Joined.Yes else if (it["requested"].bool) Joined.Requested else Joined.No
        }
        Network.Misskey -> post("https://${a.host}/api/users/relation", buildJsonObject { put("i", a.token); put("userId", misskeyId(a, s)) }).let {
            if (it["isFollowing"].bool) Joined.Yes else if (it["hasPendingFollowRequestFromYou"].bool) Joined.Requested else Joined.No
        }
        Network.Lemmy -> get("https://${a.host}/api/v3/community?${query("name" to lemmyName(s))}", a.token)["community_view"]["subscribed"].str.let {
            when (it) { "Subscribed" -> Joined.Yes; "Pending" -> Joined.Requested; else -> Joined.No }
        }
        Network.Hubzilla -> if (Hubzilla.connection(a, s.param, s.name) != null) Joined.Yes else Joined.No
        else -> Joined.No
    }

    /** Which accounts can join [s], in words: "a Mastodon, Friendica, Misskey or Hubzilla account". */
    fun joinableFrom(s: Showcase): String = listOfNotNull("Mastodon", "Friendica", "Misskey", "Lemmy".takeIf { s.network == Network.Lemmy }, "Hubzilla".takeIf { s.kind == "group" })
        .let { it.dropLast(1).joinToString(", ") + " or " + it.last() }

    /** Joins (or leaves) [s] as [a]. Closed groups first have to accept you: then it's [Joined.Requested]. */
    fun join(a: Account, s: Showcase, on: Boolean): Joined = when (a.network) {
        Network.Mastodon, Network.Pixelfed, Network.Friendica ->
            postForm("https://${a.host}/api/v1/accounts/${mastodonId(a, s)}/${if (on) "follow" else "unfollow"}", token = a.token).let {
                if (it["following"].bool) Joined.Yes else if (it["requested"].bool) Joined.Requested else if (on) Joined.Requested else Joined.No
            }
        Network.Misskey -> {
            post("https://${a.host}/api/following/${if (on) "create" else "delete"}", buildJsonObject { put("i", a.token); put("userId", misskeyId(a, s)) })
            if (on) Joined.Yes else Joined.No
        }
        Network.Lemmy -> { Social.followCommunity(a, lemmyName(s), on); if (on) Joined.Yes else Joined.No }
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
    fun mention(s: Showcase) = if (s.kind == "group" && s.name.isNotBlank()) "@${s.name} " else ""

    /** Only Lemmy accounts can publish a community thread, even if other accounts can join. */
    fun posters(s: Showcase, accounts: List<Account>) =
        joiners(s, accounts).filter { s.network != Network.Lemmy || it.network == Network.Lemmy }

    /** The destination shown in the editor must also be present in the network payload. */
    fun addressedTo(s: Showcase, text: String, community: String): Boolean {
        if (s.network == Network.Lemmy) return community.isNotBlank() && community == s.name.ifBlank { s.param }
        val address = mention(s).trimEnd()
        return address.isNotEmpty() && text.startsWith(address) &&
            (text.length == address.length || text[address.length].isWhitespace())
    }

    // ---------- running a group ----------

    /** A Lemmy community [account] moderates. [name] is name@server. */
    data class Moderated(val account: String, val id: Int, val name: String)

    fun lemmyModerates(a: Account): List<Moderated> = get("https://${a.host}/api/v3/site", a.token)["my_user"]["moderates"].list.mapNotNull { m ->
        val c = m["community"]
        Moderated(a.key, c["id"].int ?: return@mapNotNull null, "${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}")
    }

    private fun lemmy(a: Account, path: String, body: kotlinx.serialization.json.JsonObject) = post("https://${a.host}/api/v3/$path", body, a.token)

    private fun isComment(p: Post) = p.id.startsWith("lemmy-c:")

    fun remove(a: Account, p: Post, removed: Boolean, reason: String) {
        val id = Social.localId(a, p).toInt()
        if (isComment(p)) lemmy(a, "comment/remove", buildJsonObject { put("comment_id", id); put("removed", removed); put("reason", reason) })
        else lemmy(a, "post/remove", buildJsonObject { put("post_id", id); put("removed", removed); put("reason", reason) })
    }

    fun lock(a: Account, p: Post, on: Boolean) { lemmy(a, "post/lock", buildJsonObject { put("post_id", Social.localId(a, p).toInt()); put("locked", on) }) }

    fun feature(a: Account, p: Post, on: Boolean) {
        lemmy(a, "post/feature", buildJsonObject { put("post_id", Social.localId(a, p).toInt()); put("featured", on); put("feature_type", "Community") })
    }

    private fun personId(a: Account, handle: String) =
        get("https://${a.host}/api/v3/user?${query("username" to handle.removePrefix("@"))}", a.token)["person_view"]["person"]["id"].int ?: error("${a.host} couldn't find $handle.")

    /** Bans [handle] (name@server) from community [id], or lifts the ban. [removeData] also takes down what they posted there. */
    fun ban(a: Account, id: Int, handle: String, on: Boolean, removeData: Boolean = false, reason: String = "") {
        lemmy(a, "community/ban_user", buildJsonObject {
            put("community_id", id); put("person_id", personId(a, handle)); put("ban", on); put("remove_data", removeData); put("reason", reason)
        })
    }

    /** Someone reported [post] (or one of its comments, then [comment] is its text). */
    data class Report(val id: Int, val isComment: Boolean, val reason: String, val by: String, val post: Post, val comment: String?)

    fun reports(a: Account, id: Int): List<Report> {
        val h = "https://${a.host}/api/v3"
        val posts = get("$h/post/report/list?community_id=$id&unresolved_only=true&limit=50", a.token)["post_reports"].list.map { r ->
            Report(r["post_report"]["id"].int ?: 0, false, r["post_report"]["reason"].str.orEmpty(), "@${r["creator"]["name"].str}@${cleanHost(r["creator"]["actor_id"].str.orEmpty())}",
                lemmyPost(r, a.host, a.key), null)
        }
        val comments = get("$h/comment/report/list?community_id=$id&unresolved_only=true&limit=50", a.token)["comment_reports"].list.map { r ->
            val c = r["comment"]
            Report(r["comment_report"]["id"].int ?: 0, true, r["comment_report"]["reason"].str.orEmpty(), "@${r["creator"]["name"].str}@${cleanHost(r["creator"]["actor_id"].str.orEmpty())}",
                lemmyComment(buildJsonObject {
                    put("comment", c ?: kotlinx.serialization.json.JsonNull); put("creator", r["comment_creator"] ?: kotlinx.serialization.json.JsonNull)
                    put("post", r["post"] ?: kotlinx.serialization.json.JsonNull); put("community", r["community"] ?: kotlinx.serialization.json.JsonNull)
                }, a.host, a.key), c["content"].str)
        }
        return posts + comments
    }

    fun resolve(a: Account, r: Report) {
        send("https://${a.host}/api/v3/${if (r.isComment) "comment" else "post"}/report/resolve", "PUT",
            buildJsonObject { put("report_id", r.id); put("resolved", true) }.toString().toRequestBody(jsonType), a.token)
    }

    private val jsonType = "application/json".toMediaType()

    data class Settings(val title: String, val description: String, val nsfw: Boolean, val modsOnly: Boolean)

    /** A community's settings, its moderators (as name@server) and who is banned from it. */
    data class Community(val settings: Settings, val moderators: List<String>, val banned: List<String>)

    fun community(a: Account, id: Int): Community {
        val r = get("https://${a.host}/api/v3/community?id=$id", a.token)
        val c = r["community_view"]["community"]
        val mods = r["moderators"].list.map { "${it["moderator"]["name"].str}@${cleanHost(it["moderator"]["actor_id"].str.orEmpty())}" }
        // Lemmy has no list of bans; the mod log has each one, newest first, so the first entry per person is where it stands.
        val banned = runCatching {
            get("https://${a.host}/api/v3/modlog?community_id=$id&type_=ModBanFromCommunity&limit=50", a.token)["banned_from_community"].list
                .map { "${it["banned_person"]["name"].str}@${cleanHost(it["banned_person"]["actor_id"].str.orEmpty())}" to it["mod_ban_from_community"]["banned"].bool }
                .distinctBy { it.first }.filter { it.second }.map { it.first }
        }.getOrDefault(emptyList())
        return Community(Settings(c["title"].str.orEmpty(), c["description"].str.orEmpty(), c["nsfw"].bool, c["posting_restricted_to_mods"].bool), mods, banned)
    }

    fun save(a: Account, id: Int, s: Settings) {
        send("https://${a.host}/api/v3/community", "PUT", buildJsonObject {
            put("community_id", id); put("title", s.title); put("description", s.description); put("nsfw", s.nsfw); put("posting_restricted_to_mods", s.modsOnly)
        }.toString().toRequestBody(jsonType), a.token)
    }

    fun setModerator(a: Account, id: Int, handle: String, on: Boolean) {
        lemmy(a, "community/mod", buildJsonObject { put("community_id", id); put("person_id", personId(a, handle)); put("added", on) })
    }

    /** Starts a Lemmy community on [a]'s server, with you as its first moderator. */
    fun create(a: Account, name: String, title: String, description: String, nsfw: Boolean): Showcase {
        val c = lemmy(a, "community", buildJsonObject {
            put("name", name.trim().lowercase()); put("title", title.trim().ifBlank { name.trim() }); put("nsfw", nsfw)
            if (description.isNotBlank()) put("description", description.trim())
        })["community_view"]["community"]
        val full = "${c["name"].str}@${a.host}"
        return Showcase(Network.Lemmy, "community", c["id"].str.orEmpty(), a.host, c["title"].str.orEmpty(), "c/$full", null, full)
    }

    // ---------- Friendica groups you run ----------

    /** Your account that is the group [s] itself (a Friendica group is an account you sign in to). */
    fun ownAccount(s: Showcase, accounts: List<Account>) = accounts.firstOrNull { it.handle.removePrefix("@").equals(s.name, ignoreCase = true) && s.kind == "group" }

    /** Takes a member's post out of the group: the group stops sharing it. */
    fun unshare(group: Account, p: Post) { postForm("https://${group.host}/api/v1/statuses/${Social.localId(group, p)}/unreblog", token = group.token) }

    /** The group's members, as it sees them (its followers). */
    fun members(group: Account): List<Person> {
        val me = get("https://${group.host}/api/v1/accounts/verify_credentials", group.token)["id"].str ?: return emptyList()
        return get("https://${group.host}/api/v1/accounts/$me/followers?limit=80", group.token).list.map { mastodonPerson(group.network, group.host, it, group.key) }
    }
}
