package app.marumaru.ui.state

import app.marumaru.i18n.uiText
import app.marumaru.config.Has
import app.marumaru.config.Brand
import app.marumaru.platform.interruptible
import app.marumaru.platform.nowMillis
import app.marumaru.platform.isSlowPhone
import app.marumaru.platform.shouldEaseOff
import kotlinx.coroutines.IO
import kotlinx.coroutines.isActive
import app.marumaru.ui.platform.MediaCache
import app.marumaru.platform.Lru
import app.marumaru.platform.ConcurrentHashMap
import app.marumaru.platform.writeFileText
import app.marumaru.platform.readFileText
import app.marumaru.platform.makeDirs
import app.marumaru.platform.filesDir
import app.marumaru.platform.cacheDir
import app.marumaru.platform.joinPath
import app.marumaru.platform.keyValues
import app.marumaru.config.AppConfig
import app.marumaru.CommentGuard
import app.marumaru.Tab
import app.marumaru.ai.Classify
import app.marumaru.ai.ForYou
import app.marumaru.features.AccountSync
import app.marumaru.features.AccountTools
import app.marumaru.features.BlockEntry
import app.marumaru.features.Browse
import app.marumaru.features.Connection
import app.marumaru.features.Connections
import app.marumaru.features.Conversation
import app.marumaru.features.CustomFeed
import app.marumaru.features.CustomFeeds
import app.marumaru.features.CustomSource
import app.marumaru.features.Discover
import app.marumaru.features.DiscoverPage
import app.marumaru.features.Draft
import app.marumaru.features.FediBuzz
import app.marumaru.features.FeedStep
import app.marumaru.features.Feeds
import app.marumaru.features.Groups
import app.marumaru.features.Lang
import app.marumaru.features.Links
import app.marumaru.features.Lists
import app.marumaru.features.Limits
import app.marumaru.features.Messages
import app.marumaru.features.Moderation
import app.marumaru.features.ModerationAction
import app.marumaru.features.submitModeration
import app.marumaru.features.hideOnAccount
import app.marumaru.features.PostActions
import app.marumaru.features.Profile
import app.marumaru.features.ProfileRef
import app.marumaru.features.ProfileLinks
import app.marumaru.features.ReadPublicCopies
import app.marumaru.features.publicCopies
import app.marumaru.features.followAccount
import app.marumaru.features.Renewed
import app.marumaru.features.ReportReason
import app.marumaru.features.SearchResults
import app.marumaru.features.Servers
import app.marumaru.model.Showcase
import app.marumaru.features.SignUpResult
import app.marumaru.features.Social
import app.marumaru.features.InboxCheck
import app.marumaru.features.InboxTarget
import app.marumaru.features.Sources
import app.marumaru.features.Target
import app.marumaru.features.Thread
import app.marumaru.features.Topic
import app.marumaru.features.Updates
import app.marumaru.features.UserList
import app.marumaru.features.target
import app.marumaru.features.updated
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.AccountStorageUnavailable
import app.marumaru.model.parseAuthRedirect
import app.marumaru.model.CommentRules
import app.marumaru.model.Comments
import app.marumaru.model.FeedSource
import app.marumaru.model.FilterSpec
import app.marumaru.model.Layout
import app.marumaru.model.LinkCard
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Notice
import app.marumaru.model.NoticeKind
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.ReplySort
import app.marumaru.model.RuleAction
import app.marumaru.model.Sort
import app.marumaru.model.ThemeMode
import app.marumaru.model.Topics
import app.marumaru.model.ViewSpec
import app.marumaru.model.cleanHost
import app.marumaru.model.communityKey
import app.marumaru.model.defaultViews
import app.marumaru.model.fediverseNetworks
import app.marumaru.model.filtered
import app.marumaru.networks.private.networkName
import app.marumaru.model.nostrSecretHex
import app.marumaru.model.personKey
import app.marumaru.model.publicNetworks
import app.marumaru.networks.private.sourceName
import app.marumaru.model.threadsDomains
import app.marumaru.net.HttpError
import app.marumaru.net.Job
import app.marumaru.net.Page
import app.marumaru.net.Pixelfed
import app.marumaru.net.Web
import app.marumaru.net.defaultRelays
import app.marumaru.net.isSecureRelay
import app.marumaru.net.delete
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.job
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.nostrRelays
import app.marumaru.net.post
import app.marumaru.net.send
import app.marumaru.net.time
import app.marumaru.networks.activitypub.Ap
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.nostr.NostrSign
import app.marumaru.networks.private.NetManifest
import app.marumaru.networks.private.PrivateNet
import app.marumaru.ui.screens.AutoplayMode
import app.marumaru.ui.screens.allowPrefetch
import app.marumaru.ui.screens.constrainedConnection
import app.marumaru.ui.screens.meteredConnection
import app.marumaru.ui.screens.onlineConnection
import app.marumaru.ui.screens.shouldSaveData
import kotlinx.coroutines.sync.withPermit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.collectLatest
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.cancelChildren

/** A Home tab: Following, All, or a pinned network feed. */
data class HomeTab(val key: String, private val customTitle: String, val source: FeedSource? = null) {
    val title get() = when (key) {
        "following" -> uiText.following
        "foryou" -> uiText.forYou
        "all" -> uiText.allFeeds
        else -> customTitle
    }
}

val FollowingTab = HomeTab("following", "")
val ForYouTab = HomeTab("foryou", "")
val AllTab = HomeTab("all", "")

/** Posts understood before an empty feed first shows, and at a time after that. */
private const val FIRST_BATCH = 12
private const val REST_BATCH = 40

/** Priority of naming what's in a picture: behind every picture waiting to be checked. */
private const val LATER = 1_000_000

/** A Home feed: its posts, and for each source the cursor of its next page (sources that ran out are dropped). */
data class FeedState(
    val posts: List<Post> = emptyList(),
    val errors: List<String> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val next: Map<String, String> = emptyMap(),
    /** The newest raw timeline ID from each account's initial page, kept in memory only. */
    val newest: Map<String, String> = emptyMap(),
    /** IDs in the first useful response, whose text can arrive in multiple chunks. */
    val leadIds: Set<String> = emptySet(),
    /** A single cold-load correction for the ready rows that have not reached the viewport. */
    val settledTail: List<String> = emptyList(),
    val loadingMore: Boolean = false,
    val pageFailures: Map<String, String> = emptyMap(),
    val completedPages: Int = 0,
    val consumedCursors: Map<String, Set<String>> = emptyMap(),
    val updatedAt: Long? = null,
    /** Bumped on every refresh, so the list jumps back to the top. */
    val version: Int = 0,
) {
    val hasMore get() = next.isNotEmpty()

    /** A successful empty response is authoritative. A failed offline refresh can still show saved posts. */
    internal fun acceptsSavedPosts() = posts.isEmpty() && (!loaded || errors.isNotEmpty())
}

/** Screens pushed over the tabs. */
sealed interface Route {
    data class ThreadOf(val post: Post) : Route
    /** A post or profile link being looked up; shown at once, it turns into that post or profile. */
    data class OpenLink(val url: String) : Route
    /** [known]: what's already known about them (from the post or list you tapped), shown while the profile loads. */
    data class ProfileOf(val ref: ProfileRef, val known: Person? = null) : Route
    /**
     * [group] identifies the destination behind [text] or [community]. [only] limits eligible accounts for older drafts.
     * [photos]: opened to add a photo, so the picker comes up right away.
     */
    data class Compose(
        val replyTo: Post?, val quote: Post? = null, val editing: Post? = null, val text: String = "",
        val community: String = "", val only: Set<String>? = null, val photos: Boolean = false,
        // A new post owns its autosave from the moment the route opens. Recreating the
        // activity keeps that route, while a later new post starts with a fresh identity.
        val draftId: Long? = if (replyTo == null && editing == null) nowMillis() else null,
        val group: Showcase? = null,
    ) : Route
    data class MediaOf(val post: Post, val index: Int, val coverSensitive: Boolean) : Route
    data class ShowcaseOf(val showcase: Showcase) : Route
    /** Running a group you moderate or own. */
    data class GroupAdmin(val showcase: Showcase) : Route
    /** Your profiles. */
    data object You : Route
    data object Accounts : Route
    data object Feeds : Route
    data object Moderation : Route
    data object SmartFilters : Route
    data object Appearance : Route
    data object Trusted : Route
    data class AddNetwork(val input: String = "", val fromInvite: Boolean = false, val code: String? = null) : Route
    data class ResetPassword(val host: String, val user: String) : Route
    data object BrowseServers : Route
    data object CommentRules : Route
    data object ForYouSettings : Route
    /** One part of the For you settings ([ForYouPart]). */
    data class ForYouPart(val part: String) : Route
    /** People followed on this device. */
    data object LocalFollows : Route
    data object Translation : Route
    /** A hashtag page; [network] limits it to one network (a trend tapped on that network's Discover tab). */
    data class Tag(val tag: String, val network: Network? = null) : Route
    data class ConnectionsOf(val ref: ProfileRef, val name: String, val kind: Connection) : Route
    data class Reader(val url: String, val feed: String) : Route
    data class Wiki(val host: String, val title: String) : Route
    data class YouTube(val id: String) : Route
    /** A video post, YouTube-style: player on top, details and comments below. */
    data class Watch(val post: Post, val index: Int = 0) : Route
    /** Create (null) or edit a custom feed. */
    data class EditCustomFeed(val id: String?) : Route
    data object Languages : Route
    data object Relays : Route
    data object Messages : Route
    data class ChatOf(val conversation: Conversation) : Route
    data object Bookmarks : Route
    data class ListsOf(val account: String) : Route
    data class FollowRequests(val account: String) : Route
    data class EditProfile(val account: String) : Route
    /** The server directory for [network]; [signUp] picks a server to join rather than one to sign in to or browse. */
    data class Servers(val network: Network, val signUp: Boolean) : Route
    data class ServerOf(val network: Network, val host: String) : Route
    data class SignUp(val network: Network, val host: String) : Route
}

class FeedViewModel : ViewModel() {
    // Declared first: init code further down already loads tabs.
    private val requests = FeedRequests()
    private val activeRefresh = mutableMapOf<String, FeedRefresh>()

    private val prefs = keyValues("home")
    private val json = Json { ignoreUnknownKeys = true }
    private val store = AccountStore()

    // ---------- home ----------

    var views by mutableStateOf(loadViews())
        private set
    var current by mutableIntStateOf(prefs.getInt("current", 0).coerceIn(0, views.lastIndex))
        private set
    val view get() = views[current]

    /** One filter for every feed and every view. Views only change how Home looks. */
    var filter by mutableStateOf(prefs.getString("filter", null)?.let { runCatching { json.decodeFromString<FilterSpec>(it) }.getOrNull() } ?: FilterSpec())
        private set

    /** Network feeds pinned as extra Home tabs, in the order they were pinned. */
    var pinned by mutableStateOf(prefs.getString("pinned", null)?.let { runCatching { json.decodeFromString<List<FeedSource>>(it) }.getOrNull() }.orEmpty())
        private set

    /** Home tabs in your order: Following, For you, All and pinned feeds can all be moved, and the first three hidden. */
    val homeTabs: List<HomeTab> get() = allTabs.filter { it.key !in hiddenTabs }.ifEmpty { listOf(FollowingTab) }

    /** Every tab, hidden ones included, in order (for the Home feeds screen). */
    val allTabs: List<HomeTab> get() {
        val tabs = listOfNotNull(FollowingTab, ForYouTab.takeIf { Has.forYou }, AllTab.takeIf { Has.publicNetworks }) +
            pinned.filter { p -> p.account == CustomFeed.CUSTOM && Has.customFeeds && customFeeds.any { it.id == p.param } || p.account == Groups.GROUP || accounts.any { it.key == p.account } }.map { HomeTab(it.key, it.title, it) }
        // Tabs not yet in the saved order go at the end in pin order, except private networks, which come first.
        return tabs.sortedBy { t -> tabOrder.indexOf(t.key).let { if (it >= 0) it else if (t.source?.network == Network.Private) -1 else Int.MAX_VALUE } }
    }

    var tabOrder by mutableStateOf(prefs.getString("tabOrder", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty())
        private set
    var hiddenTabs by mutableStateOf(prefs.getStringSet("hiddenTabs", null)?.toSet().orEmpty())
        private set

    /** Moves a tab one place left (-1) or right (+1). */
    fun moveTab(key: String, by: Int) {
        val order = allTabs.map { it.key }.toMutableList()
        val i = order.indexOf(key)
        val j = i + by
        if (i < 0 || j !in order.indices) return
        order.add(j, order.removeAt(i))
        tabOrder = order
        homePage = 0
        prefs.edit { putString("tabOrder", order.joinToString("\n")) }
    }

    fun setTabHidden(key: String, hidden: Boolean) {
        if (hidden && homeTabs.size <= 1) return run { message = uiText.keepAtLeastOneTabHome }
        hiddenTabs = if (hidden) hiddenTabs + key else hiddenTabs - key
        homePage = 0
        prefs.edit { putStringSet("hiddenTabs", hiddenTabs) }
    }

    /** Feeds you've built from people, tags, servers and keywords across networks. */
    var customFeeds by mutableStateOf(prefs.getString("customFeeds", null)?.let { runCatching { json.decodeFromString<List<CustomFeed>>(it) }.getOrNull() }.orEmpty().map { it.migrated() })
        private set

    /** The feed being edited, shown live in the editor's preview as if it were a Home tab ([draftTab]). */
    private var draftFeed: CustomFeed? = null
    private var draftRun: kotlinx.coroutines.Job? = null
    private var draftTab: HomeTab? = null
    private var draftCount = 0

    /**
     * The preview tab for [f], loaded again whenever it changes (after a moment, so typing doesn't fire requests).
     * Each version gets its own tab, so a slow answer for the old one can't land in the new one.
     */
    fun previewFeed(f: CustomFeed): HomeTab {
        if (f != draftFeed || draftTab == null) {
            draftFeed = f
            draftRun?.cancel()
            draftTab?.let { old ->
                requests.cancel(old.key)
                feeds = feeds - old.key
                jobsFor.remove(old.key)
            }
            val tab = HomeTab("custom-draft:${draftCount++}", f.name, FeedSource(CustomFeed.CUSTOM, Network.Mastodon, "custom", f.id, f.name, ""))
            draftTab = tab
            draftRun = viewModelScope.launch {
                kotlinx.coroutines.delay(Timing.PREVIEW_SETTLE_MS)
                if (f.sources.isNotEmpty()) refresh(tab)
            }
        }
        return draftTab!!
    }

    /** Leaving the editor: the preview's posts go. */
    fun endPreview() {
        draftRun?.cancel()
        draftTab?.let { requests.cancel(it.key) }
        feeds = feeds.filterKeys { !it.startsWith("custom-draft:") }
        jobsFor.keys.removeAll { it.startsWith("custom-draft:") }
        draftTab = null; draftFeed = null
    }

    /** What [s] brings into [feed] right now, for the editor (failure: why it brings nothing). */
    suspend fun previewCustom(feed: CustomFeed, s: CustomSource): Result<List<Post>> =
        withContext(Dispatchers.IO) { runCatching { CustomFeeds.preview(feed, s, accounts, renewed) } }

    /** Saves [f] (new or edited) and keeps it pinned on Home under its current name. */
    fun saveCustomFeed(f: CustomFeed) {
        customFeeds = customFeeds.filterNot { it.id == f.id } + f
        val src = f.asSource()
        // Filters and hosts can change while the tab keeps its ID and title. Never restore
        // an old feed on a later offline launch, even if a disk write is still finishing.
        prefs.edit {
            putString("customFeeds", json.encodeToString(customFeeds))
            putString("revision:${src.key}", kotlin.uuid.Uuid.random().toString())
        }
        pinned = if (pinned.any { it.key == src.key }) pinned.map { if (it.key == src.key) src else it } else pinned + src
        save()
        val tab = HomeTab(src.key, src.title, src)
        invalidateFeed(tab)
        refresh(tab)
    }

    /** Adds [s] to an existing custom feed, or starts a new one called [newName]. */
    fun addToCustomFeed(feed: CustomFeed?, s: CustomSource, newName: String? = null) {
        val bring = FeedStep(FeedStep.Type.Bring, s)
        val f = feed?.let { if (it.sources.any { o -> o.key == s.key }) it else it.copy(steps = listOf(bring) + it.steps) }
            ?: CustomFeed(kotlin.uuid.Uuid.random().toString(), newName?.ifBlank { null } ?: s.title, listOf(bring))
        saveCustomFeed(f)
        message = uiText.addedTitleToName(s.title, f.name)
    }

    // ---------- groups ----------

    /** Lemmy communities your accounts moderate, found in the background. */
    var moderates by mutableStateOf<List<Groups.Moderated>>(emptyList())
        private set

    fun loadModerates() = viewModelScope.launch(Dispatchers.IO) {
        moderates = accounts.filter { it.network == Network.Lemmy }.flatMap { a -> runCatching { Groups.lemmyModerates(a) }.getOrDefault(emptyList()) }
    }

    /** The community [p] was posted in, when you moderate it. */
    fun moderating(p: Post) = p.community?.removePrefix("c/")?.let { c -> moderates.firstOrNull { it.name.equals(c, ignoreCase = true) } }

    /** The community or group [s] when you moderate or own it: its Lemmy entry, or your account that is the group. */
    fun runs(s: Showcase): Boolean = moderates.any { it.name.equals(s.name.ifBlank { s.param }.removePrefix("c/"), ignoreCase = true) } || Groups.ownAccount(s, accounts) != null

    /** Opens the group or community [p] was posted in. */
    fun openGroupOf(p: Post) {
        val g = p.groupUrl
        if (g == null) p.community?.let { openCommunity(it.removePrefix("c/")) }
        else push(Route.ShowcaseOf(Showcase(p.network, "group", g, Ap.host(g), p.community?.substringBefore('@').orEmpty(), "@${p.community}", null, p.community.orEmpty())))
    }

    /** Fills in a group's picture and name, for one opened from a post. */
    suspend fun groupDetails(s: Showcase): Showcase = if (s.kind != "group") s else withContext(Dispatchers.IO) {
        (if (s.image != null) s else runCatching { Ap.group(s.param, s.network) }.getOrDefault(s)).let { it.copy(locked = Groups.isLocked(it)) }
    }

    suspend fun joined(s: Showcase, a: Account): Groups.Joined? = withContext(Dispatchers.IO) { runCatching { Groups.joined(a, s) }.getOrNull() }

    /** Joins or leaves [s] as [a]. Joining also puts it on Home as a tab; leaving takes the tab away. */
    suspend fun join(s: Showcase, a: Account, on: Boolean): Groups.Joined? {
        val r = io { Groups.join(a, s, on) } ?: return null
        if (on) { if (!isPinned(s)) pin(s) } else pinned.firstOrNull { it.network == s.network && it.title == s.title }?.let { setPinned(it, false) }
        message = when (r) {
            Groups.Joined.Yes -> uiText.joinedTitleItsOnHomeNow(s.title)
            Groups.Joined.Requested -> uiText.askedJoinTitleItsHomeNow(s.title)
            Groups.Joined.No -> uiText.leftTitle(s.title)
        }
        refresh(FollowingTab)
        return r
    }

    /** Starts a post in [s]: Lemmy gets the community, others a mention, from the accounts that can reach it. */
    fun postIn(s: Showcase) {
        val lemmy = s.network == Network.Lemmy
        val from = Groups.posters(s, accounts)
        if (!lemmy && Groups.mention(s).isBlank()) { message = uiText.checkPostGroup; return }
        if (from.isEmpty()) { needAccount = uiText.postWithANetworkAccount(if (lemmy) "Lemmy" else Groups.joinableFrom(s)); return }
        push(Route.Compose(null, text = Groups.mention(s), community = if (lemmy) s.name.ifBlank { s.param } else "", group = s))
    }

    /** Groups you can post in from the new post screen: Lemmy communities, Friendica groups and Hubzilla forums. */
    val postableGroupNetworks = listOf(Network.Lemmy, Network.Friendica, Network.Hubzilla)

    /** One provider per request so the sheet can present early matches and retry a failed provider alone. */
    suspend fun searchGroups(n: Network, q: String): List<Showcase> {
        val account = accounts.firstOrNull { it.network == n }
        return interruptible(Dispatchers.IO) { Discover.searchFeeds(n, q, account, renewed) }
    }

    /** Your groups on [n]: the ones on Home (joined or pinned), then the communities you moderate. */
    fun myGroups(n: Network): List<Showcase> {
        val pinnedGroups = pinned.filter { it.network == n }.mapNotNull { f ->
            when {
                f.account == Groups.GROUP -> Groups.showcase(f, accounts)
                f.kind == "community" -> account(f.account)?.let { a -> Showcase(Network.Lemmy, "community", f.param, a.host, f.title, f.subtitle, null, f.subtitle.removePrefix("c/").substringBefore(' ')) }
                else -> null
            }
        }
        val modded = if (n != Network.Lemmy) emptyList() else moderates.mapNotNull { m ->
            account(m.account)?.let { a -> Showcase(Network.Lemmy, "community", m.id.toString(), a.host, m.name.substringBefore('@'), "c/${m.name} · you moderate", null, m.name) }
        }
        return (pinnedGroups + modded).distinctBy { it.name.ifBlank { it.param }.lowercase() }
    }

    suspend fun createCommunity(a: Account, name: String, title: String, description: String, nsfw: Boolean): Showcase? =
        io { Groups.create(a, name, title, description, nsfw) }?.also { s -> loadModerates(); setPinned(Groups.source(s), true); message = uiText.startedTitle(s.title) }

    /** What a moderator can do to [p] in their community. */
    fun modRemove(p: Post, removed: Boolean, reason: String = "") = modAct(p, if (removed) uiText.removed else uiText.restored) { a -> Groups.remove(a, p, removed, reason) }
    fun modLock(p: Post, on: Boolean) = modAct(p, if (on) uiText.commentsLocked else uiText.commentsUnlocked) { a -> Groups.lock(a, p, on) }
    fun modFeature(p: Post, on: Boolean) = modAct(p, if (on) uiText.pinnedInTheCommunity else uiText.unpinned) { a -> Groups.feature(a, p, on) }
    fun modBan(p: Post, removeData: Boolean, reason: String = "") {
        val m = moderating(p) ?: return
        modAct(p, uiText.bannedHandleFromCommunity(p.handle, m.name.substringBefore('@'))) { a -> Groups.ban(a, m.id, p.handle, true, removeData, reason) }
    }

    private fun modAct(p: Post, done: String, act: (Account) -> Unit) {
        val m = moderating(p) ?: return run { message = uiText.moderatorRequired }
        val a = accounts.firstOrNull { it.key == m.account } ?: return run { needAccount = uiText.moderatorSignedOut }
        viewModelScope.launch { io { act(a) }?.let { message = done } }
    }

    /** Bans [p] from the group you run as [group]: the group blocks them, so it no longer shares what they post. */
    suspend fun banFromGroup(group: Account, p: Person) = io { Moderation.block(group, p.target(), true, renewed) }?.let { message = uiText.bannedHandle(p.handle); true } ?: false

    /** Your account that is the group [p] was shared in (a Friendica group you run). */
    fun groupOwner(p: Post) = p.groupUrl?.let { g -> p.community?.let { c -> accounts.firstOrNull { it.handle.removePrefix("@").equals(c, ignoreCase = true) && it.network in setOf(Network.Friendica, Network.Mastodon) } } }

    /** Takes [p] out of the group you run: the group stops sharing it. */
    fun unshare(p: Post) {
        val g = groupOwner(p) ?: return
        viewModelScope.launch {
            io { Groups.unshare(g, p) } ?: return@launch
            feeds = feeds.mapValues { (_, f) -> f.copy(posts = f.posts.filterNot { it.id == p.id }) }
            message = uiText.removedFromCommunity(p.community?.substringBefore('@'))
        }
    }

    /** Opens a Lemmy community (name@server) from your Lemmy server, or from its own. */
    fun openCommunity(name: String) {
        val host = accounts.firstOrNull { it.network == Network.Lemmy }?.host ?: name.substringAfter('@', Browse.host(Network.Lemmy))
        push(Route.ShowcaseOf(Showcase(Network.Lemmy, "community", name, host, name.substringBefore('@'), "c/$name", null, name)))
    }

    suspend fun communityFollowed(name: String): Boolean? =
        accounts.firstOrNull { it.network == Network.Lemmy }?.let { a -> withContext(Dispatchers.IO) { runCatching { Social.communityFollowed(a, name) }.getOrNull() } }

    suspend fun followCommunity(name: String, on: Boolean): Boolean {
        val a = accounts.firstOrNull { it.network == Network.Lemmy } ?: return run { needAccount = uiText.addLemmyAccountFollowCommunities; false }
        return io { Social.followCommunity(a, name, on) }?.let { message = if (on) uiText.followingName(name) else uiText.leftName(name); refresh(FollowingTab); true } ?: false
    }

    fun deleteCustomFeed(f: CustomFeed) {
        val src = f.asSource()
        invalidateFeed(HomeTab(src.key, src.title, src))
        feeds = feeds - src.key
        customFeeds = customFeeds.filterNot { it.id == f.id }
        prefs.edit {
            putString("customFeeds", json.encodeToString(customFeeds))
            remove("revision:${src.key}")
        }
        pinned = pinned.filterNot { it.key == src.key }
        save()
        pruneFeeds()
    }

    var homePage by mutableIntStateOf(0)

    // Declared before init: init starts the first refresh, which records its sources here.
    /** The sources behind each tab, kept so the next pages come from the same ones. */
    private val jobsFor = mutableMapOf<String, List<Job>>()


    var feeds by mutableStateOf(mapOf<String, FeedState>())
        private set

    fun feed(tab: HomeTab) = feeds[tab.key] ?: FeedState()

    var accountsLocked by mutableStateOf(false)
        private set
    var retryFailed by mutableStateOf(false)
        private set

    private val renewals = store.renewals { accountsLocked = true }
    var accounts by mutableStateOf((store.loadOrNull() ?: emptyList<Account>().also { accountsLocked = true })
        .also { PrivateNet.useAccounts(it) })
        private set

    init {
        viewModelScope.launch {
            renewals.collect { accounts = it }
        }
    }

    /** Optimistic like/repost state, keyed by Post.id, laid over whatever the feeds hold. */
    internal var overrides by mutableStateOf(mapOf<InteractionKey, Post>())
        private set

    /** One-line feedback shown as a snackbar. */
    var message by mutableStateOf<String?>(null)

    /** What Undo does while its message shows (the first part says which). */
    var undo by mutableStateOf<Pair<String, () -> Unit>?>(null)
        private set

    private fun sayWithUndo(text: String, action: () -> Unit) { undo = text to action; message = text }

    /** Why an action needs an account you don't have yet; shown with a way to add one. */
    var needAccount by mutableStateOf<String?>(null)

    val stack = mutableStateListOf<Route>()

    private val renewed: Renewed get() = store.renewalFor(accounts)

    // The first init below already loads a feed, so what loading uses has to be declared above it.
    /** While the phone takes it easy ([shouldEaseOff]), how many posts from the top of each tab have their pictures checked. */
    private val checkUpTo = mutableMapOf<String, Int>()

    /** Checked posts on their way into a tab, by id: they land together a few times a second, not one redraw each. */
    private val landing = mutableMapOf<String, MutableMap<String, Post>>()

    private val settings = keyValues("settings")

    /** The on-device ranking model behind For you. */
    var profileKey by mutableStateOf(accounts.firstOrNull { it.key == settings.getString("profileKey", null) }?.key ?: accounts.firstOrNull()?.key)
        private set
    private val readCopies = ReadPublicCopies()
    internal var visibleForYou: Any? = null
    private var forYou = ForYou(profileKey)
    private val rankingModels = mutableMapOf(profileKey to forYou)

    fun selectProfile(key: String?) {
        val next = accounts.firstOrNull { it.key == key }?.key ?: accounts.firstOrNull()?.key
        if (next == profileKey) return
        profileKey = next
        settings.edit { if (next == null) remove("profileKey") else putString("profileKey", next) }
        // Pending learning and saves keep their original model, including on a quick switch back.
        forYou = rankingModels.getOrPut(next) { ForYou(next) }
        forYouSummary = forYou.summary()
        invalidateFeed(ForYouTab)
        seenInForYou.clear()
        shownForYou.clear()
        readCopies.clear()
        engaged.clear()
        dwelt.clear()
        forYouInNetwork.clear()
        forYouFollowing = emptySet()
    }

    // Never silently replace a person's old ws-only choices with public relays.
    var relays by mutableStateOf(settings.getString("relays", null)?.split('\n')?.filter(::isSecureRelay)?.distinct() ?: defaultRelays)
        private set
    var browseHosts by mutableStateOf(settings.getString("browse", null)?.let { runCatching { json.decodeFromString<Map<Network, String>>(it) }.getOrNull() }.orEmpty())
        private set
    var pushOn by mutableStateOf(Brand.FCM && settings.getBoolean("privatePush", false))
        private set

    var dataSaver by mutableStateOf(settings.getBoolean("dataSaver", false))
        private set
    val savingData get() = shouldSaveData(dataSaver, meteredConnection(), constrainedConnection())
    internal val canPrepareFeed get() = allowPrefetch(onlineConnection(), savingData)

    fun changeDataSaver(on: Boolean) {
        dataSaver = on
        settings.edit { putBoolean("dataSaver", on) }
    }

    var notificationsOn by mutableStateOf(Brand.NOTIFICATIONS && settings.getBoolean("notifications", false))
        private set

    /** Keep offline pictures in step with the feed, profile edits and sign-outs. */
    private fun rememberMyPictures() {
        val saved = settings.getString("avatars", null)?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()
        accounts.forEach { a -> saved[a.key]?.let { Pictures.heard(a.network, a.handle, a.host, it) } }
        viewModelScope.launch {
            androidx.compose.runtime.snapshotFlow { Pictures.saved(accounts) }.collect { pictures ->
                settings.edit { putString("avatars", json.encodeToString(pictures)) }
            }
        }
    }

    /** Asks each account's server what its picture is now. */
    private fun refreshMyPictures() = accounts.forEach { a ->
        viewModelScope.launch {
            // Couldn't ask: the last one stays.
            val me = runCatching { person(ownProfile(a)) }.getOrNull() ?: return@launch
            Pictures.heard(a.network, a.handle, a.host, me.avatar)
        }
    }

    /** Someone followed on this phone only: no account needed, nothing sent to their server. */
    @kotlinx.serialization.Serializable
    data class LocalFollow(val network: Network, val host: String, val id: String, val handle: String, val name: String, val avatar: String? = null) {
        val ref get() = ProfileRef(network, host, id, null, handle)
        fun person() = Person(network, id, name, handle, avatar, host)
    }

    /** People you follow on this device, on any network or server; their posts come into Following and For you. */
    var localFollows by mutableStateOf(settings.getString("localFollows", null)?.let { runCatching { json.decodeFromString<List<LocalFollow>>(it) }.getOrNull() }.orEmpty())
        private set

    fun followsLocally(p: Person) = localFollows.any { personKey(it.network, it.handle, it.host) == personKey(p.network, p.handle, p.host) }

    /** Whether a follow button makes sense: anyone public can be followed on this device; private networks need their account. */
    fun canFollow(p: Person) = when {
        p.network == Network.Private -> accounts.any { it.network == Network.Private && it.host == p.host }
        else -> Has.deviceFollows || accounts.any { it.network == p.network && (it.network != Network.Nostr || it.secret != null) }
    }

    /** Following someone, here or through your account. */
    fun isFollowing(p: Person) = p.isFollowing == true || followsLocally(p)

    private var followRevision = settings.getLong("localFollowRevision", 0L)

    private fun setLocalFollow(p: Person, on: Boolean) {
        if (followsLocally(p) == on) return
        localFollows = localFollows.filterNot { personKey(it.network, it.handle, it.host) == personKey(p.network, p.handle, p.host) } +
            (if (on) listOf(LocalFollow(p.network, p.host, p.id, p.handle, p.name, p.avatar)) else emptyList())
        followRevision++
        settings.edit {
            putString("localFollows", json.encodeToString(localFollows))
            putLong("localFollowRevision", followRevision)
        }
        // A repost may be from a different author. Rebuild just the two feeds that mix local sources.
        deviceFollowTabs.forEach(::invalidateFeed)
        pruneFeeds()
        forYouInNetwork.clear()
        forYouFollowing = emptySet()
        refresh(FollowingTab)
        if (homeTabs.getOrNull(homePage) == ForYouTab) refresh(ForYouTab)
    }

    /** Follows "@user@server", a Bluesky handle or an npub on this device. Returns an error to show, or null. */
    suspend fun followLocally(handle: String): String? = try {
        val ref = withContext(Dispatchers.IO) { CustomFeeds.resolvePerson(handle, accounts) }
        setLocalFollow(person(ref), true)
        null
    } catch (e: Exception) {
        e.friendly
    }

    fun unfollowLocally(f: LocalFollow) = setLocalFollow(f.person(), false)

    /** One job per person followed on this device: their latest posts, with or without an account. */
    private fun localJobs(): List<Job> = localFollows.filter { Has.deviceFollows }.map { f ->
        val account = accounts.firstOrNull { it.network == f.network && it.host == f.host }
            ?: accounts.firstOrNull { it.network == Network.Bluesky && f.network == Network.Bluesky }
        val host = when {
            f.id.startsWith("http") || f.network in setOf(Network.Hubzilla, Network.Nostr, Network.Private) -> null
            f.network == Network.Bluesky -> account?.host ?: "public.api.bsky.app"
            else -> f.host
        }
        job("@${f.handle.removePrefix("@")}", host, "profile", "local:${f.network}:${f.host}:${f.id}:${account?.key}") { cursor ->
            Social.profilePosts(f.ref, account, renewed, cursor)
        }
    }

    init {
        // Earlier versions gave every account on a private network a tab of its own.
        pinned = Feeds.onePerNetwork(pinned, accounts)
        Discover.blockedServers = filter.blockedServers()
        // Before the first feed loads: its posts' languages are detected as they arrive.
        Lang.keepIn()
        nostrRelays = relays
        Browse.hosts = browseHosts
    }

    private fun invalidateFeed(tab: HomeTab) {
        val key = tab.key
        activeRefresh.remove(key)
        jobsFor.remove(key)
        savedTabs.remove(key)
        lastWiden.remove(key)
        checkUpTo.remove(key)
        feeds = feeds + (key to requests.invalidate(key, feed(tab)))
    }

    /** Join an active load on repeated pulls. Never restart an unfinished first page. */
    fun refresh(tab: HomeTab, force: Boolean = false) {
        requests.refresh(tab.key) {
            if (force) refreshInbox() // a pull looks for anything new, notifications too
            viewModelScope.launch { refreshSources(tab, sourcesFor(tab), force) }
        }
    }

    private fun sourcesFor(tab: HomeTab): List<Job> {
        val src = tab.source
        return when {
            tab == FollowingTab -> Sources.following(accounts, renewed) + localJobs()
            tab == AllTab -> Sources.all(accounts, renewed)
            // For you draws from everything: your timelines and each network's public feed.
            // Private networks have their own tab, in time order; they're kept out of For you's ranking.
            tab == ForYouTab -> Sources.following(accounts.filter { it.network != Network.Private }, renewed) + localJobs() + Sources.all(accounts, renewed)
            src != null && src.account == CustomFeed.CUSTOM -> (draftFeed?.takeIf { tab.key.startsWith("custom-draft:") } ?: customFeeds.firstOrNull { it.id == src.param })?.let { CustomFeeds.jobs(it, accounts, renewed) }.orEmpty()
            src != null && src.account == Groups.GROUP -> Groups.showcase(src, accounts).let { s -> listOf(job(src.title) { c -> Discover.posts(s, accountOn(s.network, s.host), c, renewed) }) }
            // A private network's feed is what any of your accounts there can see.
            src != null -> listOfNotNull(Feeds.pinned(src, accounts, renewed))
            else -> emptyList()
        }
    }

    private val firstPages = FirstPages(viewModelScope)

    private suspend fun firstPage(
        source: Job, previous: List<Post>, update: HostTimings.UpdateRead? = null, since: String? = null,
    ) = firstPages.read(feedGeneration, source, since) { readSource(source, null, previous, update, since) }

    /** Keep transport timing separate from the time spent classifying and ranking posts locally. */
    private suspend fun readSource(
        source: Job, cursor: String?, previous: List<Post>, update: HostTimings.UpdateRead? = null, since: String? = null,
    ): Page = hostTimings.readPage(source.host) {
        fetchPage(source, cursor, previous, update, since)
    }

    private suspend fun fetchPage(
        source: Job, cursor: String?, previous: List<Post>, update: HostTimings.UpdateRead?, since: String?,
    ): Page {
        suspend fun load() = withContext(Dispatchers.IO) {
            if (since != null) requireNotNull(source.newer)(since) else source.load(cursor)
        }
        val host = source.host ?: return load()
        val operation = if (cursor == null) source.operation else pagingOperation(source.operation)
        val connection = connectionClass()
        val start = TimeSource.Monotonic.markNow()
        val generation = feedGeneration
        val page = try {
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation == feedGeneration) {
                hostTimings.failure(host, operation, connection, start.elapsedNow().inWholeMilliseconds, e)
            }
            throw e
        }
        if (generation == feedGeneration && page.retryAfterMs > 0) hostTimings.limit(host, page.retryAfterMs)
        if (generation == feedGeneration && connection == connectionClass()) {
            val ms = start.elapsedNow().inWholeMilliseconds
            if (update != null) {
                update.received(ms, page.posts.size)
                return page
            }
            val known = previous.mapTo(mutableSetOf()) { it.id }
            val useful = page.posts.filtered(filter, keepOrder = true).count { it.id !in seenIds && it.id !in deleted && known.add(it.id) }
            hostTimings.record(host, ms, useful, operation = operation, returned = page.posts.size)
        }
        return page
    }

    private fun eligible(current: List<Post>, posts: List<Post>): Set<String> {
        val ready = visibleRows(posts)
        val layout = view.display.layout
        if (ready.isEmpty() || current.isEmpty() || layout == Layout.Grid || layout == Layout.Shorts) {
            return ready.mapTo(mutableSetOf()) { it.id }
        }
        // PostFeed groups public copies. A relay of the current first row cannot end a pull.
        return distinctUpdates(visibleRows(current), ready, profileLinks, ranked = false, emptySet())
            .mapTo(mutableSetOf()) { it.id }
    }

    internal fun pageLatencyMs(tab: HomeTab): Long? {
        val cursors = feed(tab).next
        // An empty page in 10 ms gives no indication that new rows can arrive that quickly.
        val sources = jobsFor[tab.key].orEmpty().filter { it.key in cursors && it.key !in feed(tab).pageFailures }
        return sources.mapNotNull { source ->
            source.host?.let { hostTimings.pageLatency(it, source.operation) }
        }.minOrNull()
    }

    /** A button or gesture callback can outlive the composition that captured its buffer. */
    internal fun updatesFor(tab: HomeTab): FeedUpdates {
        val version = feed(tab).version
        val generation = feedGeneration
        val reader = profileKey
        val chosen = filter
        val checks = checkRevision
        val display = view.display
        return FeedUpdates {
            generation == feedGeneration && version == feed(tab).version &&
                chosen == filter && checks == checkRevision && display == view.display && reader == profileKey
        }
    }

    /** Only called by a resumed, visible Home page. An inactive tab never owns a polling timer. */
    internal suspend fun prepareUpdates(tab: HomeTab, updates: FeedUpdates) {
        val ranked = tab == ForYouTab
        fun valid() = updates.isCurrent() && canPrepareFeed
        fun current() = valid() && !app.marumaru.platform.savingPower()
        kotlinx.coroutines.coroutineScope {
            if (current()) launch { widen(tab, updates) }
            checkForUpdates(tab, updates, ::valid, ::current, ranked)
        }
    }

    private suspend fun checkForUpdates(
        tab: HomeTab, updates: FeedUpdates, valid: () -> Boolean, current: () -> Boolean, ranked: Boolean,
    ) = kotlinx.coroutines.coroutineScope {
        val running = mutableSetOf<String>()
        val age = nowMillis() - (feed(tab).updatedAt ?: nowMillis())
        kotlinx.coroutines.delay((30_000L - age).coerceIn(300L, 30_000L))
        while (valid()) {
            updates.awaitIdle()
            if (!current()) {
                kotlinx.coroutines.delay(120_000)
                continue
            }
            updates.retain(readyUpdates(tab, updates))
            if (updates.pending.size < FeedUpdates.LIMIT) {
                // One host may still be finishing its initial page. Others can check for newer
                // rows even during pagination, which uses entirely separate cursors.
                val refresh = activeRefresh[tab.key]
                // Explicit hosts reuse the software lookup from this tab's first page.
                // Directory expansion has its own budget and never joins the polling loop.
                val candidates = if (tab.source?.account == CustomFeed.CUSTOM) {
                    jobsFor[tab.key].orEmpty().filter { it.key.startsWith("custom-server:") }
                } else sourcesFor(tab)
                val available = candidates.filter { refresh == null || refresh.answered(it.key) }
                val sources = updates.next(available, hostTimings, nowMillis(), running)
                if (ranked) launch { widen(tab, updates) }
                val checks = sources.map { source ->
                    val host = hostTimings.server(requireNotNull(source.host))
                    running.add(host)
                    launch {
                        val update = hostTimings.UpdateRead()
                        var useful = 0
                        var countAttempt = false
                        try {
                            updates.awaitIdle()
                            val page = updates.readIfEligible(source, hostTimings, backgroundSlots, current) {
                                countAttempt = true
                                firstPage(source, emptyList(), update, updates.since(source, feed(tab)))
                            } ?: return@launch
                            updates.awaitIdle()
                            if (!current()) return@launch
                            val known = (feed(tab).posts + updates.pending).mapTo(mutableSetOf()) { it.id }
                            // Scan beyond a full screen of muted or repeated posts, but bound model work.
                            val candidates = page.posts.asSequence().filter {
                                it.id !in seenIds && (!ranked || it.publicRecommendation() && it.id !in shownForYou) &&
                                    it.id !in deleted && known.add(it.id)
                            }.take(3 * FeedUpdates.LIMIT).toList().filtered(filter, keepOrder = true)
                            if (candidates.isEmpty()) {
                                updates.advance(source, page)
                                return@launch
                            }
                            val tagged = Page(candidates, null).tagged().posts
                            if (!current()) return@launch
                            if (ranked && source.key in forYouFollowing) tagged.forEach { forYouInNetwork += it.id }
                            val ready = tagged.filterNot { it.picturesPending }
                            suspend fun stage(posts: List<Post>) {
                                if (posts.isEmpty() || !current()) return
                                val ordered = if (ranked) rankPage(posts, append = false) else inOrder(posts, sortOf(tab))
                                if (!current()) return
                                useful += updates.offer(ordered, feed(tab).posts, seenIds, ranked, sort = sortOf(tab)) { visibleUpdates(tab, it) }
                            }
                            stage(ready)
                            updates.checkPreviews(source, page, tagged, current) { post, index ->
                                stage(listOf(checkOne(post, LATER + index)))
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (error: Exception) {
                            if (error.sourceOnlyFailure()) countAttempt = false
                        } finally {
                            running.remove(host)
                            if (countAttempt && isActive && current() && (useful > 0 || updates.pending.size < FeedUpdates.LIMIT)) {
                                update.complete(source.host, source.operation, useful)
                                updates.completed(source, hostTimings, useful > 0)
                            }
                        }
                    }
                }
                // Short reads can adjust their next delay immediately. A long-running sibling
                // stays alive but cannot hold the other slot past its next scheduled check.
                kotlinx.coroutines.withTimeoutOrNull(5_000L) { checks.joinAll() }
            }
            if (updates.pending.size == FeedUpdates.LIMIT) {
                // Live results, moderation or another tab may invalidate some of a full batch.
                kotlinx.coroutines.withTimeoutOrNull(120_000L) {
                    androidx.compose.runtime.snapshotFlow { updates.pending.size }.first { it < FeedUpdates.LIMIT }
                }
                updates.retain(readyUpdates(tab, updates))
            }
            kotlinx.coroutines.delay(updates.delayUntilNext(sourcesFor(tab), hostTimings, nowMillis()))
        }
    }

    private fun visibleRows(posts: List<Post>) = visiblePool(posts, filter, view.display.layout, deleted, overrides)

    private fun visibleUpdates(tab: HomeTab, candidates: List<Post>): List<Post> {
        if (candidates.isEmpty()) return emptyList()
        return distinctUpdates(visibleRows(feed(tab).posts), visibleRows(candidates), profileLinks, tab == ForYouTab, shownForYou)
    }

    internal fun readyUpdates(tab: HomeTab, updates: FeedUpdates): List<Post> {
        if (!updates.isCurrent() || updates.pending.isEmpty()) return emptyList()
        val current = feed(tab).posts
        val newest = if (tab == ForYouTab) null else current.maxOfOrNull { it.createdAt }
        val fresh = updates.pending.filter { p ->
            p.id !in seenIds && current.none { it.id == p.id } && (newest == null || p.createdAt > newest)
        }
        val alreadyRead = if (tab == ForYouTab) readCopies.readIds(fresh, profileLinks) else emptySet()
        val rows = visibleUpdates(tab, if (alreadyRead.isEmpty()) fresh else fresh.filterNot { it.id in alreadyRead })
        return if (tab == ForYouTab) rows else inOrder(rows, sortOf(tab))
    }

    /** Consume a ready batch synchronously, including when a pull is triggered without tapping the chip. */
    internal fun revealUpdates(tab: HomeTab, updates: FeedUpdates): Boolean {
        if (!updates.isCurrent()) return false
        val ready = readyUpdates(tab, updates)
        updates.clear()
        val current = feed(tab)
        if (ready.isEmpty()) {
            if (tab != ForYouTab || current.loading) return false
            // The next screen can already be present below the fold. Advance only on an
            // explicit pull, leaving the ranking, hidden rows and pending checks intact.
            val grouped = publicCopies(visibleRows(current.posts), profileLinks)
            val skip = recommendationSkips(grouped, shownForYou, seenIds)
            if (skip.isEmpty()) return false
            // Remember alternate IDs of a displayed public row without teaching a second impression.
            skip.forEach(::markSeenId)
            learnFromSkipped()
            val remaining = current.posts.filterNot { it.id in skip }
            // No network request completed. Keep the original timestamp and any error.
            setFeed(tab) { it.copy(posts = remaining) }
            current.updatedAt?.let { saveFeed(tab.key, remaining, it) }
        } else {
            if (tab == ForYouTab) learnFromSkipped()
            val now = nowMillis()
            setFeed(tab) { s -> s.copy(posts = ready + s.posts, updatedAt = now) }
        }
        if (tab == ForYouTab) saveSeen()
        if (onlineConnection()) refreshInbox()
        return true
    }

    /** Each source publishes independently. Slow hosts, picture checks and translation never gate a ready row. */
    private suspend fun refreshSources(tab: HomeTab, jobs: List<Job>, pulled: Boolean) = kotlinx.coroutines.coroutineScope {
        val ranked = tab == ForYouTab
        val reader = if (pulled && ranked) visibleForYou else null
        if (ranked) {
            learnFromSkipped()
            saveSeen()
            forYouFollowing = jobs.filter { it.operation == "following" || it.key.startsWith("local:") }.mapTo(mutableSetOf()) { it.key }
        }
        val previous = feed(tab).posts
        val checks = checkRevision
        val version = feed(tab).version + 1
        val run = FeedRefresh(version, previous, keepIfEmpty = ranked)
        activeRefresh[tab.key] = run
        jobsFor[tab.key] = jobs
        checkUpTo.remove(tab.key)
        setFeed(tab) {
            it.copy(loading = true, loadingMore = false, errors = emptyList(), next = emptyMap(), newest = emptyMap(), leadIds = emptySet(), settledTail = emptyList(), version = version,
                pageFailures = emptyMap(), completedPages = 0, consumedCursors = emptyMap())
        }

        suspend fun deliver(label: String, posts: List<Post>, translated: Boolean = false) {
            if (posts.isEmpty() || activeRefresh[tab.key] !== run) return
            val ordered = if (ranked) {
                if (label in forYouFollowing) posts.forEach { forYouInNetwork += it.id }
                rankPage(posts.filter { it.id !in seenIds && it.id !in shownForYou }, append = !feed(tab).loading)
            } else posts
            val batch = ordered.recheckedSince(checks)
            if (activeRefresh[tab.key] !== run || batch.isEmpty()) return
            val ready = if (feed(tab).loading) eligible(feed(tab).posts, batch) else emptySet()
            setFeed(tab) { state ->
                val read = if (ranked && ready.isNotEmpty()) readCopies.readIds(state.posts, profileLinks) else emptySet()
                run.arrive(state, batch, ready, nowMillis(), label.takeUnless { translated }) { p ->
                    !ranked || p.id !in seenIds && p.id !in shownForYou && p.id !in read
                }
            }
        }

        try {
            hostTimings.dispatch(jobs).map { source ->
                val label = source.key
                launch {
                    try {
                        val page = firstPage(source, previous)
                        val ordered = if (ranked) page.posts else inOrder(page.posts, sortOf(tab))
                        // A model download in the first batch must not hold back readable
                        // posts farther down the same page. Keep translation work bounded.
                        val pendingTranslation = mutableListOf<Post>()
                        var start = 0
                        while (start < ordered.size && activeRefresh[tab.key] === run) {
                            val end = minOf(start + if (start == 0) FIRST_BATCH else REST_BATCH, ordered.size)
                            val tagged = Page(ordered.subList(start, end), null).tagged(translate = false).posts
                            val (later, ready) = tagged.partition { !savingData && wantsTranslation(it) && translations[it.id]?.isSuccess != true }
                            deliver(label, ready)
                            pendingTranslation.addAll(later)
                            start = end
                        }
                        for (batch in pendingTranslation.chunked(REST_BATCH)) {
                            if (activeRefresh[tab.key] !== run) break
                            pretranslate(batch)
                            deliver(label, batch, translated = true)
                        }
                        if (activeRefresh[tab.key] === run) setFeed(tab) { run.sourceDone(it, label, page.next, page.newest.takeIf { source.newer != null }) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (activeRefresh[tab.key] === run) setFeed(tab) { it.copy(errors = it.errors + "${source.label}: ${e.friendly}") }
                    }
                }
            }.joinAll()
            if (activeRefresh[tab.key] !== run) return@coroutineScope
            val final = run.finish(feed(tab), nowMillis(), if (ranked) null else sortOf(tab))
            setFeed(tab) { final }
            if (reader != null && reader === visibleForYou) {
                val group = publicCopies(visibleRows(final.posts), profileLinks)
                when (run.recommendationNotice(final, group.rows.isNotEmpty(), group.unreadCount(shownForYou, seenIds))) {
                    FeedRefresh.RecommendationNotice.CaughtUp -> message = uiText.caughtUpForNow
                    FeedRefresh.RecommendationNotice.NoNewSuggestions -> message = uiText.noNewSuggestions
                    null -> Unit
                }
            }
        } finally {
            if (activeRefresh[tab.key] === run) activeRefresh.remove(tab.key)
        }
    }

    // The foreground feed owns speculative work. Cancelling its job also cancels Coil requests.
    internal val previewQueue = PreviewQueue(viewModelScope, allowed = { canPrepareFeed && !app.marumaru.platform.savingPower() })
    private fun cancelPrefetch() = previewQueue.cancel()

    /** A custom feed's own order, else yours. */
    private fun sortOf(tab: HomeTab) = customFor(tab)?.order?.let { if (it == FeedStep.Order.Active) Sort.Top else Sort.Latest } ?: filter.sort

    private fun inOrder(posts: List<Post>, sort: Sort = filter.sort) = when (sort) {
        Sort.Latest -> posts.sortedByDescending { it.createdAt }
        Sort.Top -> posts.sortedByDescending { it.appreciations ?: 0 }
    }

    /** Adds the posts [tab] doesn't have yet under the ones it has, unless the tab has been refreshed since [version]. */
    private fun appendBelow(tab: HomeTab, version: Int, posts: List<Post>) = setFeed(tab) { s ->
        if (s.version != version) return@setFeed s
        val known = s.posts.mapTo(HashSet()) { it.id }
        s.copy(posts = s.posts + inOrder(posts.distinctBy { it.id }.filter { it.id !in known }, sortOf(tab)))
    }

    /**
     * Waits until the top of the Home tab you're on is ready to show (its pictures checked), four seconds at most, so
     * the heavy background work (the whole fediverse, Discover) doesn't compete with what you're about to see.
     */
    private suspend fun firstScreenReady() {
        kotlinx.coroutines.withTimeoutOrNull(Timing.FIRST_SCREEN_MS) {
            androidx.compose.runtime.snapshotFlow {
                val posts = homeTabs.getOrNull(homePage)?.let { feed(it).posts }.orEmpty()
                posts.isNotEmpty() && posts.take(12).none { it.picturesPending }
            }.first { it }
        }
    }

    /** Posts the background pass adds to one tab from each network; past this, a feed is long enough to scroll for a while. */
    private val wideMax = 60

    private fun connectionClass() = if (meteredConnection()) "metered" else "unmetered"
    internal val hostTimings = HostTimings(connection = ::connectionClass)
    private val backgroundSlots = kotlinx.coroutines.sync.Semaphore(4)
    // A directory lookup must not consume every slot before the known hosts get a turn.
    private val directorySlots = kotlinx.coroutines.sync.Semaphore(1)

    private data class HostPage(val page: Page, val ms: Long, val fromCache: Boolean, val connection: String)

    /** Share a small request budget across All, For you and custom tabs. The directory can be slow,
     * so ask the already known hosts independently. Only the main dispatcher changes the feed or timings. */
    private suspend fun widenHosts(
        tab: HomeTab, version: Int, n: Network, custom: Pair<CustomFeed, CustomSource>? = null,
        reserve: List<String>? = null,
    ) = kotlinx.coroutines.coroutineScope {
        val generation = feedGeneration
        val account = accounts.firstOrNull { it.network == n }
        val operation = custom?.second?.kind?.name ?: "trends"
        var added = 0
        fun current() = generation == feedGeneration && feed(tab).version == version && canPrepareFeed && !app.marumaru.platform.savingPower()
        fun allowed(host: String) = !app.marumaru.model.domainBlocked(host.lowercase(), Discover.blockedServers)
        if (!current()) return@coroutineScope

        suspend fun read(host: String): HostPage? {
            if (!allowed(host) || !hostTimings.eligible(host)) return null
            val connection = connectionClass()
            val start = TimeSource.Monotonic.markNow()
            val signedIn = accounts
            var cached = false
            var failure: Exception? = null
            val page = try {
                kotlinx.coroutines.withTimeoutOrNull(AppConfig.SERVER_TIMEOUT_MS) {
                    if (custom == null) {
                        val posts = interruptible(Dispatchers.IO) {
                            Discover.trendingOn(n, host, account, maxBytes = reserve?.let { RESERVE_HOST_BYTES }) { cached = true }
                        }
                        Page(posts, null)
                    } else withContext(Dispatchers.IO) {
                        CustomFeeds.serverPage(custom.first, custom.second, n, host, signedIn, renewed, null)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
                null
            }
            val elapsed = start.elapsedNow().inWholeMilliseconds
            if (page == null) {
                if (current()) hostTimings.failure(host, operation, connection, elapsed, failure)
                return null
            }
            if (generation == feedGeneration && page.retryAfterMs > 0) hostTimings.limit(host, page.retryAfterMs)
            return HostPage(page, elapsed, cached, connection)
        }

        suspend fun collect(hosts: List<String>) {
            val ordered = hostTimings.order(hosts, operation).let { if (custom == null) it.take(3) else it }
            readHosts(ordered, backgroundSlots, { current() && (custom != null || added < wideMax) }, ::read) { host, result ->
                if (result == null || !allowed(host)) return@readHosts
                val page = result.page
                if (custom != null && page.next != null) {
                    val (feed, source) = custom
                    val label = "${source.title}|${n.name}|$host"
                    jobsFor[tab.key] = jobsFor[tab.key].orEmpty() + job(label, host, operation) { c ->
                        CustomFeeds.serverPage(feed, source, n, host, accounts, renewed, c)
                    }
                    val cursor = requireNotNull(page.next)
                    setFeed(tab) { it.copy(next = it.next + (label to cursor)) }
                }
                val known = feed(tab).posts.mapTo(HashSet()) { if (custom == null) it.id else it.url ?: it.id }
                val fresh = page.posts.filter { p ->
                    when {
                        custom != null -> known.add(p.url ?: p.id)
                        reserve != null -> p.publicRecommendation() && p.id !in shownForYou && p.id !in seenIds && known.add(p.id)
                        else -> p.id !in seenIds && known.add(p.id)
                    }
                }
                val candidates = if (reserve == null) fresh else visibleUpdates(tab, fresh.take(3 * FeedUpdates.LIMIT))
                if (!result.fromCache && result.connection == connectionClass()) {
                    val useful = if (reserve != null) candidates.size else fresh.filtered(filter, keepOrder = true).count { it.id !in seenIds }
                    hostTimings.record(host, result.ms, useful, operation = operation, returned = page.posts.size)
                }
                if (candidates.isEmpty()) return@readHosts
                val checks = checkRevision
                val tagged = Page(candidates, null).tagged().posts
                if (!current() || !allowed(host)) return@readHosts
                val posts = (if (tab == ForYouTab) rankPage(tagged) else tagged).recheckedSince(checks)
                if (!current() || !allowed(host)) return@readHosts
                added += posts.size
                if (tab == ForYouTab) {
                    // Other hosts can fill the reserve while this response is being ranked.
                    val currentPosts = feed(tab).posts
                    val pool = publicCopies(visibleRows(currentPosts), profileLinks)
                    val room = FeedUpdates.LIMIT - pool.unreadCount(shownForYou, seenIds)
                    if (room <= 0) return@readHosts
                    val eligible = visibleUpdates(tab, posts).mapTo(hashSetOf()) { it.id }
                    val batch = posts.filter { it.picturesPending || it.id in eligible }.take(room)
                    setFeed(tab) { it.copy(posts = (it.posts + batch).distinctBy { p -> p.id }) }
                } else appendBelow(tab, version, posts)
            }
        }

        if (reserve != null) {
            collect(reserve)
            return@coroutineScope
        }
        val initial = Discover.big(n, account)
        launch { collect(initial) }
        val rest = directorySlots.withPermit {
            if (!current()) return@coroutineScope
            withContext(Dispatchers.IO) { Discover.beyond(n, account).second }
        }
        if (current()) {
            val started = initial.mapTo(mutableSetOf(), hostTimings::server)
            collect(rest.filterNot { hostTimings.server(it) in started })
        }
    }

    // Only the foreground Home page broadens its pool. A cover or background transition cancels
    // outstanding work. Retain a cooldown across brief trips into a thread.
    private val lastWiden = mutableMapOf<String, Long>()
    private suspend fun widen(tab: HomeTab, updates: FeedUpdates) {
        if (tab != AllTab && tab != ForYouTab) return
        fun coolingDown() = lastWiden[tab.key]?.let { nowMillis() - it in 0L until 120_000L } == true
        if (coolingDown()) return
        val version = feed(tab).version
        val generation = feedGeneration
        firstScreenReady()
        if (coolingDown() || version != feed(tab).version || generation != feedGeneration ||
            !canPrepareFeed || app.marumaru.platform.savingPower()
        ) return
        if (tab == ForYouTab) {
            val pool = publicCopies(visibleRows(feed(tab).posts + updates.pending), profileLinks)
            if (pool.unreadCount(shownForYou, seenIds) >= FeedUpdates.LIMIT) return
        }
        lastWiden[tab.key] = nowMillis()
        kotlinx.coroutines.coroutineScope {
            if (tab == AllTab) {
                Discover.fediverse.forEach { n -> launch { widenHosts(tab, version, n) } }
            } else {
                // Consult only directories already available. Each selected host gets one bounded read.
                val providers = Discover.fediverse.map { n ->
                    val (big, others) = Discover.beyond(n, accounts.firstOrNull { it.network == n }, cachedOnly = true)
                    n to (big + others)
                }
                reserveHosts(providers, hostTimings).groupBy({ it.first }, { it.second }).forEach { (n, hosts) ->
                    launch { widenHosts(tab, version, n, reserve = hosts) }
                }
            }
        }
    }

    /** The custom feed (or the editor's draft) behind [tab], if it is one. */
    private fun customFor(tab: HomeTab): CustomFeed? {
        val src = tab.source?.takeIf { it.account == CustomFeed.CUSTOM } ?: return null
        return if (tab.key.startsWith("custom-draft:")) draftFeed else customFeeds.firstOrNull { it.id == src.param }
    }

    /** Each server with a cursor remains independently pageable in the custom feed. */
    internal fun widenCustom(tab: HomeTab): () -> Unit {
        val feed = customFor(tab) ?: return {}
        val version = feed(tab).version
        return requests.widen(tab.key) {
            viewModelScope.launch {
                firstScreenReady()
                feed.sources.forEach { source ->
                    CustomFeeds.everyServerOf(feed, source).forEach { n ->
                        launch { widenHosts(tab, version, n, feed to source) }
                    }
                }
            }
        }
    }

    private suspend fun Page.taggedFully() = copy(posts = labelled(posts))

    /**
     * Feeds show as soon as the text is understood. Pictures are checked afterwards ([checkPictures]); until then a
     * post with media counts as sensitive, so with sensitive content off it waits instead of flashing up unchecked.
     */
    private suspend fun Page.tagged(translate: Boolean = true): Page {
        Pictures.heard(posts)
        val tagged = withContext(Dispatchers.Default) { Lang.tag(posts) }
        if (tagged.isEmpty()) return this
        val f = filter
        val done = if (!understandPosts) emptyMap() else runCatching { Classify.tag(tagged.filterNot(f::skipsClassification), images = false) }.getOrNull()?.associateBy { it.id }.orEmpty()
        if (translate) pretranslate(tagged)
        return copy(posts = withPicturesPending(tagged.map { done[it.id] ?: it }))
    }

    /** Translation or ranking can suspend after a batch was labelled with the old settings. */
    private suspend fun List<Post>.recheckedSince(revision: Int): List<Post> {
        var checked = revision
        var rows = this
        while (checked != checkRevision) {
            checked = checkRevision
            rows = Page(rows, null).tagged(translate = false).posts
        }
        return rows
    }

    private fun needsImageLabels(p: Post) = understandPosts &&
        (filter.muted.isNotEmpty() || p.via?.let { filter.accountContent[it]?.muted?.isNotEmpty() } == true)

    /** Tab key + post id of pictures being checked, so each is checked once per tab. */
    private val pictureQueue = mutableSetOf<String>()
    private val pictureChecks = kotlinx.coroutines.CoroutineScope(
        viewModelScope.coroutineContext + kotlinx.coroutines.SupervisorJob(viewModelScope.coroutineContext[kotlinx.coroutines.Job]),
    )

    private fun checkPictures(tab: HomeTab, posts: List<Post>) = pictureChecks.launch {
        // Every group at once, in order (Classify limits how many pictures load together), each landing as it's done:
        // the whole feed is checked in the background, the top first, not when you scroll to it.
        posts.forEach { post -> launch {
            // Queued by place: the tab you're on first, top down; other tabs after it. Each post lands as soon as it's
            // done, four seconds at most, so one slow picture never holds the ones after it.
            val place = feed(tab).posts.indexOfFirst { it.id == post.id }.coerceAtLeast(0)
            val here = place + if (homeTabs.getOrNull(homePage) == tab) 0 else 100_000
            var done = checkOne(post, here)
            land(tab, done)
            if (savingData) return@launch
            if (done.unchecked) {
                // Once more, when what's on screen has loaded: by then the picture usually has too.
                kotlinx.coroutines.delay(Timing.CHECK_AGAIN_MS)
                done = checkOne(done.copy(picturesPending = true), here)
                if (done.unchecked) return@launch
                land(tab, done)
            }
            // What's in the pictures (topics, For you) can wait until everything that's about to show is checked.
            if (understandPosts && !done.nudity && done.imageLabels.isEmpty() && !shouldEaseOff()) {
                runCatching { Classify.tag(listOf(done.ownPictures()), images = true, LATER + here) }.getOrNull()?.firstOrNull()?.let { named -> if (named.imageLabels.isNotEmpty()) land(tab, done.copy(imageLabels = named.imageLabels)) }
            }
        } }
    }

    private fun land(tab: HomeTab, done: Post) {
        landing[tab.key]?.let { it[done.id] = done; return }
        landing[tab.key] = mutableMapOf(done.id to done)
        pictureChecks.launch {
            if (!feed(tab).loading) kotlinx.coroutines.delay(Timing.LAND_MS)
            else kotlinx.coroutines.yield()
            val all = landing.remove(tab.key).orEmpty()
            // Free these slots before scheduling the current rows. An edit may have
            // replaced a photo while its previous version was still being checked.
            all.keys.forEach { pictureQueue.remove(tab.key + it) }
            setFeed(tab) { s ->
                val updated = s.copy(posts = s.posts.map { p -> all[p.id]?.let { p.applyPictureResult(it) } ?: p })
                if (s.loading) {
                    val checked = updated.posts.filter { it.id in all && !it.picturesPending }
                    activeRefresh[tab.key]?.checked(updated, eligible(s.posts, checked), nowMillis()) ?: updated
                } else updated
            }
            // Taking it easy, and little of what was checked passed the filters: look further, or the feed looks empty.
            val near = feed(tab).posts.take(checkUpTo[tab.key] ?: AppConfig.CHECK_AHEAD)
            if (near.none { it.picturesPending } && near.filtered(filter, keepOrder = true).size < 6) checkFurther(tab)
        }
    }

    /** Checks the next posts' pictures; false when there's nothing left waiting. */
    private fun checkFurther(tab: HomeTab): Boolean {
        val now = checkUpTo[tab.key] ?: AppConfig.CHECK_AHEAD
        if (!shouldEaseOff() || feed(tab).posts.drop(now).none { it.picturesPending }) return false
        checkUpTo[tab.key] = now + AppConfig.CHECK_AHEAD
        setFeed(tab) { it }
        return true
    }

    // Snapshot the sets on the main thread. Other sources can finish while ranking runs.
    private suspend fun rankPage(posts: List<Post>, append: Boolean = true): List<Post> {
        val preceding = if (append) feed(ForYouTab).posts.takeLast(4) else emptyList()
        val shown = shownForYou.toSet()
        val following = forYouInNetwork.toSet()
        val model = forYou
        val ranked = withContext(Dispatchers.Default) { model.rank(posts.filter { it.publicRecommendation() }, shown, following, preceding) }
        // A different server or a scroll may have credited these while the model ran.
        val read = readCopies.readIds(ranked, profileLinks)
        return ranked.filter { it.id !in seenIds && it.id !in shownForYou && it.id !in read }
    }

    /** Loads the next page from every source that still has one. Called as the list nears its end. */
    fun loadMore(tab: HomeTab, retry: Boolean = false) {
        if (!retry && checkFurther(tab)) return
        val state = feed(tab)
        if (state.loading || state.loadingMore || !state.hasMore) return
        // Renewed account tokens must be read again before using a saved cursor.
        val sources = if (tab == AllTab || tab == ForYouTab || tab == FollowingTab) sourcesFor(tab) else jobsFor[tab.key].orEmpty()
        val cursors = state.next.pagesToRead(state.pageFailures, retry)
        val jobs = sources.filter { it.key in cursors }.distinctBy { it.key }
        val generation = feedGeneration
        fun current() = feedGeneration == generation && feed(tab).version == state.version
        if (jobs.isEmpty()) return
        requests.paging[tab.key] = viewModelScope.launch {
            setFeed(tab) { it.copy(loadingMore = true) }
            hostTimings.dispatch(jobs, older = true).map { source ->
                val label = source.key
                launch {
                    val cursor = cursors.getValue(label)
                    try {
                        val checks = checkRevision
                        val page = readSource(source, cursor, feed(tab).posts).tagged().let { pg ->
                            if (tab == ForYouTab) {
                                if (label in forYouFollowing) pg.posts.forEach { forYouInNetwork += it.id }
                                pg.copy(posts = rankPage(pg.posts.filter { it.id !in seenIds }))
                            } else pg
                        }
                        val posts = page.posts.recheckedSince(checks)
                        if (current()) setFeed(tab) { s ->
                            val ordered = if (tab == ForYouTab) posts else inOrder(posts, sortOf(tab))
                            s.appendPage(label, cursor, ordered, page.next)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (current() && feed(tab).next[label] == cursor) setFeed(tab) {
                            it.copy(pageFailures = it.pageFailures + (label to uiText.couldntLoadMoreFromNetworkReason(source.label, e.friendly)))
                        }
                    }
                }
            }.joinAll()
            if (current()) setFeed(tab) { it.copy(loadingMore = false, completedPages = it.completedPages + 1) }
        }
    }

    // ---------- saved feeds: Home opens on what you saw last, while the fresh posts load ----------

    private val feedDir = joinPath(cacheDir(), "feeds")
    private val disk = kotlinx.coroutines.sync.Mutex()
    internal var feedGeneration by mutableStateOf(prefs.getLong("feedGeneration", 0L))
        private set
    private fun owner(key: String): FeedOwner {
        val owner = FeedOwner(accounts, feedGeneration)
        if (key.startsWith("${CustomFeed.CUSTOM}|")) return owner.copy(customRevision = prefs.getString("revision:$key", null))
        if (key != AllTab.key && key != ForYouTab.key) return owner
        return owner.copy(servers = Sources.all(accounts).mapNotNull { source ->
            source.host?.let { source.key to it }
        }.toMap())
    }
    private fun fileName(key: String) = feedFileName(key, feedGeneration, forYou.scopeId, followRevision)

    // Read only the first visible feed at startup. Never replace a newer result with a slow read.
    private val savedTabs = allTabs.mapTo(mutableSetOf()) { it.key }

    internal fun restoreFeed(tab: HomeTab) {
        if (!savedTabs.remove(tab.key) || !feed(tab).acceptsSavedPosts()) return
        val reader = owner(tab.key)
        val path = joinPath(feedDir, fileName(tab.key))
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val text = disk.withLock { runCatching { readFileText(path) }.getOrNull() }
                text?.let { FeedSnapshot.decode(reader, tab.key, it) }
            } ?: return@launch
            if (reader != owner(tab.key) || path != joinPath(feedDir, fileName(tab.key)) || tab !in allTabs || !feed(tab).acceptsSavedPosts()) return@launch
            val posts = saved.restorePosts(understandImages, ::withPicturesPending)
            activeRefresh[tab.key]?.restored(posts)
            setFeed(tab) { it.copy(posts = posts, updatedAt = saved.updatedAt) }
        }
    }

    private fun saveFeed(key: String, posts: List<Post>, time: Long) {
        if (key.startsWith("custom-draft:")) return
        val writer = owner(key)
        val checked = understandImages
        val path = joinPath(feedDir, fileName(key))
        viewModelScope.launch {
            disk.withLock {
                if (writer != owner(key) || path != joinPath(feedDir, fileName(key))) return@withLock
                withContext(Dispatchers.IO) {
                    runCatching {
                        makeDirs(feedDir)
                        writeFileText(path, FeedSnapshot.encode(writer, key, time, posts, checked))
                    }
                }
            }
        }
    }

    private fun pruneFeeds() {
        val keep = allTabs.mapTo(mutableSetOf()) { fileName(it.key) }
        viewModelScope.launch {
            disk.withLock { withContext(Dispatchers.IO) { runCatching { pruneFeedFiles(keep) } } }
        }
    }

    private fun forgetFeeds() {
        hostTimings.clear()
        readCopies.clear()
        profileLinks = ProfileLinks()
        selectProfile(profileKey)
        rankingModels.keys.retainAll(accounts.map { it.key }.toSet() + profileKey)
        lastWiden.clear()
        feedGeneration++
        prefs.edit { putLong("feedGeneration", feedGeneration) }
        requests.clear()
        cancelPrefetch()
        activeRefresh.clear()
        jobsFor.clear()
        savedTabs.clear()
        pictureChecks.coroutineContext.cancelChildren()
        landing.clear()
        pictureQueue.clear()
        checkUpTo.clear()
        feeds = emptyMap()
        filter = filter.copy(accountContent = filter.accountContent.filterKeys { key -> accounts.any { it.key == key } })
        pruneFeeds()
    }

    private fun setFeed(tab: HomeTab, f: (FeedState) -> FeedState) {
        val before = feed(tab)
        val next = f(before)
        feeds = feeds + (tab.key to next)
        if (next.loaded && !next.loading && next.updatedAt != null && next.updatedAt != before.updatedAt) {
            saveFeed(tab.key, next.posts, next.updatedAt)
        }
        val near = if (shouldEaseOff()) next.posts.take(checkUpTo[tab.key] ?: AppConfig.CHECK_AHEAD) else next.posts
        near.filter { it.picturesPending && pictureQueue.add(tab.key + it.id) }.takeIf { it.isNotEmpty() }?.let { checkPictures(tab, it) }
    }

    fun setPinned(f: FeedSource, on: Boolean) {
        pinned = pinned.filterNot { Feeds.same(it, f, accounts) }.let { if (on) it + f else it }
        if (!on) pruneFeeds()
        save()
    }

    /** Whether [f] is a Home tab, for a private network whichever of your accounts there it came from. */
    fun isOnHome(f: FeedSource) = pinned.any { Feeds.same(it, f, accounts) }

    /** Whose view of [f] its tab shows. */
    fun viewers(f: FeedSource) = Feeds.viewers(f, accounts)

    suspend fun availableFeeds(a: Account) = withContext(Dispatchers.IO) { Feeds.available(a, renewed) }

    suspend fun ownProfile(a: Account) = withContext(Dispatchers.IO) { Feeds.ownProfile(a) }

    suspend fun playableUrl(p: Post, m: Media, shortSide: Int) = withContext(Dispatchers.IO) { Feeds.playableUrl(p, m, shortSide) }

    fun updateView(v: ViewSpec) {
        views = views.toMutableList().also { it[current] = v }
        save()
    }

    /** Pulls every account's lists ([AccountSync]) into the filter; an account whose server can't be reached keeps its last lists. */
    private suspend fun syncAccountBlocks() {
        val before = filter.fromAccounts
        val got = withContext(Dispatchers.IO) {
            accounts.map { a -> async { a.key to runCatching { AccountSync.fetch(a, renewed) } } }.awaitAll()
        }
        val keep = accounts.mapTo(HashSet()) { it.key }
        val next = filter.fromAccounts.filterKeys { it in keep }.toMutableMap()
        got.forEach { (key, r) -> if (key in keep && filter.fromAccounts[key] == before[key]) r.onSuccess { b -> if (b == null) next.remove(key) else next[key] = b } }
        if (next != filter.fromAccounts) updateFilter(filter.copy(fromAccounts = next))
    }

    fun updateFilter(f: FilterSpec) {
        Discover.blockedServers = f.blockedServers()
        // Only a deliberate sort change can reorder rows the reader has already seen.
        if (f.sort != filter.sort) feeds = feeds.mapValues { (key, st) -> if (key == ForYouTab.key || key.startsWith("custom")) st else st.copy(posts = inOrder(st.posts, f.sort), settledTail = emptyList()) }
        filter = f
        save()
    }

    fun setBlurEverywhere(on: Boolean) {
        views = views.map { it.copy(display = it.display.copy(blurSensitive = on), baseDisplay = it.baseDisplay.copy(blurSensitive = on)) }
        save()
    }

    /** The theme is app-wide, so it's set on every view (and what Reset returns to). */
    fun setThemeEverywhere(t: ThemeMode) {
        views = views.map { it.copy(display = it.display.copy(theme = t), baseDisplay = it.baseDisplay.copy(theme = t)) }
        save()
    }


    private fun save() = prefs.edit {
        putString("views", json.encodeToString(views))
        putInt("current", current)
        putString("filter", json.encodeToString(filter))
        putString("pinned", json.encodeToString(pinned))
    }

    private fun loadViews(): List<ViewSpec> {
        val saved = prefs.getString("views", null)
            ?.let { runCatching { json.decodeFromString<List<ViewSpec>>(it) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: return defaultViews
        // Views saved before Shorts existed get it once; remove it and it stays gone.
        if (prefs.getBoolean("shortsAdded", false) || saved.any { it.display.layout == Layout.Shorts }) return saved
        prefs.edit { putBoolean("shortsAdded", true) }
        return saved + defaultViews.first { it.display.layout == Layout.Shorts }
    }

    // ---------- navigation ----------

    fun push(r: Route) {
        if (!Has.client.accountCreation && (r is Route.SignUp || r is Route.Servers && r.signUp)) return
        if (r is Route.MediaOf && Has.client.hides(r.post) || r is Route.Watch && Has.client.hides(r.post)) {
            message = uiText.hiddenSensitive
            return
        }
        when (r) {
            is Route.ThreadOf -> learn(r.post, ForYou.Action.Open)
            is Route.Compose -> { r.replyTo?.let { learn(it, ForYou.Action.Reply) }; r.quote?.let { learn(it, ForYou.Action.Quote) } }
            is Route.MediaOf -> learn(r.post, ForYou.Action.Media)
            is Route.Watch -> learn(r.post, ForYou.Action.Media)
            else -> Unit
        }
        stack.add(r)
    }
    fun pop() = stack.removeLastOrNull()

    fun openProfile(p: Post) {
        learn(p, ForYou.Action.Profile)
        push(Route.ProfileOf(ProfileRef(p.network, p.host, p.authorId, p.via, p.handle), Person(p.network, p.authorId, p.author, p.handle, p.avatar, p.host, via = p.via)))
    }
    fun openProfile(person: Person) = push(Route.ProfileOf(ProfileRef(person.network, person.host, person.id, person.via, person.handle), person))

    // ---------- actions ----------

    fun shown(p: Post) = p.withInteractions(overrides[p.interactionKey])

    /** Accounts you can reply to [p] from. */
    fun repliers(p: Post) = Social.repliers(p, accounts)

    /** The account chosen for replies on each network (or private server), until the app closes. */
    private val replyAs = androidx.compose.runtime.mutableStateMapOf<String, String>()
    private fun replyPlace(p: Post) = if (p.network == Network.Private) "${p.network}:${p.host}" else p.network.name

    /** The account a reply to [p] comes from: the one you last chose there, else the best match. */
    fun replier(p: Post): Account? = repliers(p).let { all -> all.firstOrNull { it.key == replyAs[replyPlace(p)] } ?: all.firstOrNull() }
    fun replyFrom(p: Post, a: Account) { replyAs[replyPlace(p)] = a.key }

    // A failed submission belongs to the outbox until explicitly reviewed or kept.
    // Never overwrite a newer reply being typed under the same parent.
    fun replyDraft(post: Post) = drafts.firstOrNull { !it.pendingSend && it.answers(post) }

    fun changeReply(post: Post, account: Account, text: String) {
        val draft = replyDraft(post) ?: SavedDraft("", savedAt = nowMillis(), replyTo = post)
        saveDraft(draft.copy(text = text, selected = setOf(account.key), owners = setOf(account.key)), typing = true)
    }

    private var limitsRead by mutableIntStateOf(0)

    /** The most characters a post from [a] can have; null when its server has no limit or doesn't say. */
    fun limit(a: Account): Int? { limitsRead; return Limits.of(a) }

    fun imageLimit(a: Account): Int { limitsRead; return Limits.imageBytes(a) }

    fun photoLimit(a: Account, replying: Boolean): Int {
        limitsRead
        return app.marumaru.features.PostOptions.photos(a, replying)
    }

    /** Reads the limits of servers that set their own, once each. */
    suspend fun loadLimits(of: List<Account>) {
        if (withContext(Dispatchers.IO) { of.map { a -> async { Limits.fetch(a) } }.awaitAll() }.any { it }) limitsRead++
    }

    /** Goes up when you reply, edit or delete, so an open thread loads again and shows it. */
    var threadChanges by mutableIntStateOf(0)
        private set

    /** Posts deleted since the app opened: gone from every list at once. */
    var deleted by mutableStateOf(setOf<String>())
        private set

    fun toggleLike(p0: Post) {
        val on = !shown(p0).liked
        if (on) learn(p0, ForYou.Action.Like)
        act(p0, { p ->
            when (p.network) {
                Network.Lemmy -> p.withLemmyVote(if (on) 1 else 0)
                Network.Misskey -> Social.withReaction(p, "❤", on)
                else -> p.withLike(on)
            }
        }) { a, p -> Social.setLiked(a, p, on, renewed) }
    }

    /** Lemmy's downvote; For you takes it as "less like this". */
    fun toggleDownvote(p0: Post) {
        val vote = if (shown(p0).disliked) 0 else -1
        if (vote == -1) learn(p0, ForYou.Action.NotInterested)
        act(p0, { it.withLemmyVote(vote) }) { a, p -> Social.setVote(a, p, vote, renewed) }
    }

    /** Reposts go out from an account whose network has them (a Lemmy post is boosted from Mastodon, say). */
    private val reposters = setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Bluesky, Network.Misskey, Network.Nostr)

    fun toggleRepost(p0: Post) {
        val on = !shown(p0).reposted
        if (on) learn(p0, ForYou.Action.Repost)
        act(p0, { it.withRepost(on) }, pick = { p -> Social.actors(p, accounts).firstOrNull { it.network in reposters } }) { a, p ->
            Social.setReposted(a, p, on, renewed)
        }
    }

    private val edits = mutableMapOf<InteractionKey, PostEdits>()

    /** Update immediately. Different posts can send in parallel, but an undo needs the first request's record ID. */
    private fun act(p0: Post, optimistic: (Post) -> Post, pick: (Post) -> Account? = { Social.accountFor(it, accounts) }, send: (Account, Post) -> Post) {
        val p = shown(p0)
        val a = pick(p) ?: run {
            needAccount = uiText.addNetworkAccountDoThat(p.sourceName)
            return
        }
        val key = p.interactionKey
        val queue = edits.getOrPut(key) { PostEdits(p) }
        val idle = queue.next == null
        queue.enqueue(PostEdits.Edit(a.key, optimistic, send))
        overrides = overrides + (key to optimistic(p))
        if (!idle) return
        viewModelScope.launch {
            try {
                while (true) {
                    val edit = queue.next ?: break
                    val base = queue.confirmed
                    val actor = account(edit.accountKey)
                    val response = when {
                        // A failed like followed by an unlike already leaves the post unliked.
                        edit.apply(base) == base || actor == null -> null
                        else -> try {
                            withContext(Dispatchers.IO) { edit.send(actor, base) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (e is HttpError && e.code == 401) needAccount = uiText.handleSignedOutSignAgain(actor.handle)
                            else message = e.friendly
                            null
                        }
                    }
                    // A sign-out may have discarded the queue while the server was replying.
                    if (edits[key] !== queue) break
                    queue.finish(response)
                    overrides = overrides + (key to queue.visible)
                }
            } finally {
                if (edits[key] === queue) edits.remove(key)
            }
        }
    }

    /** Whether you follow someone (by [personKey]), as last seen this session: the Follow button shows without waiting. */
    val followKnown = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()

    suspend fun follow(person: Person, on: Boolean): Person? {
        val a = person.followAccount(accounts)
        if (a == null && (person.via != null || person.network == Network.Private)) {
            message = uiText.signedOutSignInAgain
            return null
        }
        // No account there (or one that can't sign, like a read-only Nostr key), or followed here already: on this device.
        if (a == null || (a.network == Network.Nostr && a.secret == null) || (!on && followsLocally(person))) {
            setLocalFollow(person, on)
            if (on) message = uiText.followingHandleOnThisDevice(person.handle)
            return person.copy(isFollowing = on)
        }
        return try {
            withContext(Dispatchers.IO) { Social.setFollowing(a, person, on, renewed) }
        } catch (e: Exception) {
            message = e.friendly
            null
        }
    }

    // ---------- screens that load on demand ----------

    /**
     * Labels for posts a screen is about to show: language, topics and tone from the text, which is quick, so filters
     * apply from the start. Pictures come after ([picturesChecked]); until then their media stays covered.
     */
    suspend fun quickLabels(posts: List<Post>): List<Post> = Page(posts, null).tagged().posts

    /**
     * [p] with its pictures checked: media covered where needed, never a change that would hide a post already shown.
     * With sensitive posts enabled, wait at most four seconds. A failed or timed-out check
     * releases the text with its images covered until a verdict arrives or the reader reveals them.
     */
    suspend fun checkOne(p: Post, priority: Int = 0): Post {
        if (!p.picturesPending) return p
        // No speculative classifier downloads. Keep unchecked media covered until an explicit reveal.
        if (savingData && Classify.cachedPictures(p, needsImageLabels(p)) == null) {
            return p.finishPictureCheck(null, filter.showSensitive)
        }
        val checked = kotlinx.coroutines.withTimeoutOrNull(if (filter.showSensitive) 4_000 else Long.MAX_VALUE) {
            try {
                val result = Classify.check(p.ownPictures(), priority) ?: return@withTimeoutOrNull null
                // Muted words can match the picture labels too.
                if (needsImageLabels(p)) Classify.tag(listOf(result), images = true, priority).first() else result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        return p.finishPictureCheck(checked, filter.showSensitive)
    }

    /** [posts] with their pictures checked, all at once (see [checkOne]): four seconds at most for the lot. */
    suspend fun picturesChecked(posts: List<Post>): List<Post> = kotlinx.coroutines.coroutineScope {
        posts.mapIndexed { i, p -> async { checkOne(p, i) } }.awaitAll()
    }

    /**
     * [p]'s thread as it comes from the network, shown at once: only pictures still to be checked are marked (they wait,
     * as in feeds). Language, topics and emotion follow from [labelled].
     */
    suspend fun thread(p: Post) = withContext(Dispatchers.IO) { Social.thread(p, Social.accountFor(p, accounts), renewed) }.let { t ->
        t.updated(withPicturesPending(t.ancestors + t.focus + t.replies.map { it.first }))
    }

    /** [t]'s posts with language, topics and emotion worked out (and pictures still to check marked). */
    suspend fun labelled(t: Thread): List<Post> = quickLabels(t.ancestors + t.focus + t.replies.map { it.first })

    /** Posts with media that haven't been checked yet, marked so they wait for [checkOne] (see [tagged]). */
    private fun withPicturesPending(posts: List<Post>) = posts.map(::preparePictures)

    internal fun preparePictures(post: Post) = post.preparePictures(filter, understandImages) {
        Classify.cachedPictures(it, needsImageLabels(it))
    }

    /** Keep overlapping parents as anchors, but only check new replies' pictures. */
    internal suspend fun moreReplies(t: Thread): ReplyPage {
        val cursor = requireNotNull(t.next)
        val (more, next) = withContext(Dispatchers.IO) { Social.moreReplies(t.focus, Social.accountFor(t.focus, accounts), cursor, t.replies) }
        val known = t.replies.mapTo(HashSet()) { it.first.id }
        val fresh = more.mapNotNull { (post, _) -> post.takeIf { known.add(it.id) } }
        val checked = picturesChecked(quickLabels(fresh)).associateBy { it.id }
        return ReplyPage(t.focus, cursor, more.map { (r, d) -> (checked[r.id] ?: r) to d }, next)
    }

    /** [t]'s posts that had pictures to check, now checked (see [picturesChecked]). */
    suspend fun picturesChecked(t: Thread): List<Post> = picturesChecked((t.ancestors + t.focus + t.replies.map { it.first }).filter { it.picturesPending })

    internal var profileLinks by mutableStateOf(ProfileLinks())
        private set

    fun linkedProfiles(person: Person) = profileLinks.connections(person).filter { link ->
        val ref = link.ref
        ref.network in publicNetworks && !filter.hidesAuthor(ref.network, link.address, ref.host, ref.id)
    }

    suspend fun profile(ref: ProfileRef) = withContext(Dispatchers.IO) {
        Social.profile(ref, accounts.firstOrNull { it.key == ref.via } ?: accounts.firstOrNull { it.network == ref.network && it.host == ref.host }
            ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }, renewed)
    }.let { it.copy(posts = quickLabels(it.posts)) }.also {
        Pictures.heard(it.person)
        if (it.person.network in publicNetworks) profileLinks = profileLinks.observed(it.person)
    }

    /** [profile]'s next page of posts, labelled like any feed (see [Social.profilePosts]). */
    suspend fun profileMore(ref: ProfileRef, profile: Profile): Page {
        val cursor = profile.next ?: return Page(emptyList(), null)
        // Mastodon pages by the id the profile resolved to (a relayed post can carry another server's).
        val at = if (ref.network in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica) && !ref.id.startsWith("http")) ref.copy(id = profile.person.id) else ref
        val a = accounts.firstOrNull { it.key == ref.via } ?: accounts.firstOrNull { it.network == ref.network && it.host == ref.host }
            ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }
        return withContext(Dispatchers.IO) { Social.profilePosts(at, a, renewed, cursor) }.let { it.copy(posts = quickLabels(it.posts)) }
    }

    /** Just who someone is and whether you follow them: no posts, so it's one quick request (a follow button, an edit form). */
    suspend fun person(ref: ProfileRef) = withContext(Dispatchers.IO) {
        Social.profile(ref, accounts.firstOrNull { it.key == ref.via } ?: accounts.firstOrNull { it.network == ref.network && it.host == ref.host }
            ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }, renewed, withPosts = false).person
    }.also(Pictures::heard)

    /**
     * Search, network by network: [show] gets the results so far each time they grow, with the same labels as feeds
     * so filters apply. What arrives in the first second is sorted together; later results go below, nothing moves.
     */
    /** A search across networks: [start] gets every network's first page, [more] the next page from each that has one. */
    // Stable: Compose gives inner classes no $stable field, and a composable that captures one crashed release builds reading it.
    @androidx.compose.runtime.Stable
    inner class SearchLoad(private val q: String, private val only: Network?, private val show: (SearchResults) -> Unit) {
        private var cur = SearchResults(emptyList(), emptyList(), emptyList())
        val hasMore get() = cur.next.isNotEmpty()
        private val consumed = mutableMapOf<Network, MutableSet<String>>()
        var pageFailures by mutableStateOf(emptyMap<Network, String>())
            private set

        private fun add(scope: kotlinx.coroutines.CoroutineScope, parts: List<SearchResults>) {
            val knownPosts = cur.posts.mapTo(HashSet()) { it.id }
            parts.forEach { Pictures.heardPeople(it.people) }
            val knownPeople = cur.people.mapTo(HashSet()) { "${it.network}:${it.host}:${it.id}" }
            val knownFeeds = cur.feeds.mapTo(HashSet()) { "${it.network}:${it.kind}:${it.param}" }
            val posts = parts.flatMap { it.posts }.distinctBy { it.id }.filter { it.id !in knownPosts }.sortedByDescending { it.createdAt }
            cur = SearchResults(
                cur.posts + posts,
                cur.people + parts.flatMap { it.people }.distinctBy { "${it.network}:${it.host}:${it.id}" }.filter { "${it.network}:${it.host}:${it.id}" !in knownPeople },
                cur.errors + parts.flatMap { it.errors },
                cur.feeds + parts.flatMap { it.feeds }.distinctBy { "${it.network}:${it.kind}:${it.param}" }.filter { "${it.network}:${it.kind}:${it.param}" !in knownFeeds },
                cur.next + parts.fold(emptyMap()) { m, r -> m + r.next },
            )
            show(cur)
            // Pictures are checked post by post, each landing as soon as it's done.
            posts.filter { it.picturesPending }.forEachIndexed { i, p -> scope.launch { val c = checkOne(p, i); cur = cur.copy(posts = cur.posts.map { if (it.id == c.id) c else it }); show(cur) } }
        }

        suspend fun start() = kotlinx.coroutines.coroutineScope {
            val early = mutableListOf<SearchResults>()
            var gathering = true
            val window = launch { kotlinx.coroutines.delay(Timing.GATHER_MS); gathering = false; if (early.isNotEmpty()) { add(this@coroutineScope, early.toList()); early.clear() } }
            Social.search(q, accounts, renewed, only) { part ->
                val ready = part.copy(posts = quickLabels(part.posts))
                withContext(Dispatchers.Main) { if (gathering) early += ready else add(this@coroutineScope, listOf(ready)) }
            }
            if (gathering) { window.cancel(); gathering = false; add(this, early.toList()); early.clear() }
        }

        /** Results and errors stay with this search, including late page responses. */
        suspend fun more(retry: Boolean) = kotlinx.coroutines.coroutineScope {
            cur.next.pagesToRead(pageFailures, retry).map { (n, cursor) ->
                launch {
                    try {
                        val page = withContext(Dispatchers.IO) {
                            Social.searchPosts(n, accounts.firstOrNull { it.network == n }, q, renewed, cursor)
                        }
                        val ready = quickLabels(page.posts)
                        val history = consumed.getOrPut(n) { mutableSetOf() }
                        cur = cur.copy(next = cur.next.afterPage(n, cursor, page.next, history))
                        history += cursor
                        pageFailures = pageFailures - n
                        add(this@coroutineScope, listOf(SearchResults(ready, emptyList(), emptyList())))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        pageFailures = pageFailures + (n to uiText.couldntLoadMoreFromNetworkReason(n.label, e.friendly))
                    }
                }
            }.joinAll()
        }
    }

    fun searchLoad(q: String, only: Network?, show: (SearchResults) -> Unit) = SearchLoad(q, only, show)

    // ---------- discover ----------

    /** Discover pages per network: null while loading, failure if the network didn't answer. */
    var discover by mutableStateOf(mapOf<Network, Result<DiscoverPage>?>())
        private set

    /** Hashtags trending across the whole fediverse (FediBuzz), for Discover's All tab. */
    var fediverseTrends by mutableStateOf<List<Topic>>(emptyList())
        private set

    /** Loads [n]'s Discover page again (after it failed). */
    fun retryDiscover(n: Network) { discover = discover - n; loadDiscover() }

    fun loadDiscover(force: Boolean = false) {
        if (Has.fediverse && (force || fediverseTrends.isEmpty())) viewModelScope.launch {
            fediverseTrends = withContext(Dispatchers.IO) { runCatching { FediBuzz.trendingTags(Lang.device).take(12) }.getOrDefault(emptyList()) }
                .map { Topic("#$it", uiText.acrossTheFediverse, null) }
        }
        publicNetworks.forEach { n ->
            if (!force && discover[n] != null) return@forEach
            discover = discover + (n to null)
            discoverMore = discoverMore - n
            discoverCursors = discoverCursors - n
            discoverLoading = discoverLoading - n
            val run = (discoverRuns[n] ?: 0) + 1
            discoverRuns[n] = run
            viewModelScope.launch {
                val a = accounts.firstOrNull { it.network == n }
                // The page shows as soon as anything arrives and fills in as more servers answer, without moving what's
                // already there: sections only grow at the end, and posts appear once labelled (language, nudity,
                // topics, so filters apply and nothing vanishes later), a dozen at a time, each batch below the last.
                val done = mutableMapOf<String, Post>()
                val order = mutableListOf<String>()
                var latest: DiscoverPage? = null
                var shownPage = DiscoverPage()
                var labelling: kotlinx.coroutines.Job? = null
                fun <T> grow(old: List<T>, new: List<T>, cap: Int, key: (T) -> Any): List<T> {
                    val fresh = new.associateBy(key)
                    val kept = old.map { fresh[key(it)] ?: it }
                    val have = kept.mapTo(HashSet(), key)
                    return kept + new.filter { key(it) !in have }.take((cap - kept.size).coerceAtLeast(0))
                }
                fun show() {
                    if (discoverRuns[n] != run) return // a newer load (e.g. after signing in) took over
                    val pg = latest ?: return
                    shownPage = DiscoverPage(
                        topics = grow(shownPage.topics, pg.topics, 15) { it.name.lowercase() },
                        people = grow(shownPage.people, pg.people.also(Pictures::heardPeople), 20) { "${it.network}:${it.host}:${it.id}" },
                        showcases = grow(shownPage.showcases, pg.showcases, 20) { "${it.network}:${it.kind}:${it.param}" },
                        links = grow(shownPage.links, pg.links, 12) { it.url },
                        posts = order.mapNotNull { done[it] },
                        next = pg.next,
                    )
                    discover = discover + (n to Result.success(shownPage))
                }
                fun arrived(pg: DiscoverPage) {
                    latest = pg
                    show()
                    if (labelling?.isActive == true) return
                    labelling = viewModelScope.launch {
                        while (discoverRuns[n] == run) {
                            val todo = latest?.posts.orEmpty().filter { it.id !in done }.take(12)
                            if (todo.isEmpty()) break
                            val batch = Page(todo, null).tagged().posts
                            batch.forEach { p -> if (done.put(p.id, p) == null) order += p.id }
                            show()
                            // Pictures are checked after the posts show (media covered meanwhile), a few at a time.
                            val pending = batch.filter { it.picturesPending }
                            // Each post on its own, landing as soon as it's checked (four seconds at most).
                            pending.forEach { post ->
                                viewModelScope.launch {
                                    val r = checkOne(post, 200_000 + order.indexOf(post.id).coerceAtLeast(0))
                                    if (done[r.id]?.picturesPending == true) done[r.id] = r
                                    show()
                                }
                            }
                        }
                    }
                }
                try {
                    arrived(withContext(Dispatchers.IO) { Discover.page(n, a, renewed) { pg -> withContext(Dispatchers.Main) { arrived(pg) } } })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if ((latest == null || latest!!.isEmpty) && discoverRuns[n] == run) discover = discover + (n to Result.failure(e))
                }
            }
        }
    }

    /** Which load of each network's Discover page is current; an older one still answering is ignored. */
    private val discoverRuns = mutableMapOf<Network, Int>()

    /** Drops [n]'s Discover page once it has loaded, so it's fetched again as whoever is now signed in there. */
    private fun forgetDiscover(n: Network) {
        if (n !in discover) return
        discover = discover - n
        loadDiscover()
    }

    /** Popular posts loaded beyond Discover's first page, and each network's next cursor. */
    var discoverMore by mutableStateOf(mapOf<Network, List<Post>>())
        private set
    private var discoverCursors by mutableStateOf(mapOf<Network, DiscoverCursor>())
    internal fun discoverCursor(n: Network) = discoverCursors[n] ?: DiscoverCursor(discover[n]?.getOrNull()?.next)
    var discoverLoading by mutableStateOf(setOf<Network>())
        private set

    /** Next page of Popular posts for [n], or for every network when null (the All tab). */
    fun loadMoreDiscover(n: Network?, manual: Boolean = false) {
        if (savingData && !manual) return
        (if (n == null) publicNetworks else listOf(n)).forEach { net ->
            if (net in discoverLoading) return@forEach
            val position = discoverCursor(net)
            val cursor = position.next ?: return@forEach
            val run = discoverRuns[net]
            val account = accounts.firstOrNull { it.network == net }
            discoverLoading = discoverLoading + net
            viewModelScope.launch {
                try {
                    val p = withContext(Dispatchers.IO) { Sources.public(net, account, cursor, renewed) }.taggedFully()
                    if (discoverRuns[net] != run) return@launch
                    val known = (discover[net]?.getOrNull()?.posts.orEmpty() + discoverMore[net].orEmpty()).mapTo(hashSetOf()) { it.id }
                    val fresh = p.posts.filter { known.add(it.id) }
                    discoverMore = discoverMore + (net to discoverMore[net].orEmpty() + fresh)
                    discoverCursors = discoverCursors + (net to position.after(p))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (discoverRuns[net] != run) return@launch
                    discoverCursors = discoverCursors + (net to position.copy(next = null))
                    message = uiText.couldntLoadMoreFromNetworkReason(net.label, e.friendly)
                } finally {
                    if (discoverRuns[net] == run) discoverLoading = discoverLoading - net
                }
            }
        }
    }

    suspend fun showcasePosts(s: Showcase, cursor: String?) =
        withContext(Dispatchers.IO) { Discover.posts(s, accounts.firstOrNull { it.network == s.network && it.host == s.host } ?: accounts.firstOrNull { it.network == s.network }, cursor, renewed) }

    /** Pins a showcase as a Home tab, using your account on that network. Groups need no account. */
    suspend fun pin(s: Showcase): Boolean {
        if (s.kind == "group" || (s.network == Network.Lemmy && s.kind == "community" && accounts.none { it.network == Network.Lemmy })) {
            setPinned(Groups.source(s), true)
            message = uiText.pinnedTitleToHome(s.title)
            return true
        }
        val a = accounts.firstOrNull { it.network == s.network && it.host == s.host } ?: accounts.firstOrNull { it.network == s.network }
            ?: run { needAccount = uiText.addNetworkAccountPin(s.network.label); return false }
        val src = try {
            withContext(Dispatchers.IO) { Discover.pinnable(s, a) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = uiText.couldntPinThisReason(e.friendly)
            return false
        } ?: run { message = uiText.couldntFindThisOnHost(a.host); return false }
        setPinned(src, true)
        message = uiText.pinnedTitleToHome(s.title)
        return true
    }

    fun isPinned(s: Showcase) = pinned.any { it.network == s.network && it.title == s.title }


    // ---------- inbox ----------

    var notices by mutableStateOf<List<Notice>>(emptyList())
        private set
    var inboxErrors by mutableStateOf<List<String>>(emptyList())
        private set
    private var inboxGeneration by mutableStateOf<Long?>(null)
    val inboxLoading get() = inboxGeneration == feedGeneration
    var inboxKinds by mutableStateOf(NoticeKind.entries.toSet())

    /** Only fresh, still-visible events can open a conversation. Never guess from a bare post ID. */
    internal suspend fun openAlert(target: String): String? {
        val reader = InboxTarget.account(target, accounts) ?: return uiText.alertUnavailable
        val page = try {
            withContext(Dispatchers.IO) { Social.notifications(reader, renewed) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return error.friendly
        }
        val current = InboxTarget.account(target, accounts) ?: return uiText.alertUnavailable
        val raw = InboxTarget.resolve(target, current, page) ?: return uiText.alertUnavailable
        val notice = InboxCheck.labelled(listOf(raw), filter).single()
        if (InboxTarget.account(target, accounts) == null) return uiText.alertUnavailable
        if (notice.post?.id in deleted || filter.hidesNotice(notice)) return uiText.alertUnavailable
        val post = notice.post
        val person = notice.who
        when {
            post != null -> push(Route.ThreadOf(post.copy(via = current.key)))
            notice.kind == NoticeKind.Follow && person != null -> openProfile(person.copy(via = current.key))
            else -> return uiText.alertUnavailable
        }
        return null
    }

    fun refreshInbox() {
        if (inboxLoading || accounts.isEmpty()) return
        cancelInboxPaging()
        // A sign-in must start its own pass. InboxReads shares any unchanged account's
        // in-flight request, while only the latest generation can publish its result.
        val generation = feedGeneration
        inboxGeneration = generation
        inboxErrors = emptyList()
        viewModelScope.launch {
            // What answers within the first second is merged together; later answers merge as they come.
            val early = mutableListOf<Notice>()
            var gathering = true
            fun publishEarly() {
                gathering = false
                if (generation == feedGeneration) mergeNotices(early.toList())
                early.clear()
            }
            val window = launch { kotlinx.coroutines.delay(Timing.GATHER_MS); publishEarly() }
            accounts.map { a ->
                launch {
                    try {
                        val found = InboxCheck.labelled(withContext(Dispatchers.IO) { Social.notifications(a, renewed) }, filter)
                        if (generation == feedGeneration) {
                            inboxPages = inboxPages.first(a.key, found)
                            if (gathering) early += found else mergeNotices(found)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (generation == feedGeneration) inboxErrors = inboxErrors + "${networkName(a.network, a.host)}: ${e.friendly}"
                    }
                }
            }.joinAll()
            window.cancel()
            publishEarly()
            if (inboxGeneration == generation) inboxGeneration = null
        }
    }

    /**
     * Adds [found] without moving what's on screen: anything newer than the top goes above it (the list keeps your
     * place), the rest below, each part newest first. Notifications already shown stay where they are.
     */
    private fun mergeNotices(found: List<Notice>) {
        val current = found.filter { n -> accounts.any { a -> n.network == a.network && n.id.startsWith(a.key + ":") } }
        Pictures.heardPeople(current.mapNotNull { it.who })
        val known = notices.mapTo(HashSet()) { it.id }
        val fresh = current.distinctBy { it.id }.filter { it.id !in known }.sortedByDescending { it.at }
        if (fresh.isEmpty()) return
        val top = notices.firstOrNull()?.at
        val (newer, older) = if (top == null) fresh to emptyList() else fresh.partition { it.at > top }
        notices = newer + notices + older
    }

    /** When the newest notification you've seen came in: the Inbox tab is marked while there's anything newer. */
    var inboxSeen by mutableStateOf(settings.getLong("inboxSeen", 0L).let { if (it > 0) it else nowMillis().also { now -> settings.edit { putLong("inboxSeen", now) } } })
        private set
    val inboxHasNew get() = notices.any { it.at.toEpochMilliseconds() > inboxSeen && it.kind in inboxKinds && !filter.hidesNotice(it) }

    fun markInboxSeen() {
        val newest = notices.maxOfOrNull { it.at.toEpochMilliseconds() } ?: return
        if (newest <= inboxSeen) return
        inboxSeen = newest
        settings.edit { putLong("inboxSeen", newest) }
    }

    internal var inboxPages by mutableStateOf(InboxPages())
        private set
    var inboxLoadingMore by mutableStateOf(false)
        private set
    private var olderInbox: kotlinx.coroutines.Job? = null

    internal fun cancelInboxPaging(resetBudget: Boolean = false) {
        olderInbox?.cancel()
        olderInbox = null
        inboxLoadingMore = false
        if (resetBudget) inboxPages = inboxPages.copy(skipped = 0)
    }

    /** Each round is based on per-account cursors, never the length of the filtered list. */
    fun loadMoreInbox(manual: Boolean = false) {
        // First-page checks merge by ID and keep established cursors. An explicit retry can
        // use that cursor even while the foreground check is in flight.
        if ((inboxLoading && !manual) || inboxLoadingMore || inboxKinds.isEmpty()) return
        if (!manual && (!inboxPages.automatic || savingData)) return
        val cursors = inboxPages.requests(retry = manual && inboxPages.failures.isNotEmpty())
        val todo = accounts.filter { it.key in cursors }
        if (todo.isEmpty()) return
        val generation = feedGeneration
        val kinds = inboxKinds
        val rules = filter
        fun current() = generation == feedGeneration && rules == filter && kinds == inboxKinds
        inboxLoadingMore = true
        olderInbox = viewModelScope.launch {
            val known = notices.mapTo(HashSet()) { it.id }
            var matched = false
            todo.map { a ->
                launch {
                    try {
                        val page = InboxCheck.labelled(withContext(Dispatchers.IO) {
                            Social.notifications(a, renewed, cursors.getValue(a.key))
                        }, rules)
                        if (current()) {
                            inboxPages = inboxPages.advanced(a.key, page, known)
                            if (page.any { it.id !in known && it.kind in kinds && !rules.hidesNotice(it) }) matched = true
                            mergeNotices(page)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (current()) inboxPages = inboxPages.copy(failures = inboxPages.failures +
                            (a.key to uiText.couldntLoadMoreFromNetworkReason(networkName(a.network, a.host), e.friendly)))
                    }
                }
            }.joinAll()
            if (current()) inboxPages = inboxPages.finish(matched, manual)
            inboxLoadingMore = false
        }
    }

    // ---------- compose ----------

    suspend fun defaultAudience(a: Account) = withContext(Dispatchers.IO) { runCatching { PrivateNet.defaultAudience(a) }.getOrNull() }

    private suspend fun sendPosts(d: Draft, to: List<Account>, more: List<String>) = withContext(Dispatchers.IO) {
        val sending = coroutineContext.job
        publishDestinations(d, to, more, onRenewed = { previous, next ->
            viewModelScope.launch(Dispatchers.Main) {
                if (!sending.isCancelled) account(previous.key).renewedForPost(previous, next)?.let(::replaceAccount)
            }
        }) { account, part, renew -> Social.publish(account, part, renew) }
    }

    private fun refreshPosted(keys: Set<String>) {
        refresh(FollowingTab)
        allTabs.filter { t -> t.source?.let { s -> s.account in keys || viewers(s).any { it.key in keys } } == true }.forEach(::refresh)
    }

    /** An edit stays in the composer until the server confirms it. */
    internal suspend fun publish(d: Draft, to: List<Account>, more: List<String> = emptyList()): PublishResult {
        val result = sendPosts(d, to, more)
        if (result.failed.size < to.size) {
            if (d.replyTo != null || d.editing != null) threadChanges++
            refreshPosted(to.map { it.key }.toSet() - result.failed.keys)
        }
        return result
    }

    // ---------- for you ----------

    /** Posts shown in For you since the last refresh; the ones you scrolled past teach the model a little. */
    private val seenInForYou = mutableSetOf<String>()
    private val engaged = mutableSetOf<String>()

    fun seen(p: Post) {
        seenInForYou += p.id
        markSeen(p)
    }

    /** Every post you've scrolled past on any Home tab (newest 5,000, kept between launches); For you leaves them out. */
    private val seenFile = joinPath(filesDir(), "seen.txt")
    private val seenIds: LinkedHashSet<String> = runCatching { LinkedHashSet(readFileText(seenFile).lines().filter { it.isNotBlank() }) }.getOrDefault(LinkedHashSet())
    private var seenDirty = 0

    fun markSeen(tab: HomeTab, p: Post) {
        activeRefresh[tab.key]?.exposed(p.id)
        markSeen(p)
    }

    fun markSeen(p: Post) {
        markSeenId(p.id)
        if (Has.forYou && p.publicRecommendation()) readCopies.remember(p)
    }

    private fun markSeenId(id: String) {
        if (!seenIds.add(id)) return
        while (seenIds.size > 5000) seenIds.remove(seenIds.first())
        if (++seenDirty >= 25) saveSeen()
    }

    private fun saveSeen() {
        seenDirty = 0
        val snapshot = seenIds.toList()
        viewModelScope.launch(Dispatchers.IO) { runCatching { writeFileText(seenFile, snapshot.joinToString("\n")) } }
    }

    override fun onCleared() {
        outbox.close()
        cancelPrefetch()
        saveSeen()
        super.onCleared()
    }

    private fun learn(p: Post, a: ForYou.Action) {
        if (!Has.forYou || p.network == Network.Private) return
        if (a.positive) engaged += p.id
        val model = forYou
        val following = p.id in forYouInNetwork
        viewModelScope.launch(Dispatchers.Default) { model.learn(p, a, following) }
    }

    /** Shared out of the app: counts like a bookmark (X weights shares about twice a like). */
    fun shared(p: Post) = learn(p, ForYou.Action.Bookmark)

    /** For you's posts that came from your own timelines (people you follow), for the in-network signal. */
    private val forYouInNetwork = HashSet<String>()

    /** How long a For you post stayed on screen: a long look counts as interest (X's dwell). */
    fun dwelled(p: Post, ms: Long) {
        if (ms >= 4000 && p.id !in dwelt) { dwelt += p.id; learn(p, ForYou.Action.Dwell) }
    }
    private val dwelt = HashSet<String>()

    /** Labels of For you's sources that are your own timelines. */
    private var forYouFollowing = emptySet<String>()

    /** Every post For you has shown this session, so refreshes don't repeat them. */
    private val shownForYou = LinkedHashSet<String>()

    private fun learnFromSkipped() {
        val skipped = feed(ForYouTab).posts.filter { it.id in seenInForYou && it.id !in engaged }
        shownForYou += seenInForYou
        while (shownForYou.size > 3000) shownForYou.remove(shownForYou.first())
        seenInForYou.clear()
        val shown = feed(ForYouTab).posts.filter { it.id in shownForYou }
        val model = forYou
        val unviewed = skipped.filter { it.id !in dwelt }.take(60).map { it to (it.id in forYouInNetwork) }
        viewModelScope.launch(Dispatchers.Default) {
            unviewed.forEach { (post, following) -> model.learn(post, ForYou.Action.Skip, following) }
            model.shown(shown)
            model.flush()
        }
    }

    /**
     * "Not interested": a strong negative signal. The post leaves every feed at once, and posts in For you that mean
     * much the same, further down where you haven't been yet, go too, so it shows right away.
     */
    fun showLess(p: Post) {
        feeds = feeds.mapValues { (_, f) -> f.copy(posts = f.posts.filterNot { x -> x.id == p.id }) }
        message = uiText.gotYoullSeeFewerPostsLike
        viewModelScope.launch {
            // The model learns first, then everything in For you you haven't reached yet is re-ranked with it (posts
            // that mean much the same dropped), so the change shows now, not at the next refresh. What you've
            // already seen keeps its place.
            val model = forYou
            val following = forYouInNetwork.toSet()
            withContext(Dispatchers.Default) { model.learn(p, ForYou.Action.NotInterested, p.id in following) }
            if (model !== forYou) return@launch
            val version = feed(ForYouTab).version
            val posts = feed(ForYouTab).posts
            fun seen(x: Post) = x.id in seenInForYou || x.id in shownForYou || x.id in seenIds
            val ahead = posts.filterNot(::seen)
            if (ahead.isEmpty()) return@launch
            val reranked = withContext(Dispatchers.Default) {
                val alike = model.alike(p, ahead)
                model.rank(ahead.filterNot { it.id in alike }, inNetwork = following)
            }
            setFeed(ForYouTab) { st -> if (model !== forYou || st.version != version) st else st.copy(posts = st.posts.filter(::seen) + reranked) }
        }
    }

    /** "Don't recommend": the author's posts sink in For you, without blocking or hiding them anywhere else. */
    fun dontRecommend(p: Post) {
        val model = forYou
        tuneForYou { recommendLess(p, true) }
        setFeed(ForYouTab) { it.copy(posts = it.posts.filterNot { x -> personKey(x.network, x.handle) == personKey(p.network, p.handle) }) }
        sayWithUndo(uiText.forYouWontRecommendHandle(p.handle)) { if (model === forYou) tuneForYou { recommendLess(p, false) } }
    }

    fun resetForYou() = viewModelScope.launch {
        val model = forYou
        withContext(Dispatchers.Default) { model.reset() }
        if (model !== forYou) return@launch
        forYouSummary = model.summary()
        message = uiText.forYouStartsFresh
        refresh(ForYouTab)
    }

    /** What For you is based on, for its settings screen. */
    var forYouSummary by mutableStateOf(forYou.summary())
        private set

    /** Keep the summary tied to the profile that requested the change. */
    fun tuneForYou(change: suspend ForYou.() -> Unit) = viewModelScope.launch {
        val model = forYou
        val summary = withContext(Dispatchers.Default) {
            model.change()
            model.summary()
        }
        if (model === forYou) forYouSummary = summary
    }

    suspend fun searchBlueskyFeeds(a: Account, q: String) = withContext(Dispatchers.IO) { Feeds.searchBluesky(a, q) }

    // ---------- links ----------

    /** Opens Alo-ha's own screen for [url] (a tag, a profile, a post); false means the browser should have it. */
    fun openInApp(url: String): Boolean {
        Web.youtubeId(url)?.let { push(Route.YouTube(it)); return true }
        val target = Links.parse(url) ?: return false
        when (target) {
            // Private networks have no hashtag search.
            is Links.Target.Tag -> if (Has.publicNetworks) push(Route.Tag(target.tag)) else message = uiText.youCantLookUpHashtagsHere
            is Links.Target.Wiki -> push(Route.Wiki(target.host, target.title))
            // The screen opens at once and looks the link up there, instead of nothing happening until the server answers.
            is Links.Target.User, is Links.Target.PostAt -> push(Route.OpenLink(url))
        }
        return true
    }

    /**
     * Looks up the user or post behind [route]'s link and puts its screen in place of [route] (so Back still goes
     * where you came from). Returns an error to show when it can't be opened here.
     */
    suspend fun resolveLink(route: Route.OpenLink): String? {
        var why: String? = null
        val next: Route? = when (val target = Links.parse(route.url)) {
            is Links.Target.User -> io { Links.profile(target.network, target.host, target.handle, accounts) }?.let { Route.ProfileOf(it) }
            is Links.Target.PostAt -> (linkedPost(target.url) ?: runCatching { withContext(Dispatchers.IO) { Links.post(target.url) } }.onFailure { if (it is CancellationException) throw it; why = it.friendly }.getOrNull())
                ?.let { learn(it, ForYou.Action.Open); Route.ThreadOf(it) }
            else -> null
        }
        val i = stack.lastIndexOf(route)
        if (next == null) return if (i >= 0) listOfNotNull(uiText.couldntOpenThatHere, why).joinToString(" ") else null
        if (i >= 0) stack[i] = next
        return null
    }

    /** Posts behind post links, fetched once each so links can show as embedded posts. */
    var linked by mutableStateOf(mapOf<String, Post?>())
        private set

    suspend fun linkedPost(url: String): Post? {
        if (linked.containsKey(url)) return linked[url]
        val p = withContext(Dispatchers.IO) { runCatching { Links.post(url) }.getOrNull() }?.let { withContext(Dispatchers.Default) { Lang.tag(listOf(it)).first() } }
        linked = linked + (url to p)
        return p
    }

    /** Link previews, fetched once per URL (null when the page had nothing to show). */
    var previews by mutableStateOf(mapOf<String, LinkCard?>())
        private set

    suspend fun preview(url: String): LinkCard? {
        if (previews.containsKey(url)) return previews[url]
        val c = withContext(Dispatchers.IO) { runCatching { Web.preview(url) }.getOrNull() }
        previews = previews + (url to c)
        return c
    }

    /** A link card was tapped: read it in the app when the site has a feed, otherwise open the browser. */
    fun openCard(url: String, open: (String) -> Unit) = viewModelScope.launch {
        if (Links.parse(url) is Links.Target.Wiki) return@launch run { openInApp(url) }
        val feed = (previews[url] ?: preview(url))?.feed
        if (feed != null) push(Route.Reader(url, feed)) else open(url)
    }

    suspend fun wiki(host: String, title: String) = withContext(Dispatchers.IO) { Web.wiki(host, title) }

    var youtube by mutableStateOf(mapOf<String, Web.YoutubeInfo?>())
        private set

    suspend fun youtubeInfo(id: String): Web.YoutubeInfo? {
        if (youtube.containsKey(id)) return youtube[id]
        val i = withContext(Dispatchers.IO) { runCatching { Web.youtubeInfo(id) }.getOrNull() }
        youtube = youtube + (id to i)
        return i
    }

    suspend fun webFeed(url: String) = withContext(Dispatchers.IO) { Web.feed(url) }

    suspend fun webArticle(url: String) = withContext(Dispatchers.IO) { Web.article(url) }

    /**
     * Recent posts with #[tag] from every server and network, a source at a time ([show] gets the list so far each time
     * it grows), and older pages from every source that has more when [more] is called. What arrives in the first
     * second is sorted together; everything later goes below, so nothing already shown moves.
     */
    @androidx.compose.runtime.Stable // see SearchLoad
    inner class TagLoad(private val tag: String, private val only: Network?, private val show: (List<Post>) -> Unit) {
        private var list = emptyList<Post>()
        /** Each source's cursor for its next page; a source with no more pages drops out. */
        private val next = ConcurrentHashMap<String, String>()
        val hasMore get() = next.isNotEmpty()

        private fun add(scope: kotlinx.coroutines.CoroutineScope, batch: List<Post>) {
            val known = list.mapTo(HashSet()) { it.url ?: it.id }
            val fresh = batch.distinctBy { it.url ?: it.id }.filter { (it.url ?: it.id) !in known }.sortedByDescending { it.createdAt }
            if (fresh.isEmpty()) return
            list = list + fresh
            show(list)
            // Pictures are checked post by post, each landing as soon as it's done.
            fresh.filter { it.picturesPending }.forEachIndexed { i, p -> scope.launch { val c = checkOne(p, i); list = list.map { if (it.id == c.id) c else it }; show(list) } }
        }

        /** The first page from every source. Returns the errors. */
        suspend fun start(): List<String> = kotlinx.coroutines.coroutineScope {
            val early = mutableListOf<Post>()
            var gathering = true
            val window = launch { kotlinx.coroutines.delay(Timing.GATHER_MS); gathering = false; if (early.isNotEmpty()) { add(this@coroutineScope, early.toList()); early.clear() } }
            val errors = Links.tag(tag, accounts, renewed, only, allServers = true) { key, page ->
                page.next?.let { next[key] = it }
                val ready = quickLabels(page.posts)
                withContext(Dispatchers.Main) { if (gathering) early += ready else add(this@coroutineScope, ready) }
            }.second
            if (gathering) { window.cancel(); gathering = false; add(this, early.toList()); early.clear() }
            errors
        }

        /** The next page from every source that has one, each landing below as it answers. */
        suspend fun more() = kotlinx.coroutines.coroutineScope {
            next.toMap().map { (key, cursor) ->
                launch(Dispatchers.IO) {
                    val page = runCatching { Links.tagPage(key, tag, accounts, renewed, cursor) }.getOrNull()
                    if (page?.next == null || page.next == cursor) next.remove(key) else next[key] = page.next!!
                    if (page != null) { val ready = quickLabels(page.posts); withContext(Dispatchers.Main) { add(this@coroutineScope, ready) } }
                }
            }.joinAll()
        }
    }

    fun tagLoad(tag: String, only: Network?, show: (List<Post>) -> Unit) = TagLoad(tag, only, show)

    // ---------- moderation ----------

    private fun accountOn(n: Network, host: String? = null) =
        accounts.firstOrNull { it.network == n && it.host == host } ?: accounts.firstOrNull { it.network == n && it.preferred } ?: accounts.firstOrNull { it.network == n }

    /** Runs [block] off the main thread; failures become a snackbar message and null. */
    suspend fun <T> io(block: () -> T): T? = try {
        withContext(Dispatchers.IO) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e is HttpError && e.code == 401) needAccount = uiText.signedOutSignInAgain
        else message = e.friendly
        null
    }

    suspend fun report(key: String, x: Target, reason: ReportReason, comment: String, forward: Boolean): Boolean {
        val accepted = submitModeration({ accounts }, key, x, ModerationAction.Report) { a ->
            io { Moderation.report(a, x, reason, comment, forward, renewed); true } == true
        }
        if (!accepted) return false
        message = uiText.reportedThanksForKeepingItSafe
        return true
    }

    fun hideHere(x: Target) {
        val key = personKey(x.network, x.handle, x.host)
        if (key in filter.hiddenPeople) return
        updateFilter(filter.copy(hiddenPeople = filter.hiddenPeople + key))
        sayWithUndo(uiText.blockedHandleOnThisDevice(x.handle)) { unhide(key) }
    }

    suspend fun moderate(key: String, x: Target, mute: Boolean): Boolean {
        val action = if (mute) ModerationAction.Mute else ModerationAction.Block
        val accepted = submitModeration({ accounts }, key, x, action) { account ->
            io {
                if (mute) Moderation.mute(account, x, true, renewed)
                else Moderation.block(account, x, true, renewed)
                true // A successful server response may have an empty body.
            } == true
        }
        if (!accepted) return false
        updateFilter(filter.hideOnAccount(key, x))
        message = if (mute) uiText.mutedHandle(x.handle) else uiText.blockedHandleOnAccount(x.handle)
        return true
    }

    /** Local edits never write to a remote account. Server changes are a separate explicit action. */
    suspend fun changeServerWord(key: String, word: String, on: Boolean): Boolean {
        val a = accounts.firstOrNull { it.key == key } ?: return false
        if (word.isBlank() || !Moderation.canMuteWords(a.network) || (a.network == Network.Nostr && a.secret == null)) return false
        if (io { Moderation.muteWord(a, word, on, renewed); true } != true) return false
        syncAccountBlocks()
        return true
    }

    fun unhide(key: String) = updateFilter(filter.copy(hiddenPeople = filter.hiddenPeople - key))

    /** Hides a whole server everywhere, and blocks it on each of your accounts that can. */
    fun blockServer(domain: String) {
        val d = cleanHost(domain)
        if (d.isBlank()) return
        updateFilter(filter.copy(blockedDomains = filter.blockedDomains + d))
        val targets = app.marumaru.features.serverBlockAccounts(accounts, d, Brand.PRIVATE_SERVER)
        viewModelScope.launch {
            val ok = targets.count { a -> io { Moderation.blockServer(a, d, true, renewed) } != null }
            message = when (ok) {
                0 -> uiText.blockedDomainOnThisDevice(d)
                1 -> uiText.blockedDomainOnAccount(d)
                else -> uiText.blockedDomainOnAccounts(d, ok)
            }
            if (ok > 0) syncAccountBlocks()
        }
    }

    fun unblockServerLocally(d: String) = updateFilter(filter.copy(blockedDomains = filter.blockedDomains - d))

    /**
     * Hides [p]'s community everywhere at once (every feed, every network, signed in or not), then blocks it on each
     * of your Lemmy accounts too, so Lemmy itself leaves it out of your feeds there.
     */
    fun blockCommunity(p: Post) {
        val name = p.community ?: return
        val key = communityKey(name)
        updateFilter(filter.copy(blockedCommunities = filter.blockedCommunities + key))
        val lemmy = accounts.filter { it.network == Network.Lemmy }
        if (lemmy.isEmpty()) return run { message = uiText.blockedKeyOnThisDevice(key) }
        viewModelScope.launch {
            val ok = lemmy.count { a -> io { Moderation.blockCommunity(a, key, true, renewed) } != null }
            message = if (ok > 0) uiText.blockedKeyHereAndOnLemmy(key) else uiText.blockedKeyOnThisDevice(key)
            syncAccountBlocks()
        }
    }

    fun unblockCommunityLocally(key: String) = updateFilter(filter.copy(blockedCommunities = filter.blockedCommunities - key))

    suspend fun blocks(a: Account) = withContext(Dispatchers.IO) { Moderation.blocks(a, renewed) }

    /** Undoes a block on a server; the app stops hiding it as soon as the server agrees. */
    suspend fun undo(e: BlockEntry) = (io { e.undo() } != null).also { if (it) syncAccountBlocks() }

    // ---------- languages ----------

    var translations by mutableStateOf(mapOf<String, Result<String>?>())
        private set

    /** Languages detected on the device for posts that didn't come through a Home feed (threads, profiles, search, Discover). */
    // A visible row can start and finish a check. Avoid copying every earlier row on both writes.
    private val detectedLangs = androidx.compose.runtime.mutableStateMapOf<String, String?>()

    fun langOf(p: Post) = detectedLangs[p.id] ?: p.lang

    /** Posts whose language has been checked from the text; auto-translate waits for that. */
    private val checkedLangs = mutableSetOf<String>()

    /** Checks [p]'s language from its text once, the first time it's shown (networks often report the wrong one). */
    fun ensureLang(p: Post) {
        if (detectedLangs.containsKey(p.id)) return
        detectedLangs[p.id] = null
        viewModelScope.launch(Dispatchers.Default) {
            val code = runCatching { Lang.detectPost(p) }.getOrNull()
            withContext(Dispatchers.Main) {
                detectedLangs[p.id] = code
                checkedLangs += p.id
                autoTranslate(p)
            }
        }
    }

    fun translate(p: Post, quiet: Boolean = false) {
        originals -= p.id
        translations = translations + (p.id to null)
        viewModelScope.launch {
            val from = langOf(p) ?: withContext(Dispatchers.Default) { runCatching { Lang.detectPost(p) }.getOrNull() }
            if (from == null) {
                translations = translations - p.id
                if (!quiet) message = uiText.couldntTellWhichLanguage
                return@launch
            }
            val source = listOfNotNull(p.title, p.text).joinToString("\n\n")
            val r = runCatching { Lang.translate(source, from) }
            // Nothing changed: it was already in the target language, so show it as written.
            if (r.getOrNull()?.trim()?.equals(source.trim(), ignoreCase = true) == true) {
                originals += p.id
                translations = translations - p.id
                detectedLangs[p.id] = Lang.target
                return@launch
            }
            // A failed automatic translation just shows the original.
            translations = if (quiet && r.isFailure) translations - p.id else translations + (p.id to r)
            if (!quiet) r.exceptionOrNull()?.let { message = uiText.couldntTranslateReason(it.friendly) }
        }
    }

    /** Whether auto-translate would translate [p]. */
    private fun wantsTranslation(p: Post): Boolean {
        val lang = langOf(p)
        return autoTranslate && p.id !in originals && Lang.canTranslate(lang) && lang?.substringBefore('-') !in noAutoTranslate &&
            Lang.hasWords(p)
    }

    /**
     * Translates the [posts] auto-translate wants, before they're shown, all at once and from the disk cache when it can
     * (two seconds at most). What isn't done by then (its language model still downloading) shows as written and isn't
     * swapped later; the model keeps downloading, so the next posts in that language are translated.
     */
    private suspend fun pretranslate(posts: List<Post>) {
        if (savingData) return
        val todo = withContext(Dispatchers.Main) { posts.filter { wantsTranslation(it) && translations[it.id]?.isSuccess != true } }
        if (todo.isEmpty()) return
        // Every language seen gets its model downloading now, not after the wait below runs out.
        todo.mapNotNull { langOf(it) }.distinct().forEach(Lang::prepare)
        withContext(Dispatchers.Main) {
            kotlinx.coroutines.withTimeoutOrNull(Timing.PRETRANSLATE_MS) { todo.map { p -> async { translateNow(p) } }.awaitAll() }
            todo.filter { translations[it.id]?.isSuccess != true }.forEach { p -> originals += p.id; langOf(p)?.let(Lang::prepare) }
        }
    }

    private suspend fun translateNow(p: Post) {
        val key = "${p.id}|${Lang.target}"
        val cacheable = p.publicRecommendation()
        if (cacheable) savedTranslations[key]?.let { translations = translations + (p.id to Result.success(it)); return }
        val from = langOf(p) ?: return
        val source = listOfNotNull(p.title, p.text).joinToString("\n\n")
        val text = runCatching { Lang.translate(source, from) }.getOrNull() ?: return
        // Nothing changed: it was already in the target language, so it shows as written.
        if (text.trim().equals(source.trim(), ignoreCase = true)) { originals += p.id; detectedLangs[p.id] = Lang.target; return }
        translations = translations + (p.id to Result.success(text))
        if (cacheable) {
            savedTranslations[key] = text
            saveTranslationsSoon()
        }
    }

    /** Translations by post id and target language, kept on disk so nothing is translated twice; the newest 10,000. */
    private val savedTranslations = Lru<String, String>(10_000)
    private val translationsFile get() = joinPath(filesDir(), "public-translations.json")
    private var translationsSaveQueued = false

    private fun saveTranslationsSoon() {
        if (translationsSaveQueued) return
        translationsSaveQueued = true
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(Timing.SAVE_DELAY_MS)
            translationsSaveQueued = false
            val snapshot = savedTranslations.snapshot()
            runCatching { writeFileText(translationsFile, json.encodeToString(snapshot)) }
        }
    }

    /** Posts you switched back to the original, so auto-translate leaves them alone. */
    private val originals = mutableSetOf<String>()

    fun showOriginal(p: Post) {
        originals += p.id
        translations = translations - p.id
    }

    var replySort by mutableStateOf(runCatching { ReplySort.valueOf(settings.getString("replySort", null)!!) }.getOrDefault(ReplySort.Top))
        private set

    fun changeReplySort(s: ReplySort) {
        replySort = s
        settings.edit { putString("replySort", s.name) }
    }

    var autoplay by mutableStateOf(runCatching { AutoplayMode.valueOf(settings.getString("autoplay", null)!!) }.getOrDefault(when (Brand.START_AUTOPLAY) { "wifi" -> AutoplayMode.Wifi; "never" -> AutoplayMode.Never; else -> AutoplayMode.Always }))
        private set

    fun changeAutoplay(m: AutoplayMode) {
        autoplay = m
        settings.edit { putString("autoplay", m.name) }
    }

    init {
        // Earlier versions kept API keys for AI providers here; the feature is gone, so they go too.
        settings.edit { listOf("aiList", "aiAll", "ai", "aiDefault", "altTextModel").forEach { remove(it) } }
    }

    /** A newer version on GitHub, once one is found. */
    var update by mutableStateOf<Updates.Release?>(null)
        private set

    var updateChecks by mutableStateOf(settings.getBoolean("updateChecks", true))
        private set

    fun changeUpdateChecks(on: Boolean) {
        updateChecks = on
        settings.edit { putBoolean("updateChecks", on) }
    }

    /** Looks for a version newer than [installed], once a day; [asked] looks now and says how it went. */
    fun checkForUpdate(installed: String, asked: Boolean = false) {
        if (!Updates.supported || !(asked || updateChecks)) return
        val known = settings.getString("update", null)?.let { runCatching { json.decodeFromString<Updates.Release>(it) }.getOrNull() }
        update = known?.takeIf { Updates.isNewer(it.version, installed) }
        if (!asked && nowMillis() - settings.getLong("updateCheckedAt", 0) < AppConfig.UPDATE_CHECK_MS) return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { Updates.latest() } }.onSuccess { found ->
                settings.edit { putString("update", found?.let { json.encodeToString(it) }); putLong("updateCheckedAt", nowMillis()) }
                update = found?.takeIf { Updates.isNewer(it.version, installed) }
                val new = update
                // Said once per version on its own; Settings keeps showing it.
                if (new != null && (asked || new.version != known?.version)) message = uiText.appVersionOutGetSettingsUnder(Brand.NAME, new.version)
                else if (asked) message = uiText.youHaveTheLatestVersion
            }.onFailure { if (asked) message = uiText.couldntCheckForUpdatesReason(it.friendly) }
        }
    }

    /** Language translations are written in. */
    var translateTo by mutableStateOf((settings.getString("translateTo", null) ?: Lang.device).also { Lang.target = it })
        private set

    fun changeTranslateTo(code: String) {
        translateTo = code
        Lang.target = code
        settings.edit { putString("translateTo", code) }
        translations = emptyMap() // re-translate into the new language as posts reappear
    }

    /** Languages auto-translate leaves alone (you can still translate them from the ⋯ menu). */
    var noAutoTranslate by mutableStateOf(settings.getStringSet("noAutoTranslate", null)?.toSet().orEmpty())
        private set

    fun setAutoTranslateLanguage(code: String, translate: Boolean) {
        noAutoTranslate = if (translate) noAutoTranslate - code else noAutoTranslate + code
        settings.edit { putStringSet("noAutoTranslate", noAutoTranslate) }
    }

    var autoTranslate by mutableStateOf(Brand.TRANSLATION && settings.getBoolean("autoTranslate", Brand.START_TRANSLATION)) // every language shown, translated into yours
        private set

    fun changeAutoTranslate(on: Boolean) {
        autoTranslate = on
        settings.edit { putBoolean("autoTranslate", on) }
    }

    /** Called as a post is shown: translates it when auto-translate is on and it's in another language. */
    fun autoTranslate(p: Post) {
        if (savingData) return
        val lang = langOf(p)
        if (p.id !in checkedLangs) return
        if (autoTranslate && p.id !in originals && !translations.containsKey(p.id) && Lang.canTranslate(lang) &&
            lang?.substringBefore('-') !in noAutoTranslate && Lang.hasWords(p)
        ) translate(p, quiet = true)
    }

    fun setLanguageHidden(code: String, hidden: Boolean) =
        updateFilter(filter.copy(hiddenLanguages = if (hidden) filter.hiddenLanguages + code else filter.hiddenLanguages - code))

    /** Languages seen in your feeds so far, most common first. */
    val seenLanguages get() = feeds.values.flatMap { it.posts }.mapNotNull { it.lang?.substringBefore('-') }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

    // ---------- your posts ----------

    fun owner(p: Post) = PostActions.owner(p, accounts)

    fun deletePost(p: Post) {
        val a = owner(p) ?: return
        viewModelScope.launch {
            io { PostActions.delete(a, p, renewed) } ?: return@launch
            feeds = feeds.mapValues { (_, f) -> f.copy(posts = f.posts.filterNot { it.id == p.id }) }
            deleted = deleted + p.id
            threadChanges++
            message = uiText.deleted
            if (stack.lastOrNull() == Route.ThreadOf(p)) pop()
        }
    }

    /** Progress by public URL or opaque private key, kept between launches (newest 300). */
    var videoProgress by mutableStateOf(settings.getString("videoProgress", null)?.let { runCatching { json.decodeFromString<Map<String, List<Long>>>(it) }.getOrNull() }.orEmpty())
        private set

    internal val playbackFocus = app.marumaru.ui.screens.PlaybackFocus()

    fun videoPosition(url: String): Long = videoProgress[url]?.getOrNull(0) ?: 0L

    fun saveVideoPosition(url: String, position: Long, duration: Long) {
        if (duration <= 0) return
        // Watched to the end: start over next time.
        val pos = if (position >= duration * 0.95) 0L else position
        videoProgress = (videoProgress - url + (url to listOf(pos, duration))).entries.toList().takeLast(300).associate { it.toPair() }
        settings.edit { putString("videoProgress", json.encodeToString(videoProgress)) }
    }

    /** One mute switch for every video; starts muted. */
    var videoMuted by mutableStateOf(settings.getBoolean("videoMuted", true))
        private set

    fun toggleVideoMuted() {
        videoMuted = !videoMuted
        settings.edit { putBoolean("videoMuted", videoMuted) }
    }

    // ---------- understanding posts (on the device) ----------

    // How the checks start: as the app's settings say, else off on a slow phone. Setup shows both as switches. Only for a
    // first run: nobody's choice, or filter, changes under them.
    init {
        if (!accountsLocked && accounts.isEmpty() && !settings.getBoolean("onboarded", false) && !settings.contains("understandPosts")) {
            settings.edit { putBoolean("understandPosts", Brand.startTopics ?: !isSlowPhone()); putBoolean("understandImages", Brand.startPictureChecks ?: !isSlowPhone()) }
        }
    }

    /** Topics and emotion from the text; [understandImages] also looks at pictures (contents and nudity). */
    var understandPosts by mutableStateOf(Brand.TOPICS && settings.getBoolean("understandPosts", true))
        private set
    var understandImages by mutableStateOf(Brand.PICTURE_CHECKS && settings.getBoolean("understandImages", true))
        private set
    internal var checkRevision by mutableIntStateOf(0)
        private set

    /** Topic and emotion chips above every post's comments. */
    var commentFilters by mutableStateOf(settings.getBoolean("commentFilters", true))
        private set

    /** Crowd control for replies to your own posts. */
    var commentRules by mutableStateOf(settings.getString("commentRules", null)?.let { runCatching { json.decodeFromString<CommentRules>(it) }.getOrNull() } ?: CommentRules())
        private set

    fun changeUnderstanding(posts: Boolean = understandPosts, images: Boolean = understandImages, comments: Boolean = commentFilters) {
        val enablePictures = images && !understandImages
        if (posts != understandPosts || images != understandImages) checkRevision++
        understandPosts = posts; understandImages = images; commentFilters = comments
        settings.edit { putBoolean("understandPosts", posts); putBoolean("understandImages", images); putBoolean("commentFilters", comments) }
        // Keep timeline positions and cursors. Recheck media before a covered feed becomes visible again.
        if (enablePictures) {
            cancelPrefetch()
            val tabs = allTabs.associateBy { it.key }
            for (key in feeds.keys) setFeed(tabs[key] ?: HomeTab(key, "")) { state ->
                state.copy(posts = withPicturesPending(state.posts))
            }
        }
    }

    fun updateCommentRules(r: CommentRules) {
        try {
            settings.edit(commit = true) { putString("commentRules", json.encodeToString(r)) }
            commentRules = r
        } catch (_: Exception) {
            message = uiText.couldntSaveCommentRules
        }
    }

    // Private networks can add features after you sign in; re-read each one's description at startup.
    private fun refreshManifests() {
        viewModelScope.launch(Dispatchers.IO) {
            accounts.filter { it.network == Network.Private }.forEach { a ->
                runCatching { PrivateNet.discover(a.host).second }.getOrNull()?.let { m ->
                    withContext(Dispatchers.Main) {
                        changeAccounts { store.replace(a, a.copy(extra = json.encodeToString(NetManifest.serializer(), m))) }
                    }
                }
            }
        }
    }

    private fun pollingPlan() = pollingPlan(
        accounts.map { it.network }, notificationsOn, commentRules.on && commentRules.action == RuleAction.Remove,
    )

    init {
        viewModelScope.launch {
            androidx.compose.runtime.snapshotFlow { if (accountsLocked) null else pollingPlan() }.collect { plan ->
                if (plan != null) Background.schedule(plan.inbox, plan.guardOnly)
            }
        }
    }

    private var lastBlockSync: Pair<Set<String>, TimeSource.Monotonic.ValueTimeMark>? = null

    /** Resume the existing interval on foregrounding. Account changes still sync immediately. */
    internal suspend fun syncBlocksWhileVisible() {
        androidx.compose.runtime.snapshotFlow { accounts.map { it.key }.toSet() }.collectLatest { keys ->
            val last = lastBlockSync
            if (keys.isNotEmpty() && last != null && last.first == keys) {
                kotlinx.coroutines.delay(Timing.BLOCK_SYNC_EVERY_MS - last.second.elapsedNow().inWholeMilliseconds)
            }
            while (true) {
                syncAccountBlocks() // also clears stale filters on sign-out
                lastBlockSync = keys to TimeSource.Monotonic.markNow()
                if (keys.isEmpty()) return@collectLatest
                kotlinx.coroutines.delay(Timing.BLOCK_SYNC_EVERY_MS)
            }
        }
    }

    /** Only the platform job should wake the app while it is in the background. */
    internal suspend fun checkCommentsWhileVisible() {
        androidx.compose.runtime.snapshotFlow {
            if (!pollingPlan().guard) emptySet() else accounts.filter {
                it.network == Network.Bluesky || it.network == Network.PeerTube
            }.map { it.key }.toSet()
        }.collectLatest { eligible ->
            if (eligible.isEmpty()) return@collectLatest
            kotlinx.coroutines.delay(Timing.GUARD_FIRST_MS)
            while (true) {
                try {
                    CommentGuard.run(accounts.filter { it.key in eligible }) {}
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A transient failure is retried on the next interval.
                }
                kotlinx.coroutines.delay(Timing.GUARD_EVERY_MS)
            }
        }
    }

    /** [posts] read, and their pictures checked, on the device; trusted people and servers are left alone. */
    suspend fun labelled(posts: List<Post>): List<Post> = picturesChecked(quickLabels(posts))

    fun setTrusted(p: Post, on: Boolean) = personKey(p.network, p.handle).let { k ->
        updateFilter(filter.copy(trustedPeople = if (on) filter.trustedPeople + k else filter.trustedPeople - k))
        message = if (on) uiText.handleIsTrusted(p.handle) else uiText.handleIsNoLongerTrusted(p.handle)
    }

    fun setTrustedServer(domain: String, on: Boolean) {
        val d = PrivateNet.hostOf(domain).ifBlank { return }
        updateFilter(filter.copy(trustedServers = if (on) filter.trustedServers + d else filter.trustedServers - d))
    }

    fun untrustPerson(key: String) = updateFilter(filter.copy(trustedPeople = filter.trustedPeople - key))

    /** Replies already taken off your posts, so each is only sent once. */
    private val removedReplies = settings.getStringSet("removedReplies", emptySet())!!.toMutableSet()

    /**
     * Applies your crowd-control rules to the replies under your post [root]: returns why each unwelcome one breaks
     * them, and with [RuleAction.Remove] also takes them off for everyone where the network allows. Your own replies
     * are never touched.
     */
    fun enforceRules(root: Post, replies: List<Post>): Map<String, String> {
        val r = commentRules
        val a = owner(root)
        if (!r.on || (a == null && !r.everywhere)) return emptyMap()
        val broken = replies.filter { owner(it) == null && !filter.trusts(it) }.mapNotNull { p -> r.broken(p)?.let { p to it } }
        if (a != null && r.action == RuleAction.Remove) {
            val todo = broken.map { it.first }.filter { it.id !in removedReplies }
            if (todo.isNotEmpty()) viewModelScope.launch {
                for (reply in todo) {
                    val active = account(a.key) ?: break
                    val removed = CommentGuard.removeVisible(active, root, reply, {}) {
                        commentRules == r && !filter.trusts(reply) && owner(root)?.key == a.key
                    }
                    if (removed) removedReplies += reply.id
                }
                settings.edit { putStringSet("removedReplies", removedReplies.toList().takeLast(2000).toSet()) }
            }
        }
        return broken.associate { (p, why) -> p.id to why }
    }

    var showReactions by mutableStateOf(settings.getBoolean("showReactions", true))
        private set

    fun changeShowReactions(on: Boolean) {
        showReactions = on
        settings.edit { putBoolean("showReactions", on) }
    }

    /** Reacts with [emoji] on Misskey (tapping your own reaction takes it back). */
    fun react(p0: Post, emoji: String) {
        val p = shown(p0)
        val on = p.reactions.none { it.mine && it.emoji == emoji }
        if (on) learn(p, ForYou.Action.Like)
        act(p, { Social.withReaction(it, emoji, on) }, pick = { x -> accounts.firstOrNull { it.network == Network.Misskey && it.key == x.via } ?: accounts.firstOrNull { it.network == Network.Misskey } }) { a, x ->
            Social.react(a, x, emoji, on)
        }
    }

    fun toggleBookmark(p0: Post) {
        val p = shown(p0)
        val on = !p.bookmarked
        if (on) learn(p, ForYou.Action.Bookmark)
        act(p, { it.copy(bookmarked = on) }) { a, x -> PostActions.setBookmarked(a, x, on, renewed) }
    }

    fun vote(p0: Post, choices: Set<Int>) {
        val p = shown(p0)
        act(p, { it.copy(poll = it.poll?.copy(voted = choices)) }) { a, x -> PostActions.vote(a, x, choices, renewed) }
    }

    /** Bookmarks from every account at once, newest first, kept current through [show] (see [gradually]). Returns the errors. */
    suspend fun bookmarks(show: (List<Post>) -> Unit): List<String> = gradually(
        accounts.filter { it.network in PostActions.canBookmark }, { it.handle }, { it.id }, { l -> l.sortedByDescending { it.createdAt } },
        { a -> PostActions.bookmarks(a, renewed) }, show,
    )

    /**
     * Runs [load] for every one of [sources] at once and keeps [show] up to date. What answers within the first second
     * is put in [order] together; what answers later goes below, so nothing already on screen moves. Returns the errors.
     */
    private suspend fun <S, T> gradually(
        sources: List<S>, label: (S) -> String, key: (T) -> Any, order: (List<T>) -> List<T>,
        load: (S) -> List<T>, show: (List<T>) -> Unit,
    ): List<String> = kotlinx.coroutines.coroutineScope {
        var list = emptyList<T>()
        val early = mutableListOf<T>()
        var gathering = true
        val errors = mutableListOf<String>()
        fun add(batch: List<T>) {
            val known = list.mapTo(HashSet(), key)
            list = list + order(batch.distinctBy(key).filter { key(it) !in known })
            show(list)
        }
        val window = launch { kotlinx.coroutines.delay(Timing.GATHER_MS); gathering = false; if (early.isNotEmpty()) { add(early.toList()); early.clear() } }
        sources.map { s ->
            launch {
                runCatching { withContext(Dispatchers.IO) { load(s) } }
                    .onSuccess { if (gathering) early += it else add(it) }
                    .onFailure { if (it is CancellationException) throw it; errors += "${label(s)}: ${it.friendly}" }
            }
        }.joinAll()
        window.cancel()
        gathering = false
        if (early.isNotEmpty() || list.isEmpty()) { add(early.toList()); early.clear() }
        errors
    }

    // ---------- drafts ----------

    private val draftFiles = draftStorage(prefs)
    private fun readDrafts() = runCatching { draftFiles.restore() }.getOrElse {
        message = uiText.couldntReadDrafts
        emptyList()
    }.mapIndexed { index, draft ->
        if (draft.savedAt == 0L) draft.copy(savedAt = -1L - index) else draft
    }
    private var storedDrafts by mutableStateOf(if (accountsLocked) emptyList() else readDrafts())
    internal val outbox: Outbox = Outbox(
        viewModelScope, ::account,
        save = { storeDrafts(storedDrafts.updated(it), checkpoint = it.savedAt) },
        report = { message = it },
        flush = draftFiles.flush,
        delete = { done ->
            storeDrafts(storedDrafts.filterNot { it.savedAt == done.savedAt }, checkpoint = done.savedAt)
        },
        publish = { draft, author, more -> sendPosts(draft, listOf(author), more) },
        rememberDestinations = ::rememberPostTo,
        posted = { draft, posted ->
            if (draft.replyTo != null) threadChanges++
            refreshPosted(posted)
            val author = posted.singleOrNull()?.let(::account)
            message = when {
                posted.size < draft.owners.size -> uiText.partialPost(posted.size, draft.owners.size)
                draft.replyTo != null -> uiText.replySent
                author != null -> uiText.postedToNetwork(networkName(author.network, author.host))
                else -> uiText.postedToAccounts(posted.size)
            }
        },
    )
    val drafts get() = storedDrafts.filter { !outbox.sending(it.savedAt) && it.availableTo(accounts) }

    private var saveReplies: kotlinx.coroutines.Job? = null

    private var draftsDirty = false

    private fun storeDrafts(next: List<SavedDraft>, typing: Boolean = false, checkpoint: Long? = null) {
        if (next == storedDrafts && !draftsDirty) return
        if (checkpoint != null && !outbox.sending(checkpoint)) {
            // Refuse handoff without changing the open composer or its previous autosave.
            draftFiles.save(next)
            saveReplies?.cancel()
            storedDrafts = next
            draftsDirty = false
            return
        }
        // After handoff the latest outcome must win in memory even if storage fails.
        saveReplies?.cancel()
        storedDrafts = next
        draftsDirty = true
        if (typing) saveReplies = viewModelScope.launch {
            kotlinx.coroutines.delay(200)
            persistDrafts()
        } else persistDrafts(checkpoint != null)
    }

    private fun persistDrafts(checkpoint: Boolean = false) {
        try {
            draftFiles.save(storedDrafts)
            draftsDirty = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (checkpoint) throw e
            message = uiText.couldntSaveDraft
        }
    }

    internal fun flushReplyDrafts() {
        if (!draftsDirty) return
        saveReplies?.cancel()
        saveReplies = null
        persistDrafts()
    }

    fun saveDraft(d: SavedDraft, typing: Boolean = false) {
        if (!outbox.sending(d.savedAt) && d.availableTo(accounts)) storeDrafts(storedDrafts.updated(d), typing)
    }

    internal fun pickedAttachment(ref: String) = draftFiles.picked(ref)

    /** The explicit Save button waits for disk before it closes the composer. */
    internal suspend fun confirmDraft(d: SavedDraft): Boolean {
        if (outbox.sending(d.savedAt) || !d.availableTo(accounts)) return false
        saveDraft(d)
        if (draftsDirty || d !in storedDrafts) return false
        return try {
            draftFiles.flush()
            !draftsDirty && d in storedDrafts
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            draftsDirty = true
            false
        }
    }

    fun deleteDraft(d: SavedDraft, undoable: Boolean = false) {
        if (outbox.sending(d.savedAt)) return
        if (undoable) draftFiles.preserveUndo(d)
        outbox.forget(d.savedAt)
        storeDrafts(storedDrafts.filterNot { it.savedAt == d.savedAt })
        if (undoable) sayWithUndo(uiText.draftDeleted) { saveDraft(d) }
    }

    internal fun finishUndo(action: () -> Unit) {
        if (undo?.second !== action) return
        undo = null
        // A failed autosave can leave a restored photo only in memory. Keep it for retry.
        if (!draftsDirty) draftFiles.preserveUndo(null)
    }

    fun openDraft(d: SavedDraft) {
        if (!d.availableTo(accounts) || stack.lastOrNull() !is Route.Compose) return
        stack[stack.lastIndex] = Route.Compose(d.replyTo, quote = d.quote, only = d.only, draftId = d.savedAt)
    }

    /** The accounts you chose for your last ordinary post; the next one starts with them. Empty until then. */
    var postTo by mutableStateOf(prefs.getStringSet("postTo", null)?.toSet().orEmpty())
        private set

    fun rememberPostTo(keys: Set<String>) {
        postTo = keys
        prefs.edit { putStringSet("postTo", keys) }
    }

    // ---------- messages, lists, profile tools ----------

    fun account(key: String) = accounts.firstOrNull { it.key == key }

    /** Conversations from every account at once, newest first, kept current through [show] (see [gradually]). Returns the errors. */
    suspend fun conversations(show: (List<Conversation>) -> Unit): List<String> = gradually(
        accounts.filter { Messages.supported(it.network) && (it.network != Network.Nostr || it.secret != null) }, { it.handle },
        { it.account + it.ref }, { l -> l.sortedByDescending { it.at } }, { a -> Messages.conversations(a, renewed).also { l -> Pictures.heardPeople(l.flatMap { it.people }) } }, show,
    )

    suspend fun messages(c: Conversation) = withContext(Dispatchers.IO) { Messages.messages(account(c.account)!!, c, renewed) }
    suspend fun sendMessage(c: Conversation, text: String) = io { Messages.send(account(c.account)!!, c, text, renewed) } != null

    /** Opens a chat with [person] from your account on their network. */
    fun messagePerson(person: Person) {
        val a = accountOn(person.network, person.host)?.takeIf { Messages.supported(it.network) }
            ?: return run { needAccount = uiText.addNetworkAccountSendMessages(networkName(person.network, person.host)) }
        viewModelScope.launch { io { Messages.start(a, person, renewed) }?.let { push(Route.ChatOf(it)) } }
    }

    suspend fun lists(a: Account) = withContext(Dispatchers.IO) { Lists.lists(a, renewed) }
    suspend fun createList(a: Account, title: String) = io { Lists.create(a, title, renewed) } != null
    suspend fun deleteList(a: Account, l: UserList) = io { Lists.delete(a, l, renewed) } != null
    suspend fun listMembers(a: Account, l: UserList) = withContext(Dispatchers.IO) { Lists.members(a, l, renewed) }.also { m -> Pictures.heardPeople(m.map { it.first }) }
    suspend fun removeFromList(a: Account, l: UserList, ref: String) = io { Lists.remove(a, l, ref, renewed) } != null
    suspend fun addToList(person: Person, l: UserList) = accountOn(person.network)?.let { a -> io { Lists.add(a, l, person, renewed) }?.let { message = uiText.addedToTitle(l.title); true } } ?: false
    suspend fun listsFor(person: Person) = accountOn(person.network)?.takeIf { Lists.supported(it.network) }?.let { io { Lists.lists(it, renewed) } }
        ?: run { needAccount = uiText.listsNeedANetworkAccount(networkName(person.network, person.host)); null }

    suspend fun followRequests(a: Account) = withContext(Dispatchers.IO) { AccountTools.followRequests(a, renewed) }.also(Pictures::heardPeople)
    suspend fun answerRequest(a: Account, p: Person, accept: Boolean) = io { AccountTools.answer(a, p, accept, renewed) } != null
    suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) =
        io { AccountTools.updateImages(a, avatar, banner, renewed) }?.also { refreshMyPictures() } != null

    suspend fun setNostrImages(a: Account, picture: String, banner: String) = io { AccountTools.setNostrImages(a, picture, banner) }?.also { Pictures.heard(a.network, a.handle, a.host, picture) } != null

    private fun connectionAccount(ref: ProfileRef) = accounts.firstOrNull { it.key == ref.via } ?: accounts.firstOrNull { it.network == ref.network && it.host == ref.host }
        ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }

    suspend fun connections(ref: ProfileRef, kind: Connection, cursor: String?) =
        withContext(Dispatchers.IO) { Connections.page(ref, kind, connectionAccount(ref), renewed, cursor) }.also { Pictures.heardPeople(it.first) }

    suspend fun mutuals(ref: ProfileRef, show: (List<Person>) -> Unit = {}) =
        Connections.mutuals(ref, connectionAccount(ref), renewed) { found -> Pictures.heardPeople(found); withContext(Dispatchers.Main) { show(found) } }

    suspend fun updateProfile(a: Account, name: String, bio: String) = io { AccountTools.updateProfile(a, name, bio, renewed) }?.let { message = uiText.profileSaved; true } ?: false

    fun setPreferred(a: Account) {
        if (!changeAccounts { store.prefer(a) }) return
        forgetFeeds()
        message = uiText.preferredAccountChanged(a.handle, networkName(a.network, a.host))
    }

    // ---------- settings ----------

    fun updateRelays(list: List<String>) {
        relays = list.map { it.trim() }.filter(::isSecureRelay).distinct()
        nostrRelays = relays
        settings.edit { putString("relays", relays.joinToString("\n")) }
    }

    fun setBrowseHost(n: Network, host: String) {
        browseHosts = browseHosts + (n to cleanHost(host))
        Browse.hosts = browseHosts
        settings.edit { putString("browse", json.encodeToString(browseHosts)) }
        forgetDiscover(n)
        // A saved public timeline and its cursor belong to the host that produced them.
        listOf(AllTab, ForYouTab).forEach(::invalidateFeed)
        message = uiText.browsingNetworkFromHost(n.label, cleanHost(host))
        refresh(AllTab)
        if (homeTabs.getOrNull(homePage) == ForYouTab) refresh(ForYouTab)
    }

    // ---------- onboarding ----------

    /** First run: no accounts and never finished. Updating from earlier builds (accounts saved) skips it. */
    var onboarding by mutableStateOf(!settings.getBoolean("onboarded", false) && accounts.isEmpty())
        private set

    /** The "Hide" choices from onboarding, written into the filters you can change later in Settings. */
    /**
     * Feeds offered in setup, each a custom feed bringing in its hashtags and its words from everywhere (most posts,
     * on Bluesky especially, have no hashtags); picture-led ones keep only posts with pictures or video.
     */
    val starterFeeds get() = listOf(
        StarterFeed("Cats", uiText.starterCats, "cats, caturday, catsofmastodon, catsofbluesky", "cat, cats, kitten", pictures = true),
        StarterFeed("Dogs", uiText.starterDogs, "dogs, dogsofmastodon, dogsofbluesky", "dog, dogs, puppy", pictures = true),
        StarterFeed("Art", uiText.starterArt, "art, mastoart, illustration, painting", "artwork, painting, illustration", pictures = true),
        StarterFeed("Photography", uiText.starterPhotography, "photography, photo, landscapephotography", "photography, photo", pictures = true),
        StarterFeed("Nature", uiText.starterNature, "nature, wildlife, birds", "wildlife, birds, nature", pictures = true),
        StarterFeed("Space", uiText.starterSpace, "space, astronomy, astrophotography", "astronomy, telescope, nebula"),
        StarterFeed("Music", uiText.starterMusic, "music, nowplaying, newmusic", "new album, new song"),
        StarterFeed("Gaming", uiText.starterGaming, "gaming, videogames, indiegames", "video game, gaming"),
        StarterFeed("Books", uiText.starterBooks, "books, reading, bookstodon", "novel, reading, books"),
        StarterFeed("Food", uiText.starterFood, "food, cooking, foodphotography", "recipe, cooking, baking"),
        StarterFeed("Science", uiText.starterScience, "science, physics, biology", "science, research paper"),
        StarterFeed("Tech", uiText.starterTech, "tech, programming, linux", "programming, open source, software"),
        StarterFeed("Movies", uiText.starterMovies, "movies, film, tv", "movie, film, trailer"),
    ).associateBy { it.id }.let { all -> Brand.startFeeds.mapNotNull(all::get) }.filter { Has.customFeeds }

    data class StarterFeed(val id: String, val name: String, val tags: String, val words: String, val pictures: Boolean = false)

    /** The end of setup: what to hide, what For you starts from, and the feeds picked for Home. */
    fun finishOnboarding(hide: Set<String>, more: Set<String> = emptySet(), less: Set<String> = emptySet(), picked: List<StarterFeed> = emptyList()) {
        if (more.isNotEmpty() || less.isNotEmpty()) viewModelScope.launch { forYou.seed(more, less) }
        picked.forEach { f ->
            saveCustomFeed(CustomFeed(kotlin.uuid.Uuid.random().toString(), f.name, listOf(
                FeedStep(FeedStep.Type.Bring, CustomSource(CustomSource.Kind.Tag, f.tags, mediaOnly = f.pictures)),
                FeedStep(FeedStep.Type.Bring, CustomSource(CustomSource.Kind.Keyword, f.words, mediaOnly = f.pictures)),
            )))
        }
        // NSFW and adult content start hidden for everyone; Settings can turn them on.
        var f = filter.copy(showSensitive = false, hiddenTopics = filter.hiddenTopics + "adult")
        if ("hostile" in hide) f = f.copy(hiddenEmotions = f.hiddenEmotions + "anger")
        f = f.copy(hiddenTopics = f.hiddenTopics + listOfNotNull("news".takeIf { "politics" in hide }, "crypto".takeIf { "crypto" in hide }))
        f = f.copy(hiddenLanguages = f.hiddenLanguages + hide.filter { it.startsWith("lang:") }.map { it.removePrefix("lang:") })
        if ("threads" in hide) f = f.copy(blockedDomains = f.blockedDomains + threadsDomains)
        updateFilter(f)
        settings.edit { putBoolean("onboarded", true) }
        onboarding = false
        stack.clear()
        // Your network's tab (first), or All when you're only looking around.
        homePage = if (accounts.isEmpty()) homeTabs.indexOf(AllTab).coerceAtLeast(0) else 0
    }

    /** Notifications are offered once, the first time you open the Inbox with an account. */
    var notificationsAsked by mutableStateOf(settings.getBoolean("notificationsAsked", false))
        private set

    fun markNotificationsAsked() {
        notificationsAsked = true
        settings.edit { putBoolean("notificationsAsked", true) }
    }

    fun setPrivatePush(on: Boolean) {
        pushOn = on && notificationsOn && Brand.FCM
        settings.edit { putBoolean("privatePush", pushOn) }
        Background.push?.invoke(pushOn)
    }

    fun setNotifications(on: Boolean) {
        if (!on && pushOn) setPrivatePush(false)
        notificationsOn = on
        settings.edit { putBoolean("notifications", on) }
    }

    // ---------- servers and sign-up ----------

    suspend fun serverDirectory(n: Network) = withContext(Dispatchers.IO) { Servers.directory(n) }
    suspend fun serverDetails(n: Network, host: String) = withContext(Dispatchers.IO) { Servers.details(n, host) }
    suspend fun lemmyCaptcha(host: String) = withContext(Dispatchers.IO) { Servers.lemmyCaptcha(host) }

    /** Runs a sign-up; signs in when the server allows it straight away. Returns the message to show, or null on failure. */
    suspend fun signUp(block: suspend () -> SignUpResult): String? = auth(uiText.creatingYourAccount) { block() }?.let { r ->
        when (r) {
            is SignUpResult.SignedIn -> if (addAccount(r.account)) uiText.welcomeYoureSignedInAsHandle(r.account.handle) else null
            is SignUpResult.Pending -> { authMessage = r.message; r.message }
        }
    }

    internal var newNostrAccount by mutableStateOf<String?>(null)

    fun createNostr(name: String, about: String) = viewModelScope.launch {
        val created = auth(uiText.creatingYourKey) { Servers.createNostr(name, about) } ?: return@launch
        if (addAccount(created)) newNostrAccount = created.key
    }

    /** Adds a private key to a read-only Nostr account so it can post. */
    fun addNostrKey(a: Account, nsec: String): Boolean {
        val secret = nostrSecretHex(nsec) ?: return run { message = uiText.thatIsntAValidNsec; false }
        if (NostrSign.pubkey(secret) != a.token) return run { message = uiText.thatKeyBelongsDifferentAccount; false }
        if (!changeAccounts { store.replace(a, a.copy(secret = secret)) }) return false
        message = uiText.nostrPostingIsOnForHandle(a.handle)
        return true
    }

    // ---------- accounts ----------

    var authMessage by mutableStateOf<String?>(null)
    var authBusy by mutableStateOf(false)
        private set
    /** Whether [authMessage] says what went wrong, rather than what's happening. */
    var authFailed by mutableStateOf(false)
        private set

    private var miAuth by mutableStateOf<Pair<String, String>?>(null)
    fun awaitingMisskey(host: String) = miAuth?.first == cleanHost(host)
    fun finishMisskey(host: String) {
        val (server, session) = miAuth?.takeIf { it.first == cleanHost(host) } ?: return
        miAuth = null
        viewModelScope.launch {
            auth(uiText.finishingSignIn) { Sources.finishMisskey(server, session) }?.let(::addAccount)
        }
    }

    suspend fun browserSignInUrl(n: Network, host: String): String? {
        miAuth = null
        val session = if (n == Network.Misskey) app.marumaru.model.newState() else null
        return auth(uiText.openingHost(cleanHost(host))) {
            val h = cleanHost(host).ifEmpty { error(uiText.invalidServerAddress) }
            when (n) {
                Network.Misskey -> { store.pending = null; Sources.misskeyAuthorizeUrl(h, requireNotNull(session)) }
                Network.Loops -> Sources.loopsAuthorizeUrl(h, store)
                else -> Sources.mastodonAuthorizeUrl(n, h, store)
            }
        }?.also {
            if (session != null) miAuth = cleanHost(host) to session
            authMessage = if (session != null) uiText.returnAfterApproval else uiText.finishSigningInInYourBrowser
        }
    }

    fun handleRedirect(uri: String) {
        val url = parseAuthRedirect(uri) ?: return
        if (accountsLocked) return
        val pending = try { store.takeRedirect(url) } catch (_: AccountStorageUnavailable) {
            message = uiText.retryBrowserSignIn
            return
        } ?: return
        viewModelScope.launch {
            val signedIn = auth(uiText.finishingSignIn) { Sources.finishRedirect(url, pending) }
            if (signedIn != null) try {
                if (store.pending == null) addAccount(signedIn)
            } catch (_: AccountStorageUnavailable) {
                message = uiText.retryBrowserSignIn
            }
        }
    }

    /** Lemmy asked for a two-factor code; the sign-in dialog shows a code field while this is true. */
    var needsCode by mutableStateOf(false)

    fun signIn(n: Network, host: String, user: String, password: String, code: String? = null) = viewModelScope.launch {
        auth(uiText.signingIn) {
            fun server() = cleanHost(host).ifEmpty { error(uiText.invalidServerAddress) }
            when (n) {
                Network.Bluesky -> Sources.signInBluesky(user, password)
                Network.Lemmy -> try {
                    Sources.signInLemmy(server(), user, password, code).also { needsCode = false }
                } catch (e: Sources.NeedsCode) {
                    needsCode = true
                    throw e
                }
                Network.PeerTube -> Sources.signInPeerTube(server(), user, password)
                Network.Hubzilla -> Hubzilla.signIn(server(), user, password)
                Network.Nostr -> Sources.addNostr(user)
                else -> error(uiText.networkSignsInThroughTheBrowser(n.label))
            }
        }?.let(::addAccount)
    }

    /** Looks up a private network by address or invite link. */
    suspend fun discoverNetwork(input: String): Pair<String, NetManifest>? = auth(uiText.lookingUpHost(PrivateNet.hostOf(input))) { PrivateNet.discover(input) }
        ?.also { authMessage = null }

    fun joinPrivate(host: String, m: NetManifest, user: String, password: String, signUp: Boolean, invite: String?) = viewModelScope.launch {
        if (signUp && !Has.client.accountCreation) return@launch
        auth(if (signUp) uiText.creatingYourAccount else uiText.signingIn) { PrivateNet.authenticate(host, m, user, password, signUp, invite) }?.let { a ->
            if (addAccount(a)) pop()
        }
    }

    /** Asks for a code by email; true once the network has taken the request. */
    suspend fun sendResetCode(host: String, m: NetManifest, user: String): Boolean =
        (auth(uiText.sendingACode) { PrivateNet.sendCode(host, m, user); true } ?: false)
            .also { if (it) authMessage = uiText.passwordCodeSent(user.trim()) }

    /** Sets the new password and signs in with it. */
    suspend fun resetPassword(host: String, m: NetManifest, user: String, code: String, password: String): Boolean =
        auth(uiText.savingYourPassword) {
            PrivateNet.resetPassword(host, m, user, code, password)
            PrivateNet.authenticate(host, m, user, password, signUp = false, invite = null)
        }?.let(::addAccount) == true

    fun clearImageCache() {
        cancelPrefetch()
        viewModelScope.launch {
            message = try {
                withContext(Dispatchers.IO) { MediaCache.clear() }
                uiText.imageCacheCleared
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                uiText.couldntClearImageCache
            }
        }
    }

    fun hasDraftsFor(a: Account) = storedDrafts.any { it.involves(a.key) }

    fun remove(a: Account, deleteDrafts: Boolean) {
        if (accounts.none { it.key == a.key }) return
        outbox.disconnect(a.key, storedDrafts)
        if (deleteDrafts) storeDrafts(storedDrafts.filterNot { it.involves(a.key) })
        saveReplies?.cancel()
        try {
            draftFiles.save(storedDrafts, commit = true)
            draftsDirty = false
        } catch (error: Exception) {
            draftsDirty = true
            message = uiText.couldntSaveDraft
            if (deleteDrafts) return
        }
        // Its private network's tab stays while another of your accounts is there.
        val other = accounts.firstOrNull { a.network == Network.Private && it.network == a.network && it.host == a.host && it.key != a.key }
        if (!changeAccounts { store.remove(a.key) }) return
        Background.clearAlerts(a)
        viewModelScope.launch(Dispatchers.IO) {
            app.marumaru.features.InboxCheck.forget(a, Background.clearAlerts)
        }
        filter = filter.copy(fromAccounts = filter.fromAccounts - a.key)
        Discover.blockedServers = filter.blockedServers()
        edits.keys.removeAll { it.via == a.key || it.network == Network.Private }
        overrides = overrides.filterKeys { it.via != a.key && it.network != Network.Private }
        translations = emptyMap()
        stack.removeAll { it != Route.Accounts }
        undo = null
        if (!draftsDirty) draftFiles.preserveUndo(null)
        message = null
        cancelInboxPaging(resetBudget = true)
        inboxPages = inboxPages.remove(a.key)
        notices = notices.filterNot { it.id.startsWith(a.key + ":") }
        inboxErrors = emptyList()
        forgetFeeds()
        PrivateNet.useAccounts(accounts)
        if (a.network == Network.Private) {
            cancelPrefetch()
            MediaCache.forgetPrivateImages()
        }
        pinned = pinned.mapNotNull { p -> if (p.account != a.key) p else if (other != null) p.copy(account = other.key) else null }
        save()
        if (pushOn) {
            Background.disconnectPush(a)
            if (accounts.none { it.network == Network.Private && it.host == Brand.PRIVATE_SERVER }) setPrivatePush(false)
        }
        refresh(FollowingTab)
        forgetDiscover(a.network)
    }

    private inline fun changeAccounts(change: () -> List<Account>): Boolean {
        if (accountsLocked) return false
        try {
            accounts = change()
        } catch (_: AccountStorageUnavailable) {
            accountsLocked = true
            authMessage = null
            return false
        }
        return true
    }

    private fun addAccount(a: Account): Boolean {
        val previous = accounts.firstOrNull { it.key == a.key && it.token != a.token }
        if (!changeAccounts { store.signIn(a) }) return false
        outbox.disconnect(a.key, storedDrafts)
        rememberPostTo(emptySet()) // the next post starts from every network again, this one too
        if (pushOn && previous != null) Background.disconnectPush(previous)
        forgetFeeds()
        PrivateNet.useAccounts(accounts)
        forgetDiscover(a.network)
        // A private network gets its own Home tab with everything posted there; a second account on it doesn't need another.
        val shared = pinned.firstOrNull { p -> p.network == Network.Private && p.account != a.key && account(p.account)?.host == a.host }
        if (shared != null) allTabs.filter { it.source == shared }.forEach { refresh(it) }
        else if (a.network == Network.Private) runCatching {
            // Its own tab, first by default (you can still reorder it in Home feeds).
            val src = Feeds.available(a, renewed).first()
            setPinned(src, true)
            tabOrder = listOf(src.key) + allTabs.map { it.key }.filter { it != src.key }
            prefs.edit { putString("tabOrder", tabOrder.joinToString("\n")) }
            homePage = 0
        }.onFailure { message = uiText.signedButCouldntAddItsHome(it.friendly) }
        refreshMyPictures()
        if (pushOn) Background.push?.invoke(true)
        authMessage = uiText.signedInAsHandleOnNetwork(a.handle, networkName(a.network, a.host))
        refresh(FollowingTab)
        refreshInbox()
        if (a.network == Network.Lemmy) loadModerates()
        return true
    }

    fun replaceAccount(a: Account) {
        account(a.key)?.let { changeAccounts { store.replace(it, a) } }
    }

    // An older browser response can arrive after a newer sign-in has already finished.
    private var authGeneration = 0L

    private suspend fun <T> auth(progress: String, block: suspend () -> T): T? {
        val generation = ++authGeneration
        authBusy = true
        authFailed = false
        authMessage = progress
        return try {
            withContext(Dispatchers.IO) { block() }.takeIf { generation == authGeneration }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation != authGeneration) return null
            authFailed = true
            authMessage = if (e is HttpError && e.code == 401) uiText.wrongUsernameOrPassword else e.friendly
            null
        } finally {
            if (generation == authGeneration) authBusy = false
        }
    }

    private var sessionStarted = false

    fun retryAccounts() {
        if (!accountsLocked) return
        val restored = store.loadOrNull() ?: run { retryFailed = true; return }
        accounts = restored
        PrivateNet.useAccounts(restored)
        accountsLocked = false
        retryFailed = false
        if (sessionStarted) return
        onboarding = !settings.getBoolean("onboarded", false) && restored.isEmpty()
        pinned = Feeds.onePerNetwork(pinned, restored)
        selectProfile(settings.getString("profileKey", null))
        storedDrafts = readDrafts()
        savedTabs.addAll(allTabs.map { it.key })
        startSession()
    }

    // Start feed work only after the image queues, filters, disk cache and account list are ready.
    init {
        if (!accountsLocked) startSession()
    }

    private fun startSession() {
        sessionStarted = true
        if (notificationsOn && pushOn) Background.push?.invoke(true)
        rememberMyPictures()
        refreshManifests()
        restoreFeed(homeTabs.first())
        pruneFeeds()
        if (!savingData) {
            if (Has.publicNetworks) refresh(AllTab)
            if (accounts.isNotEmpty() || localFollows.isNotEmpty()) refresh(FollowingTab)
        }
        refreshMyPictures()
        Classify.warmUp()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { json.decodeFromString<Map<String, String>>(readFileText(translationsFile)) }.getOrNull()?.let { saved -> saved.forEach { (k, v) -> savedTranslations.putIfAbsent(k, v) } }
        }
        if (Has.forYou && !savingData) refresh(ForYouTab)
        viewModelScope.launch {
            firstScreenReady()
            refreshInbox()
            // DiscoverScreen starts its own directory and trend reads on first visit.
            loadModerates()
        }
    }
}
