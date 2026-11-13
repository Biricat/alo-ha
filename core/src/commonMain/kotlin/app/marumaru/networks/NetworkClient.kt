package app.marumaru

/** What a network (or one account on it) allows, known without asking the server: the UI reads it while drawing. */
data class Capabilities(
    val charLimit: Int = 10_000,
    val reposts: Boolean = true,
    /** Real quote posts; elsewhere a quote is the post's link, which MaruMaru shows as a quote. */
    val nativeQuotes: Boolean = false,
    val polls: Boolean = false,
    val edits: Boolean = false,
    val bookmarks: Boolean = false,
    /** A post can be followed by more posts replying to it, as one thread. */
    val threads: Boolean = false,
    val followRequests: Boolean = false,
    /** Followers and following can be listed. */
    val connections: Boolean = false,
    /** Hashtag timelines, which a custom feed asks on every server. */
    val tags: Boolean = false,
    /** Post search, which a custom feed's keywords ask on every server. */
    val search: Boolean = false,
    /** Every new post needs a photo (Pixelfed). */
    val needsPhoto: Boolean = false,
    /** Every new post needs a title and a community (Lemmy). */
    val needsTitleAndCommunity: Boolean = false,
    /** Every new post is a video (PeerTube, Loops); its text is the description. */
    val needsVideo: Boolean = false,
    /** Every new post needs a title (PeerTube). */
    val needsTitle: Boolean = false,
    /** Profiles have a banner picture. */
    val banner: Boolean = true,
    /** Apps can like posts. */
    val likes: Boolean = true,
    /** The most pictures one post can carry from apps; null when the network doesn't limit it here. */
    val maxImages: Int? = null,
    /** Profile pictures and banners are uploaded (elsewhere they are links). */
    val uploadsImages: Boolean = true,
    /** This account can post and act (a Nostr account added with only its public key reads). */
    val canWrite: Boolean = true,
)

/** How a network's posts and people reach other networks. */
enum class Federation { ActivityPub, AtProtocol, Nostr, None }

/** One network's code. Every operation suspends; a part the network doesn't have is null. */
interface NetworkClient {
    val federation: Federation

    /**
     * Where this network's accounts rank among those whose servers can look up any fediverse post by its link (to
     * like, boost or reply from here), lowest first; null when its servers can't.
     */
    val reachRank: Int? get() = null

    /** Accounts live on a server you pick (not Bluesky's one network or Nostr's relays). */
    val needsServer: Boolean get() = federation != Federation.AtProtocol && federation != Federation.Nostr

    /** What [a] (or, signed out, anyone) can do on this network. Synchronous: no network call. */
    fun capabilities(a: Account?): Capabilities

    /** Feeds, threads, profiles, search, likes, reposts, follows and publishing. Null for messaging-only networks. */
    val timeline: Timeline?

    /** The network's Discover page and its showcases (communities, channels, groups); null where Discover has none of its own. */
    val discovery: Discovery? get() = null

    /** Reporting, blocking and muting through the network's own moderation; null where the network has none for apps. */
    val moderation: ModerationPart? get() = null

    /** Lists of people; null where the network has none. */
    val lists: ListsPart? get() = null

    /** Direct messages; null where the network has none. */
    val messages: MessagesPart? get() = null

    /** Joining groups and communities from this network's accounts; null where it can't. */
    val groups: GroupsPart? get() = null

    /** Streaming: the server tells a running app at once when a notification arrives (the computer, while open). */
    val stream: StreamPart? get() = null

    /** Push: the server wakes the app when something happens (the app then checks, as it does on a timer); null where it can't. */
    val push: PushPart? get() = null

    /** Editing your own profile and answering follow requests; null where apps can't. */
    val account: AccountPart? get() = null

    /** Signing in; null where accounts are added another way (private networks, Nostr keys). */
    val signIn: SignInPart? get() = null

    /** The network's servers: the default one, the directory, each one's details and sign-up. */
    val directory: DirectoryPart? get() = null

    /** [handle] (user or user@server) as [host] knows them, looked up without signing in. */
    suspend fun findPerson(host: String, handle: String, via: String?): ProfileRef

    /** Anyone on the fediverse, looked up through [a]'s server; null where its server can't fetch other servers' people. */
    suspend fun resolvePerson(a: Account, handle: String): ProfileRef? = null

    /** Tokens expire and are renewed with [renew]. */
    val renews: Boolean get() = false

    /** [a] with a fresh token from its refresh token. */
    suspend fun renew(a: Account): Account = error("${a.network.label} tokens don't expire.")

    /** This device has to be trusted (verified) on the account before older encrypted messages decrypt (Matrix). */
    val verifiesDevices: Boolean get() = false

    /** Verifying this device on [a]; null where [verifiesDevices] is false. */
    suspend fun trust(a: Account, scope: kotlinx.coroutines.CoroutineScope): MatrixTrust? = null

    /** Removing [a] from the app: whatever the network keeps on the device for it goes (Matrix's store and keys). */
    suspend fun forget(a: Account) {}

    /** [a]'s notifications, newest first; with [older], the page before that one (empty when the network can't page back). */
    suspend fun notifications(a: Account, older: Notice?): List<Notice>
}

interface Discovery {
    /** Trends are per server, so Discover and Home gather them server by server. */
    val trendsPerServer: Boolean get() = false

    /** What the showcase section is called (Communities, Channels, Groups, Feeds). */
    val showcaseTitle: String get() = "Feeds"

    /** Starts the page's sections in [b] (without waiting for them) and returns how to put the page together from what has arrived. */
    fun page(b: DiscoverBuilder): () -> DiscoverPage

    /** One page of what's trending on server [host]; [a] is given only when it lives there. */
    suspend fun trending(host: String, a: Account?): List<Post> = emptyList()

    /** Feeds, communities or channels matching [q], from [host]. */
    suspend fun searchShowcases(host: String, a: Account?, q: String): List<Showcase> = emptyList()

    /** Posts in showcase [s], page by page. */
    suspend fun showcasePosts(s: Showcase, a: Account?, cursor: String?): Page = Page(emptyList(), null)

    /** [s] as a feed [a] can pin, or null when it can't be pinned from [a]. */
    suspend fun pinnable(s: Showcase, a: Account): FeedSource? = null
}

interface ModerationPart {
    val canMute: Boolean get() = true
    val canBlockServer: Boolean get() = false
    val canMuteWords: Boolean get() = false
    fun canReport(post: Boolean) = true

    suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean)
    suspend fun block(a: Account, x: Target, on: Boolean)
    suspend fun mute(a: Account, x: Target, on: Boolean)

    /** Mutes (or unmutes) [word] on [a]'s server, so the network's own apps and timelines hide it too. */
    suspend fun muteWord(a: Account, word: String, on: Boolean): Unit = error("${networkName(a.network, a.host)} can't mute words from apps.")
    suspend fun blockServer(a: Account, domain: String, on: Boolean): Unit = error("${networkName(a.network, a.host)} can't block whole servers.")

    /** What [a] has blocked and muted there (people, servers, communities, words), so MaruMaru hides them everywhere. */
    suspend fun synced(a: Account): AccountBlocks? = null

    /** What [a] has blocked or muted on its server, each with how to undo it. */
    suspend fun blocks(a: Account): List<BlockEntry>

    /** Whether a whole community (Lemmy) can be blocked. */
    val canBlockCommunity: Boolean get() = false

    /** Whether the server fetches and blocks people from anywhere on the fediverse, not just its own. */
    val blocksAnywhere: Boolean get() = false
}

interface ListsPart {
    suspend fun lists(a: Account): List<UserList>
    suspend fun create(a: Account, title: String)
    suspend fun delete(a: Account, l: UserList)

    /** Members, each with the id needed to remove them. */
    suspend fun members(a: Account, l: UserList): List<Pair<Person, String>>
    suspend fun add(a: Account, l: UserList, person: Person)
    suspend fun remove(a: Account, l: UserList, memberRef: String)
}

interface MessagesPart {
    /** Whether [Messages] may keep conversations and messages on disk as they are; false when they are end-to-end encrypted. */
    val cachePlain: Boolean get() = true

    /** With [cachePlain] off: conversations from this network's own (encrypted) cache, without the network. */
    suspend fun cached(a: Account): List<Conversation> = emptyList()
    suspend fun cachedMessages(a: Account, c: Conversation): List<Message> = emptyList()

    /** One page of conversations, newest first; [cursor] is the previous page's [Chunk.next]. */
    suspend fun conversations(a: Account, cursor: String?): Chunk<Conversation>

    /** One page of [c]'s messages, oldest first within it; the first page is the newest, [Chunk.next] goes further back. Reading doesn't mark them read; see [markRead]. */
    suspend fun messages(a: Account, c: Conversation, cursor: String?): Chunk<Message>
    suspend fun markRead(a: Account, c: Conversation) {}
    suspend fun send(a: Account, c: Conversation, text: String)

    /** The conversation with [person], ready for [send]. */
    suspend fun start(a: Account, person: Person): Conversation

    /** How often an open chat or inbox looks for new messages: often where they come from a local store kept in sync (Matrix). */
    val liveEveryMs: Long get() = 15_000

    /** Message requests (invites from people you don't follow back) can be accepted or declined. */
    val requests: Boolean get() = false
    suspend fun answerRequest(a: Account, c: Conversation, accept: Boolean): Unit = error("${networkName(a.network, a.host)} has no message requests.")

    /** Leaving a group conversation (or room). */
    val canLeave: Boolean get() = false
    suspend fun leave(a: Account, c: Conversation): Unit = error("${networkName(a.network, a.host)} can't leave conversations.")

    /** Starting a chat with people by their address ([people]); with a [name], a named group. Where people have no profiles to start from (Matrix). */
    val startsByAddress: Boolean get() = false
    suspend fun startWith(a: Account, people: List<String>, name: String?): Conversation = error("${networkName(a.network, a.host)} starts chats from profiles.")
}

interface GroupsPart {
    /** Whether [a] is in [s]. */
    suspend fun joined(a: Account, s: Showcase): Groups.Joined

    /** Joins (or leaves) [s] as [a]. Closed groups first have to accept you: then it's [Groups.Joined.Requested]. */
    suspend fun join(a: Account, s: Showcase, on: Boolean): Groups.Joined
}

interface AccountPart {
    suspend fun updateProfile(a: Account, name: String, bio: String)

    /** Uploads a new profile picture and/or banner (JPEG bytes). */
    suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?)

    /** People waiting for you to approve their follow; Person.id is what [answer] needs. */
    suspend fun followRequests(a: Account): List<Person> = emptyList()
    suspend fun answer(a: Account, person: Person, accept: Boolean) {}
}

interface SignInPart {
    /** Signing in happens in the browser (OAuth or MiAuth), not with a password typed here. */
    val browser: Boolean get() = false

    /** Browser sign-in: the page to open; [store] keeps what the redirect needs. Null where sign-in takes a password. */
    suspend fun authorizeUrl(host: String, store: PendingStore): String? = null

    /** Completes a browser sign-in from the redirect's parameters. */
    suspend fun finish(params: io.ktor.http.Parameters, p: PendingAuth): Account = error("${p.host} signs in with a password.")

    /** Password sign-in; throws [Sources.NeedsCode] when a two-factor code is needed. */
    suspend fun signIn(host: String, user: String, password: String, code: String?): Account = error("$host signs in through the browser.")
}

interface DirectoryPart {
    /** NodeInfo software names that are this network (forks that keep its API included). */
    val software: Set<String>

    /** Big open servers whose trends together stand in for the whole network; asked right after yours. */
    val bigServers: List<String> get() = emptyList()

    /** The server signed-out reads come from, picked for [lang]. */
    fun defaultServer(lang: String): String

    /** The servers the network's directory lists. */
    suspend fun servers(): List<ServerInfo>
    suspend fun details(host: String): ServerDetails

    /** The server's own sign-up page, for sign-ups that need a browser (captchas, email checks). */
    fun signUpPage(host: String): String

    /** Sign-up runs inside MaruMaru. */
    val nativeSignUp: Boolean get() = false
}

/** [p]'s id on [a]'s server: its own id there, else looked up through federation. */
suspend fun Timeline.idOn(a: Account, p: Post) = if (p.host == a.host) p.nativeId else resolvePost(a, p)

interface Timeline {
    /** [p]'s id on [a]'s server, looked up through federation when the post lives elsewhere. */
    suspend fun resolvePost(a: Account, p: Post): String

    suspend fun like(a: Account, p: Post, on: Boolean): Post
    suspend fun repost(a: Account, p: Post, on: Boolean): Post
    suspend fun follow(a: Account, person: Person, on: Boolean): Person

    /** Following: [a]'s home timeline. */
    suspend fun home(a: Account, cursor: String?): Page

    /** [host]'s popular posts, carrying on into what it sees of the fediverse; All and Discover's Popular page through it. */
    suspend fun popular(host: String, a: Account?, cursor: String?): Page

    /** Posts made on [host] itself (a server in a custom feed); [a] is given only when it lives there. */
    suspend fun local(host: String, a: Account?, cursor: String?): Page

    /** Posts tagged [tag] on [host]; [a] is given only when it lives there. */
    suspend fun tag(host: String, a: Account?, tag: String, cursor: String?): Page = Page(emptyList(), null)

    /** The feeds [a] can pin besides its home timeline: built-in timelines, then its lists, tags and communities. */
    suspend fun feeds(a: Account): List<FeedSource>

    /** A page of one of [feeds]. */
    suspend fun feed(f: FeedSource, a: Account, cursor: String?): Page

    /** [a]'s own id, for its profile. */
    suspend fun ownId(a: Account): String

    /** The host [a]'s own profile is read from. */
    fun profileHost(a: Account) = a.host

    /** Deletes your own post [p]. */
    suspend fun delete(a: Account, p: Post)

    /** Takes [reply] off your post [root] for everyone, where the network lets the author do that; false elsewhere. */
    suspend fun removeReply(a: Account, root: Post, reply: Post): Boolean = false

    suspend fun bookmark(a: Account, p: Post, on: Boolean): Post = error("${networkName(a.network, a.host)} doesn't have bookmarks.")

    /** Your saved posts. */
    suspend fun bookmarks(a: Account): List<Post> = emptyList()

    suspend fun votePoll(a: Account, p: Post, choices: Set<Int>): Post = error("${networkName(a.network, a.host)} polls can't be voted on from here.")

    /** One page of who [ref] follows ([following]) or who follows them; the cursor is null at the end. */
    suspend fun connections(ref: ProfileRef, following: Boolean, a: Account?, cursor: String?): Pair<List<Person>, String?> = emptyList<Person>() to null

    /** [url] is a link to one of this network's posts. */
    fun isPostLink(url: String): Boolean = false

    /** The post behind a post link, fetched from its own server without signing in. */
    suspend fun postFromLink(url: String): Post? = null

    /** A playable stream for [m] (some networks' media point at a watch page). */
    suspend fun playable(p: Post, m: Media): String = m.url

    suspend fun thread(p: Post, a: Account?): Thread

    /** One page of replies to [p]; [cursor] is the previous page's [Thread.next]. */
    suspend fun moreReplies(p: Post, a: Account?, cursor: String?): Pair<List<Pair<Post, Int>>, String?>

    suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile
    suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page

    /** Search on [host]; [a] is given only when it lives there. */
    suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?): Page
    suspend fun searchPeople(host: String, a: Account?, q: String): List<Person>

    /** Publishes [d] (already checked; cross-network quotes already turned into links). [reply] is the parent's id on [a]'s server. */
    suspend fun publish(a: Account, d: Draft, reply: String?): Post?
    suspend fun edit(a: Account, p: Post, d: Draft)
}

/** The Web Push public key and auth secret a push endpoint gets (base64url); generated with it, never used to decrypt. */
data class PushKeys(val p256dh: String, val auth: String)

/**
 * A server sending wake-ups to a push endpoint (UnifiedPush on Android, the relay on iOS). A wake-up only starts the
 * account's usual check, so blocks, mutes and comment rules apply as always; nothing is read from the push itself.
 */
interface PushPart {
    /** Has [a]'s server send wake-ups to [endpoint]; throws when it won't (an older sign-in without push permission). */
    suspend fun subscribe(a: Account, endpoint: String, keys: PushKeys)
    suspend fun unsubscribe(a: Account, endpoint: String)
}

interface StreamPart {
    /** Listens for [a]'s notifications until the connection ends, calling [onNotice] for each. */
    suspend fun notices(a: Account, onNotice: suspend () -> Unit)
}
