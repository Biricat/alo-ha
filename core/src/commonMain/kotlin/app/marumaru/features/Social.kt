package app.marumaru.features

import app.marumaru.i18n.uiText
import kotlinx.coroutines.IO
import app.marumaru.net.toRequestBody
import app.marumaru.net.toMediaType
import app.marumaru.net.RequestBody
import app.marumaru.net.FormBody
import app.marumaru.platform.deviceLanguage
import app.marumaru.model.Showcase
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Notice
import app.marumaru.model.NoticeKind
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.Reaction
import app.marumaru.model.TextFormat
import app.marumaru.model.bech32
import app.marumaru.model.fediverseNetworks
import app.marumaru.networks.private.networkName
import app.marumaru.model.publicNetworks
import app.marumaru.networks.private.sourceName
import app.marumaru.net.HttpError
import app.marumaru.net.Page
import app.marumaru.net.Paged
import app.marumaru.net.Pixelfed
import app.marumaru.net.bool
import app.marumaru.net.delete
import app.marumaru.net.enc
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.int
import app.marumaru.net.job
import app.marumaru.net.json
import app.marumaru.net.jsonList
import app.marumaru.net.list
import app.marumaru.net.nostrQuery
import app.marumaru.net.post
import app.marumaru.net.postBytes
import app.marumaru.net.postForm
import app.marumaru.net.postMultipart
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.networks.activitypub.Ap
import app.marumaru.networks.bluesky.blueskyPerson
import app.marumaru.networks.bluesky.blueskyPost
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.lemmy.lemmyComment
import app.marumaru.networks.lemmy.lemmyPerson
import app.marumaru.networks.lemmy.lemmyPost
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.mastodon.mastodonPerson
import app.marumaru.networks.mastodon.mastodonPost
import app.marumaru.networks.misskey.misskeyPerson
import app.marumaru.networks.misskey.misskeyPost
import app.marumaru.networks.nostr.NostrSign
import app.marumaru.networks.nostr.nostrFeed
import app.marumaru.networks.nostr.nostrPerson
import app.marumaru.networks.nostr.nostrPost
import app.marumaru.networks.nostr.nostrProfiles
import app.marumaru.networks.nostr.nostrSecret
import app.marumaru.networks.peertube.peertubeChannel
import app.marumaru.networks.peertube.peertubeComment
import app.marumaru.networks.peertube.peertubePost
import app.marumaru.networks.peertube.peertubeReplies
import app.marumaru.networks.private.PrivateNet
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Threads, profiles, search, notifications, actions and publishing for every network. All blocking or suspend; run off the main thread. */

/** [next]: the cursor for more replies ([Social.moreReplies]); null when there are no more. */
data class Thread(val ancestors: List<Post>, val focus: Post, val replies: List<Pair<Post, Int>>, val next: String? = null)

/** This thread with [posts] put in place of the ones with the same id; the rest (replies paged in since) stay. */
fun Thread.updated(posts: List<Post>): Thread {
    val by = posts.associateBy { it.id }
    return Thread(ancestors.map { by[it.id] ?: it }, by[focus.id] ?: focus, replies.map { (r, d) -> (by[r.id] ?: r) to d }, next)
}
/** [handle]: @user@server when known, to find them by name when [id] belongs to another server (posts relayed by FediBuzz). */
data class ProfileRef(val network: Network, val host: String, val id: String, val via: String?, val handle: String? = null)
/** [next]: the cursor for their older posts ([Social.profilePosts]); null when there are no more. */
data class Profile(val person: Person, val posts: List<Post>, val next: String? = null)
/** [next]: each network's cursor for more posts; a network with no more drops out. */
data class SearchResults(val posts: List<Post>, val people: List<Person>, val errors: List<String>, val feeds: List<Showcase> = emptyList(), val next: Map<Network, String> = emptyMap())
class ImageAttachment(val bytes: ByteArray, val alt: String)

/** A video to upload (PeerTube), streamed from the picker so it never sits in memory. */
class VideoAttachment(val body: RequestBody, val name: String, val size: Long? = body.bytes?.size?.toLong())

@kotlinx.serialization.Serializable
data class DraftPoll(val options: List<String>, val hours: Int = 24, val multiple: Boolean = false)

data class Draft(
    val text: String,
    val cw: String? = null,
    val images: List<ImageAttachment> = emptyList(),
    val title: String? = null,
    val community: String? = null,
    val replyTo: Post? = null,
    val quote: Post? = null,
    val poll: DraftPoll? = null,
    /** ISO 639-1 code; null lets the server or device decide. */
    val lang: String? = null,
    val video: VideoAttachment? = null,
    /** Private networks: the audience chosen per account (account key -> audience id). */
    val audiences: Map<String, String> = emptyMap(),
    /** Set when this draft edits an existing post instead of making a new one. */
    val editing: Post? = null,
    val uploads: PhotoUploads? = null,
)

typealias Renewed = (Account) -> Unit

object Social {

    /** The account that should act on [p]: the one that fetched it, else one on the same server, else any account on that network. */
    fun accountFor(p: Post, accounts: List<Account>): Account? =
        // A private network's posts are reachable only by your account on that network.
        // With several there, it's the one that brought the post.
        if (p.network == Network.Private) accounts.filter { it.network == Network.Private && it.host == p.host }.let { l -> l.firstOrNull { it.key == p.via } ?: l.firstOrNull { it.preferred } ?: l.firstOrNull() } else
        accounts.firstOrNull { it.key == p.via }
            ?: accounts.firstOrNull { it.network == p.network && it.preferred }
            ?: accounts.firstOrNull { it.network == p.network && it.host == p.host }
            ?: accounts.firstOrNull { it.network == p.network && it.network != Network.Nostr && it.network != Network.PeerTube }
            // No account on the post's own network: any fediverse account can reach it through federation.
            ?: actors(p, accounts).firstOrNull()

    /** ActivityPub networks: their posts can be looked up, liked, boosted and replied to from any of them. */
    val fediverse = fediverseNetworks

    /** Accounts whose servers can fetch any fediverse post by its link, best first. */
    private val crossActors = listOf(Network.Mastodon, Network.Friendica, Network.Misskey, Network.Pixelfed)

    fun canActOn(a: Account, p: Post) =
        if (p.network == Network.Private || a.network == Network.Private) a.network == p.network && a.host == p.host
        else a.network == p.network || (a.network in crossActors && p.network in fediverse)

    private val nativeQuote = setOf(Network.Mastodon, Network.Bluesky, Network.Misskey, Network.Nostr)

    /** [a] can quote [q] the network's own way (a real quote post). */
    fun quotesNatively(a: Account, q: Post) = a.network in nativeQuote && canActOn(a, q)

    /** [a] can quote [q]: natively, or across networks as a link Alo-ha shows as a quote. Private posts never leave. */
    fun canQuote(a: Account, q: Post) = q.network != Network.Private && !PostOptions.restricted(q) &&
        (quotesNatively(a, q) || (a.network in nativeQuote + Network.Private && (a.network != Network.Nostr || a.secret != null) && q.url != null))

    /** Accounts that can quote [q], native quoters first. */
    fun quoters(q: Post, accounts: List<Account>) = accounts.filter { canQuote(it, q) }.sortedBy { !quotesNatively(it, q) }

    /** Every account that can interact with [p]: its own network's first, then other fediverse accounts. */
    fun actors(p: Post, accounts: List<Account>): List<Account> =
        accounts.filter { canActOn(it, p) }.sortedWith(compareBy({ it.network != p.network }, { crossActors.indexOf(it.network).let { i -> if (i < 0) 9 else i } }))

    /** Accounts a reply to [p] can come from; the first is the one it comes from unless another is chosen. */
    fun repliers(p: Post, accounts: List<Account>): List<Account> = (listOfNotNull(accountFor(p, accounts)) + actors(p, accounts)).distinctBy { it.key }

    /** [p]'s id as seen from [a]'s server, fetching it through federation if the post lives elsewhere. */
    fun localId(a: Account, p: Post): String {
        if (p.host == a.host || p.network == Network.Bluesky) return p.nativeId
        val url = p.url ?: error(uiText.missingPostLink(a.host))
        return when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica ->
                get("https://${a.host}/api/v2/search?${query("q" to url, "resolve" to "true", "type" to "statuses", "limit" to "1")}", a.token)["statuses"][0]["id"].str
            Network.Misskey -> post("https://${a.host}/api/ap/show", buildJsonObject { put("i", a.token); put("uri", url) })["object"]["id"].str
            Network.Lemmy -> get("https://${a.host}/api/v3/resolve_object?${query("q" to url)}", a.token).let { (it["post"]["post"] ?: it["comment"]["comment"])["id"].str }
            else -> null
        } ?: error(uiText.missingPost(a.host))
    }

    // ================= actions =================

    /** Lemmy: votes [p] up (1), down (-1) or takes the vote back (0). */
    fun setVote(a: Account, p: Post, score: Int, renewed: Renewed) = Sources.authed(a, renewed) { t ->
        val comment = p.id.startsWith("lemmy-c:")
        post("https://${a.host}/api/v3/${if (comment) "comment" else "post"}/like", buildJsonObject { put(if (comment) "comment_id" else "post_id", localId(a, p).toInt()); put("score", score) }, t)
        p
    }

    // PeerTube's rating endpoint accepts video IDs. A comment may share its ID with a different video.
    fun canRate(p: Post) = p.network != Network.PeerTube || !p.id.startsWith("tube-c:")

    fun setLiked(a: Account, p: Post, on: Boolean, renewed: Renewed): Post = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> postForm("$h/api/v1/statuses/${localId(a, p)}/${if (on) "favourite" else "unfavourite"}", token = t)
            Network.Bluesky -> return@authed if (on) {
                val r = bskyCreate(a, t, "app.bsky.feed.like", buildJsonObject { putJsonObject("subject") { put("uri", p.nativeId); put("cid", p.cid) } })
                p.copy(liked = true, likeRef = r["uri"].str)
            } else {
                p.likeRef?.let { bskyDelete(a, t, it) }
                p.copy(liked = false, likeRef = null)
            }
            Network.Misskey -> post(
                "$h/api/notes/reactions/${if (on) "create" else "delete"}",
                buildJsonObject { put("i", t); put("noteId", localId(a, p)); if (on) put("reaction", "❤") },
            )
            Network.Lemmy -> {
                val comment = p.id.startsWith("lemmy-c:")
                post("$h/api/v3/${if (comment) "comment" else "post"}/like", buildJsonObject { put(if (comment) "comment_id" else "post_id", localId(a, p).toInt()); put("score", if (on) 1 else 0) }, t)
            }
            Network.Loops -> Loops.like(a.copy(token = t), p, on)
            Network.PeerTube -> {
                require(canRate(p) && p.network == Network.PeerTube && p.host == a.host) { uiText.peerTubeVideoRating }
                send("$h/api/v1/videos/${p.nativeId}/rate", "PUT", """{"rating":"${if (on) "like" else "none"}"}""".toRequestBody("application/json".toMediaType()), t)
            }
            Network.Hubzilla -> error(uiText.hubzillaReaction(a.host))
            Network.Private -> PrivateNet.setLiked(a, p, on)
            Network.Nostr -> return@authed kotlinx.coroutines.runBlocking {
                val key = a.nostrSecret()
                if (on) {
                    val e = NostrSign.event(key, 7, "+", listOf(listOf("e", p.nativeId), listOf("p", p.authorId)))
                    NostrSign.publish(e)
                    p.copy(liked = true, likeRef = e["id"].str)
                } else {
                    p.likeRef?.let { NostrSign.publish(NostrSign.event(key, 5, "", listOf(listOf("e", it)))) }
                    p.copy(liked = false, likeRef = null)
                }
            }
        }
        p.copy(liked = on)
    }

    /** Misskey: react with [emoji] (or take your reaction back). */
    fun react(a: Account, p: Post, emoji: String, on: Boolean): Post {
        val h = "https://${a.host}"
        val id = localId(a, p)
        if (on) {
            // One reaction per note: replace any earlier one.
            p.reactions.firstOrNull { it.mine }?.let { post("$h/api/notes/reactions/delete", buildJsonObject { put("i", a.token); put("noteId", id) }) }
            post("$h/api/notes/reactions/create", buildJsonObject { put("i", a.token); put("noteId", id); put("reaction", emoji.replace("@.:", ":")) })
        } else {
            post("$h/api/notes/reactions/delete", buildJsonObject { put("i", a.token); put("noteId", id) })
        }
        return withReaction(p, emoji, on)
    }

    /** Apply one Misskey reaction locally, both for immediate feedback and after the request. */
    fun withReaction(p: Post, emoji: String, on: Boolean): Post {
        if (on && p.reactions.any { it.mine && it.emoji == emoji } || !on && !p.liked && p.reactions.none { it.mine }) return p
        val others = p.reactions.map { r ->
            when {
                r.mine -> r.copy(count = r.count - 1, mine = false)
                r.emoji == emoji && on -> r.copy(count = r.count + 1, mine = true)
                else -> r
            }
        }.filter { it.count > 0 }
        val added = if (on && others.none { it.emoji == emoji }) listOf(Reaction(emoji, 1, p.reactions.firstOrNull { it.emoji == emoji }?.url, true)) else emptyList()
        val change = if (p.liked == on) 0 else if (on) 1 else -1
        return p.copy(reactions = (others + added).sortedByDescending { it.count }, liked = on,
            appreciations = p.appreciations?.plus(change)?.coerceAtLeast(0))
    }

    fun setReposted(a: Account, p: Post, on: Boolean, renewed: Renewed): Post = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> postForm("$h/api/v1/statuses/${localId(a, p)}/${if (on) "reblog" else "unreblog"}", token = t)
            Network.Bluesky -> return@authed if (on) {
                val r = bskyCreate(a, t, "app.bsky.feed.repost", buildJsonObject { putJsonObject("subject") { put("uri", p.nativeId); put("cid", p.cid) } })
                p.copy(reposted = true, repostRef = r["uri"].str)
            } else {
                p.repostRef?.let { bskyDelete(a, t, it) } ?: error(uiText.refreshAndRetry)
                p.copy(reposted = false, repostRef = null)
            }
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                require(on) { "Nostr reposts can't be undone from here." }
                NostrSign.publish(NostrSign.event(a.nostrSecret(), 6, "", listOf(listOf("e", p.nativeId), listOf("p", p.authorId))))
            }
            Network.Misskey -> if (on) {
                post("$h/api/notes/create", buildJsonObject { put("i", t); put("renoteId", localId(a, p)) })
            } else {
                post("$h/api/notes/unrenote", buildJsonObject { put("i", t); put("noteId", localId(a, p)) })
            }
            else -> error(uiText.repostUnavailable(p.sourceName))
        }
        p.copy(reposted = on)
    }

    fun setFollowing(a: Account, person: Person, on: Boolean, renewed: Renewed): Person = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val id = if (person.host == a.host) person.id else {
                    val address = "@" + person.target().fullHandle
                    val results = get("$h/api/v2/search?${query("q" to address, "resolve" to "true", "type" to "accounts", "limit" to "5")}", t)
                    mastodonFollowId(person, a.host, results) ?: error(uiText.personMissing(a.host, address))
                }
                postForm("$h/api/v1/accounts/$id/${if (on) "follow" else "unfollow"}", token = t)
            }
            Network.Bluesky -> return@authed if (on) {
                val r = bskyCreate(a, t, "app.bsky.graph.follow", buildJsonObject { put("subject", person.id) })
                person.copy(isFollowing = true, followRef = r["uri"].str)
            } else {
                person.followRef?.let { bskyDelete(a, t, it) }
                person.copy(isFollowing = false, followRef = null)
            }
            Network.Misskey -> {
                val id = if (person.host == a.host) person.id else person.target().fullHandle.split('@').let { (user, host) ->
                    post("$h/api/users/show", buildJsonObject { put("i", t); put("username", user); if (host != a.host) put("host", host) })["id"].str
                } ?: error(uiText.personMissing(a.host, person.handle))
                post("$h/api/following/${if (on) "create" else "delete"}", buildJsonObject { put("i", t); put("userId", id) })
            }
            Network.Loops -> Loops.follow(a.copy(token = t), person, on)
            Network.PeerTube -> if (on) {
                post("$h/api/v1/users/me/subscriptions", buildJsonObject { put("uri", person.id) }, t)
            } else {
                delete("$h/api/v1/users/me/subscriptions/${enc(person.id)}", t)
            }
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                NostrSign.updateList(a.nostrSecret(), 3) { tags -> tags.filterNot { it.getOrNull(0) == "p" && it.getOrNull(1) == person.id } + if (on) listOf(listOf("p", person.id)) else emptyList() }
            }
            Network.Private -> PrivateNet.follow(a, person.id, on)
            else -> error(uiText.followUnavailable(networkName(a.network, a.host)))
        }
        person.copy(isFollowing = on)
    }

    fun bskyCreate(a: Account, t: String, collection: String, record: JsonObject): JsonElement = post(
        "https://${a.host}/xrpc/com.atproto.repo.createRecord",
        buildJsonObject {
            put("repo", a.extra)
            put("collection", collection)
            put("record", JsonObject(record + mapOf("\$type" to kotlinx.serialization.json.JsonPrimitive(collection), "createdAt" to kotlinx.serialization.json.JsonPrimitive(kotlin.time.Clock.System.now().toString()))))
        },
        t,
    )

    fun bskyDelete(a: Account, t: String, uri: String) = post(
        "https://${a.host}/xrpc/com.atproto.repo.deleteRecord",
        buildJsonObject { put("repo", a.extra); put("collection", uri.split('/').dropLast(1).last()); put("rkey", uri.substringAfterLast('/')) },
        t,
    )

    /** Lemmy: whether [a] follows community [name] (name@server), and following or leaving it. */
    fun communityFollowed(a: Account, name: String): Boolean =
        get("https://${a.host}/api/v3/community?${query("name" to name)}", a.token)["community_view"]["subscribed"].str.let { it == "Subscribed" || it == "Pending" }

    fun followCommunity(a: Account, name: String, on: Boolean) {
        val id = get("https://${a.host}/api/v3/community?${query("name" to name)}", a.token)["community_view"]["community"]["id"].int
            ?: error(uiText.nameMissing(a.host, name))
        post("https://${a.host}/api/v3/community/follow", buildJsonObject { put("community_id", id); put("follow", on) }, a.token)
    }

    /** Someone known by their ActivityPub address: a Hubzilla channel, or an author in a group's outbox. */
    private suspend fun apProfile(ref: ProfileRef, withPosts: Boolean): Profile {
        val a = Ap.actor(ref.id)
        val handle = Ap.handle(a, ref.id)
        val person = Person(
            ref.network, ref.id, a["name"].str?.ifBlank { null } ?: handle.removePrefix("@").substringBefore('@'), handle, Ap.href(a["icon"]), Ap.host(ref.id),
            bio = html(a["summary"].str), bioBody = a["summary"].str.orEmpty(), bioFormat = TextFormat.Html, via = ref.via,
        )
        val posts = if (withPosts) runCatching { Ap.outbox(ref.id, ref.network, null, topOnly = false) }.getOrDefault(Page(emptyList(), null)) else Page(emptyList(), null)
        return Profile(person, posts.posts, posts.next)
    }

    // ================= threads =================

    suspend fun thread(p: Post, a: Account?, renewed: Renewed): Thread {
        val sameHost = a != null && a.host == p.host
        if (p.network == Network.Hubzilla && a?.network == Network.Hubzilla && sameHost) return Hubzilla.thread(a, p)
        // Read straight from ActivityPub (a group's outbox): its replies come the same way.
        if (p.nativeId.startsWith("http")) return Thread(emptyList(), p, runCatching { Ap.replies(p.nativeId, p.network) }.getOrDefault(emptyList()).map { it to 1 })
        return when (p.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val ctx = get("https://${p.host}/api/v1/statuses/${p.nativeId}/context", a?.token.takeIf { sameHost })
                val down = ctx["descendants"].list
                val depth = mutableMapOf(p.nativeId to 0)
                val replies = down.map { s ->
                    val d = (depth[s["in_reply_to_id"].str] ?: 0) + 1
                    depth[s["id"].str.orEmpty()] = d
                    mastodonPost(p.network, p.host, s, p.via) to d
                }
                Thread(ctx["ancestors"].list.map { mastodonPost(p.network, p.host, it, p.via) }, p, replies)
            }
            Network.Bluesky -> {
                val url = "app.bsky.feed.getPostThread?${query("uri" to p.nativeId, "depth" to "6", "parentHeight" to "10")}"
                val root = if (a != null) Sources.authed(a, renewed) { t -> get("https://${a.host}/xrpc/$url", t) } else get("https://public.api.bsky.app/xrpc/$url")
                val node = root["thread"]
                val ancestors = generateSequence(node["parent"]) { it["parent"] }.mapNotNull { n -> n["post"]?.let { blueskyPost(it, p.via) } }.toList().reversed()
                val replies = mutableListOf<Pair<Post, Int>>()
                fun walk(n: JsonElement?, d: Int) {
                    n["replies"].list.forEach { r -> r["post"]?.let { replies += blueskyPost(it, p.via) to d; walk(r, d + 1) } }
                }
                walk(node, 1)
                Thread(ancestors, node["post"]?.let { blueskyPost(it, p.via) } ?: p, replies)
            }
            Network.Misskey -> {
                val i = a?.token.takeIf { sameHost }
                val body = { extra: Map<String, Any> -> buildJsonObject { put("noteId", p.nativeId); put("limit", 30); i?.let { put("i", it) } } }
                val up = post("https://${p.host}/api/notes/conversation", body(emptyMap())).list.map { misskeyPost(it, p.host, p.via) }.reversed()
                val (down, next) = moreReplies(p, a, null)
                Thread(up, p, down, next)
            }
            Network.Lemmy, Network.PeerTube, Network.Nostr, Network.Loops -> moreReplies(p, a, null).let { (down, next) -> Thread(emptyList(), p, down, next) }
            Network.Hubzilla -> Thread(emptyList(), p, emptyList())
            Network.Private -> PrivateNet.thread(a?.takeIf { it.network == Network.Private && it.host == p.host } ?: error(uiText.signInToHost(p.host)), p)
        }
    }

    /** One page of replies to [p] on the networks that page them; [cursor] is the previous page's [Thread.next]. */
    suspend fun moreReplies(p: Post, a: Account?, cursor: String?): Pair<List<Pair<Post, Int>>, String?> {
        val t = a?.token.takeIf { a != null && a.host == p.host }
        return when (p.network) {
            Network.Misskey -> {
                val body = buildJsonObject { put("noteId", p.nativeId); put("limit", 30); t?.let { put("i", it) }; cursor?.let { put("untilId", it) } }
                val list = post("https://${p.host}/api/notes/children", body).list
                list.map { misskeyPost(it, p.host, p.via) to 1 } to list.lastOrNull()?.get("id").str
            }
            Network.Lemmy -> {
                // Numbered pages of 50, each with its comments' answers to eight levels.
                val comment = p.id.startsWith("lemmy-c:")
                val page = cursor?.toIntOrNull() ?: 1
                val q = if (comment) "parent_id=${p.nativeId}" else "post_id=${p.nativeId}"
                val list = get("https://${p.host}/api/v3/comment/list?$q&sort=Top&max_depth=8&type_=All&limit=50&page=$page", t)["comments"].list
                fun depth(c: JsonElement) = (c["comment"]["path"].str ?: "0.0").count { it == '.' }
                // Depth 1 = answers to [p]: below the comment itself when it's listed, else one above the shallowest listed.
                val base = if (!comment) 0 else list.firstOrNull { it["comment"]["id"].str == p.nativeId }?.let(::depth) ?: ((list.minOfOrNull(::depth) ?: 1) - 1)
                list.filter { it["comment"]["id"].str != p.nativeId }.map {
                    lemmyComment(it, p.host, p.via) to (depth(it) - base).coerceAtLeast(1)
                } to if (list.isEmpty()) null else (page + 1).toString()
            }
            Network.Loops -> Loops.comments(p, cursor)
            Network.PeerTube -> peertubeReplies(p, cursor)
            Network.Nostr -> {
                // Oldest first on screen, but fetched newest first: the next page is the older replies.
                val until = cursor?.let { ",\"until\":$it" }.orEmpty()
                val notes = nostrFeed("""{"kinds":[1],"#e":["${p.nativeId}"],"limit":50$until}""")
                notes.sortedBy { it.createdAt }.map { it to 1 } to notes.minOfOrNull { it.createdAt.epochSeconds }?.let { (it - 1).toString() }
            }
            else -> emptyList<Pair<Post, Int>>() to null
        }
    }

    // ================= profiles =================

    /**
     * A person and their posts. The requests a network needs run side by side, not one after another. With
     * [withPosts] false only the person is fetched (and whether you follow them), for a follow button or a header.
     */
    suspend fun profile(ref: ProfileRef, a: Account?, renewed: Renewed, withPosts: Boolean = true): Profile = kotlinx.coroutines.coroutineScope {
        val sameHost = a != null && a.host == ref.host
        val t = a?.token.takeIf { sameHost }
        val via = ref.via ?: a?.key.takeIf { sameHost }
        fun <T> io(load: suspend () -> T) = async(kotlinx.coroutines.Dispatchers.IO) { load() }
        val noPosts = Page(emptyList(), null)
        // Hubzilla channels, and anyone known only by their ActivityPub address (authors in a group's outbox).
        if (ref.network == Network.Hubzilla || ref.id.startsWith("http")) return@coroutineScope apProfile(ref, withPosts)
        when (ref.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val h = "https://${ref.host}"
                // Its own scope, so a failed request ends just this attempt and the handle lookup below can still run.
                suspend fun load(id: String): Profile = kotlinx.coroutines.coroutineScope {
                    fun <T> io(load: suspend () -> T) = async(kotlinx.coroutines.Dispatchers.IO) { load() }
                    val person = io { mastodonPerson(ref.network, ref.host, get("$h/api/${if (ref.network == Network.Pixelfed && t == null) "pixelfed/v1" else "v1"}/accounts/$id", t), via) }
                    val following = io { runCatching { t?.let { get("$h/api/v1/accounts/relationships?${query("id[]" to id)}", it)[0]["following"].bool } }.getOrNull() }
                    val posts = io { if (!withPosts) noPosts else profilePosts(ref.copy(id = id), a, renewed, null) }
                    Profile(person.await().copy(isFollowing = following.await()), posts.await().posts, posts.await().next)
                }
                try {
                    load(ref.id)
                } catch (e: HttpError) {
                    // An id from another server (a post relayed by FediBuzz): find them here by their handle instead.
                    val acct = ref.handle?.removePrefix("@")?.removeSuffix("@${ref.host}")
                    if (e.code != 404 || acct == null) throw e
                    load(get("$h/api/v1/accounts/lookup?${query("acct" to acct)}", t)["id"].str ?: throw e)
                }
            }
            Network.Bluesky -> {
                val bsky = a?.takeIf { it.network == Network.Bluesky }
                val fetch = { path: String -> if (bsky != null) Sources.authed(bsky, renewed) { tok -> get("https://${bsky.host}/xrpc/$path", tok) } else get("https://public.api.bsky.app/xrpc/$path") }
                val person = io { blueskyPerson(fetch("app.bsky.actor.getProfile?${query("actor" to ref.id)}"), bsky?.key) }
                val posts = io { if (!withPosts) noPosts else profilePosts(ref, a, renewed, null) }
                Profile(person.await(), posts.await().posts, posts.await().next)
            }
            Network.Misskey -> {
                val h = "https://${ref.host}"
                val body = buildJsonObject { put("userId", ref.id); put("limit", 30); t?.let { put("i", it) } }
                val person = io { misskeyPerson(post("$h/api/users/show", body), ref.host, via) }
                val posts = io { if (!withPosts) noPosts else profilePosts(ref, a, renewed, null) }
                Profile(person.await(), posts.await().posts, posts.await().next)
            }
            Network.Lemmy -> {
                val r = get("https://${ref.host}/api/v3/user?${query("username" to ref.id, "limit" to "30", "sort" to "New")}", t)
                val posts = r["posts"].list.map { lemmyPost(it, ref.host, via) }
                Profile(lemmyPerson(r["person_view"], ref.host, via), posts, if (posts.isEmpty()) null else "2")
            }
            Network.Loops -> Loops.profile(ref, a, withPosts)
            Network.PeerTube -> {
                // Channels and accounts share a shape; your own profile is an account, people you browse are channels.
                val base = "https://${ref.host}/api/v1"
                // The channel and its videos are asked for together; only when it turns out to be an account is it asked again.
                val channel = io { runCatching { get("$base/video-channels/${enc(ref.id)}") } }
                val channelVideos = io { runCatching { get("$base/video-channels/${enc(ref.id)}/videos?count=20&sort=-publishedAt") } }
                val found = channel.await().getOrElse { e ->
                    if (e !is HttpError || e.code != 404) throw e
                    null
                }
                val (who, videos) = if (found != null) found to channelVideos.await().getOrThrow()
                    else "$base/accounts/${enc(ref.id)}".let { h -> io { get(h) }.let { p -> io { get("$h/videos?count=20&sort=-publishedAt") }.let { v -> p.await() to v.await() } } }
                val posts = videos["data"].list.map { peertubePost(ref.host, it, via) }
                Profile(peertubeChannel(who, ref.host, via), posts, if (posts.isEmpty()) null else "${if (found != null) "channel" else "account"}:${posts.size}")
            }
            Network.Hubzilla -> apProfile(ref, withPosts)
            Network.Private -> PrivateNet.profile(a?.takeIf { it.network == Network.Private && it.host == ref.host } ?: error(uiText.signInToHost(ref.host)), ref.id)
            Network.Nostr -> {
                val posts = async { if (!withPosts) noPosts else profilePosts(ref, a, renewed, null) }
                Profile(nostrPerson(ref.id, nostrProfiles(listOf(ref.id))[ref.id]), posts.await().posts, posts.await().next)
            }
        }
    }

    /**
     * A page of [ref]'s posts: the newest with [cursor] null, then each older page from the one before's [Page.next].
     * For Mastodon, [ref] holds the id the profile resolved to (it can differ from the one a relayed post carried).
     */
    suspend fun profilePosts(ref: ProfileRef, a: Account?, renewed: Renewed, cursor: String?): Page {
        if (ref.network == Network.Hubzilla || ref.id.startsWith("http")) return Ap.outbox(ref.id, ref.network, cursor, topOnly = false)
        val sameHost = a != null && a.host == ref.host
        val t = a?.token.takeIf { sameHost }
        val via = ref.via ?: a?.key.takeIf { sameHost }
        return when (ref.network) {
            // Signed out, Pixelfed refuses /api/v1 but answers the same thing under /api/pixelfed/v1; it allows 24 per page.
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> Paged.mastodon(ref.network, ref.host, "/api/${if (ref.network == Network.Pixelfed && t == null) "pixelfed/v1" else "v1"}/accounts/${ref.id}/statuses?limit=${if (ref.network == Network.Pixelfed) 24 else 30}&exclude_replies=true", t, via, cursor)
            Network.Bluesky -> {
                val bsky = a?.takeIf { it.network == Network.Bluesky }
                val path = "app.bsky.feed.getAuthorFeed?${query("actor" to ref.id, "limit" to "30", "filter" to "posts_no_replies")}"
                if (bsky != null) Sources.authed(bsky, renewed) { tok -> Paged.bluesky("https://${bsky.host}", path, tok, bsky.key, cursor) }
                else Paged.bluesky("https://public.api.bsky.app", path, null, null, cursor)
            }
            Network.Misskey -> Paged.misskey(ref.host, "users/notes", buildJsonObject { put("userId", ref.id); put("limit", 30); t?.let { put("i", it) } }, via, cursor)
            Network.Lemmy -> {
                val page = cursor?.toIntOrNull() ?: 1
                val list = get("https://${ref.host}/api/v3/user?${query("username" to ref.id, "limit" to "30", "sort" to "New", "page" to page.toString())}", t)["posts"].list
                Page(list.map { lemmyPost(it, ref.host, via) }, if (list.isEmpty()) null else (page + 1).toString())
            }
            Network.PeerTube -> {
                // "channel:<offset>" or "account:<offset>": a profile is a channel unless it turned out to be an account.
                val kind = cursor?.substringBefore(':') ?: "channel"
                val start = cursor?.substringAfter(':')?.toIntOrNull() ?: 0
                val path = "${if (kind == "account") "accounts" else "video-channels"}/${enc(ref.id)}/videos?count=20&sort=-publishedAt&start=$start"
                val list = try {
                    get("https://${ref.host}/api/v1/$path")["data"].list
                } catch (e: HttpError) {
                    if (cursor == null && e.code == 404) return profilePosts(ref, a, renewed, "account:0") else throw e
                }
                Page(list.map { peertubePost(ref.host, it, via) }, if (list.isEmpty()) null else "$kind:${start + list.size}")
            }
            Network.Nostr -> Paged.nostr("""{"kinds":[1],"authors":["${ref.id}"],"limit":40}""", via, false, cursor)
            Network.Loops -> Loops.profilePosts(ref, a, cursor)
            Network.Private, Network.Hubzilla -> Page(emptyList(), null)
        }
    }

    // ================= search =================

    /** Searches every network in parallel, from your own server where you have one. */
    /** Searches every network, or only [only] (a trend tapped on that network's Discover tab). */
    /** [onPart] gets each network's results (and each network's feeds) as they answer. */
    suspend fun search(q: String, accounts: List<Account>, renewed: Renewed, only: Network? = null, onPart: suspend (SearchResults) -> Unit = {}): SearchResults = kotlinx.coroutines.coroutineScope {
        val jobs: List<Pair<Network, suspend () -> Pair<Page, List<Person>>>> = publicNetworks.filter { only == null || it == only }.map { n ->
            val a = accounts.firstOrNull { it.network == n }
            n to suspend { searchOne(n, a, q, renewed) }
        }
        val feeds = publicNetworks.filter { only == null || it == only }.map { n ->
            async(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { Discover.searchFeeds(n, q, accounts.firstOrNull { it.network == n }, renewed) }.getOrDefault(emptyList())
                    .also { if (it.isNotEmpty()) onPart(SearchResults(emptyList(), emptyList(), emptyList(), it)) }
            }
        }
        val results = jobs.map { (n, job) ->
            async(kotlinx.coroutines.Dispatchers.IO) {
                (n to runCatching { job() }).also { (n, r) ->
                    val page = r.getOrNull()?.first
                    onPart(SearchResults(page?.posts.orEmpty(), r.getOrNull()?.second.orEmpty(), listOfNotNull(r.exceptionOrNull()?.let { "${n.label}: ${it.friendly}" }),
                        next = page?.next?.let { mapOf(n to it) }.orEmpty()))
                }
            }
        }.map { it.await() }
        SearchResults(
            posts = results.flatMap { it.second.getOrNull()?.first?.posts.orEmpty() }.distinctBy { it.id }.sortedByDescending { it.createdAt },
            people = results.flatMap { it.second.getOrNull()?.second.orEmpty() },
            errors = results.mapNotNull { (n, r) -> r.exceptionOrNull()?.let { "${n.label}: ${it.friendly}" } },
            feeds = feeds.flatMap { it.await() },
            next = results.mapNotNull { (n, r) -> r.getOrNull()?.first?.next?.let { n to it } }.toMap(),
        )
    }

    /** Posts and people at once; the posts come with the cursor for [searchPosts]. */
    private suspend fun searchOne(n: Network, a: Account?, q: String, renewed: Renewed): Pair<Page, List<Person>> = kotlinx.coroutines.coroutineScope {
        val people = async(kotlinx.coroutines.Dispatchers.IO) { runCatching { searchPeople(n, a, q, renewed) }.getOrDefault(emptyList()) }
        searchPosts(n, a, q, renewed, null) to people.await()
    }

    private fun searchPeople(n: Network, a: Account?, q: String, renewed: Renewed): List<Person> = when (n) {
        Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
            val h = a?.host ?: Browse.host(n)
            get("https://$h/api/v2/search?${query("q" to q, "type" to "accounts", "limit" to "20", "resolve" to (a != null).toString())}", a?.token)["accounts"].list.map { mastodonPerson(n, h, it, a?.key) }
        }
        Network.Bluesky -> Sources.bsky(a, renewed) { base, t -> get("$base/xrpc/app.bsky.actor.searchActors?${query("q" to q, "limit" to "20")}", t) }["actors"].list.map { blueskyPerson(it, a?.key) }
        Network.Misskey -> {
            val h = a?.host ?: Browse.host(n)
            post("https://$h/api/users/search", buildJsonObject { put("query", q); put("limit", 20); a?.let { put("i", it.token) } }).list.map { misskeyPerson(it, h, a?.key) }
        }
        Network.Lemmy -> {
            val h = a?.host ?: Browse.host(n)
            get("https://$h/api/v3/search?${query("q" to q, "type_" to "Users", "limit" to "20")}", a?.token)["users"].list.map { lemmyPerson(it, h, a?.key) }
        }
        Network.PeerTube -> {
            val h = a?.host ?: Browse.host(n)
            get("https://$h/api/v1/search/video-channels?${query("search" to q, "count" to "10")}")["data"].list.map { peertubeChannel(it, h, a?.key) }
        }
        Network.Loops -> Loops.searchPeople(a?.host ?: Browse.host(n), a?.takeIf { it.network == Network.Loops }, q)
        Network.Nostr, Network.Private, Network.Hubzilla -> emptyList()
    }

    /** One page of posts matching [q] on [n]; [cursor] is the previous page's [Page.next]. */
    suspend fun searchPosts(n: Network, a0: Account?, q: String, renewed: Renewed, cursor: String?, host: String? = null): Page {
        // [host]: search that server instead of yours (your account only counts there if it lives there).
        val a = a0?.takeIf { host == null || it.host == host }
        fun Account?.hostOr(n: Network) = host ?: this?.host ?: Browse.host(n)
        return searchOn(n, a, q, renewed, cursor) { hostOr(it) }
    }

    private suspend fun searchOn(n: Network, a: Account?, q: String, renewed: Renewed, cursor: String?, hostFor: Account?.(Network) -> String): Page = when (n) {
        Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
            val h = a.hostFor(n)
            // Pixelfed won't search for signed-out apps; the words as a tag is the nearest it answers.
            if (n == Network.Pixelfed && a == null) Pixelfed.tagPage(h, q.filter { it.isLetterOrDigit() }, cursor) else {
                val offset = cursor?.toIntOrNull() ?: 0
                val list = get("https://$h/api/v2/search?${query("q" to q, "type" to "statuses", "limit" to "20", "offset" to "$offset", "resolve" to (a != null && offset == 0).toString())}", a?.token)["statuses"].list
                Page(list.map { mastodonPost(n, h, it, a?.key) }, if (list.isEmpty()) null else (offset + list.size).toString())
            }
        }
        // Post search is closed to signed-out apps.
        Network.Bluesky -> a?.let {
            Sources.authed(it, renewed) { t ->
                val r = get("https://${it.host}/xrpc/app.bsky.feed.searchPosts?${query("q" to q, "limit" to "25")}" + (cursor?.let { c -> "&cursor=${enc(c)}" } ?: ""), t)
                val posts = r["posts"].list
                Page(posts.map { p -> blueskyPost(p, it.key) }, r["cursor"].str?.takeIf { posts.isNotEmpty() })
            }
        } ?: Page(emptyList(), null)
        Network.Misskey -> {
            val h = a.hostFor(n)
            Paged.misskey(h, "notes/search", buildJsonObject { put("query", q); put("limit", 20); a?.let { put("i", it.token) } }, a?.key, cursor)
        }
        Network.Lemmy -> {
            val h = a.hostFor(n)
            val page = cursor?.toIntOrNull() ?: 1
            val list = get("https://$h/api/v3/search?${query("q" to q, "type_" to "Posts", "limit" to "20", "page" to "$page")}", a?.token)["posts"].list
            Page(list.map { lemmyPost(it, h, a?.key) }, if (list.isEmpty()) null else (page + 1).toString())
        }
        Network.PeerTube -> {
            val h = a.hostFor(n)
            val start = cursor?.toIntOrNull() ?: 0
            val list = get("https://$h/api/v1/search/videos?${query("search" to q, "count" to "20", "start" to "$start")}")["data"].list
            Page(list.map { peertubePost(h, it, a?.key) }, if (list.isEmpty()) null else (start + list.size).toString())
        }
        Network.Loops -> Loops.searchVideos(a.hostFor(n), a?.takeIf { it.network == Network.Loops }, q, cursor)
        Network.Private, Network.Hubzilla -> Page(emptyList(), null)
        // NIP-50 search needs a relay that supports it.
        Network.Nostr -> {
            val until = cursor?.let { ""","until":$it""" }.orEmpty()
            val notes = nostrQuery("""{"kinds":[1],"search":${jsonList(listOf(q)).removeSurrounding("[", "]")},"limit":20$until}""", listOf("wss://relay.nostr.band"))
            val profiles = nostrProfiles(notes.mapNotNull { it["pubkey"].str }.toSet())
            val posts = notes.map { nostrPost(it, profiles[it["pubkey"].str], null) }
            Page(posts, posts.minOfOrNull { it.createdAt.epochSeconds }?.let { (it - 1).toString() })
        }
    }


    // ================= notifications =================

    /** [a]'s notifications, newest first; with [older], the page before that one (empty when a network can't page back). */
    private val inboxReads = InboxReads()

    suspend fun notifications(a: Account, renewed: Renewed, older: Notice? = null): List<Notice> =
        inboxReads.fetch(a, older?.id, renewed) { readNotifications(a, it, older) }

    private suspend fun readNotifications(a: Account, renewed: Renewed, older: Notice?): List<Notice> {
        val oldId = older?.id?.removePrefix(a.key + ":")
        val h = "https://${a.host}"
        return when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> get("$h/api/v1/notifications?limit=30" + (oldId?.let { "&max_id=${enc(it)}" } ?: ""), a.token).list.map { n ->
                val status = n["status"]?.let { mastodonPost(a.network, a.host, it, a.key) }
                val kind = when (n["type"].str) {
                    "mention" -> if (status?.isReply == true) NoticeKind.Reply else NoticeKind.Mention
                    "reblog" -> NoticeKind.Repost
                    "favourite" -> NoticeKind.Reaction
                    "follow", "follow_request" -> NoticeKind.Follow
                    else -> NoticeKind.Other
                }
                Notice("${a.key}:${n["id"].str}", a.network, kind, n["account"]?.let { mastodonPerson(a.network, a.host, it, a.key) }, status?.text.orEmpty(), time(n["created_at"].str), status)
            }
            Network.Bluesky -> Sources.authed(a, renewed) { t ->
                val items = get("$h/xrpc/app.bsky.notification.listNotifications?limit=30" + (older?.let { "&cursor=${enc(it.at.toString())}" } ?: ""), t)["notifications"].list
                val subjects = items.mapNotNull { it["reasonSubject"].str }.distinct().take(25)
                val posts = if (subjects.isEmpty()) emptyMap() else
                    get("$h/xrpc/app.bsky.feed.getPosts?" + subjects.joinToString("&") { "uris=${enc(it)}" }, t)["posts"].list.map { blueskyPost(it, a.key) }.associateBy { it.nativeId }
                items.map { n ->
                    val reason = n["reason"].str
                    val kind = when (reason) {
                        "like" -> NoticeKind.Reaction
                        "repost" -> NoticeKind.Repost
                        "follow" -> NoticeKind.Follow
                        "mention" -> NoticeKind.Mention
                        "reply", "quote" -> NoticeKind.Reply
                        else -> NoticeKind.Other
                    }
                    val own = if (reason in setOf("mention", "reply", "quote")) blueskyPost(buildJsonObject { put("post", n) }, a.key) else posts[n["reasonSubject"].str]
                    Notice("${a.key}:${n["uri"].str}", a.network, kind, blueskyPerson(n["author"]!!, a.key), own?.text.orEmpty(), time(n["indexedAt"].str), own)
                }
            }
            Network.Misskey -> post("$h/api/i/notifications", buildJsonObject { put("i", a.token); put("limit", 30); oldId?.let { put("untilId", it) } }).list.map { n ->
                val note = n["note"]?.let { misskeyPost(it, a.host, a.key) }
                val kind = when (n["type"].str) {
                    "reply" -> NoticeKind.Reply
                    "mention", "quote" -> NoticeKind.Mention
                    "renote" -> NoticeKind.Repost
                    "reaction" -> NoticeKind.Reaction
                    "follow", "receiveFollowRequest", "followRequestAccepted" -> NoticeKind.Follow
                    else -> NoticeKind.Other
                }
                Notice("${a.key}:${n["id"].str}", a.network, kind, n["user"]?.let { misskeyPerson(it, a.host, a.key) }, note?.text.orEmpty(), time(n["createdAt"].str), note)
            }
            Network.Lemmy -> if (older != null) emptyList() else {
                val replies = get("$h/api/v3/user/replies?sort=New&limit=20&unread_only=false", a.token)["replies"].list
                val mentions = get("$h/api/v3/user/mention?sort=New&limit=20&unread_only=false", a.token)["mentions"].list
                (replies.map { it to NoticeKind.Reply } + mentions.map { it to NoticeKind.Mention }).map { (cv, kind) ->
                    val c = lemmyComment(cv, a.host, a.key)
                    Notice("${a.key}:${kind.name}:${c.nativeId}", a.network, kind, Person(Network.Lemmy, c.authorId, c.author, c.handle, c.avatar, a.host), c.text, c.createdAt, c)
                }
            }
            Network.PeerTube -> if (older != null) emptyList() else Sources.authed(a, renewed) { t ->
                get("$h/api/v1/users/me/notifications?count=20&sort=-createdAt", t)["data"].list.map { n ->
                    val comment = n["comment"]
                    val follow = n["actorFollow"]
                    val video = n["video"]
                    val (kind, who, text) = when {
                        comment != null -> Triple(NoticeKind.Reply, comment["account"], "Commented on ${comment["video"]["name"].str.orEmpty()}")
                        follow != null -> Triple(NoticeKind.Follow, follow["follower"], "")
                        else -> Triple(NoticeKind.Other, video?.get("channel"), "New video: ${video["name"].str.orEmpty()}")
                    }
                    Notice(
                        "${a.key}:${n["id"].str}", a.network, kind,
                        who?.let { Person(Network.PeerTube, "${it["name"].str}@${it["host"].str}", it["displayName"].str ?: it["name"].str.orEmpty(), "@${it["name"].str}@${it["host"].str}", null, a.host) },
                        text, time(n["createdAt"].str),
                    )
                }
            }
            // Newest page only: Loops pages its notifications by cursor, not by the oldest one shown.
            Network.Loops -> if (older != null) emptyList() else Sources.authed(a, renewed) { t ->
                get("$h/api/v1/account/notifications", t)["data"].list.mapNotNull { n ->
                    val type = n["type"].str ?: return@mapNotNull null
                    val kind = when {
                        type == "new_follower" -> NoticeKind.Follow
                        type.endsWith("like") -> NoticeKind.Reaction
                        type.endsWith("share") -> NoticeKind.Repost
                        "comment" in type || "reply" in type -> NoticeKind.Reply
                        else -> NoticeKind.Other
                    }
                    Notice("${a.key}:${n["id"].str}", a.network, kind, n["actor"]?.let { Loops.person(it, a.host, a.key) }, "", time(n["created_at"].str))
                }
            }
            Network.Hubzilla -> emptyList()
            Network.Private -> PrivateNet.notifications(a, older?.at)
            Network.Nostr -> {
                val events = nostrQuery("""{"kinds":[1,6,7],"#p":["${a.token}"],"limit":40${older?.let { ",\"until\":${it.at.epochSeconds - 1}" } ?: ""}}""")
                val profiles = nostrProfiles(events.mapNotNull { it["pubkey"].str }.toSet())
                events.filter { it["pubkey"].str != a.token }.map { e ->
                    val pk = e["pubkey"].str.orEmpty()
                    val kind = when (e["kind"].int) {
                        6 -> NoticeKind.Repost
                        7 -> NoticeKind.Reaction
                        else -> if (e["tags"].list.any { it[0].str == "e" }) NoticeKind.Reply else NoticeKind.Mention
                    }
                    val note = if (e["kind"].int == 1) nostrPost(e, profiles[pk], a.key) else null
                    Notice("${a.key}:${e["id"].str}", a.network, kind, nostrPerson(pk, profiles[pk]), note?.text ?: e["content"].str.orEmpty(), kotlin.time.Instant.fromEpochSeconds(e["created_at"].str?.toLongOrNull() ?: 0), note)
                }
            }
        }
    }

    // ================= publishing =================

    private fun tooLong(a: Account, d: Draft) = if (Limits.over(a, d.text, d.cw)) uiText.textTooLong(networkName(a.network, a.host)) else null

    /** Whether [a] can put photos in a reply: some private networks take them only in posts. */
    fun takesReplyPhotos(a: Account) = PostOptions.photos(a, replying = true) > 0

    /** Why [a] can't publish [d] as it stands, or null if it can. */
    fun blocker(a: Account, d: Draft): String? = PostOptions.blocker(a, d) ?: when {
        a.network == Network.Nostr && a.secret == null -> uiText.needsNostrKey
        a.network == Network.Nostr && d.images.isNotEmpty() -> uiText.nostrNoPhotos
        d.editing != null -> when (a.network) {
            Network.Bluesky -> uiText.blueskyEditUnavailable
            Network.Nostr, Network.PeerTube, Network.Pixelfed, Network.Loops -> uiText.editUnavailable(networkName(a.network, a.host))
            else -> if (d.text.isBlank()) uiText.writeSomething else tooLong(a, d)
        }
        d.poll != null && a.network !in setOf(Network.Mastodon, Network.Misskey) -> uiText.pollUnavailable(networkName(a.network, a.host))
        d.poll != null && d.poll.options.count { it.isNotBlank() } < 2 -> uiText.pollChoices
        d.quote != null && !canQuote(a, d.quote) -> uiText.quoteUnavailable(networkName(a.network, a.host))
        d.replyTo != null && d.images.isNotEmpty() && !takesReplyPhotos(a) -> uiText.replyPhotosUnavailable(networkName(a.network, a.host))
        d.replyTo != null -> if (d.text.isBlank() && d.images.isEmpty()) uiText.writeSomething else tooLong(a, d)
        a.network == Network.PeerTube && d.video == null -> uiText.peerTubeVideo
        a.network == Network.PeerTube && d.title.isNullOrBlank() -> uiText.peerTubeTitle
        a.network == Network.PeerTube -> null
        a.network == Network.Loops && d.video == null -> uiText.loopsVideo
        a.network == Network.Loops -> tooLong(a, d)
        a.network == Network.Pixelfed && d.images.isEmpty() -> uiText.pixelfedPhoto
        a.network == Network.Hubzilla && d.images.size > 1 -> uiText.hubzillaPhotoLimit
        a.network == Network.Lemmy && (d.title.isNullOrBlank() || d.community.isNullOrBlank()) -> uiText.lemmyTitle
        d.text.isBlank() && d.images.isEmpty() -> uiText.writeSomething
        else -> tooLong(a, d)
    }

    /** Networks where a post can be followed by more posts replying to it, as one thread. */
    val threadable = setOf(Network.Mastodon, Network.Bluesky, Network.Misskey, Network.Nostr, Network.Private)

    /** Just enough of a post we published to reply to it: the next part of a thread. */
    private fun posted(a: Account, id: String?, d: Draft, cid: String? = null, author: String = "") = id?.let {
        Post("posted:$it", a.network, "", "", null, kotlin.time.Clock.System.now(), d.text, nativeId = it, host = a.host, cid = cid, authorId = author,
            replyRoot = d.replyTo?.let { r -> r.replyRoot ?: (r.nativeId to r.cid.orEmpty()) })
    }

    /** Publishes [d] as [a] (or saves the edit). Returns the new post where threads can continue from it. */
    fun publish(a: Account, draft: Draft, renewed: Renewed): Post? = try {
        publishOnce(a, draft, renewed, asLink = false)
    } catch (e: Exception) {
        // Servers can refuse a real quote (Mastodon only quotes posts whose author allows it): quote by link instead.
        val q = draft.quote
        if (draft.uploads?.progress?.value != null || q == null || !quotesNatively(a, q) || q.url == null || !canRetryQuoteAsLink(e)) throw e
        publishOnce(a, draft, renewed, asLink = true)
    }

    // A lost response can mean the quote is already live. Only fall back on explicit refusal.
    internal fun canRetryQuoteAsLink(error: Exception) =
        error is HttpError && error.code in setOf(400, 403, 404, 422)

    private fun publishOnce(
        a: Account, draft: Draft, renewed: Renewed, asLink: Boolean,
    ): Post? = Sources.authed(a, renewed, checkActive = { draft.uploads?.checkActive() }) { t ->
        draft.uploads?.checkActive()
        blocker(a, draft)?.let { error(it) }
        // Across networks a quote is the post's link; Alo-ha shows the link as a quote.
        val d = draft.quote?.takeIf { asLink || !quotesNatively(a, it) }?.let { q -> draft.copy(text = draft.text.trimEnd() + "\n\n" + q.url, quote = null) } ?: draft
        d.editing?.let { edit(a, t, it, d); return@authed null }
        val h = "https://${a.host}"
        val uploads = d.uploads ?: PhotoUploads()
        // Blocking federation and media lookups can finish after the author signs out.
        val reply = d.replyTo?.let { localId(a, it) }
        uploads.checkActive()
        fun uploadIds(upload: (ImageAttachment) -> String) =
            uploads.prepare(a, d.images) { kotlinx.serialization.json.JsonPrimitive(upload(it)) }.map { it.str!! }
        val options = d.poll?.options?.filter { it.isNotBlank() }.orEmpty()
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val mediaPath = if (a.network == Network.Pixelfed) "/api/v1/media" else "/api/v2/media"
                val ids = uploadIds { img -> postMultipart(h + mediaPath, listOf("description" to img.alt), img.bytes, "image.jpg", t)["id"].str!! }
                val fields = buildList {
                    add("status" to d.text)
                    PostOptions.visibility(a, d)?.let { add("visibility" to it) }
                    d.lang?.let { add("language" to it) }
                    d.cw?.takeIf { it.isNotBlank() }?.let { add("spoiler_text" to it); add("sensitive" to "true") }
                    reply?.let { add("in_reply_to_id" to it) }
                    d.quote?.let { add("quoted_status_id" to localId(a, it)) } // Mastodon 4.5+
                    ids.forEach { add("media_ids[]" to it) }
                    if (options.isNotEmpty()) {
                        options.forEach { add("poll[options][]" to it) }
                        add("poll[expires_in]" to (d.poll!!.hours * 3600).toString())
                        add("poll[multiple]" to d.poll.multiple.toString())
                    }
                }
                uploads.checkActive()
                val status = postForm("$h/api/v1/statuses", *fields.toTypedArray(), token = t)
                posted(a, status["id"].str, d)?.copy(visibility = status["visibility"].str ?: PostOptions.visibility(a, d))
            }
            Network.Bluesky -> {
                val blobs = uploads.prepare(a, d.images) { img ->
                    postBytes("$h/xrpc/com.atproto.repo.uploadBlob", img.bytes, "image/jpeg", t)["blob"]!!
                }.zip(d.images) { blob, img -> blob to img.alt }
                // shortcut: Bluesky has no free-text CW; the warning goes in front of the text.
                val text = d.cw?.takeIf { it.isNotBlank() }?.let { "CW: $it\n\n${d.text}" } ?: d.text
                val facets = bskyFacets(text) { handle ->
                    uploads.checkActive()
                    runCatching { get("https://public.api.bsky.app/xrpc/com.atproto.identity.resolveHandle?${query("handle" to handle)}")["did"].str }.getOrNull()
                }
                val images = if (blobs.isEmpty()) null else buildJsonObject {
                    put("\$type", "app.bsky.embed.images")
                    putJsonArray("images") { blobs.forEach { (blob, alt) -> add(buildJsonObject { put("image", blob); put("alt", alt) }) } }
                }
                val quoted = d.quote?.let { q -> buildJsonObject { put("uri", q.nativeId); put("cid", q.cid) } }
                val record = buildJsonObject {
                    put("text", text)
                    if (facets.isNotEmpty()) put("facets", facets)
                    put("langs", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(d.lang ?: deviceLanguage())) })
                    when {
                        quoted != null && images != null -> putJsonObject("embed") { put("\$type", "app.bsky.embed.recordWithMedia"); putJsonObject("record") { put("record", quoted) }; put("media", images) }
                        quoted != null -> putJsonObject("embed") { put("\$type", "app.bsky.embed.record"); put("record", quoted) }
                        images != null -> put("embed", images)
                    }
                    d.replyTo?.let { parent ->
                        val (rootUri, rootCid) = parent.replyRoot ?: (parent.nativeId to parent.cid.orEmpty())
                        putJsonObject("reply") {
                            putJsonObject("root") { put("uri", rootUri); put("cid", rootCid) }
                            putJsonObject("parent") { put("uri", parent.nativeId); put("cid", parent.cid) }
                        }
                    }
                }
                uploads.checkActive()
                val r = bskyCreate(a, t, "app.bsky.feed.post", record)
                posted(a, r["uri"].str, d, r["cid"].str)
            }
            Network.Misskey -> {
                val ids = uploadIds { img -> postMultipart("$h/api/drive/files/create", listOf("i" to t, "comment" to img.alt), img.bytes, "image.jpg", null)["id"].str!! }
                val record = buildJsonObject {
                    put("i", t)
                    if (d.text.isNotBlank()) put("text", d.text)
                    d.cw?.takeIf { it.isNotBlank() }?.let { put("cw", it) }
                    PostOptions.visibility(a, d)?.let { put("visibility", it) }
                    reply?.let { put("replyId", it) }
                    d.quote?.let { put("renoteId", localId(a, it)) }
                    if (ids.isNotEmpty()) putJsonArray("fileIds") { ids.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                    if (options.isNotEmpty()) putJsonObject("poll") {
                        putJsonArray("choices") { options.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                        put("multiple", d.poll!!.multiple)
                        put("expiredAfter", d.poll.hours * 3_600_000L)
                    }
                }
                uploads.checkActive()
                val note = post("$h/api/notes/create", record)["createdNote"]
                posted(a, note["id"].str, d)?.copy(visibility = note["visibility"].str ?: PostOptions.visibility(a, d))
            }
            Network.Lemmy -> {
                val uploaded = uploadIds { img -> lemmyUpload(a, t, img.bytes) }
                val pics = uploaded.joinToString("") { "\n\n![]($it)" }
                if (reply != null) {
                    val parent = d.replyTo!!
                    val isComment = parent.id.startsWith("lemmy-c:")
                    // A comment's post id is on the parent's server; find the same post on yours when they differ.
                    val postId = if (!isComment) reply else if (parent.host == a.host) parent.threadId
                        else get("$h/api/v3/comment?id=$reply", t)["comment_view"]["comment"]["post_id"].str
                    uploads.checkActive()
                    post("$h/api/v3/comment/create", buildJsonObject {
                        put("post_id", (postId ?: error(uiText.missingCommentPost)).toInt())
                        if (isComment) put("parent_id", reply.toInt())
                        put("content", d.text + pics)
                    }, t)
                    null
                } else {
                    val community = d.community!!.trim().removePrefix("!").removePrefix("c/")
                    val id = get("$h/api/v3/community?${query("name" to community)}", t)["community_view"]["community"]["id"].int ?: error(uiText.missingCommunity(community, a.host))
                    uploads.checkActive()
                    post("$h/api/v3/post/create", buildJsonObject {
                        put("name", d.title!!.trim())
                        put("community_id", id)
                        // The first photo becomes the post's link (Lemmy's image post); the rest go in the body.
                        uploaded.firstOrNull()?.let { put("url", it) }
                        val body = d.text + uploaded.drop(1).joinToString("") { "\n\n![]($it)" }
                        if (body.isNotBlank()) put("body", body)
                        d.cw?.takeIf { it.isNotBlank() }?.let { put("nsfw", true) }
                    }, t)
                    null
                }
            }
            Network.PeerTube -> if (d.replyTo != null) {
                val parent = d.replyTo
                if (parent.id.startsWith("tube-c:")) {
                    post("$h/api/v1/videos/${parent.threadId}/comments/${parent.nativeId}", buildJsonObject { put("text", d.text) }, t)
                } else {
                    post("$h/api/v1/videos/${parent.nativeId}/comment-threads", buildJsonObject { put("text", d.text) }, t)
                }
                null
            } else {
                val v = d.video!!
                val profile = get("$h/api/v1/users/me", t)
                val channel = profile["videoChannels"][0]["id"].str ?: error(uiText.createChannel(a.host))
                if (v.size != null && MediaFit.videoRoom(profile, null) != null) {
                    uploads.checkActive()
                    val used = try {
                        get("$h/api/v1/users/me/video-quota-used", t)
                    } catch (e: HttpError) {
                        if (e.code == 404) null else throw e
                    }
                    if (MediaFit.tooLarge(v.size, MediaFit.videoRoom(profile, used))) throw MediaTooLarge(uiText.videoOverQuota)
                }
                uploads.checkActive()
                postMultipart(
                    "$h/api/v1/videos/upload",
                    listOfNotNull("channelId" to channel, "name" to d.title!!.trim(), "privacy" to "1", d.text.takeIf { it.isNotBlank() }?.let { "description" to it },
                        d.lang?.let { "language" to it }, d.cw?.takeIf { it.isNotBlank() }?.let { "nsfw" to "true" }),
                    v.body, v.name, t, fileField = "videofile",
                )
                null
            }
            Network.Loops -> {
                val me = a.copy(token = t)
                if (d.replyTo != null) Loops.comment(me, d.replyTo, d.text)
                else d.video!!.let { v -> Loops.upload(me, v.body, v.name, d.text, d.cw?.isNotBlank() == true, d.lang) }
                null
            }
            Network.Hubzilla -> { Hubzilla.publish(a, d, d.replyTo); null }
            Network.Private -> { PrivateNet.publish(a, d.text, d.replyTo, d.cw?.takeIf { it.isNotBlank() }, uploadIds { PrivateNet.upload(a, it.bytes, "image/jpeg", it.alt.ifBlank { null }) }, d.audiences[a.key])["id"].str.let { posted(a, it, d) } }
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val key = a.nostrSecret()
                val tags = buildList {
                    d.replyTo?.let { parent ->
                        val root = parent.replyRoot?.first
                        if (root != null) add(listOf("e", root, "", "root"))
                        add(listOf("e", parent.nativeId, "", if (root != null) "reply" else "root"))
                        add(listOf("p", parent.authorId))
                    }
                    d.quote?.let { add(listOf("q", it.nativeId)); add(listOf("p", it.authorId)) }
                    d.cw?.takeIf { it.isNotBlank() }?.let { add(listOf("content-warning", it)) }
                    Regex("""(?:^|\s)#([\p{L}\p{N}_]+)""").findAll(d.text).forEach { add(listOf("t", it.groupValues[1].lowercase())) }
                }
                val content = d.text + (d.quote?.let { "\n\nnostr:" + bech32("note", it.nativeId) } ?: "")
                val e = NostrSign.event(key, 1, content, tags)
                uploads.checkActive()
                NostrSign.publish(e)
                posted(a, e["id"].str, d, author = a.token)
            }
        }
    }

    private fun edit(a: Account, t: String, p: Post, d: Draft): String? {
        val h = "https://${a.host}"
        val id = localId(a, p)
        when (a.network) {
            Network.Mastodon -> send(
                "$h/api/v1/statuses/$id", "PUT",
                FormBody.Builder().add("status", d.text).add("spoiler_text", d.cw.orEmpty()).apply { d.lang?.let { add("language", it) } }.build(), t,
            )
            Network.Misskey -> post("$h/api/notes/update", buildJsonObject { put("i", t); put("noteId", id); put("text", d.text); d.cw?.let { put("cw", it) } })
            Network.Lemmy -> if (p.id.startsWith("lemmy-c:")) {
                send("$h/api/v3/comment", "PUT", buildJsonObject { put("comment_id", id.toInt()); put("content", d.text) }.toString().toRequestBody("application/json".toMediaType()), t)
            } else {
                send("$h/api/v3/post", "PUT", buildJsonObject { put("post_id", id.toInt()); d.title?.takeIf { it.isNotBlank() }?.let { put("name", it) }; put("body", d.text) }.toString().toRequestBody("application/json".toMediaType()), t)
            }
            Network.Private -> PrivateNet.edit(a, p, d.text, d.cw?.takeIf { it.isNotBlank() })
            else -> error(uiText.editUnavailable(networkName(a.network, a.host)))
        }
        return p.url
    }

    /** Uploads to Lemmy's image host (pict-rs) and returns the image URL. */
    private fun lemmyUpload(a: Account, t: String, bytes: ByteArray): String {
        val r = postMultipart("https://${a.host}/pictrs/image", emptyList(), bytes, "image.jpg", t, fileField = "images[]")
        val file = r["files"][0]["file"].str ?: error(uiText.photoRejected(a.host))
        return "https://${a.host}/pictrs/image/$file"
    }
}

/**
 * Bluesky only links what the post marks: URLs, @mentions (resolved to DIDs) and #tags, as UTF-8 byte ranges.
 * [resolve] turns a handle into a DID; mentions it can't resolve stay plain text.
 */
fun bskyFacets(text: String, resolve: (String) -> String?): kotlinx.serialization.json.JsonArray {
    fun bytes(i: Int) = text.substring(0, i).encodeToByteArray().size
    fun facet(start: Int, end: Int, feature: JsonObject) = buildJsonObject {
        putJsonObject("index") { put("byteStart", bytes(start)); put("byteEnd", bytes(end)) }
        putJsonArray("features") { add(feature) }
    }
    return buildJsonArray {
        Regex("""https?://[^\s]+""").findAll(text).forEach { m ->
            val url = m.value.trimEnd('.', ',', ')', '!', '?', ';', ':', '"', '\'')
            add(facet(m.range.first, m.range.first + url.length, buildJsonObject { put("\$type", "app.bsky.richtext.facet#link"); put("uri", url) }))
        }
        Regex("""(?<=^|\s)@([a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+)""").findAll(text).forEach { m ->
            val handle = m.groupValues[1].trimEnd('.')
            resolve(handle)?.let { did -> add(facet(m.range.first, m.range.first + 1 + handle.length, buildJsonObject { put("\$type", "app.bsky.richtext.facet#mention"); put("did", did) })) }
        }
        Regex("""(?<=^|\s)#([\p{L}\p{N}_]+)""").findAll(text).forEach { m ->
            add(facet(m.range.first, m.range.last + 1, buildJsonObject { put("\$type", "app.bsky.richtext.facet#tag"); put("tag", m.groupValues[1]) }))
        }
    }
}
