package app.marumaru

import kotlinx.coroutines.IO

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
@kotlinx.serialization.Serializable
data class ProfileRef(val network: Network, val host: String, val id: String, val via: String?, val handle: String? = null)
/** [next]: the cursor for their older posts ([Social.profilePosts]); null when there are no more. */
data class Profile(val person: Person, val posts: List<Post>, val next: String? = null)
/** [next]: each network's cursor for more posts; a network with no more drops out. */
data class SearchResults(val posts: List<Post>, val people: List<Person>, val errors: List<String>, val feeds: List<Showcase> = emptyList(), val next: Map<Network, String> = emptyMap())
class ImageAttachment(val bytes: ByteArray, val alt: String)

/** A video to upload (PeerTube), streamed from the picker so it never sits in memory. */
class VideoAttachment(val body: Upload, val name: String)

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
)

object Social {

    /** The account that should act on [p]: the one that fetched it, else one on the same server, else any account on that network. */
    fun accountFor(p: Post, accounts: List<Account>): Account? =
        // A private network's posts are reachable only by your account on that network.
        if (p.network.client.federation == Federation.None) accounts.firstOrNull { it.network == p.network && it.host == p.host } else
        accounts.firstOrNull { it.key == p.via }
            ?: accounts.firstOrNull { it.network == p.network && it.preferred }
            ?: accounts.firstOrNull { it.network == p.network && it.host == p.host }
            // Then any account that can reach it: its own network's first, then fediverse accounts through federation.
            ?: actors(p, accounts).firstOrNull()

    /** ActivityPub networks: their posts can be looked up, liked, boosted and replied to from any of them. */
    val fediverse get() = fediverseNetworks

    fun canActOn(a: Account, p: Post) =
        if (p.network.client.federation == Federation.None || a.network.client.federation == Federation.None) a.network == p.network && a.host == p.host
        else a.network == p.network || (a.network.client.reachRank != null && p.network in fediverse)

    private fun nativeQuotes(n: Network) = n.client.capabilities(null).nativeQuotes

    /** [a] can quote [q] the network's own way (a real quote post). */
    fun quotesNatively(a: Account, q: Post) = nativeQuotes(a.network) && canActOn(a, q)

    /** [a] can quote [q]: natively, or across networks as a link MaruMaru shows as a quote. Private posts never leave. */
    fun canQuote(a: Account, q: Post) = q.network.client.federation != Federation.None && a.network.client.capabilities(a).canWrite &&
        (quotesNatively(a, q) || ((nativeQuotes(a.network) || a.network.client.federation == Federation.None) && q.url != null))

    /** Accounts that can quote [q], native quoters first. */
    fun quoters(q: Post, accounts: List<Account>) = accounts.filter { canQuote(it, q) }.sortedBy { !quotesNatively(it, q) }

    /** Every account that can interact with [p]: its own network's first, then other fediverse accounts. */
    fun actors(p: Post, accounts: List<Account>): List<Account> =
        accounts.filter { canActOn(it, p) }.sortedWith(compareBy({ it.network != p.network }, { it.network.client.reachRank ?: 9 }))

    private fun Network.tl() = client.timeline ?: error("$label has no posts.")

    /** [p]'s id as seen from [a]'s server, fetching it through federation if the post lives elsewhere. */
    suspend fun localId(a: Account, p: Post): String = a.network.tl().idOn(a, p)

    // ================= actions =================

    /** Lemmy: votes [p] up (1), down (-1) or takes the vote back (0). */
    suspend fun setVote(a: Account, p: Post, score: Int) = LemmyClient.vote(a, p, score)

    suspend fun setLiked(a: Account, p: Post, on: Boolean): Post = a.network.tl().like(a, p, on)
    suspend fun setReposted(a: Account, p: Post, on: Boolean): Post = a.network.tl().repost(a, p, on)
    suspend fun setFollowing(a: Account, person: Person, on: Boolean): Person = a.network.tl().follow(a, person, on)

    /** Lemmy: whether [a] follows community [name] (name@server), and following or leaving it. */
    suspend fun communityFollowed(a: Account, name: String): Boolean = LemmyClient.communityFollowed(a, name)

    suspend fun followCommunity(a: Account, name: String, on: Boolean) = LemmyClient.followCommunity(a, name, on)

    /** Someone known by their ActivityPub address: a Hubzilla channel, or an author in a group's outbox. */
    internal suspend fun apProfile(ref: ProfileRef, withPosts: Boolean): Profile {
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

    suspend fun thread(p: Post, a: Account?): Thread {
        // A hub's own items have URL ids: read them through its API when signed in there, before the ActivityPub fallback.
        if (p.network == Network.Hubzilla && a?.network == Network.Hubzilla && a.host == p.host) return HubzillaClient.ownThread(a, p)
        // Read straight from ActivityPub (a group's outbox): its replies come the same way.
        if (p.nativeId.startsWith("http")) return Thread(emptyList(), p, runCatching { Ap.replies(p.nativeId, p.network) }.getOrDefault(emptyList()).map { it to 1 })
        return p.network.tl().thread(p, a)
    }

    /** One page of replies to [p] on the networks that page them; [cursor] is the previous page's [Thread.next]. */
    suspend fun moreReplies(p: Post, a: Account?, cursor: String?) = p.network.tl().moreReplies(p, a, cursor)

    // ================= profiles =================

    /**
     * A person and their posts. The requests a network needs run side by side, not one after another. With
     * [withPosts] false only the person is fetched (and whether you follow them), for a follow button or a header.
     */
    suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean = true): Profile =
        // Anyone known only by their ActivityPub address (Hubzilla channels, authors in a group's outbox).
        if (ref.id.startsWith("http")) apProfile(ref, withPosts) else ref.network.tl().profile(ref, a, withPosts)

    /**
     * A page of [ref]'s posts: the newest with [cursor] null, then each older page from the one before's [Page.next].
     * For Mastodon, [ref] holds the id the profile resolved to (it can differ from the one a relayed post carried).
     */
    suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page =
        if (ref.id.startsWith("http")) Ap.outbox(ref.id, ref.network, cursor, topOnly = false) else ref.network.tl().profilePosts(ref, a, cursor)

    // ================= search =================

    /**
     * Searches every network, or only [only] (a trend tapped on that network's Discover tab), from your own server
     * where you have one. [onPart] gets each network's results (and each network's feeds) as they answer.
     */
    suspend fun search(q: String, accounts: List<Account>, only: Network? = null, onPart: suspend (SearchResults) -> Unit = {}): SearchResults = kotlinx.coroutines.coroutineScope {
        val jobs: List<Pair<Network, suspend () -> Pair<Page, List<Person>>>> = publicNetworks.filter { only == null || it == only }.map { n ->
            val a = accounts.firstOrNull { it.network == n }
            n to suspend { searchOne(n, a, q) }
        }
        val feeds = publicNetworks.filter { only == null || it == only }.map { n ->
            async(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { Discover.searchFeeds(n, q, accounts.firstOrNull { it.network == n }) }.getOrDefault(emptyList())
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
    private suspend fun searchOne(n: Network, a: Account?, q: String): Pair<Page, List<Person>> = kotlinx.coroutines.coroutineScope {
        val people = async(kotlinx.coroutines.Dispatchers.IO) { runCatching { n.tl().searchPeople(a?.host ?: Browse.host(n), a, q) }.getOrDefault(emptyList()) }
        searchPosts(n, a, q, null) to people.await()
    }

    /** One page of posts matching [q] on [n]; [cursor] is the previous page's [Page.next]. [host]: search that server instead of yours. */
    suspend fun searchPosts(n: Network, a0: Account?, q: String, cursor: String?, host: String? = null): Page {
        // Your account only counts there if it lives there.
        val a = a0?.takeIf { host == null || it.host == host }
        return n.tl().searchPosts(host ?: a?.host ?: Browse.host(n), a, q, cursor)
    }

    // ================= notifications =================

    /** [a]'s notifications, newest first; with [older], the page before that one (empty when a network can't page back). */
    suspend fun notifications(a: Account, older: Notice? = null): List<Notice> = a.network.client.notifications(a, older)

    // ================= publishing =================

    fun charLimit(n: Network) = n.client.capabilities(null).charLimit

    /** Bluesky counts user-perceived characters, not UTF-16 units. */
    fun length(text: String): Int = graphemeCount(text)

    /** Why [a] can't publish [d] as it stands, or null if it can. */
    fun blocker(a: Account, d: Draft): String? {
        val caps = a.network.client.capabilities(a)
        val name = networkName(a.network, a.host)
        return when {
            !caps.canWrite -> "Add your $name private key in Accounts to post"
            caps.maxImages == 0 && d.images.isNotEmpty() -> "Photos can't be attached to $name posts yet"
            d.editing != null -> if (!caps.edits) "$name posts can't be edited from here" else if (d.text.isBlank()) "Write something first" else null
            d.poll != null && !caps.polls -> "$name doesn't support polls"
            d.poll != null && d.poll.options.count { it.isNotBlank() } < 2 -> "A poll needs two choices"
            d.quote != null && !canQuote(a, d.quote) -> "$name can't quote this"
            d.replyTo != null -> if (d.text.isBlank() && d.images.isEmpty()) "Write something first" else null
            caps.needsPhoto && d.images.isEmpty() -> "$name needs a photo"
            caps.maxImages?.let { d.images.size > it } == true -> "$name takes ${if (caps.maxImages == 1) "one picture" else "${caps.maxImages} pictures"} per post from apps"
            caps.needsTitleAndCommunity && (d.title.isNullOrBlank() || d.community.isNullOrBlank()) -> "$name needs a title and community"
            caps.needsVideo && d.video == null -> "$name needs a video"
            caps.needsTitle && d.title.isNullOrBlank() -> "$name needs a title"
            caps.needsVideo -> if (length(d.text) > caps.charLimit) "Too long for $name" else null
            d.text.isBlank() && d.images.isEmpty() -> "Write something first"
            length(d.text) > caps.charLimit -> "Too long for $name"
            else -> null
        }
    }

    /** Whether a post on [n] can be followed by more posts replying to it, as one thread. */
    fun threadable(n: Network) = n.client.capabilities(null).threads

    /** Just enough of a post we published to reply to it: the next part of a thread. */
    internal fun posted(a: Account, id: String?, d: Draft, cid: String? = null, author: String = "") = id?.let {
        Post("posted:$it", a.network, "", "", null, kotlin.time.Clock.System.now(), d.text, nativeId = it, host = a.host, cid = cid, authorId = author,
            replyRoot = d.replyTo?.let { r -> r.replyRoot ?: (r.nativeId to r.cid.orEmpty()) })
    }

    /** Publishes [d] as [a] (or saves the edit). Returns the new post where threads can continue from it. */
    suspend fun publish(a: Account, draft: Draft): Post? = try {
        publishOnce(a, draft, asLink = false)
    } catch (e: Exception) {
        // Servers can refuse a real quote (Mastodon only quotes posts whose author allows it): quote by link instead.
        val q = draft.quote
        if (q == null || !quotesNatively(a, q) || q.url == null) throw e
        publishOnce(a, draft, asLink = true)
    }

    private suspend fun publishOnce(a: Account, draft: Draft, asLink: Boolean): Post? {
        blocker(a, draft)?.let { error(it) }
        // Across networks a quote is the post's link; MaruMaru shows the link as a quote.
        val d = draft.quote?.takeIf { asLink || !quotesNatively(a, it) }?.let { q -> draft.copy(text = draft.text.trimEnd() + "\n\n" + q.url, quote = null) } ?: draft
        val tl = a.network.tl()
        d.editing?.let { tl.edit(a, it, d); return null }
        return tl.publish(a, d, d.replyTo?.let { tl.idOn(a, it) })
    }
}
