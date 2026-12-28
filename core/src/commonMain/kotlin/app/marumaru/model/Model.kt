package app.marumaru.model

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import app.marumaru.config.Brand
import app.marumaru.config.Has
import app.marumaru.i18n.uiText
import kotlin.time.Instant
import kotlinx.serialization.Serializable

enum class Layout { Adaptive, Timeline, Gallery, Grid, Cards, Compact, Video, Shorts }

enum class Network(
    val label: String,
    val badge: String,
    val argb: Long,
    val nativeLayout: Layout,
) {
    Bluesky("Bluesky", "B", 0xFF1185FE, Layout.Timeline),
    Mastodon("Mastodon", "M", 0xFF6364FF, Layout.Timeline),
    Misskey("Misskey", "Mi", 0xFF86B300, Layout.Timeline),
    Pixelfed("Pixelfed", "P", 0xFFE0306F, Layout.Gallery),
    Lemmy("Lemmy", "L", 0xFF00A57A, Layout.Timeline),
    PeerTube("PeerTube", "T", 0xFFF1680D, Layout.Video),
    Nostr("Nostr", "N", 0xFF9B4FD6, Layout.Timeline),
    Friendica("Friendica", "F", 0xFF1872A2, Layout.Timeline),
    Hubzilla("Hubzilla", "H", 0xFF43488A, Layout.Timeline),
    /** Short vertical video, TikTok-style, from Pixelfed's maker; federated over ActivityPub. */
    Loops("Loops", "Lo", 0xFFF0285A, Layout.Shorts),
    /** Someone's own network, added by address ([PrivateNet]). */
    Private("Private", "Pv", 0xFF5C6B7A, Layout.Timeline),
}


/** Networks with public servers: Discover, All, sign-in lists. Private networks are added by address instead. */
val publicNetworks = Brand.networks.map { Network.valueOf(it) }

/** Those and, where the app has them, private networks: every kind of account people can add. */
val networks = publicNetworks + listOfNotNull(Network.Private.takeIf { Brand.PRIVATE_NETWORKS || Brand.PRIVATE_SERVER.isNotEmpty() })

@Serializable
data class Media(
    val url: String,
    val thumb: String?,
    val aspect: Float?,
    val sensitive: Boolean = false,
    val video: Boolean = false,
    val durationSec: Int? = null,
    val alt: String? = null,
    val blurHash: String? = null,
) {
    /** Some servers repeat the movie URL as its own thumbnail. Never pass it to an image loader. */
    val preview: String? get() = thumb?.takeIf {
        // Fragments are never sent to the server and cannot identify a smaller image.
        val target = it.substringBefore('#')
        target.isNotBlank() && target != url.substringBefore('#') && (!video || when (target.substringBefore('?').substringAfterLast('.').lowercase()) {
            "mp4", "webm", "m3u8", "mov", "m4v", "mpd" -> false
            else -> true
        })
    }

    /** Speculative callers have no reveal state. The visible row passes its actual cover decision. */
    fun feedImage(savingData: Boolean, hidden: Boolean = sensitive): String? = when {
        // Even a cached thumbnail would reveal colors behind a cover.
        hidden -> null
        video || savingData -> preview
        url.substringBefore('#').substringBefore('?').endsWith(".gif", ignoreCase = true) -> url
        else -> preview ?: url
    }
}

enum class Recommendation { Topic, Timeline, Discovery }

@Serializable
data class Post(
    val id: String,
    val network: Network,
    val author: String,
    val handle: String,
    val avatar: String?,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant,
    val text: String,
    val title: String? = null,
    val cw: String? = null,
    val media: List<Media> = emptyList(),
    val url: String? = null,
    val replies: Int? = null,
    val forwards: Int? = null,
    val appreciations: Int? = null,
    /** Lemmy keeps up and down votes apart ([appreciations] is the score, up minus down). */
    val upvotes: Int? = null,
    val downvotes: Int? = null,
    /** You voted it down (Lemmy). */
    val disliked: Boolean = false,
    val repostBy: String? = null,
    /** Who reposted it, as a handle (repostBy is their display name): a repost by someone you blocked is hidden too. */
    val repostByHandle: String? = null,
    val isReply: Boolean = false,
    val community: String? = null,
    /** The id this post has on [host]'s API: status id, AT-URI, note id, post id, video uuid, event id. */
    val nativeId: String = "",
    /** Server the post was fetched from (bare hostname). */
    val host: String = "",
    /** Account.key of the account whose timeline delivered this post; actions run as that account. */
    val via: String? = null,
    /** What a profile lookup needs on [host]: account id, DID, user id, name@host, channel handle, pubkey. */
    val authorId: String = "",
    val cid: String? = null, // Bluesky record CID, needed to like/repost/reply
    val visibility: String? = null, // Original network audience for replies and restricted sharing.
    val replyRoot: Pair<String, String>? = null, // Bluesky thread root (uri, cid) when this post is itself a reply
    val liked: Boolean = false,
    val reposted: Boolean = false,
    val likeRef: String? = null, // Bluesky like-record URI or Nostr reaction id, needed to undo
    val repostRef: String? = null, // Bluesky repost-record URI, needed to undo
    /** The body as the network wrote it (HTML, Markdown/MFM or plain); [text] is its plain-text form for search and filters. */
    val body: String = "",
    val format: TextFormat = TextFormat.Plain,
    /** Custom emoji shortcode -> image URL, for the body and the author's name. */
    val emojis: Map<String, String> = emptyMap(),
    /** Links over ranges of [body] when the network marks them separately (Bluesky facets). */
    val links: List<LinkSpan> = emptyList(),
    /** Marked adult/NSFW by its author or network, beyond individual sensitive media. */
    val nsfw: Boolean = false,
    /** BCP-47 language code: from the network when it says, otherwise detected on the device. */
    val lang: String? = null,
    val poll: Poll? = null,
    val bookmarked: Boolean = false,
    /** Lemmy comments: the id of the post they belong to, needed to reply to them. */
    val threadId: String? = null,
    /** Handle of the person this replies to, shown as "Replying to @…" so replies don't read as new posts. */
    val replyingTo: String? = null,
    /** The post this one quotes, shown as a card inside it (one level deep). */
    val quoted: Post? = null,
    /** The post this replies to, when the feed sent it along; shown above it in feeds so the reply has its context. */
    val parent: Post? = null,
    /** View count, where the network reports one (PeerTube). */
    val views: Int? = null,
    /** A link preview card (Bluesky external embed, Mastodon card). */
    val card: LinkCard? = null,
    /** Emoji reactions (Misskey and forks): most used first. */
    val reactions: List<Reaction> = emptyList(),
    /** Worked out on the device ([Classify]): [Topics] ids, an [Emotions] id, what's in the pictures, and detected nudity. */
    val topics: Set<String> = emptySet(),
    val emotion: String? = null,
    val imageLabels: List<String> = emptyList(),
    val nudity: Boolean = false,
    /** Its pictures haven't been checked on the device yet; they stay covered until they are. */
    val picturesPending: Boolean = false,
    /** Found sensitive after it was already on screen: its media stays covered rather than the post disappearing (and the feed jumping). */
    val covered: Boolean = false,
    /** [covered] only because its pictures couldn't be checked (they didn't load in time, say), not because of what's in them. */
    val unchecked: Boolean = false,
    /** Lemmy: comments are closed / it's pinned in its community (shown to the community's moderators). */
    val locked: Boolean = false,
    val featured: Boolean = false,
    /** Only set by a mapper with evidence that this original post is public and not a quote. */
    val publicUri: String? = null,
    /** The group (Friendica group, Hubzilla forum) whose feed this came from; [community] holds its name@server. */
    val groupUrl: String? = null,
    @kotlinx.serialization.Transient val recommendation: Recommendation? = null,
) {
    val sensitive get() = nsfw || nudity || media.any { it.sensitive }

    /** The author's server, from the handle (`@user@host`), or the Bluesky handle's domain. */
    val authorDomain get() = authorAddress(network, handle, host).substringAfterLast('@')
}

@Serializable
data class PollOption(val title: String, val votes: Int?)

@Serializable
data class Poll(
    val id: String,
    val options: List<PollOption>,
    val multiple: Boolean,
    @Serializable(with = InstantSerializer::class) val expiresAt: Instant?,
    val voted: Set<Int> = emptySet(),
    val voters: Int? = null,
) {
    val expired get() = expiresAt?.let { it < kotlin.time.Clock.System.now() } == true
}

/** Key for hiding a person everywhere, whichever server their posts come through. */
fun personKey(n: Network, handle: String) = "${n.name}:${handle.removePrefix("@").lowercase()}"

/** The same, by full address: a server's own users ("@bob" on Mastodon) get the server they were read from. */
fun personKey(n: Network, handle: String, host: String) = personKey(n, authorAddress(n, handle, host))

/**
 * Who someone is, as name@server, lowercase. ActivityPub servers name their own users without the server ("bob"),
 * so [host] (where the post or profile was read) fills it in; other networks keep their handle as it is.
 */
fun authorAddress(n: Network, handle: String, host: String) =
    handle.removePrefix("@").lowercase().let { if ('@' in it || n !in fediverseNetworks || host.isEmpty()) it else "$it@${host.lowercase()}" }

/** ActivityPub networks: one person is one address on all of them. */
val fediverseNetworks = setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Hubzilla, Network.Misskey, Network.Lemmy, Network.PeerTube, Network.Loops)

/** A community or group however it's written ("c/name@host", "!name@host", "@name@host"): name@host, lowercase. */
fun communityKey(c: String) = c.trim().lowercase().removePrefix("!").removePrefix("c/").removePrefix("@")

data class Person(
    val network: Network,
    val id: String,
    val name: String,
    val handle: String,
    val avatar: String?,
    val host: String,
    val bio: String = "",
    val followers: Int? = null,
    val following: Int? = null,
    val posts: Int? = null,
    val isFollowing: Boolean? = null, // null when unknown or not signed in
    val followRef: String? = null, // Bluesky follow-record URI, needed to unfollow
    val via: String? = null,
    /** The bio as the network wrote it (HTML, MFM), drawn with links, formatting and custom emoji; [bio] is plain. */
    val bioBody: String = "",
    val bioFormat: TextFormat = TextFormat.Plain,
    val emojis: Map<String, String> = emptyMap(),
) {
    /** The bio shaped as a post, so it renders with the same rich-text code. */
    fun asPost() = Post(
        "bio:$network:$id", network, name, handle, avatar, Epoch, bio,
        body = bioBody.ifBlank { bio }, format = if (bioBody.isBlank()) TextFormat.Plain else bioFormat, emojis = emojis, host = host,
    )
}

enum class NoticeKind(val label: String) { Mention("Mentions"), Reply("Replies"), Reaction("Likes and reactions"), Repost("Reposts"), Follow("Follows"), Other("Other") }

data class Notice(
    val id: String,
    val network: Network,
    val kind: NoticeKind,
    val who: Person?,
    val text: String,
    val at: Instant,
    val post: Post? = null,
)

enum class CwMode { Collapse, Show, Hide }
enum class Sort { Latest, Top }
enum class Spacing { Compact, Default, Roomy }
enum class MediaMode { Full, Thumbnails, Hidden }
enum class Marker { Badge, Stripe, Name, None }
enum class TimeStyle { Relative, Absolute }
enum class TextFallback { QuoteCard, Hide }
enum class AvatarShape { Circle, Rounded }
enum class ThemeMode { System, Light, Dark, AMOLED }

/** The theme a new install starts with. */
val startTheme = when (Brand.START_THEME) { "light" -> ThemeMode.Light; "dark" -> ThemeMode.Dark; "black" -> ThemeMode.AMOLED; else -> ThemeMode.System }

/** Extra rules for posts delivered through a particular account. Existing device-wide rules
 * and safety lists still apply, including to public posts with no owning account. */
@Serializable
data class ContentRules(
    val muted: List<String> = emptyList(),
    val hiddenTopics: Set<String> = emptySet(),
    val hiddenEmotions: Set<String> = emptySet(),
) {
    val hasLabels get() = hiddenTopics.isNotEmpty() || hiddenEmotions.isNotEmpty()

    fun hidesText(text: String) = muted.any { it.isNotBlank() && text.contains(it, ignoreCase = true) }

    fun hides(p: Post, trusted: Boolean) =
        (!trusted && (p.topics.any { it in hiddenTopics } || p.emotion in hiddenEmotions)) ||
            muted.any { w ->
                w.isNotBlank() && (p.text.contains(w, ignoreCase = true) || p.title?.contains(w, ignoreCase = true) == true ||
                    p.cw?.contains(w, ignoreCase = true) == true || p.imageLabels.any { it.equals(w, ignoreCase = true) })
            }
}

@Serializable
data class FilterSpec(
    val networks: Set<Network> = Network.entries.toSet(),
    val reposts: Boolean = true,
    val replies: Boolean = true,
    val mediaOnly: Boolean = false,
    val cw: CwMode = CwMode.Collapse,
    val sort: Sort = Sort.Latest,
    val muted: List<String> = emptyList(),
    /** Sensitive / NSFW posts are hidden unless this is turned on in Settings. */
    val showSensitive: Boolean = false,
    /** Language codes whose posts are hidden. */
    val hiddenLanguages: Set<String> = emptySet(),
    /** Servers whose people and posts are hidden on every network, signed in or not. */
    val blockedDomains: Set<String> = emptySet(),
    /** People hidden everywhere ([personKey]); blocks and mutes also go to their server when you have an account there. */
    val hiddenPeople: Set<String> = emptySet(),
    /** Communities and groups hidden everywhere ([communityKey]); also blocked on your Lemmy accounts. */
    val blockedCommunities: Set<String> = emptySet(),
    /** [Topics] and [Emotions] ids whose posts and comments are hidden. */
    val hiddenTopics: Set<String> = emptySet(),
    val hiddenEmotions: Set<String> = emptySet(),
    /**
     * Trusted people ([personKey]) and servers (domains, private networks included): their posts and comments skip
     * sensitive-content hiding, nudity detection, topic and emotion filters, and your comment rules.
     */
    val trustedPeople: Set<String> = emptySet(),
    val trustedServers: Set<String> = emptySet(),
    /** Blocks, mutes and muted words set on each signed-in account's own network, by Account.key ([AccountSync]). */
    val fromAccounts: Map<String, AccountBlocks> = emptyMap(),
    val accountContent: Map<String, ContentRules> = emptyMap(),
) {
    private val global by lazy { ContentRules(muted, hiddenTopics, hiddenEmotions) }
    fun rules(key: String?) = if (key == null) global else accountContent[key] ?: ContentRules()
    fun withRules(key: String?, rules: ContentRules) = when {
        key == null -> copy(muted = rules.muted, hiddenTopics = rules.hiddenTopics, hiddenEmotions = rules.hiddenEmotions)
        rules == ContentRules() -> copy(accountContent = accountContent - key)
        else -> copy(accountContent = accountContent + (key to rules))
    }

    fun hidesContent(p: Post, key: String?): Boolean {
        val trusted = trusts(p)
        return global.hides(p, trusted) || (key != null && accountContent[key]?.hides(p, trusted) == true)
    }

    /** Every account's blocks together, built once per filter. */
    private val accountBlocks by lazy { AccountBlocks.merge(fromAccounts.values) }

    /** Hidden because of a block, mute or muted word on one of your accounts. */
    fun blockedByAccounts(p: Post) = accountBlocks.hides(p)

    /** Fediverse addresses hidden here, whichever ActivityPub network they were hidden from. */
    private val hiddenAddresses by lazy {
        hiddenPeople.mapNotNullTo(HashSet()) { k ->
            k.substringAfter(':').takeIf { '@' in it && runCatching { Network.valueOf(k.substringBefore(':')) }.getOrNull() in fediverseNetworks }
        }
    }

    /**
     * Whether someone is hidden: by you here (on any ActivityPub network, if fediverse), by their server being blocked
     * here, or by a block or mute on one of your accounts. [id] is the network's own id for them (a Bluesky DID).
     */
    fun hidesAuthor(n: Network, handle: String, host: String, id: String = ""): Boolean {
        val addr = authorAddress(n, handle, host)
        return personKey(n, handle) in hiddenPeople || personKey(n, addr) in hiddenPeople ||
            (n in fediverseNetworks && addr in hiddenAddresses) ||
            (n != Network.Nostr && n != Network.Private && domainBlocked(addr.substringAfterLast('@'), blockedDomains)) ||
            accountBlocks.hidesAuthor(n, handle, host, id)
    }

    /** Reposts by someone whose reposts one of your accounts mutes (Misskey's renote mute). */
    fun mutesRepostsBy(n: Network, handle: String, host: String) = authorAddress(n, handle, host) in accountBlocks.reposters

    /**
     * A notification from someone hidden, or about a post that would be hidden for its words: left out of the inbox
     * and never shown as a phone notification.
     */
    fun hidesNotice(n: Notice): Boolean {
        // Some networks send just a summary with no post or actor. Notification IDs include the
        // complete account key, which can itself contain colons.
        val key = n.post?.via ?: n.who?.via ?: accountContent.keys.firstOrNull { n.id.startsWith("$it:") }
        return n.who?.let { hidesAuthor(it.network, it.handle, it.host, it.id) } == true ||
            n.post?.passesContent(this, key) == false ||
            global.hidesText(n.text) || (key != null && accountContent[key]?.hidesText(n.text) == true) ||
            accountBlocks.hidesText(n.text)
    }

    /** Every server blocked here or on one of your accounts. */
    fun blockedServers() = blockedDomains + accountBlocks.servers

    /** A community or group blocked here or on an account, or on a blocked server. */
    fun hidesCommunity(c: String?) = c != null && communityKey(c).let { k ->
        k in blockedCommunities || k in accountBlocks.communityKeys || domainBlocked(k.substringAfterLast('@'), blockedServers())
    }

    /** A group or community suggested in Discover or search that you've blocked: not suggested. */
    fun hidesShowcase(s: Showcase) = (s.kind == "community" || s.kind == "group") && hidesCommunity(s.name.ifBlank { null })

    /** With sensitive content off, [p] is left out: marked sensitive by its author or network, or found so on the device. */
    fun hidesSensitive(p: Post) = Has.client.hides(p) || (!showSensitive && !trusts(p) && p.sensitive)

    /** Trust can bypass personal filters, but never mandatory checks for marked or mature material. */
    fun skipsClassification(p: Post) = Has.client.sensitiveContent && trusts(p)

    fun trusts(p: Post) = personKey(p.network, p.handle) in trustedPeople || personKey(p.network, p.handle, p.host) in trustedPeople ||
        (if (p.network == Network.Private) p.host in trustedServers else domainBlocked(p.authorDomain, trustedServers))
}

/** What [Classify] can tell a post is about, by id. Pictures count too (a photo of a cat is Animals). */
val Topics by derivedStateOf {
    linkedMapOf(
        "news" to uiText.topicNews,
        "tech" to uiText.topicTech,
        "science" to uiText.topicScience,
        "gaming" to uiText.topicGaming,
        "sports" to uiText.topicSports,
        "music" to uiText.topicMusic,
        "film" to uiText.topicFilm,
        "art" to uiText.topicArt,
        "books" to uiText.topicBooks,
        "food" to uiText.topicFood,
        "animals" to uiText.topicAnimals,
        "nature" to uiText.topicNature,
        "travel" to uiText.topicTravel,
        "fashion" to uiText.topicFashion,
        "health" to uiText.topicHealth,
        "money" to uiText.topicMoney,
        "crypto" to uiText.topicCrypto,
        "humor" to uiText.topicHumor,
        "religion" to uiText.topicReligion,
        "adult" to uiText.topicAdult,
    )
}

/** How a post or comment comes across, by id (neutral ones get none). */
val Emotions by derivedStateOf {
    linkedMapOf(
        "joy" to uiText.emotionJoy,
        "funny" to uiText.emotionFunny,
        "love" to uiText.emotionLove,
        "sad" to uiText.emotionSad,
        "fear" to uiText.emotionFear,
        "anger" to uiText.emotionAnger,
    )
}

enum class RuleAction(val label: String, val detail: String) {
    Hide("Hide them", "Only you stop seeing them."),
    Remove("Remove them", "Hidden for everyone on Bluesky and deleted on PeerTube; elsewhere only hidden from you."),
}

/** Crowd control: what's not welcome in replies to your own posts, and what happens to it. */
@Serializable
data class CommentRules(
    val on: Boolean = false,
    val noImages: Boolean = false,
    val noLinks: Boolean = false,
    val topics: Set<String> = emptySet(),
    val emotions: Set<String> = emptySet(),
    val action: RuleAction = RuleAction.Hide,
    /** Also hide such comments under other people's posts (only from you; they aren't yours to remove). */
    val everywhere: Boolean = true,
) {
    /** Why [p] breaks the rules, or null when it's welcome. */
    fun broken(p: Post): String? = when {
        !on -> null
        noImages && p.media.isNotEmpty() -> "has a picture or video"
        noLinks && (p.card != null || webLink.containsMatchIn(p.text)) -> "has a link"
        p.emotion in emotions -> Emotions[p.emotion]!!.lowercase()
        else -> p.topics.firstOrNull { it in topics }?.let { "about ${Topics[it]!!.lowercase()}" }
    }
}

private val webLink = Regex("""https?://|www\.""", RegexOption.IGNORE_CASE)

class Comments(val list: List<Pair<Post, Int>>, val ruled: Int)

/**
 * The comments to show: your global filters apply to comments too (a hidden comment takes its replies with it),
 * [ruled] ones broke your crowd-control rules unless you chose to see them, and [picked] chips (topic or emotion
 * ids) narrow the rest to matching comments, listed flat.
 */
fun pickComments(replies: List<Pair<Post, Int>>, filter: FilterSpec, ruled: Map<String, String>, showRuled: Boolean, picked: Set<String>): Comments {
    val f = filter.copy(networks = Network.entries.toSet(), reposts = true, replies = true, mediaOnly = false)
    // A reply whose pictures are still being checked waits like a hidden one, its replies with it, so none of them
    // shows under the wrong comment in the meantime.
    var list = replies.withoutSubtrees { p -> p.picturesPending || listOf(p).filtered(f, keepOrder = true).isEmpty() || (!showRuled && p.id in ruled) }
    if (picked.isNotEmpty()) list = list.filter { (p, _) -> p.emotion in picked || p.topics.any { it in picked } }.map { it.first to 1 }
    return Comments(list, if (showRuled) 0 else replies.count { it.first.id in ruled })
}

/** Emotion and topic ids found in [replies], most common first: the chips above a post's comments. */
fun commentLabels(replies: List<Pair<Post, Int>>): List<Pair<String, Int>> =
    replies.flatMap { (p, _) -> listOfNotNull(p.emotion) + p.topics }.groupingBy { it }.eachCount().entries
        .sortedByDescending { it.value }.map { it.key to it.value }

fun labelName(id: String) = Emotions[id] ?: Topics[id] ?: id

/** Drops replies matching [hide] together with everything under them, so nothing is left answering a missing comment. */
fun List<Pair<Post, Int>>.withoutSubtrees(hide: (Post) -> Boolean): List<Pair<Post, Int>> {
    var cut = Int.MAX_VALUE
    return filter { (p, d) ->
        if (d <= cut) cut = Int.MAX_VALUE
        if (cut == Int.MAX_VALUE && hide(p)) cut = d
        cut == Int.MAX_VALUE
    }
}

fun domainBlocked(domain: String, blocked: Set<String>) = blocked.any { domain == it || domain.endsWith(".$it") }

/**
 * An extra feed a network offers beyond the home timeline: a Bluesky custom feed or list, a Mastodon list or
 * followed tag, a Misskey antenna or channel, a Lemmy community, a PeerTube channel. Pinned ones become Home tabs.
 */
@Serializable
data class FeedSource(val account: String, val network: Network, val kind: String, val param: String, val title: String, val subtitle: String = "") {
    val key get() = "$account|$kind|$param"
}

@Serializable
data class DisplaySpec(
    val layout: Layout = Layout.Timeline,
    val textSize: Int = 15,
    val spacing: Spacing = Spacing.Default,
    val media: MediaMode = MediaMode.Full,
    val blurSensitive: Boolean = true,
    val marker: Marker = Marker.Badge,
    val counts: Boolean = true,
    val time: TimeStyle = TimeStyle.Relative,
    val textPosts: TextFallback = TextFallback.QuoteCard,
    val avatar: AvatarShape = AvatarShape.Circle,
    val theme: ThemeMode = startTheme,
)

/**
 * A saved Home view: only how the feed looks. It never decides which networks or posts appear;
 * that is the single global [FilterSpec]. `baseDisplay` is what Reset returns to.
 */
@Serializable
data class ViewSpec(
    val name: String,
    val display: DisplaySpec,
    val baseDisplay: DisplaySpec = display,
) {
    val customised get() = display != baseDisplay
}

val defaultViews = listOf(
    ViewSpec("Timeline", DisplaySpec()),
    ViewSpec("Adaptive", DisplaySpec(layout = Layout.Adaptive)),
    ViewSpec("Gallery", DisplaySpec(layout = Layout.Gallery, marker = Marker.None)),
    ViewSpec("Grid", DisplaySpec(layout = Layout.Grid, textPosts = TextFallback.Hide)),
    ViewSpec("Cards", DisplaySpec(layout = Layout.Cards)),
    ViewSpec("Compact", DisplaySpec(layout = Layout.Compact, media = MediaMode.Thumbnails)),
    ViewSpec("Video", DisplaySpec(layout = Layout.Video)),
    ViewSpec("Shorts", DisplaySpec(layout = Layout.Shorts)),
)

/** Content rules apply everywhere. Feed layout choices such as media-only and hiding replies do not. */
fun Post.passesContent(f: FilterSpec, account: String? = via): Boolean {
    val p = this
    return !f.hidesSensitive(p) &&
        !f.blockedByAccounts(p) &&
        (p.lang == null || p.lang.substringBefore('-') !in f.hiddenLanguages) &&
        !f.hidesAuthor(p.network, p.handle, p.host, p.authorId) &&
        !f.hidesCommunity(p.community) &&
        // Reposted by, quoting, or answering someone you've blocked or muted: hidden as well.
        (p.repostByHandle == null || !f.hidesAuthor(p.network, p.repostByHandle, p.host) && !f.mutesRepostsBy(p.network, p.repostByHandle, p.host)) &&
        (p.quoted == null || !f.hidesAuthor(p.quoted.network, p.quoted.handle, p.quoted.host, p.quoted.authorId)) &&
        (p.parent == null || !f.hidesAuthor(p.parent.network, p.parent.handle, p.parent.host, p.parent.authorId)) &&
        (p.quoted == null || !f.hidesContent(p.quoted, account)) &&
        !f.hidesContent(p, account) &&
        !(f.cw == CwMode.Hide && p.cw != null)
}

/** [keepOrder] leaves the order alone, for feeds that are already ranked (For you). */
fun List<Post>.filtered(f: FilterSpec, keepOrder: Boolean = false): List<Post> = filter { p ->
    // Saved filters from before private networks existed don't list them, so private posts always pass this check.
    (p.network in f.networks || p.network == Network.Private) &&
        (f.reposts || p.repostBy == null) &&
        (f.replies || !p.isReply) &&
        (!f.mediaOnly || p.media.isNotEmpty()) &&
        p.passesContent(f)
}.let { list ->
    if (keepOrder) return@let list
    when (f.sort) {
        Sort.Latest -> list.sortedByDescending { it.createdAt }
        // shortcut: raw counts aren't comparable across networks, normalise per network once ranking matters.
        Sort.Top -> list.sortedByDescending { it.appreciations ?: 0 }
    }
}

enum class ReplySort {
    Top, Liked, Newest, Oldest;

    val label get() = when (this) {
        Top -> uiText.sortTop
        Liked -> uiText.mostLiked
        Newest -> uiText.sortNewest
        Oldest -> uiText.sortOldest
    }
}

/**
 * Sorts a thread's replies (flattened depth-first, depth 1 = direct reply) without breaking it apart:
 * siblings are sorted among themselves and each keeps its own replies right under it. Top keeps the server's order.
 */
fun sortReplies(replies: List<Pair<Post, Int>>, by: ReplySort): List<Pair<Post, Int>> {
    if (by == ReplySort.Top) return replies
    class Node(val post: Post, val depth: Int) { val children = mutableListOf<Node>() }
    val roots = mutableListOf<Node>()
    val stack = ArrayDeque<Node>()
    for ((p, d) in replies) {
        val n = Node(p, d)
        while (stack.isNotEmpty() && stack.last().depth >= d) stack.removeLast()
        (stack.lastOrNull()?.children ?: roots) += n
        stack.addLast(n)
    }
    val order: Comparator<Node> = when (by) {
        ReplySort.Liked -> compareByDescending { it.post.appreciations ?: 0 }
        ReplySort.Newest -> compareByDescending { it.post.createdAt }
        else -> compareBy { it.post.createdAt }
    }
    val out = ArrayList<Pair<Post, Int>>(replies.size)
    // Reuse the path stack to walk even very deep threads without recursive calls.
    stack.clear()
    fun pushSiblings(list: MutableList<Node>) {
        if (list.size > 1) list.sortWith(order)
        for (i in list.indices.reversed()) stack.addLast(list[i])
    }
    pushSiblings(roots)
    while (stack.isNotEmpty()) {
        val n = stack.removeLast()
        out += n.post to n.depth
        pushSiblings(n.children)
    }
    return out
}

/** [feed]: the site's RSS/Atom feed when it has one, so the article can be read in the app. */
@Serializable
data class LinkCard(val url: String, val title: String, val description: String, val image: String?, val feed: String? = null)

/** Threads (by Meta) federates over ActivityPub; its people appear with these server names. */
val threadsDomains = setOf("threads.net", "threads.com")

val Post.fromThreads get() = authorDomain in threadsDomains

/** One emoji reaction: [emoji] is the raw key (a Unicode emoji or :name@host:), [url] the image for custom ones. */
@Serializable
data class Reaction(val emoji: String, val count: Int, val url: String?, val mine: Boolean)


/** A browsable feed-like thing: Bluesky custom feed, Misskey channel, Lemmy community, PeerTube channel. */
@kotlinx.serialization.Serializable
data class Showcase(
    val network: Network,
    val kind: String, // "feed", "channel", "community" — same kinds Feeds.fetch understands
    val param: String,
    val host: String,
    val title: String,
    val subtitle: String,
    val image: String?,
    val name: String = "", // Lemmy community name@host, used to find it on your own server when pinning
    /** A group that has to accept you before you're in. */
    val locked: Boolean = false,
)

/** The start of 1970: the time of things that have none. */
val Epoch: Instant = Instant.fromEpochMilliseconds(0)

/** Instants as epoch milliseconds, for the saved feeds. */
object InstantSerializer : kotlinx.serialization.KSerializer<Instant> {
    override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor("Instant", kotlinx.serialization.descriptors.PrimitiveKind.LONG)
    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: Instant) = encoder.encodeLong(value.toEpochMilliseconds())
    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): Instant = kotlin.time.Instant.fromEpochMilliseconds(decoder.decodeLong())
}

/**
 * What one account has blocked or muted on its network, so it's hidden everywhere in the app, not only where that
 * server filters (your timeline there). People are fediverse addresses (user@host) or Bluesky DIDs and handles;
 * [words] are muted words, each a list of regexes that must all match (Misskey's AND mutes; one regex otherwise).
 */
@Serializable
data class AccountBlocks(
    val people: Set<String> = emptySet(),
    val servers: Set<String> = emptySet(),
    val communities: Set<String> = emptySet(),
    val words: List<List<String>> = emptyList(),
    /** People whose reposts are muted (not their own posts): Misskey's renote mute. */
    val reposters: Set<String> = emptySet(),
) {
    private val regexes by lazy { words.mapNotNull { all -> runCatching { all.map { Regex(it, RegexOption.IGNORE_CASE) } }.getOrNull() } }

    val communityKeys by lazy { communities.mapTo(HashSet(), ::communityKey) }

    /** Someone blocked or muted on one of your accounts, or on a server one of them blocks. */
    fun hidesAuthor(n: Network, handle: String, host: String, id: String = ""): Boolean {
        val addr = authorAddress(n, handle, host)
        if (people.isNotEmpty() && (id.lowercase() in people || addr in people)) return true
        return servers.isNotEmpty() && n != Network.Nostr && domainBlocked(addr.substringAfterLast('@'), servers)
    }

    fun hides(p: Post): Boolean {
        if (hidesAuthor(p.network, p.handle, p.host, p.authorId)) return true
        p.community?.let { c ->
            val key = communityKey(c)
            if (key in communityKeys || (servers.isNotEmpty() && domainBlocked(key.substringAfterLast('@'), servers))) return true
        }
        if (regexes.isEmpty()) return false
        val text = listOfNotNull(p.title, p.cw, p.text, p.quoted?.text).joinToString("\n")
        return hidesText(text)
    }

    fun hidesText(text: String) = regexes.any { all -> all.all { it.containsMatchIn(text) } }

    companion object {
        fun merge(all: Collection<AccountBlocks>) = AccountBlocks(
            all.flatMapTo(HashSet()) { it.people }, all.flatMapTo(HashSet()) { it.servers },
            all.flatMapTo(HashSet()) { it.communities }, all.flatMap { it.words }.distinct(), all.flatMapTo(HashSet()) { it.reposters },
        )

        /** A muted word as a regex: whole words only when [wholeWord] (letters and digits around it don't count). */
        fun word(w: String, wholeWord: Boolean) = Regex.escape(w.trim()).let { if (wholeWord) "(?<![\\p{L}\\p{N}])$it(?![\\p{L}\\p{N}])" else it }

        /** The author as user@host (a local Mastodon handle has no host, so the post's server is added). */
        fun address(p: Post) = authorAddress(p.network, p.handle, p.host)
    }
}
