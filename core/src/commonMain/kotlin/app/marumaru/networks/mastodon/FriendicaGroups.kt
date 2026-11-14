package app.marumaru

import kotlinx.coroutines.IO
import kotlinx.coroutines.async

/** Friendica groups: finding them through the Friendica directory, and running one you sign in to as the group. */
object FriendicaGroups {
    /** Friendica groups matching [q], from the Friendica directory (it covers every Friendica server that lists itself). */
    suspend fun search(q: String): List<Showcase> =
        Req("https://dir.friendica.social/search/Group?${query("q" to q)}").header("Accept", "application/json").fetch()["profiles"].list.mapNotNull { p ->
            val url = p["profile_url"].str ?: return@mapNotNull null
            val addr = p["addr"].str.orEmpty()
            val tags = p["tags"].str.orEmpty().split(' ').filter { it.isNotBlank() }.take(4).joinToString(" ") { "#$it" }
            Showcase(Network.Friendica, "group", url, Ap.host(url), p["name"].str?.ifBlank { null } ?: addr, listOf("@$addr", tags).filter { it.isNotBlank() }.joinToString(" · "), p["photo"].str, addr)
        }

    /** Friendica groups as the Friendica directory lists them (its group page, newest activity first). */
    suspend fun listed(page: Int = 1): List<Showcase> {
        val html = request(Req("https://dir.friendica.social/Group?page=$page")).also { if (!it.ok) throw HttpError(it.code, it.body, "HTTP ${it.code}") }.body
        fun unescape(s: String) = s.replace("&#x3A;", ":").replace("&#x2F;", "/").replace("&amp;", "&").replace("&#x3F;", "?").replace("&#x3D;", "=").trim()
        return profileFigure.findAll(html).mapNotNull { m ->
            val card = m.value
            val url = Regex("""href="([^"]*profile[^"]*)"""").find(card)?.groupValues?.get(1)?.let(::unescape) ?: return@mapNotNull null
            val name = Regex("""<h5 class="name">.*?<a href="[^"]*profile[^"]*">\s*(.*?)\s*</a>""", RegexOption.DOT_MATCHES_ALL).find(card)?.groupValues?.get(1)?.let(::unescape)
            val addr = Regex("""<p class="url">\s*<a[^>]*>\s*(.*?)\s*</a>""", RegexOption.DOT_MATCHES_ALL).find(card)?.groupValues?.get(1)?.let(::unescape).orEmpty()
            val photo = Regex("""<img class="mr-3 rounded" src="([^"]+)"""").find(card)?.groupValues?.get(1)?.let { "https://dir.friendica.social/$it" }
            Showcase(Network.Friendica, "group", url, Ap.host(url), html(name ?: addr), "@$addr", photo, addr)
        }.toList()
    }

    /** Takes a member's post out of the group: the group stops sharing it. */
    suspend fun unshare(group: Account, p: Post) { Req("https://${group.host}/api/v1/statuses/${mastodonApi(group.network).idOn(group, p)}/unreblog").post(Body.Form(emptyList())).fetch(group.token) }

    /** The group's members, as it sees them (its followers). */
    suspend fun members(group: Account): List<Person> {
        val me = Req("https://${group.host}/api/v1/accounts/verify_credentials").fetch(group.token)["id"].str ?: return emptyList()
        return Req("https://${group.host}/api/v1/accounts/$me/followers?limit=80").fetch(group.token).list.map { mastodonPerson(group.network, group.host, it, group.key) }
    }

    /**
     * A Friendica group's posts. Its outbox lists only what the group wrote itself; what members post there is in its
     * public Atom feed (the latest few dozen, no older pages). Both, newest first.
     */
    suspend fun groupPosts(actorUrl: String): Page = kotlinx.coroutines.coroutineScope {
        val own = async(kotlinx.coroutines.Dispatchers.IO) { runCatching { Ap.outbox(actorUrl, Network.Friendica, null).posts }.getOrDefault(emptyList()) }
        val shared = Ap.atomPosts("https://${Ap.host(actorUrl)}/feed/${Ap.nick(actorUrl)}/activity", actorUrl, Network.Friendica, Ap.handle(Ap.actor(actorUrl), actorUrl).removePrefix("@"))
        Page((own.await() + shared).distinctBy { it.nativeId }.sortedByDescending { it.createdAt }, null)
    }
}

// Compiled once, not on every call.
private val profileFigure = Regex("""<figure id="profile-\d+".*?</figure>""", RegexOption.DOT_MATCHES_ALL)
