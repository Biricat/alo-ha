package app.marumaru

import app.marumaru.res.*

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json

/** A Home tab: Following, All, or a pinned network feed. */
data class HomeTab(val key: String, val title: String, val source: FeedSource? = null)

val FollowingTab = HomeTab("following", "Following")
val ForYouTab = HomeTab("foryou", "For you")
val AllTab = HomeTab("all", "All")

/** A Home feed: its posts, and for each source the cursor of its next page (sources that ran out are dropped). */
data class FeedState(
    val posts: List<Post> = emptyList(),
    val errors: List<String> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val next: Map<String, String> = emptyMap(),
    val loadingMore: Boolean = false,
    /** Bumped on every refresh, so the list jumps back to the top. */
    val version: Int = 0,
) {
    val hasMore get() = next.isNotEmpty()
}

/** Screens pushed over the tabs. */
sealed interface Route {
    data class ThreadOf(val post: Post) : Route
    /** A post or profile link being looked up; shown at once, it turns into that post or profile. */
    data class OpenLink(val url: String) : Route
    /** [known]: what's already known about them (from the post or list you tapped), shown while the profile loads. */
    data class ProfileOf(val ref: ProfileRef, val known: Person? = null) : Route
    /** [text], [community] and [only] start a post in a group: its mention or community, from accounts that can reach it. */
    data class Compose(val replyTo: Post?, val quote: Post? = null, val editing: Post? = null, val text: String = "", val community: String = "", val only: Set<String>? = null) : Route
    data class MediaOf(val post: Post, val index: Int) : Route
    data class ShowcaseOf(val showcase: Showcase) : Route
    /** Running a group you moderate or own. */
    data class GroupAdmin(val showcase: Showcase) : Route
    data object Settings : Route
    data object Accounts : Route
    data object Feeds : Route
    data object Moderation : Route
    data object SmartFilters : Route
    data object Appearance : Route
    data object Trusted : Route
    data class AddNetwork(val input: String = "") : Route
    data object AltText : Route
    data object BrowseServers : Route
    data class AiModel(val id: String?) : Route
    data object CommentRules : Route
    data object ForYouSettings : Route
    /** One part of the For you settings ([ForYouPart]). */
    data class ForYouPart(val part: String) : Route
    /** People followed on this device. */
    data object LocalFollows : Route
    data object AiSettings : Route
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
    /** Your profile on each account (top right of Home). */
    data object You : Route
    data class ChatOf(val conversation: Conversation) : Route
    /** Verifying this device on an account (Matrix), so older encrypted messages decrypt. */
    data class Trust(val account: String) : Route
    data object Bookmarks : Route
    data class ListsOf(val account: String) : Route
    data class FollowRequests(val account: String) : Route
    data class EditProfile(val account: String) : Route
    /** The server directory for [network]; [signUp] picks a server to join rather than one to sign in to or browse. */
    data class Servers(val network: Network, val signUp: Boolean) : Route
    data class ServerOf(val network: Network, val host: String) : Route
    data class SignUp(val network: Network, val host: String) : Route
}

class FeedViewModel(private val host: AppHost, private val store: AccountStore) : ViewModel() {
    // Declared first: init code further down already loads tabs.
    /** Each tab's load in progress, so a pull can start it over. */
    private val refreshing = mutableMapOf<String, kotlinx.coroutines.Job>()

    private val prefs: KeyValues = keyValues("home")
    private val json = Json { ignoreUnknownKeys = true }

    // ---------- home ----------

    var views by mutableStateOf(loadViews())
        private set
    var current by mutableIntStateOf(prefs.getInt("current", 0).coerceIn(0, views.lastIndex))
        private set
    val view get() = views[current]

    /** One filter for every feed and every view. Views only change how Home looks. */
    var filter by mutableStateOf(prefs.getString("filter", null)?.let { runCatching { json.decodeFromString<FilterSpec>(it) }.getOrNull() } ?: FilterSpec())
        private set

    init { Classify.filters = filter.hiddenTopics }

    /** Network feeds pinned as extra Home tabs, in the order they were pinned. */
    var pinned by mutableStateOf(prefs.getString("pinned", null)?.let { runCatching { json.decodeFromString<List<FeedSource>>(it) }.getOrNull() }.orEmpty())
        private set

    /** Home tabs in your order: Following, For you, All and pinned feeds can all be moved, and the first three hidden. */
    val homeTabs: List<HomeTab> get() = allTabs.filter { it.key !in hiddenTabs }.ifEmpty { listOf(FollowingTab) }

    /** Every tab, hidden ones included, in order (for the Home feeds screen). */
    val allTabs: List<HomeTab> get() {
        val tabs = listOf(FollowingTab, ForYouTab, AllTab) +
            pinned.filter { p -> p.account == CustomFeed.CUSTOM && customFeeds.any { it.id == p.param } || p.account == Groups.GROUP || accounts.any { it.key == p.account } }.map { HomeTab(it.key, it.title, it) }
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
        if (hidden && homeTabs.size <= 1) return run { say(Res.string.keep_at_least_one_tab_on_home) }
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
            draftTab?.let { old -> feeds = feeds - old.key; jobsFor.remove(old.key); stopDraft(old.key) }
            val tab = HomeTab("custom-draft:${draftCount++}", f.name, FeedSource(CustomFeed.CUSTOM, Network.Mastodon, "custom", f.id, f.name, ""))
            draftTab = tab
            draftRun = viewModelScope.launch {
                kotlinx.coroutines.delay(400)
                if (f.sources.isNotEmpty()) refresh(tab)
            }
        }
        return draftTab!!
    }

    /** Leaving the editor: the preview's posts go. */
    fun endPreview() {
        draftRun?.cancel()
        feeds = feeds.filterKeys { !it.startsWith("custom-draft:") }
        jobsFor.keys.removeAll { it.startsWith("custom-draft:") }
        (refreshing.keys + widening.keys).filter { it.startsWith("custom-draft:") }.forEach(::stopDraft)
        draftTab = null; draftFeed = null
    }

    /** An old preview's loads stop: their posts would be thrown away (and land back in [feeds] when they finished). */
    private fun stopDraft(key: String) {
        refreshing.remove(key)?.cancel()
        widening.remove(key)?.cancel()
    }

    /** What [s] brings into [feed] right now, for the editor (failure: why it brings nothing). */
    suspend fun previewCustom(feed: CustomFeed, s: CustomSource): Result<List<Post>> =
        withContext(Dispatchers.IO) { runCatching { CustomFeeds.preview(feed, s, accounts) } }

    /** Saves [f] (new or edited) and keeps it pinned on Home under its current name. */
    fun saveCustomFeed(f: CustomFeed) {
        customFeeds = customFeeds.filterNot { it.id == f.id } + f
        prefs.edit { putString("customFeeds", json.encodeToString(customFeeds)) }
        val src = f.asSource()
        pinned = if (pinned.any { it.key == src.key }) pinned.map { if (it.key == src.key) src else it } else pinned + src
        save()
        feeds = feeds - src.key
        // Start loading now, so the tab is full by the time you get to it.
        allTabs.firstOrNull { it.key == src.key }?.let(::refresh)
    }

    /** Adds [s] to an existing custom feed, or starts a new one called [newName]. */
    fun addToCustomFeed(feed: CustomFeed?, s: CustomSource, newName: String? = null) {
        val bring = FeedStep(FeedStep.Type.Bring, s)
        val f = feed?.let { if (it.sources.any { o -> o.key == s.key }) it else it.copy(steps = listOf(bring) + it.steps) }
            ?: CustomFeed(kotlin.uuid.Uuid.random().toString(), newName?.ifBlank { null } ?: s.title, listOf(bring))
        saveCustomFeed(f)
        say(Res.string.added_to_feed, s.title, f.name)
    }

    // ---------- groups ----------

    /** Lemmy communities your accounts moderate, found in the background. */
    var moderates by mutableStateOf<List<Groups.Moderated>>(emptyList())
        private set

    fun loadModerates() = viewModelScope.launch(Dispatchers.IO) {
        moderates = accounts.filter { it.network == Network.Lemmy }.flatMap { a -> runCatching { LemmyCommunities.moderates(a) }.getOrDefault(emptyList()) }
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
        say(when (r) {
            Groups.Joined.Yes -> Res.string.joined_on_home
            Groups.Joined.Requested -> Res.string.asked_to_join_on_home
            Groups.Joined.No -> Res.string.left_x
        }, s.title)
        refresh(FollowingTab)
        return r
    }

    /** Starts a post in [s]: Lemmy gets the community, others a mention, from the accounts that can reach it. */
    fun postIn(s: Showcase) {
        val lemmy = s.network == Network.Lemmy
        // Only Lemmy accounts post in a Lemmy community; other accounts can join one but not post a thread in it.
        val from = Groups.joiners(s, accounts).filter { !lemmy || it.network == Network.Lemmy }
        if (from.isEmpty()) { askAccount(Res.string.post_with_account, if (lemmy) "Lemmy" else Groups.joinableFrom(s)); return }
        push(Route.Compose(null, text = Groups.mention(s), community = if (lemmy) s.name.ifBlank { s.param } else "", only = from.map { it.key }.toSet()))
    }

    /** Groups you can post in from the new post screen: Lemmy communities, Friendica groups and Hubzilla forums. */
    val postableGroupNetworks = listOf(Network.Lemmy, Network.Friendica, Network.Hubzilla)

    /** Groups matching [q] on every network that has them, biggest Lemmy ones first; a network that fails is left out. */
    suspend fun searchGroups(q: String): List<Showcase> = kotlinx.coroutines.coroutineScope {
        postableGroupNetworks.map { n ->
            async(Dispatchers.IO) { runCatching { Discover.searchFeeds(n, q, accounts.firstOrNull { it.network == n }) }.getOrDefault(emptyList()) }
        }.flatMap { it.await() }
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
        io { LemmyCommunities.create(a, name, title, description, nsfw) }?.also { s -> loadModerates(); setPinned(Groups.source(s), true); say(Res.string.started, (s.title).toString()) }

    /** What a moderator can do to [p] in their community. */
    fun modRemove(p: Post, removed: Boolean, reason: String = "") = modAct(p, if (removed) Res.string.mod_removed else Res.string.mod_restored) { a -> LemmyCommunities.remove(a, p, removed, reason) }
    fun modLock(p: Post, on: Boolean) = modAct(p, if (on) Res.string.comments_locked else Res.string.comments_unlocked) { a -> LemmyCommunities.lock(a, p, on) }
    fun modFeature(p: Post, on: Boolean) = modAct(p, if (on) Res.string.pinned_in_community else Res.string.unpinned) { a -> LemmyCommunities.feature(a, p, on) }
    fun modBan(p: Post, removeData: Boolean, reason: String = "") {
        val m = moderating(p) ?: return
        modAct(p, Res.string.banned_from, p.handle, m.name.substringBefore('@')) { a -> LemmyCommunities.ban(a, m.id, p.handle, true, removeData, reason) }
    }

    private fun modAct(p: Post, done: org.jetbrains.compose.resources.StringResource, vararg doneArgs: String, act: suspend (Account) -> Unit) {
        val m = moderating(p) ?: return run { say(Res.string.you_don_t_moderate_this_community_from_a) }
        val a = accounts.firstOrNull { it.key == m.account } ?: return run { askAccount(Res.string.moderating_account_gone) }
        viewModelScope.launch { io { act(a) }?.let { say(done, *doneArgs) } }
    }

    /** Bans [p] from the group you run as [group]: the group blocks them, so it no longer shares what they post. */
    suspend fun banFromGroup(group: Account, p: Person) = io { Moderation.block(group, p.target(), true) }?.let { say(Res.string.banned, (p.handle).toString()); true } ?: false

    /** Your account that is the group [p] was shared in (a Friendica group you run). */
    fun groupOwner(p: Post) = p.groupUrl?.let { g -> p.community?.let { c -> accounts.firstOrNull { it.handle.removePrefix("@").equals(c, ignoreCase = true) && it.network in setOf(Network.Friendica, Network.Mastodon) } } }

    /** Takes [p] out of the group you run: the group stops sharing it. */
    fun unshare(p: Post) {
        val g = groupOwner(p) ?: return
        viewModelScope.launch {
            io { FriendicaGroups.unshare(g, p) } ?: return@launch
            feeds = feeds.mapValues { (_, f) -> f.copy(posts = f.posts.filterNot { it.id == p.id }) }
            say(Res.string.removed_from, (p.community?.substringBefore('@')).toString())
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
        val a = accounts.firstOrNull { it.network == Network.Lemmy } ?: return run { askAccount(Res.string.add_lemmy_to_follow); false }
        return io { Social.followCommunity(a, name, on) }?.let { say(if (on) Res.string.following_x else Res.string.left_x, name); refresh(FollowingTab); true } ?: false
    }

    fun deleteCustomFeed(f: CustomFeed) {
        customFeeds = customFeeds.filterNot { it.id == f.id }
        prefs.edit { putString("customFeeds", json.encodeToString(customFeeds)) }
        pinned = pinned.filterNot { it.key == f.asSource().key }
        save()
    }

    var homePage by mutableIntStateOf(0)

    // Declared before init: init starts the first refresh, which records its sources here.
    /** The sources behind each tab, kept so the next pages come from the same ones. */
    private val jobsFor = mutableMapOf<String, List<Job>>()


    var feeds by mutableStateOf(mapOf<String, FeedState>())
        private set

    fun feed(tab: HomeTab) = feeds[tab.key] ?: FeedState()

    var accounts by mutableStateOf(store.accounts.value.also { PrivateNet.useAccounts(it) })
        private set

    // Renewed tokens (saved by Session from any request, here or in a background worker) reach the screens.
    init { viewModelScope.launch { store.accounts.collect { accounts = it } } }

    /** Optimistic like/repost state, keyed by Post.id, laid over whatever the feeds hold. */
    var overrides by mutableStateOf(mapOf<String, Post>())
        private set

    /** One-line feedback shown as a snackbar. */
    var message by mutableStateOf<String?>(null)

    /** Shows one of the app's own messages (a string resource, in the person's language) as a snackbar. */
    fun say(res: org.jetbrains.compose.resources.StringResource, vararg args: String) {
        viewModelScope.launch { message = org.jetbrains.compose.resources.getString(res, *args) }
    }

    /** Asks for an account, in the person's language ([needAccount]). */
    fun askAccount(res: org.jetbrains.compose.resources.StringResource, vararg args: String) {
        viewModelScope.launch { needAccount = org.jetbrains.compose.resources.getString(res, *args) }
    }

    /** Servers whose failure was already shown this session ("Mastodon", "PeerTube"): each is told once. */
    private val reportedSources = mutableSetOf<String>()

    /**
     * On a screen that has content, sources that failed ("PeerTube: The server took too long to answer.") show as one
     * snackbar, once per server per session, instead of a line in the list. Empty screens say why themselves.
     */
    fun reportOnce(errors: List<String>) {
        val fresh = errors.filter { reportedSources.add(it.substringBefore(':')) }
        if (fresh.isNotEmpty()) say(Res.string.couldn_t_load_list, fresh.joinToString("; "))
    }

    /** Why an action needs an account you don't have yet; shown with a way to add one. */
    var needAccount by mutableStateOf<String?>(null)

    /** Screens opened over the tabs; what you open teaches For you. */
    val nav = Navigator { r ->
        when (r) {
            is Route.ThreadOf -> learn(r.post, ForYou.Action.Open)
            is Route.Compose -> { r.replyTo?.let { learn(it, ForYou.Action.Reply) }; r.quote?.let { learn(it, ForYou.Action.Quote) } }
            is Route.MediaOf -> learn(r.post, ForYou.Action.Media)
            is Route.Watch -> learn(r.post, ForYou.Action.Media)
            else -> Unit
        }
    }


    private val settings: KeyValues = keyValues("settings")

    /** The on-device ranking model behind For you. */
    val forYou = ForYou()

    var relays by mutableStateOf(settings.getString("relays", null)?.split('\n')?.filter { it.isNotBlank() } ?: defaultRelays)
        private set
    var browseHosts by mutableStateOf(settings.getString("browse", null)?.let { runCatching { json.decodeFromString<Map<Network, String>>(it) }.getOrNull() }.orEmpty())
        private set
    var notificationsOn by mutableStateOf(settings.getBoolean("notifications", false))
        private set

    /** Your own profile pictures, by Account.key; remembered between launches and refreshed in the background. */
    var avatars by mutableStateOf(settings.getString("avatars", null)?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty())
        private set

    fun refreshAvatars() = accounts.forEach { a ->
        viewModelScope.launch {
            val url = runCatching { withContext(Dispatchers.IO) { Social.profile(Feeds.ownProfile(a), a).person.avatar } }.getOrNull() ?: return@launch
            avatars = avatars + (a.key to url)
            settings.edit { putString("avatars", json.encodeToString(avatars)) }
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

    fun followsLocally(p: Person) = localFollows.any { it.network == p.network && personKey(it.network, it.handle) == personKey(p.network, p.handle) }

    /** Whether a follow button makes sense: anyone public can be followed on this device; private networks need their account. */
    fun canFollow(p: Person) = p.network != Network.Private || accounts.any { it.network == Network.Private && it.host == p.host }

    /** Following someone, here or through your account. */
    fun isFollowing(p: Person) = p.isFollowing == true || followsLocally(p)

    private fun setLocalFollow(p: Person, on: Boolean) {
        localFollows = localFollows.filterNot { personKey(it.network, it.handle) == personKey(p.network, p.handle) } +
            (if (on) listOf(LocalFollow(p.network, p.host, p.id, p.handle, p.name, p.avatar)) else emptyList())
        settings.edit { putString("localFollows", json.encodeToString(localFollows)) }
        refresh(FollowingTab)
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
    private fun localJobs(): List<Job> = localFollows.map { f ->
        job("@${f.handle.removePrefix("@")}") { cursor ->
            // Page after page, like any timeline.
            val a = accounts.firstOrNull { it.network == f.network && it.host == f.host } ?: accounts.firstOrNull { it.network == Network.Bluesky && f.network == Network.Bluesky }
            Social.profilePosts(f.ref, a, cursor)
        }
    }

    init {
        Discover.blockedServers = filter.blockedServers()
        // Before the first feed loads: its posts' languages are detected as they arrive.
        host.startOffline(); HomeSoftware.load()
        nostrRelays = relays
        Browse.hosts = browseHosts
        if (notificationsOn) host.scheduleInbox(true)
        refresh(AllTab)
        if (accounts.isNotEmpty() || localFollows.isNotEmpty()) refresh(FollowingTab)
        refreshAvatars()
    }

    /** Loads [tab]. An automatic load waits for one already running; a pull ([force]) starts over. */
    fun refresh(tab: HomeTab, force: Boolean = false) {
        if (feed(tab).loading && !force) return
        refreshing.remove(tab.key)?.cancel()
        val src = tab.source
        val jobs: List<Job> = when {
            tab == FollowingTab -> Sources.following(accounts) + localJobs()
            tab == AllTab -> Sources.all(accounts)
            // For you draws from everything: your timelines and each network's public feed.
            // Private networks have their own tab, in time order; they're kept out of For you's ranking.
            tab == ForYouTab -> Sources.following(accounts.filter { it.network != Network.Private }) + localJobs() + Sources.all(accounts)
            src != null && src.account == CustomFeed.CUSTOM -> (draftFeed?.takeIf { tab.key.startsWith("custom-draft:") } ?: customFeeds.firstOrNull { it.id == src.param })?.let { CustomFeeds.jobs(it, accounts) }.orEmpty()
            src != null && src.account == Groups.GROUP -> Groups.showcase(src, accounts).let { s -> listOf(job(src.title) { c -> Discover.posts(s, accountOn(s.network, s.host), c) }) }
            src != null -> accounts.firstOrNull { it.key == src.account }?.let { a -> listOf(job(src.title) { c -> Feeds.fetch(src, a, c) }) }.orEmpty()
            else -> emptyList()
        }
        if (tab == ForYouTab) { refreshing[tab.key] = refreshRanked(jobs); return }
        refreshing[tab.key] = viewModelScope.launch {
            setFeed(tab) { it.copy(loading = true, errors = emptyList(), next = emptyMap(), version = it.version + 1) }
            val version = feed(tab).version
            jobsFor[tab.key] = jobs
            // Sources that answer within a second are sorted together and replace the feed. Later ones go below what's
            // already on screen, sorted among themselves, so nothing you're reading moves.
            val arrived = mutableListOf<Page>()
            var shown = false
            val running = jobs.map { (label, job) ->
                launch {
                    try {
                        val page = withContext(Dispatchers.IO) { job(null) }.tagged()
                        page.next?.let { n -> setFeed(tab) { s -> s.copy(next = s.next + (label to n)) } }
                        if (shown) appendBelow(tab, version, page.posts) else arrived += page
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        setFeed(tab) { it.copy(errors = it.errors + "$label: ${e.friendly}") }
                    }
                }
            }
            kotlinx.coroutines.withTimeoutOrNull(1_000) { running.joinAll() }
            while (arrived.isEmpty() && running.any { it.isActive }) kotlinx.coroutines.delay(50)
            shown = true
            if (arrived.isNotEmpty()) {
                // The old list stays until the top of the new one has its pictures checked, so the swap shows a full screen.
                val fresh = inOrder(arrived.flatMap { p -> p.posts }.distinctBy { p -> p.id }, sortOf(tab))
                val top = topChecked(fresh)
                // Fresh posts go on top of what's there, so the list never shrinks; what was there stays below.
                setFeed(tab) { it.copy(posts = (fresh.map { p -> top[p.id] ?: p } + it.posts).distinctBy { p -> p.id }) }
                prefetchImages(fresh.take(100))
            }
            if (tab == AllTab) widen(tab)
            customFor(tab)?.let { widenCustom(tab, it) }
            running.joinAll()
            // Nothing arrived because everything failed (offline, say): what was there stays.
            setFeed(tab) { it.copy(posts = if (arrived.isEmpty() && it.errors.isEmpty()) emptyList() else it.posts, loading = false, loaded = true) }
        }
    }

    /** The first screenful of [posts] with pictures checked (a second and a half at most), by id. */
    private suspend fun topChecked(posts: List<Post>): Map<String, Post> {
        val top = posts.take(12).filter { it.picturesPending }
        if (top.isEmpty()) return emptyMap()
        return kotlinx.coroutines.withTimeoutOrNull(1_500) { picturesChecked(top) }?.associateBy { it.id }.orEmpty()
    }

    /** Image URLs already sent to the image cache. */
    private val prefetched = HashSet<String>()
    private val prefetchLock = Lock()

    /**
     * The pictures and avatars of [posts] start downloading now, into the image cache, so they're already there when
     * you scroll to them. Decoded tiny: it's the download that matters, the screen loads its own size from the cache.
     */
    fun prefetchImages(posts: List<Post>) {
        prefetchLinks(posts)
        prefetchLock.withLock { if (prefetched.size > 50_000) prefetched.clear() }
        // Off the main thread: whether pictures were checked can take a database read.
        viewModelScope.launch(Dispatchers.Default) { posts.forEach { p ->
            // Pictures still to be checked are downloaded by the check itself (into the same cache); not twice.
            val media = if (understandImages && !Classify.picturesKnown(p.id)) emptyList() else p.media.take(4)
            val urls = media.map { m -> if (!m.video && m.url.substringBefore('?').endsWith(".gif", ignoreCase = true)) m.url else m.thumb ?: m.url } +
                listOfNotNull(p.avatar, p.card?.image) + listOfNotNull(p.quoted).flatMap { q -> q.media.take(2).mapNotNull { it.thumb ?: it.url } }
            urls.forEach(::fetchAhead)
        } }
    }

    /** Link work at most this many at once, so it never crowds out the feeds themselves. */
    private val linkWork = kotlinx.coroutines.sync.Semaphore(8)

    /**
     * What [posts] link to is fetched as they arrive, not when they're on screen: the post a link points at, a YouTube
     * video's title, a web page's card and its picture. Their cards are then ready before you scroll to them.
     */
    // Finding the links runs patterns over every post's text: off the main thread.
    private fun prefetchLinks(posts: List<Post>) = viewModelScope.launch(Dispatchers.Default) { posts.forEach { p ->
        if (p.quoted != null) return@forEach
        val link = Links.firstPostLink(p)
        val yt = if (link == null) Web.firstYoutube(p) else null
        val web = if (link == null && yt == null && p.card == null) Web.firstWebLink(p) else null
        if (link == null && yt == null && web == null) return@forEach
        viewModelScope.launch {
            linkWork.withPermit {
                when {
                    link != null -> linkedPost(link)?.let { prefetchImages(listOf(it)) }
                    yt != null -> { youtubeInfo(yt); fetchAhead("https://i.ytimg.com/vi/$yt/hqdefault.jpg") }
                    web != null -> preview(web)?.image?.let(::fetchAhead)
                }
            }
        }
    } }

    /** Starts downloading [url] into the picture cache (once), decoded tiny: the screen loads its own size from the cache. */
    private fun fetchAhead(url: String) {
        if (!prefetchLock.withLock { prefetched.add(url) }) return
        val ctx = host.imageContext
        coil3.SingletonImageLoader.get(ctx).enqueue(
            coil3.request.ImageRequest.Builder(ctx).data(url).size(64).memoryCachePolicy(coil3.request.CachePolicy.DISABLED).build(),
        )
    }

    /** Inbox pictures (people's and the posts') start downloading as soon as the notifications are known. */
    private fun prefetchNotices(found: List<Notice>) {
        found.forEach { n -> n.who?.avatar?.let(::fetchAhead) }
        prefetchImages(found.mapNotNull { it.post })
    }

    /** [posts] sorted as Home's sort asks. Each batch is sorted on its own and added below, so a feed never reshuffles. */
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
        kotlinx.coroutines.withTimeoutOrNull(4_000) {
            androidx.compose.runtime.snapshotFlow {
                val posts = homeTabs.getOrNull(homePage)?.let { feed(it).posts }.orEmpty()
                posts.isNotEmpty() && posts.take(30).none { it.picturesPending }
            }.first { it }
        }
    }

    /** The background pass of each tab that reaches past your own servers ([widen]). */
    private val widening = mutableMapOf<String, kotlinx.coroutines.Job>()

    /** Posts the background pass adds to one tab from each network; past this, a feed is long enough to scroll for a while. */
    private val wideMax = 1000

    /**
     * All and For you start from your server on each network; then this asks the rest of the fediverse: the big
     * servers, then every server in each network's directory, a dozen at a time, adding what's trending on each as
     * it answers. For you ranks each batch and appends it, as with later pages, so what you're reading doesn't move.
     */
    private fun widen(tab: HomeTab) {
        widening.remove(tab.key)?.cancel()
        val version = feed(tab).version
        widening[tab.key] = viewModelScope.launch {
            firstScreenReady()
            Discover.fediverse.map { n ->
                launch {
                    var added = 0 // per network, so one chatty network can't crowd out the rest
                    val a = accounts.firstOrNull { it.network == n }
                    val (big, rest) = withContext(Dispatchers.IO) { Discover.beyond(n, a) }
                    for (group in big.chunked(12) + rest.chunked(12)) {
                        // A dead or slow server just adds nothing; hundreds of them shouldn't fill the error list.
                        val found = group.map { h ->
                            async(Dispatchers.IO) {
                                kotlinx.coroutines.withTimeoutOrNull(5_000) { runCatching { Discover.trendingOn(n, h, a) }.getOrNull() }.orEmpty()
                            }
                        }.awaitAll().flatten()
                        if (feed(tab).version != version || added >= wideMax) return@launch // refreshed since, or plenty already
                        val known = feed(tab).posts.map { it.id }.toSet()
                        val fresh = Page(found.distinctBy { it.id }.filter { it.id !in known && it.id !in seenIds }, null).tagged().posts
                        if (fresh.isEmpty()) continue
                        added += fresh.size
                        if (tab == ForYouTab) {
                            val ranked = withContext(backgroundWork) { forYou.rank(fresh, inNetwork = forYouInNetwork) }
                            setFeed(tab) { s -> if (s.version != version) s else s.copy(posts = (s.posts + ranked).distinctBy { it.id }) }
                        } else appendBelow(tab, version, fresh)
                    }
                }
            }.joinAll()
        }
    }

    /** The custom feed (or the editor's draft) behind [tab], if it is one. */
    private fun customFor(tab: HomeTab): CustomFeed? {
        val src = tab.source?.takeIf { it.account == CustomFeed.CUSTOM } ?: return null
        return if (tab.key.startsWith("custom-draft:")) draftFeed else customFeeds.firstOrNull { it.id == src.param }
    }

    /**
     * A custom feed's hashtags and keywords from every server of every network, after its first page: big servers
     * first, then the whole directory, a dozen at a time, each server's posts going below what's shown. Each server
     * that answers becomes a source of its own, so scrolling pages through it too.
     */
    private fun widenCustom(tab: HomeTab, feed: CustomFeed) {
        widening.remove(tab.key)?.cancel()
        val version = feed(tab).version
        widening[tab.key] = viewModelScope.launch {
            feed.sources.flatMap { s -> CustomFeeds.everyServerOf(feed, s).map { n -> s to n } }.map { (s, n) ->
                launch {
                    val a = accounts.firstOrNull { it.network == n }
                    val (big, rest) = withContext(Dispatchers.IO) { runCatching { Discover.beyond(n, a) }.getOrDefault(emptyList<String>() to emptyList()) }
                    for (group in big.chunked(12) + rest.chunked(12)) {
                        val pages = group.map { h ->
                            async(Dispatchers.IO) {
                                h to kotlinx.coroutines.withTimeoutOrNull(5_000) { runCatching { CustomFeeds.serverPage(feed, s, n, h, accounts, null) }.getOrNull() }
                            }
                        }.awaitAll()
                        if (feed(tab).version != version) return@launch // refreshed since
                        pages.forEach { (h, page) ->
                            val next = page?.next ?: return@forEach
                            val label = "${s.title}|${n.name}|$h"
                            jobsFor[tab.key] = jobsFor[tab.key].orEmpty() + job(label) { c -> CustomFeeds.serverPage(feed, s, n, h, accounts, c) }
                            setFeed(tab) { st -> if (st.version != version) st else st.copy(next = st.next + (label to next)) }
                        }
                        val known = feed(tab).posts.mapTo(HashSet()) { it.id }
                        val fresh = Page(pages.flatMap { it.second?.posts.orEmpty() }.distinctBy { it.url ?: it.id }.filter { it.id !in known }, null).tagged().posts
                        if (fresh.isNotEmpty()) appendBelow(tab, version, fresh)
                    }
                }
            }.joinAll()
        }
    }

    private suspend fun Page.taggedFully() = copy(posts = labelled(withContext(Dispatchers.Default) { Lang.tag(posts) }))

    /**
     * Feeds show as soon as the text is understood. Pictures are checked afterwards ([checkPictures]); until then a
     * post with media counts as sensitive, so with sensitive content off it waits instead of flashing up unchecked.
     */
    private suspend fun Page.tagged(): Page {
        val tagged = withContext(Dispatchers.Default) { Lang.tag(posts) }
        HomeSoftware.prepare(tagged)
        if (!understandPosts || tagged.isEmpty()) return copy(posts = tagged)
        val f = filter
        val done = runCatching { Classify.tag(tagged.filterNot(f::trusts), images = false) }.getOrNull()?.associateBy { it.id }.orEmpty()
        pretranslate(tagged)
        // Off the main thread: whether pictures were checked can take a database read.
        return copy(posts = withContext(Dispatchers.Default) { tagged.map { p -> (done[p.id] ?: p).let { if (understandImages && it.media.isNotEmpty() && !f.trusts(it) && !Classify.picturesKnown(it.id)) it.copy(picturesPending = true) else it } } })
    }

    /**
     * What a picture check found, applied to a post already on screen: its media covered when needed. Only the picture
     * fields change, so the post can't drop out of the feed (its topics stay as the text gave them).
     */
    private fun Post.withPictures(checked: Post) =
        copy(picturesPending = false, imageLabels = checked.imageLabels, nudity = checked.nudity, covered = checked.nudity && !filter.showSensitive)

    /** Tab key + post id of pictures being checked, so each is checked once per tab. */
    private val pictureQueue = mutableSetOf<String>()

    private fun checkPictures(tab: HomeTab, posts: List<Post>) = viewModelScope.launch {
        // Every group at once, in order (Classify limits how many pictures load together), each landing as it's done:
        // the whole feed is checked in the background, the top first, not when you scroll to it.
        // Places looked up once, not by searching the whole feed for each post.
        val places = HashMap<String, Int>().also { m -> feed(tab).posts.forEachIndexed { i, p -> if (p.id !in m) m[p.id] = i } }
        posts.forEach { post -> launch {
            // Queued by place: the tab you're on first, top down; other tabs after it. Each post lands as soon as it's
            // done, four seconds at most, so one slow picture never holds the ones after it.
            val place = places[post.id] ?: 0
            val done = checkOne(post, place + if (homeTabs.getOrNull(homePage) == tab) 0 else 100_000)
            checkedPictures.getOrPut(tab.key) { tab to mutableMapOf() }.second[done.id] = done
            if (pictureFlush?.isActive != true) pictureFlush = viewModelScope.launch { kotlinx.coroutines.delay(CHECKED_EVERY_MS); applyChecked() }
            // Done: a refresh that brings the same post back checks it again (instantly, from Classify's memory).
            pictureQueue.remove(tab.key + post.id)
        } }
    }

    /**
     * Checked posts land together a few times a second: one feed update for many pictures, not one each (each update
     * redraws every post on screen, which made every tap lag while a page's pictures were checked).
     */
    private val checkedPictures = mutableMapOf<String, Pair<HomeTab, MutableMap<String, Post>>>()
    private var pictureFlush: kotlinx.coroutines.Job? = null

    private fun applyChecked() {
        val all = checkedPictures.values.toList()
        checkedPictures.clear()
        all.forEach { (tab, done) ->
            setFeed(tab) { s -> s.copy(posts = s.posts.map { p -> done[p.id]?.takeIf { p.picturesPending } ?: p }) }
        }
    }

    /**
     * For you ranks what has arrived after a second (or everything, if that's sooner); sources that answer later are
     * ranked and appended, as later pages are, so what you're reading doesn't jump.
     */
    private fun refreshRanked(jobs: List<Job>) = viewModelScope.launch {
        val tab = ForYouTab
        val previous = feed(tab).posts
        learnFromSkipped()
        setFeed(tab) { it.copy(loading = true, errors = emptyList(), next = emptyMap(), version = it.version + 1) }
        val version = feed(tab).version
        jobsFor[tab.key] = jobs
        val followingLabels = (Sources.following(accounts.filter { it.network != Network.Private }) + localJobs()).map { it.first }.toSet()
        forYouFollowing = followingLabels
        val arrived = mutableListOf<Pair<String, Page>>()
        var shown = false
        // Ranks a source that answered after the first ranking and adds it to the end.
        suspend fun append(label: String, page: Page) {
            if (label in followingLabels) page.posts.forEach { forYouInNetwork += it.id }
            val known = feed(tab).posts.map { it.id }.toSet()
            val fresh = page.posts.filter { it.id !in known && it.id !in seenIds && it.id !in shownForYou }
            val ranked = withContext(backgroundWork) { forYou.rank(fresh, shownForYou.toSet(), forYouInNetwork) }
            setFeed(tab) { s -> if (s.version != version) s else s.copy(posts = (s.posts + ranked).distinctBy { it.id }, next = page.next?.let { s.next + (label to it) } ?: s.next) }
        }
        val running = jobs.map { (label, job) ->
            launch {
                try {
                    val page = withContext(Dispatchers.IO) { job(null) }.tagged()
                    if (shown) append(label, page) else arrived += label to page
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    setFeed(tab) { it.copy(errors = it.errors + "$label: ${e.friendly}") }
                }
            }
        }
        // Everything, or a second's worth; with nothing yet after a second, the first source to answer.
        kotlinx.coroutines.withTimeoutOrNull(1_000) { running.joinAll() }
        while (arrived.isEmpty() && running.any { it.isActive }) kotlinx.coroutines.delay(50)
        // Fresh posts plus the ones you hadn't reached yet; what you've already scrolled past drops out
        // (as long as enough remains), so every pull brings a different feed.
        // Only posts you haven't seen anywhere: fresh pages plus anything you hadn't reached last time.
        // If that leaves little, the list is short and loading more pages tops it up.
        val pages = arrived.toList()
        shown = true
        val pool = (pages.flatMap { it.second.posts } + previous).distinctBy { it.id }.filter { it.id !in seenIds && it.id !in shownForYou }
        pages.filter { it.first in followingLabels }.forEach { (_, p) -> p.posts.forEach { forYouInNetwork += it.id } }
        val ranked = withContext(backgroundWork) { forYou.rank(pool, shownForYou.toSet(), forYouInNetwork) }
        val top = topChecked(ranked)
        setFeed(tab) { it.copy(posts = ranked.map { p -> top[p.id] ?: p }, next = pages.mapNotNull { (l, p) -> p.next?.let { l to it } }.toMap(), loading = false, loaded = true) }
        prefetchImages(ranked.take(100))
        widen(tab)
        running.joinAll()
        if (feed(tab).version == version && feed(tab).posts.size < 10) loadMore(tab)
    }

    /** Loads the next page from every source that still has one. Called as the list nears its end. */
    fun loadMore(tab: HomeTab) {
        val state = feed(tab)
        if (state.loading || state.loadingMore || !state.hasMore) return
        val jobs = jobsFor[tab.key].orEmpty().filter { (label, _) -> label in state.next }
        if (jobs.isEmpty()) return
        viewModelScope.launch {
            setFeed(tab) { it.copy(loadingMore = true) }
            jobs.map { (label, job) ->
                launch {
                    val cursor = feed(tab).next[label] ?: return@launch
                    try {
                        val page = withContext(Dispatchers.IO) { job(cursor) }.tagged().let { pg ->
                            if (tab == ForYouTab) {
                                if (label in forYouFollowing) pg.posts.forEach { forYouInNetwork += it.id }
                                pg.copy(posts = withContext(backgroundWork) { forYou.rank(pg.posts.filter { it.id !in seenIds }, inNetwork = forYouInNetwork) })
                            } else pg
                        }
                        setFeed(tab) { s ->
                            s.copy(
                                posts = (s.posts + if (tab == ForYouTab) page.posts else inOrder(page.posts, sortOf(tab))).distinctBy { it.id },
                                // A source has run out when it stops handing back a new cursor. A page can be empty and still have
                                // more after it (everything on it was a filtered reply), so emptiness alone doesn't end it.
                                next = if (page.next != null && page.next != cursor) s.next + (label to page.next!!) else s.next - label,
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // That source stops here; the line above the feed says why (pull to refresh tries again).
                        setFeed(tab) { it.copy(next = it.next - label, errors = (it.errors + "$label: ${e.friendly}").distinct()) }
                    }
                }
            }.joinAll()
            setFeed(tab) { it.copy(loadingMore = false) }
        }
    }

    // ---------- saved feeds: Home opens on what you saw last, while the fresh posts load ----------

    /** The tab on screen first (its first 30 posts at once, so the first frame has them), then the rest in the background. */
    private fun restoreFeeds() {
        val first = homeTabs.getOrNull(homePage)
        first?.let { tab -> FeedCache.load(tab.key, 30).takeIf { it.isNotEmpty() }?.let { posts -> setFeed(tab) { it.copy(posts = posts) } } }
        viewModelScope.launch(Dispatchers.IO) {
            // After the first screen, so the other tabs' saved posts don't compete with it.
            firstScreenReady()
            allTabs.forEach { tab ->
                val posts = FeedCache.load(tab.key, FeedCache.KEEP.toLong()).takeIf { it.isNotEmpty() } ?: return@forEach
                // Not "loaded": the tab still refreshes when shown; the saved posts stay until the first source answers.
                withContext(Dispatchers.Main) { if (!feed(tab).loaded) setFeed(tab) { it.copy(posts = posts) } }
            }
        }
    }

    private fun saveFeed(key: String, posts: List<Post>) = viewModelScope.launch(Dispatchers.IO) {
        if (key.startsWith("custom-draft:")) return@launch
        // Only posts whose pictures were checked, so the next start can show all of them at once.
        FeedCache.save(key, posts.filter { !it.picturesPending })
    }

    // Here, not in the first init: properties initialise top to bottom, and this needs the ones above.
    init { restoreFeeds() }

    private fun setFeed(tab: HomeTab, f: (FeedState) -> FeedState) {
        val before = feed(tab)
        val next = f(before)
        feeds = feeds + (tab.key to next)
        if (before.loading && !next.loading && next.posts.isNotEmpty()) saveFeed(tab.key, next.posts)
        next.posts.filter { it.picturesPending && pictureQueue.add(tab.key + it.id) }.takeIf { it.isNotEmpty() }?.let { checkPictures(tab, it) }
    }

    fun setPinned(f: FeedSource, on: Boolean) {
        pinned = if (on) pinned.filterNot { it.key == f.key } + f else pinned.filterNot { it.key == f.key }
        save()
    }

    suspend fun availableFeeds(a: Account) = withContext(Dispatchers.IO) { Feeds.available(a) }

    /** Where each account's own profile is, saved (cache database) so You opens on it with nothing to wait for. */
    private val ownRefs = mutableMapOf<String, ProfileRef>()

    suspend fun ownProfile(a: Account): ProfileRef = ownRefs[a.key] ?: withContext(Dispatchers.IO) {
        runCatching { Databases.cache.cacheQueries.cached(a.key, "ownProfile").executeAsOneOrNull()?.let { json.decodeFromString<ProfileRef>(it.json) } }.getOrNull()
            ?: Feeds.ownProfile(a).also { ref -> runCatching { Databases.cache.cacheQueries.putCached(a.key, "ownProfile", json.encodeToString(ref), nowMillis()) } }
    }.also { ownRefs[a.key] = it }

    suspend fun playableUrl(p: Post, m: Media) = withContext(Dispatchers.IO) { Feeds.playableUrl(p, m) }

    fun updateView(v: ViewSpec) {
        views = views.toMutableList().also { it[current] = v }
        save()
    }

    /** Pulls every account's lists ([AccountSync]) into the filter; an account whose server can't be reached keeps its last lists. */
    private suspend fun syncAccountBlocks() {
        val got = withContext(Dispatchers.IO) {
            accounts.map { a -> async { a.key to runCatching { AccountSync.fetch(a) } } }.awaitAll()
        }
        val keep = accounts.mapTo(HashSet()) { it.key }
        val next = filter.fromAccounts.filterKeys { it in keep }.toMutableMap()
        got.forEach { (key, r) -> r.onSuccess { b -> if (b == null) next.remove(key) else next[key] = b } }
        if (next != filter.fromAccounts) updateFilter(filter.copy(fromAccounts = next))
    }

    fun updateFilter(f: FilterSpec) {
        Discover.blockedServers = f.blockedServers()
        Classify.filters = f.hiddenTopics
        // Choosing a different sort is the one time a feed is re-sorted; otherwise new posts only ever go below.
        if (f.sort != filter.sort) feeds = feeds.mapValues { (key, st) -> if (key == ForYouTab.key || key.startsWith("custom")) st else st.copy(posts = inOrder(st.posts, f.sort)) }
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

    fun push(r: Route) = nav.push(r)
    fun pop() = nav.pop()

    fun openProfile(p: Post) {
        learn(p, ForYou.Action.Profile)
        push(Route.ProfileOf(ProfileRef(p.network, p.host, p.authorId, p.via, p.handle), Person(p.network, p.authorId, p.author, p.handle, p.avatar, p.host, via = p.via)))
    }
    fun openProfile(person: Person) = push(Route.ProfileOf(ProfileRef(person.network, person.host, person.id, person.via, person.handle), person))

    // ---------- actions ----------

    fun shown(p: Post) = overrides[p.id] ?: p

    fun toggleLike(p0: Post) = also { if (!shown(p0).liked) learn(p0, ForYou.Action.Like) }.act(p0, { p ->
        if (p.network == Network.Lemmy) lemmyVote(p, if (p.liked) 0 else 1) else p.copy(liked = !p.liked, appreciations = p.appreciations?.plus(if (p.liked) -1 else 1))
    }) { a, p ->
        Social.setLiked(a, p, !p.liked)
    }

    /** Lemmy's downvote; For you takes it as "less like this". */
    fun toggleDownvote(p0: Post) = also { if (!shown(p0).disliked) learn(p0, ForYou.Action.NotInterested) }.act(p0, { p -> lemmyVote(p, if (p.disliked) 0 else -1) }) { a, p ->
        Social.setVote(a, p, if (p.disliked) 0 else -1)
    }

    /** [p] with your Lemmy vote set to up (1), down (-1) or none (0), its counts and score moving to match. */
    private fun lemmyVote(p: Post, vote: Int): Post {
        val was = if (p.liked) 1 else if (p.disliked) -1 else 0
        fun Int?.moved(on: Boolean, before: Boolean) = this?.plus((if (on) 1 else 0) - (if (before) 1 else 0))?.coerceAtLeast(0)
        return p.copy(
            liked = vote == 1, disliked = vote == -1,
            upvotes = p.upvotes.moved(vote == 1, was == 1), downvotes = p.downvotes.moved(vote == -1, was == -1),
            appreciations = p.appreciations?.plus(vote - was),
        )
    }

    /** Reposts go out from an account whose network has them (a Lemmy post is boosted from Mastodon, say). */

    fun toggleRepost(p0: Post) = also { if (!shown(p0).reposted) learn(p0, ForYou.Action.Repost) }.act(p0, pick = { p -> Social.actors(p, accounts).firstOrNull { it.network.client.capabilities(it).reposts } }, optimistic = { p -> p.copy(reposted = !p.reposted, forwards = p.forwards?.plus(if (p.reposted) -1 else 1)) }) { a, p ->
        Social.setReposted(a, p, !p.reposted)
    }

    /** Shows the change at once, sends it, and rolls back with a message if the server says no. */
    private fun act(p0: Post, optimistic: (Post) -> Post, pick: (Post) -> Account? = { Social.accountFor(it, accounts) }, send: suspend (Account, Post) -> Post) {
        val p = shown(p0)
        val a = pick(p) ?: run {
            askAccount(Res.string.add_account_to_do_that, p.sourceName)
            return
        }
        val guess = optimistic(p)
        overrides = overrides + (p.id to guess)
        viewModelScope.launch {
            try {
                val confirmed = withContext(Dispatchers.IO) { send(a, p) }
                overrides = overrides + (p.id to guess.copy(likeRef = confirmed.likeRef, repostRef = confirmed.repostRef, poll = confirmed.poll ?: guess.poll, reactions = confirmed.reactions))
            } catch (e: Exception) {
                overrides = overrides + (p.id to p)
                if (e is HttpError && e.code == 401) needAccount = "${a.handle} is signed out. Sign in again."
                else message = e.friendly
            }
        }
    }

    /** Whether you follow someone (by [personKey]), as last seen this session: the Follow button shows without waiting. */
    val followKnown = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()

    suspend fun follow(person: Person, on: Boolean): Person? {
        val a = accounts.firstOrNull { it.key == person.via } ?: accounts.firstOrNull { it.network == person.network }
        // No account there (or one that can't sign, like a read-only Nostr key), or followed here already: on this device.
        if (a == null || !a.network.client.capabilities(a).canWrite || (!on && followsLocally(person))) {
            setLocalFollow(person, on)
            if (on) say(Res.string.following_on_this_device_2, (person.handle).toString())
            return person.copy(isFollowing = on)
        }
        return try {
            withContext(Dispatchers.IO) { Social.setFollowing(a, person, on) }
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
     * Four seconds at most, waiting included; a check that fails or runs over lets the post show as it is. With
     * sensitive content off there's no time limit: an unchecked picture never shows, the post just lands when it's done.
     */
    suspend fun checkOne(p: Post, priority: Int = 0): Post {
        if (!p.picturesPending) return p
        val r = kotlinx.coroutines.withTimeoutOrNull(if (filter.showSensitive) 4_000 else Long.MAX_VALUE) { runCatching { Classify.tag(listOf(p.copy(picturesPending = false)), images = true, priority) }.getOrNull()?.firstOrNull() }
        return r?.let { p.withPictures(it) } ?: p.copy(picturesPending = false)
    }

    /** [posts] with their pictures checked, all at once (see [checkOne]): four seconds at most for the lot. */
    suspend fun picturesChecked(posts: List<Post>): List<Post> = kotlinx.coroutines.coroutineScope {
        posts.mapIndexed { i, p -> async { checkOne(p, i) } }.awaitAll()
    }

    /**
     * [p]'s thread as it comes from the network, shown at once: only pictures still to be checked are marked (they wait,
     * as in feeds). Language, topics and emotion follow from [labelled].
     */
    suspend fun thread(p: Post) = withContext(Dispatchers.IO) { Social.thread(p, Social.accountFor(p, accounts)) }.let { t ->
        t.updated(withPicturesPending(t.ancestors + t.focus + t.replies.map { it.first }))
    }

    /** [t]'s posts with language, topics and emotion worked out (and pictures still to check marked). */
    suspend fun labelled(t: Thread): List<Post> = quickLabels(t.ancestors + t.focus + t.replies.map { it.first })

    /** Posts with media that haven't been checked yet, marked so they wait for [checkOne] (see [tagged]). */
    private suspend fun withPicturesPending(posts: List<Post>): List<Post> {
        val f = filter
        return withContext(Dispatchers.Default) { posts.map {
            if (understandPosts && understandImages && it.media.isNotEmpty() && !f.trusts(it) && !Classify.picturesKnown(it.id)) it.copy(picturesPending = true) else it
        } }
    }

    /** [t] with its next page of replies added, pictures already checked; unchanged if there are none. */
    suspend fun moreReplies(t: Thread): Thread {
        val cursor = t.next ?: return t
        val (more, next) = withContext(Dispatchers.IO) { runCatching { Social.moreReplies(t.focus, Social.accountFor(t.focus, accounts), cursor) } }
            .getOrElse { if (it is CancellationException) throw it; say(Res.string.couldn_t_load_more_replies, (it.friendly).toString()); return t.copy(next = null) }
        val known = t.replies.mapTo(HashSet()) { it.first.id }
        val fresh = more.filter { it.first.id !in known }
        val checked = picturesChecked(quickLabels(fresh.map { it.first })).associateBy { it.id }
        return t.copy(replies = t.replies + fresh.map { (r, d) -> (checked[r.id] ?: r) to d }, next = next?.takeIf { it != cursor && fresh.isNotEmpty() })
    }

    /** [t]'s posts that had pictures to check, now checked (see [picturesChecked]). */
    suspend fun picturesChecked(t: Thread): List<Post> = picturesChecked((t.ancestors + t.focus + t.replies.map { it.first }).filter { it.picturesPending })

    suspend fun profile(ref: ProfileRef) = withContext(Dispatchers.IO) {
        Social.profile(ref, accounts.firstOrNull { it.key == ref.via } ?: accounts.firstOrNull { it.network == ref.network && it.host == ref.host }
            ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky })
    }.let { it.copy(posts = quickLabels(it.posts)) }

    /** [profile]'s next page of posts, labelled like any feed (see [Social.profilePosts]). */
    suspend fun profileMore(ref: ProfileRef, profile: Profile): Page {
        val cursor = profile.next ?: return Page(emptyList(), null)
        // Mastodon pages by the id the profile resolved to (a relayed post can carry another server's).
        val at = if (ref.network in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica) && !ref.id.startsWith("http")) ref.copy(id = profile.person.id) else ref
        val a = accounts.firstOrNull { it.key == ref.via } ?: accounts.firstOrNull { it.network == ref.network && it.host == ref.host }
            ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }
        return withContext(Dispatchers.IO) { Social.profilePosts(at, a, cursor) }.let { it.copy(posts = quickLabels(it.posts)) }
    }

    /** Just who someone is and whether you follow them: no posts, so it's one quick request (a follow button, an edit form). */
    suspend fun person(ref: ProfileRef) = withContext(Dispatchers.IO) {
        Social.profile(ref, accounts.firstOrNull { it.key == ref.via } ?: accounts.firstOrNull { it.network == ref.network && it.host == ref.host }
            ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }, withPosts = false).person
    }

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

        private fun add(scope: kotlinx.coroutines.CoroutineScope, parts: List<SearchResults>) {
            val knownPosts = cur.posts.mapTo(HashSet()) { it.id }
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
            posts.filter { it.picturesPending }.forEachIndexed { i, p -> scope.launch { val c = checkOne(p, i); cur = cur.copy(posts = cur.posts.map { if (it.id == c.id) c else it }); pictures.ask(scope) } }
        }

        /** Checked pictures land together a few times a second, not one list rebuild each. */
        private val pictures = Coalesced { show(cur) }

        suspend fun start() = kotlinx.coroutines.coroutineScope {
            val early = mutableListOf<SearchResults>()
            var gathering = true
            val window = launch { kotlinx.coroutines.delay(1_000); gathering = false; if (early.isNotEmpty()) { add(this@coroutineScope, early.toList()); early.clear() } }
            Social.search(q, accounts, only) { part ->
                val ready = part.copy(posts = quickLabels(part.posts))
                withContext(Dispatchers.Main) { if (gathering) early += ready else add(this@coroutineScope, listOf(ready)) }
            }
            if (gathering) { window.cancel(); gathering = false; add(this, early.toList()); early.clear() }
        }

        /** The next page from every network that has one, each landing below as it answers. */
        suspend fun more() = kotlinx.coroutines.coroutineScope {
            cur.next.map { (n, cursor) ->
                launch(Dispatchers.IO) {
                    val page = runCatching { Social.searchPosts(n, accounts.firstOrNull { it.network == n }, q, cursor) }
                        .onFailure { if (it !is CancellationException) withContext(Dispatchers.Main) { say(Res.string.couldn_t_load_more_from, (n.label).toString(), (it.friendly).toString()) } }.getOrNull()
                    val ready = page?.let { quickLabels(it.posts) }.orEmpty()
                    withContext(Dispatchers.Main) {
                        val next = page?.next?.takeIf { it != cursor }
                        cur = cur.copy(next = if (next == null) cur.next - n else cur.next + (n to next))
                        add(this@coroutineScope, listOf(SearchResults(ready, emptyList(), emptyList())))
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
        if (force || fediverseTrends.isEmpty()) viewModelScope.launch {
            val across = org.jetbrains.compose.resources.getString(Res.string.across_the_fediverse)
            fediverseTrends = withContext(Dispatchers.IO) { runCatching { FediBuzz.trendingTags(Lang.device).take(12) }.getOrDefault(emptyList()) }
                .map { Topic("#$it", across, null) }
        }
        publicNetworks.forEach { n ->
            if (!force && discover[n] != null) return@forEach
            discover = discover + (n to null)
            discoverMore = discoverMore - n
            discoverNext.remove(n)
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
                        people = grow(shownPage.people, pg.people, 20) { "${it.network}:${it.id}" },
                        showcases = grow(shownPage.showcases, pg.showcases, 20) { "${it.network}:${it.kind}:${it.param}" },
                        links = grow(shownPage.links, pg.links, 12) { it.url },
                        posts = order.mapNotNull { done[it] },
                        next = pg.next,
                    )
                    discover = discover + (n to Result.success(shownPage))
                }
                // Checked pictures land together a few times a second, not one page rebuild each.
                var showing: kotlinx.coroutines.Job? = null
                fun showSoon() {
                    if (showing?.isActive == true) return
                    showing = viewModelScope.launch { kotlinx.coroutines.delay(CHECKED_EVERY_MS); show() }
                }
                fun arrived(pg: DiscoverPage) {
                    prefetchImages(pg.posts.take(100))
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
                                    showSoon()
                                }
                            }
                        }
                    }
                }
                try {
                    arrived(withContext(Dispatchers.IO) { Discover.page(n, a) { pg -> withContext(Dispatchers.Main) { arrived(pg) } } })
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
    private val discoverNext = mutableMapOf<Network, String?>()
    var discoverLoading by mutableStateOf(setOf<Network>())
        private set

    /** Next page of Popular posts for [n], or for every network when null (the All tab). */
    fun loadMoreDiscover(n: Network?) {
        (if (n == null) publicNetworks else listOf(n)).forEach { net ->
            val page = discover[net]?.getOrNull() ?: return@forEach
            if (net in discoverLoading) return@forEach
            val cursor = if (discoverNext.containsKey(net)) discoverNext[net] else page.next
            cursor ?: return@forEach
            discoverLoading = discoverLoading + net
            viewModelScope.launch {
                try {
                    val p = withContext(Dispatchers.IO) { Sources.public(net, accounts.firstOrNull { it.network == net }, cursor) }.taggedFully()
                    val known = (page.posts + discoverMore[net].orEmpty()).map { it.id }.toSet()
                    val fresh = p.posts.filterNot { it.id in known }
                    discoverMore = discoverMore + (net to discoverMore[net].orEmpty() + fresh)
                    discoverNext[net] = p.next?.takeIf { it != cursor && p.posts.isNotEmpty() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    discoverNext[net] = null
                    say(Res.string.couldn_t_load_more_from, (net.label).toString(), (e.friendly).toString())
                } finally {
                    discoverLoading = discoverLoading - net
                }
            }
        }
    }

    suspend fun showcasePosts(s: Showcase, cursor: String?) =
        withContext(Dispatchers.IO) { Discover.posts(s, accounts.firstOrNull { it.network == s.network && it.host == s.host } ?: accounts.firstOrNull { it.network == s.network }, cursor) }

    /** Pins a showcase as a Home tab, using your account on that network. Groups need no account. */
    suspend fun pin(s: Showcase): Boolean {
        if (s.kind == "group" || (s.network == Network.Lemmy && s.kind == "community" && accounts.none { it.network == Network.Lemmy })) {
            setPinned(Groups.source(s), true)
            say(Res.string.pinned_to_home, s.title)
            return true
        }
        val a = accounts.firstOrNull { it.network == s.network && it.host == s.host } ?: accounts.firstOrNull { it.network == s.network }
            ?: run { askAccount(Res.string.add_account_to_pin, s.network.label); return false }
        val src = try {
            withContext(Dispatchers.IO) { Discover.pinnable(s, a) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            say(Res.string.couldn_t_pin_this, (e.friendly).toString())
            return false
        } ?: run { say(Res.string.couldn_t_find_this_on, (a.host).toString()); return false }
        setPinned(src, true)
        say(Res.string.pinned_to_home, s.title)
        return true
    }

    fun isPinned(s: Showcase) = pinned.any { it.network == s.network && it.title == s.title }


    // ---------- inbox ----------

    var notices by mutableStateOf<List<Notice>>(emptyList())
        private set
    var inboxErrors by mutableStateOf<List<String>>(emptyList())
        private set
    var inboxLoading by mutableStateOf(false)
        private set
    var inboxKinds by mutableStateOf(NoticeKind.entries.toSet())

    /** When you last looked at Inbox (epoch ms); newer notifications show a dot on the tab. */
    private var inboxSeenAt by mutableStateOf(settings.getLong("inboxSeenAt", -1L))

    /** Notifications you'd see in Inbox (after its filters, blocks and mutes) that came after you last looked. */
    val inboxUnread: Boolean get() = inboxSeenAt >= 0 && notices.any { it.at.toEpochMilliseconds() > inboxSeenAt && it.kind in inboxKinds && !filter.hidesNotice(it) }

    /** Called on entering Inbox and when its list is at the top. */
    fun markInboxSeen() {
        val newest = notices.maxOfOrNull { it.at.toEpochMilliseconds() } ?: return
        if (newest <= inboxSeenAt) return
        inboxSeenAt = newest
        settings.edit { putLong("inboxSeenAt", newest) }
    }

    /** Set when the notification permission should be asked now (see [askedForNotifications]). */
    var askNotifications by mutableStateOf(false)
        private set

    fun askedForNotifications() {
        askNotifications = false
        markNotificationsAsked()
    }

    fun refreshInbox() {
        if (inboxLoading) return
        viewModelScope.launch {
            inboxLoading = true
            inboxErrors = emptyList()
            inboxEnded.clear()
            // What answers within the first second is merged together; later answers merge as they come.
            val early = mutableListOf<Notice>()
            var gathering = true
            val window = launch { kotlinx.coroutines.delay(1_000); gathering = false; mergeNotices(early.toList()); early.clear() }
            accounts.map { a ->
                launch {
                    try {
                        val found = withContext(Dispatchers.IO) { Social.notifications(a) }
                        withContext(Dispatchers.IO) { NoticeCache.save(a.key, found) }
                        if (gathering) early += found else mergeNotices(found)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        inboxErrors = inboxErrors + "${networkName(a.network, a.host)}: ${e.friendly}"
                    }
                }
            }.joinAll()
            window.cancel()
            gathering = false
            mergeNotices(early.toList())
            inboxLoading = false
        }
    }

    /**
     * Adds [found] without moving what's on screen: anything newer than the top goes above it (the list keeps your
     * place), the rest below, each part newest first. Notifications already shown stay where they are.
     */
    private fun mergeNotices(found: List<Notice>) {
        val known = notices.mapTo(HashSet()) { it.id }
        val fresh = found.distinctBy { it.id }.filter { it.id !in known }.sortedByDescending { it.at }
        if (fresh.isEmpty()) return
        val top = notices.firstOrNull()?.at
        val (newer, older) = if (top == null) fresh to emptyList() else fresh.partition { it.at > top }
        notices = newer + notices + older
        prefetchNotices(fresh)
        // Nobody gets a dot for notifications from before this version: the first seen time is the newest one now.
        if (inboxSeenAt < 0) markInboxSeen()
        // Signed in but never asked: the first new notification is the moment to offer phone notifications.
        if (newer.isNotEmpty() && top != null && !notificationsAsked && !notificationsOn && !onboarding) askNotifications = true
    }

    /** Accounts with no older notifications left to load. */
    private val inboxEnded = mutableSetOf<String>()
    var inboxLoadingMore by mutableStateOf(false)
        private set

    /** The next older page of notifications from every account, appended (newest first overall). */
    fun loadMoreInbox() {
        if (inboxLoading || inboxLoadingMore) return
        val todo = accounts.filter { it.key !in inboxEnded }
        if (todo.isEmpty()) return
        inboxLoadingMore = true
        viewModelScope.launch {
            todo.map { a ->
                launch {
                    val oldest = notices.filter { it.id.startsWith(a.key + ":") }.minByOrNull { it.at } ?: return@launch run { inboxEnded += a.key }
                    val more = runCatching { withContext(Dispatchers.IO) { Social.notifications(a, oldest) } }.getOrDefault(emptyList())
                        .filter { n -> notices.none { it.id == n.id } }
                    if (more.isEmpty()) inboxEnded += a.key else mergeNotices(more)
                }
            }.joinAll()
            inboxLoadingMore = false
        }
    }

    // ---------- compose ----------

    /** Publishes to each account in turn; returns the accounts that failed, with the reason. */
    suspend fun defaultAudience(a: Account) = withContext(Dispatchers.IO) { runCatching { PrivateNet.defaultAudience(a) }.getOrNull() }

    /** Posts [d] to each account, then each of [more] as a reply to the part before it: a thread. */
    suspend fun publish(d: Draft, to: List<Account>, more: List<String> = emptyList()): Map<String, String> {
        val failed = mutableMapOf<String, String>()
        for (a in to) {
            try {
                withContext(Dispatchers.IO) {
                    var last = Social.publish(a, d)
                    more.forEachIndexed { i, text ->
                        val parent = last ?: error("Posted part ${i + 1}, but couldn't continue the thread.")
                        last = Social.publish(a, Draft(text, cw = d.cw, replyTo = parent, lang = d.lang))
                    }
                }
            } catch (e: Exception) {
                failed[a.key] = e.friendly
            }
        }
        if (failed.size < to.size) {
            // Following, plus any tab fed by an account you posted to (a private network's own tab), so the post shows.
            refresh(FollowingTab)
            val keys = to.map { it.key }.toSet()
            allTabs.filter { it.source?.account in keys }.forEach(::refresh)
        }
        return failed
    }

    // ---------- for you ----------

    /** Posts shown in For you since the last refresh; the ones you scrolled past teach the model a little. */
    private val seenInForYou = mutableSetOf<String>()
    private val engaged = mutableSetOf<String>()

    fun seen(p: Post) {
        seenInForYou += p.id
        markSeen(p)
    }

    /** Every post you've scrolled past on any Home tab (kept in the user database; the newest 5,000 here); For you leaves them out. */
    private val seenIds = SafeLru<String, Unit>(5_000)
    private val seenWrites = Batched<String> { ids ->
        val q = Databases.user.userQueries
        val now = nowMillis()
        q.transaction { ids.forEach { q.markSeen(it, now) } }
    }

    fun markSeen(p: Post) {
        if (p.id in seenIds) return
        seenIds[p.id] = Unit
        seenWrites.add(p.id)
    }

    private fun learn(p: Post, a: ForYou.Action) {
        if (a.positive) engaged += p.id
        viewModelScope.launch(Dispatchers.Default) { forYou.learn(p, a, p.id in forYouInNetwork) }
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
        viewModelScope.launch(Dispatchers.Default) {
            skipped.filter { it.id !in dwelt }.take(60).forEach { forYou.learn(it, ForYou.Action.Skip, it.id in forYouInNetwork) }
            forYou.shown(shown)
            forYou.save()
        }
    }

    /**
     * "Not interested": a strong negative signal. The post leaves every feed at once, and posts in For you that mean
     * much the same, further down where you haven't been yet, go too, so it shows right away.
     */
    fun showLess(p: Post) {
        feeds = feeds.mapValues { (_, f) -> f.copy(posts = f.posts.filterNot { x -> x.id == p.id }) }
        say(Res.string.got_it_you_ll_see_fewer_posts_like_this)
        viewModelScope.launch {
            // The model learns first, then everything in For you you haven't reached yet is re-ranked with it (posts
            // that mean much the same dropped), so the change shows now, not at the next refresh. What you've
            // already seen keeps its place.
            withContext(Dispatchers.Default) { forYou.learn(p, ForYou.Action.NotInterested, p.id in forYouInNetwork) }
            val version = feed(ForYouTab).version
            val posts = feed(ForYouTab).posts
            fun seen(x: Post) = x.id in seenInForYou || x.id in shownForYou || x.id in seenIds
            val ahead = posts.filterNot(::seen)
            if (ahead.isEmpty()) return@launch
            val reranked = withContext(Dispatchers.Default) {
                val alike = forYou.alike(p, ahead)
                forYou.rank(ahead.filterNot { it.id in alike }, inNetwork = forYouInNetwork)
            }
            setFeed(ForYouTab) { st -> if (st.version != version) st else st.copy(posts = st.posts.filter(::seen) + reranked) }
        }
    }

    /** "Don't recommend": the author's posts sink in For you, without blocking or hiding them anywhere else. */
    fun dontRecommend(p: Post) {
        tuneForYou { recommendLess(p, true) }
        setFeed(ForYouTab) { it.copy(posts = it.posts.filterNot { x -> personKey(x.network, x.handle) == personKey(p.network, p.handle) }) }
        say(Res.string.ui_for_you_won_t_recommend_undo_in_settings, (p.handle).toString())
    }

    fun resetForYou() = viewModelScope.launch {
        forYou.reset()
        forYouSummary = forYou.summary()
        say(Res.string.ui_for_you_starts_fresh)
        refresh(ForYouTab)
    }

    /** What For you is based on, for its settings screen. */
    var forYouSummary by mutableStateOf(forYou.summary())
        private set

    /** Changes the model, then refreshes the summary (and For you, so the change shows). */
    fun tuneForYou(change: suspend ForYou.() -> Unit) = viewModelScope.launch(Dispatchers.Default) {
        forYou.change()
        val s = forYou.summary()
        withContext(Dispatchers.Main) { forYouSummary = s }
    }

    suspend fun searchBlueskyFeeds(a: Account, q: String) = withContext(Dispatchers.IO) { BlueskyClient.searchFeeds(a, q) }

    // ---------- links ----------

    /** Opens Hiroba's own screen for [url] (a tag, a profile, a post); false means the browser should have it. */
    fun openInApp(url: String): Boolean {
        Web.youtubeId(url)?.let { push(Route.YouTube(it)); return true }
        val target = Links.parse(url) ?: return false
        when (target) {
            is Links.Target.Tag -> push(Route.Tag(target.tag))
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
        val open = route in nav.entries
        if (next == null) return if (open) listOfNotNull(org.jetbrains.compose.resources.getString(Res.string.couldnt_open_here), why).joinToString(" ") else null
        nav.replace(route, next)
        return null
    }

    /** Posts behind post links, fetched once each so links can show as embedded posts. */
    var linked by mutableStateOf(mapOf<String, Post?>())
        private set

    suspend fun linkedPost(url: String): Post? {
        if (linked.containsKey(url)) return linked[url]
        // Prefetch and the card on screen ask at the same moment: one fetch between them.
        val p = linkAsked.run(url) { runCatching { Links.post(url) }.getOrNull()?.let { withContext(Dispatchers.Default) { Lang.tag(listOf(it)).first() } } }
        if (!linked.containsKey(url)) linked = linked + (url to p)
        return p
    }

    private val linkAsked = InFlight<String, Post?>()
    private val previewAsked = InFlight<String, LinkCard?>()
    private val youtubeAsked = InFlight<String, Web.YoutubeInfo?>()

    /** Link previews, fetched once per URL (null when the page had nothing to show). */
    var previews by mutableStateOf(mapOf<String, LinkCard?>())
        private set

    suspend fun preview(url: String): LinkCard? {
        if (previews.containsKey(url)) return previews[url]
        val c = previewAsked.run(url) { runCatching { Web.preview(url) }.getOrNull() }
        if (!previews.containsKey(url)) previews = previews + (url to c)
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
        val i = youtubeAsked.run(id) { runCatching { Web.youtubeInfo(id) }.getOrNull() }
        if (!youtube.containsKey(id)) youtube = youtube + (id to i)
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
        /** Checked pictures land together a few times a second, not one list rebuild each. */
        private val pictures = Coalesced { show(list) }
        /** Each source's cursor for its next page; a source with no more pages drops out. */
        private val next = SafeMap<String, String>()
        val hasMore get() = next.isNotEmpty()

        private fun add(scope: kotlinx.coroutines.CoroutineScope, batch: List<Post>) {
            val known = list.mapTo(HashSet()) { it.url ?: it.id }
            val fresh = batch.distinctBy { it.url ?: it.id }.filter { (it.url ?: it.id) !in known }.sortedByDescending { it.createdAt }
            if (fresh.isEmpty()) return
            list = list + fresh
            show(list)
            // Pictures are checked post by post, each landing as soon as it's done.
            fresh.filter { it.picturesPending }.forEachIndexed { i, p -> scope.launch { val c = checkOne(p, i); list = list.map { if (it.id == c.id) c else it }; pictures.ask(scope) } }
        }

        /** The first page from every source. Returns the errors. */
        suspend fun start(): List<String> = kotlinx.coroutines.coroutineScope {
            val early = mutableListOf<Post>()
            var gathering = true
            val window = launch { kotlinx.coroutines.delay(1_000); gathering = false; if (early.isNotEmpty()) { add(this@coroutineScope, early.toList()); early.clear() } }
            val errors = Links.tag(tag, accounts, only, allServers = true) { key, page ->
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
                    val page = runCatching { Links.tagPage(key, tag, accounts, cursor) }.getOrNull()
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
    suspend fun <T> io(block: suspend () -> T): T? = try {
        withContext(Dispatchers.IO) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e is HttpError && e.code == 401) askAccount(Res.string.signed_out_sign_in_again)
        else message = e.friendly
        null
    }

    suspend fun report(x: Target, reason: ReportReason, comment: String, forward: Boolean): Boolean {
        val a = x.post?.let { Social.accountFor(it, accounts) } ?: accountOn(x.network, x.host)
            ?: run { askAccount(Res.string.add_account_to_report, x.network.label); return false }
        return io { Moderation.report(a, x, reason, comment, forward) }?.let { say(Res.string.reported_thanks_for_keeping_it_safe); true } ?: false
    }

    /**
     * Hides [x] everywhere at once, then blocks (or mutes) them on every signed-in account that can reach them:
     * any fediverse account for fediverse people, your own network's accounts otherwise.
     */
    fun block(x: Target, mute: Boolean) {
        updateFilter(filter.copy(hiddenPeople = filter.hiddenPeople + personKey(x.network, x.handle, x.host)))
        x.post?.let { learn(it, ForYou.Action.NotInterested) }
        val targets = accounts.filter { canModerate(it, x) }
        if (targets.isEmpty()) return run { say(if (mute) Res.string.muted_x_on_device else Res.string.blocked_x_on_device, x.handle) }
        viewModelScope.launch {
            val ok = targets.count { a -> io { if (mute) Moderation.mute(a, x, true) else Moderation.block(a, x, true) } != null }
            say(when {
                ok == 1 -> if (mute) Res.string.muted_x_here_and_on_one else Res.string.blocked_x_here_and_on_one
                ok > 1 -> if (mute) Res.string.muted_x_here_and_on_many else Res.string.blocked_x_here_and_on_many
                else -> if (mute) Res.string.muted_x_on_device else Res.string.blocked_x_on_device
            }, x.handle, ok.toString())
            if (ok > 0) syncAccountBlocks()
        }
    }

    /** Whether [a] can block or mute [x] on its server. */
    private fun canModerate(a: Account, x: Target) = when {
        a.network == Network.Private || x.network == Network.Private -> a.network == x.network && a.host == x.host
        // Mastodon-family, Misskey and Lemmy servers fetch and block anyone on the fediverse.
        x.network in fediverseNetworks -> a.network.client.moderation?.blocksAnywhere == true ||
            (a.network == x.network && a.host == x.host && a.network.client.moderation != null)
        else -> a.network == x.network
    }

    /** Mutes [w] in every feed here, and on each signed-in account whose network keeps muted words. */
    fun muteWord(w: String) {
        if (w.isBlank() || w in filter.muted) return
        updateFilter(filter.copy(muted = filter.muted + w))
        val targets = accounts.filter { Moderation.canMuteWords(it.network) && it.network.client.capabilities(it).canWrite }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val ok = targets.count { a -> io { Moderation.muteWord(a, w, true) } != null }
            say(when { ok == 1 -> Res.string.muted_word_here_and_on_one; ok > 1 -> Res.string.muted_word_here_and_on_many; else -> Res.string.muted_word_on_device }, w, ok.toString())
            if (ok > 0) syncAccountBlocks()
        }
    }

    /** Unmutes [w] here and on the accounts that had it. */
    fun unmuteWord(w: String) {
        updateFilter(filter.copy(muted = filter.muted - w))
        val targets = accounts.filter { Moderation.canMuteWords(it.network) && it.network.client.capabilities(it).canWrite }
        viewModelScope.launch {
            targets.forEach { a -> io { Moderation.muteWord(a, w, false) } }
            syncAccountBlocks()
        }
    }

    fun unhide(key: String) = updateFilter(filter.copy(hiddenPeople = filter.hiddenPeople - key))

    /** Hides a whole server everywhere, and blocks it on each of your accounts that can. */
    fun blockServer(domain: String) {
        val d = cleanHost(domain)
        if (d.isBlank()) return
        updateFilter(filter.copy(blockedDomains = filter.blockedDomains + d))
        val targets = accounts.filter { Moderation.canBlockServer(it.network) && it.host != d }
        viewModelScope.launch {
            val ok = targets.count { a -> io { Moderation.blockServer(a, d, true) } != null }
            say(when { ok == 1 -> Res.string.blocked_x_here_and_on_one; ok > 1 -> Res.string.blocked_x_here_and_on_many; else -> Res.string.blocked_x_on_device }, d, ok.toString())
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
        if (lemmy.isEmpty()) return run { say(Res.string.blocked_on_this_device, (key).toString()) }
        viewModelScope.launch {
            val ok = lemmy.count { a -> io { Moderation.blockCommunity(a, key, true) } != null }
            say(if (ok > 0) Res.string.blocked_x_here_and_on_lemmy else Res.string.blocked_x_on_device, key)
            syncAccountBlocks()
        }
    }

    fun unblockCommunityLocally(key: String) = updateFilter(filter.copy(blockedCommunities = filter.blockedCommunities - key))

    suspend fun blocks(a: Account) = withContext(Dispatchers.IO) { Moderation.blocks(a) }

    /** Undoes a block on a server; the app stops hiding it as soon as the server agrees. */
    suspend fun undo(e: BlockEntry) = (io { e.undo() } != null).also { if (it) syncAccountBlocks() }

    // ---------- languages ----------

    var translations by mutableStateOf(mapOf<String, Result<String>?>())
        private set

    /** Languages detected on the device for posts that didn't come through a Home feed (threads, profiles, search, Discover). */
    var detectedLangs by mutableStateOf(mapOf<String, String?>())
        private set

    fun langOf(p: Post) = detectedLangs[p.id] ?: p.lang

    /** Posts whose language has been checked from the text; auto-translate waits for that. */
    private val checkedLangs = mutableSetOf<String>()

    /** Checks [p]'s language from its text once, the first time it's shown (networks often report the wrong one). */
    /** Posts whose language check has started: a plain set, so starting one doesn't redraw every post on screen. */
    private val langAsked = HashSet<String>()

    fun ensureLang(p: Post) {
        if (detectedLangs.containsKey(p.id) || !langAsked.add(p.id)) return
        viewModelScope.launch(Dispatchers.Default) {
            val code = runCatching { Lang.detect(listOfNotNull(p.title, p.text).joinToString("\n")) }.getOrNull()
            withContext(Dispatchers.Main) {
                detectedLangs = detectedLangs + (p.id to code)
                checkedLangs += p.id
                autoTranslate(p)
            }
        }
    }

    fun translate(p: Post, quiet: Boolean = false) {
        originals -= p.id
        translations = translations + (p.id to null)
        viewModelScope.launch {
            val from = langOf(p) ?: runCatching { Lang.detect(listOfNotNull(p.title, p.text).joinToString("\n")) }.getOrNull()
            if (from == null) {
                translations = translations - p.id
                if (!quiet) say(Res.string.couldn_t_tell_which_language_this_is_in)
                return@launch
            }
            val source = listOfNotNull(p.title, p.text).joinToString("\n\n")
            val r = runCatching { Lang.translate(source, from) }
            // Nothing changed: it was already in the target language, so show it as written.
            if (r.getOrNull()?.trim()?.equals(source.trim(), ignoreCase = true) == true) {
                originals += p.id
                translations = translations - p.id
                detectedLangs = detectedLangs + (p.id to Lang.target)
                return@launch
            }
            // A failed automatic translation just shows the original.
            translations = if (quiet && r.isFailure) translations - p.id else translations + (p.id to r)
            if (!quiet) r.exceptionOrNull()?.let { say(Res.string.couldn_t_translate, (it.friendly).toString()) }
        }
    }

    /** Whether auto-translate would translate [p]. */
    private fun wantsTranslation(p: Post): Boolean {
        val lang = langOf(p)
        return autoTranslate && p.id !in originals && Lang.canTranslate(lang) && lang?.substringBefore('-') !in noAutoTranslate &&
            Lang.hasWords(listOfNotNull(p.title, p.text).joinToString(" "))
    }

    /**
     * Translates the [posts] auto-translate wants, before they're shown, all at once and from the disk cache when it can
     * (two seconds at most). What isn't done by then (its language model still downloading) shows as written and isn't
     * swapped later; the model keeps downloading, so the next posts in that language are translated.
     */
    private suspend fun pretranslate(posts: List<Post>) {
        // Off the main thread: language checks run a large pattern over each post.
        val todo = withContext(Dispatchers.Default) { posts.filter { wantsTranslation(it) && translations[it.id]?.isSuccess != true } }
        if (todo.isEmpty()) return
        // Every language seen gets its model downloading now, not after the wait below runs out.
        todo.mapNotNull { langOf(it) }.distinct().forEach(Lang::prepare)
        val done = SafeMap<String, Translated>()
        // All at once, as before, but started language by language: the translator takes them in that order (its lock is
        // first come, first served), so each model loads once instead of languages pushing each other's models out. A
        // language whose model is still downloading waits on its own and holds up no other.
        kotlinx.coroutines.withTimeoutOrNull(2_000) {
            todo.groupBy { langOf(it) }.values.flatten().map { p -> async { translateNow(p)?.let { done[p.id] = it } } }.awaitAll()
        }
        // One state change for the whole page: each one redraws every post on screen.
        withContext(Dispatchers.Main) {
            val texts = todo.mapNotNull { p -> done[p.id]?.text?.let { p.id to Result.success(it) } }
            val same = todo.filter { p -> done[p.id]?.let { it.text == null } == true }
            if (texts.isNotEmpty()) translations = translations + texts
            if (same.isNotEmpty()) detectedLangs = detectedLangs + same.map { it.id to Lang.target }
            todo.filter { translations[it.id]?.isSuccess != true }.forEach { p -> originals += p.id; langOf(p)?.let(Lang::prepare) }
        }
    }

    /**
     * [p] translated: the text, or null when it was already in the target language; nothing (no entry) when it
     * couldn't be translated yet. Changes no screen state: [pretranslate] applies a whole page at once.
     */
    private class Translated(val text: String?)

    private suspend fun translateNow(p: Post): Translated? {
        val key = "${p.id}|${Lang.target}"
        (savedTranslations[key] ?: withContext(Dispatchers.IO) { runCatching { Databases.user.userQueries.translation(p.id, Lang.target).executeAsOneOrNull() }.getOrNull() })
            ?.let { savedTranslations[key] = it; return Translated(it) }
        val from = langOf(p) ?: return null
        val source = listOfNotNull(p.title, p.text).joinToString("\n\n")
        val text = runCatching { Lang.translate(source, from) }.getOrNull() ?: return null
        // Nothing changed: it was already in the target language, so it shows as written.
        if (text.trim().equals(source.trim(), ignoreCase = true)) return Translated(null)
        savedTranslations[key] = text
        val lang = Lang.target
        viewModelScope.launch(Dispatchers.IO) { runCatching { Databases.user.userQueries.putTranslation(p.id, lang, text, nowMillis()) } }
        return Translated(text)
    }


    /** Recent translations by "post id|language", for instant reads; all of them are in the user database. */
    private val savedTranslations = SafeLru<String, String>(2_000)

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

    var autoplay by mutableStateOf(runCatching { AutoplayMode.valueOf(settings.getString("autoplay", null)!!) }.getOrDefault(AutoplayMode.Always))
        private set

    fun changeAutoplay(m: AutoplayMode) {
        autoplay = m
        settings.edit { putString("autoplay", m.name) }
    }

    /** Every AI model you've added, each with its own provider, key and model; any number, stored encrypted. */
    var aiModels by mutableStateOf(loadAi())
        private set

    /** The model that writes alt text (photo descriptions), by [AiConfig.id]. */
    var altTextModel by mutableStateOf(settings.getString("altTextModel", null))
        private set

    /** Whether the phone's own model describes pictures; read once at launch and kept. */
    var onDeviceAi by mutableStateOf(false)
        private set

    /** The phone's own model (first, where it has one), then yours. */
    private val allAi get() = (if (onDeviceAi) listOf(Ai.onDevice) else emptyList()) + aiModels

    /** The alt-text model you chose, or the first ready one in the providers' order (on the device first). */
    val ai: AiConfig get() = allAi.firstOrNull { it.id == altTextModel && it.ready } ?: readyAi.firstOrNull() ?: AiConfig()

    val readyAi get() = allAi.filter { it.ready }.sortedBy { it.provider.ordinal }

    private fun loadAi(): List<AiConfig> {
        store.secret("aiList")?.let { s -> runCatching { return json.decodeFromString<List<AiConfig>>(s) } }
        // Earlier builds kept one per provider, and before that a single one.
        store.secret("aiAll")?.let { s -> runCatching { return json.decodeFromString<Map<AiProvider, AiConfig>>(s).values.toList() } }
        return store.secret("ai")?.let { runCatching { json.decodeFromString<AiConfig>(it) }.getOrNull() }
            ?.takeIf { it.apiKey.isNotBlank() }?.let { listOf(it) }.orEmpty()
    }

    private fun storeAi() {
        store.setSecret("aiList", json.encodeToString(aiModels))
        store.setSecret("aiAll", null)
        store.setSecret("ai", null)
        settings.edit { remove("aiDefault") }
    }

    /** Adds [c], or replaces the saved model with the same id. */
    fun saveAi(c: AiConfig) {
        aiModels = if (aiModels.any { it.id == c.id }) aiModels.map { if (it.id == c.id) c else it } else aiModels + c
        storeAi()
    }

    fun deleteAi(id: String) {
        aiModels = aiModels.filterNot { it.id == id }
        storeAi()
    }

    fun chooseAltTextModel(id: String) {
        altTextModel = id
        settings.edit { putString("altTextModel", id) }
    }

    suspend fun listAiModels(c: AiConfig) = withContext(Dispatchers.IO) { Ai.models(c) }

    /** Writes a description for a photo with [with] (or the default provider); null (with a message) if it fails. */
    suspend fun describeImage(jpeg: ByteArray, with: AiConfig = ai): String? = io { Ai.altText(with, jpeg, Lang.device) }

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

    var autoTranslate by mutableStateOf(settings.getBoolean("autoTranslate", true)) // on by default; every language shown, translated into yours
        private set

    fun changeAutoTranslate(on: Boolean) {
        autoTranslate = on
        settings.edit { putBoolean("autoTranslate", on) }
    }

    /** Called as a post is shown: translates it when auto-translate is on and it's in another language. */
    fun autoTranslate(p: Post) {
        val lang = langOf(p)
        if (p.id !in checkedLangs) return
        if (autoTranslate && p.id !in originals && !translations.containsKey(p.id) && Lang.canTranslate(lang) &&
            lang?.substringBefore('-') !in noAutoTranslate && Lang.hasWords(listOfNotNull(p.title, p.text).joinToString(" "))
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
            io { PostActions.delete(a, p) } ?: return@launch
            feeds = feeds.mapValues { (_, f) -> f.copy(posts = f.posts.filterNot { it.id == p.id }) }
            say(Res.string.deleted)
            nav.popIf(Route.ThreadOf(p))
        }
    }

    /** Where you got to in each video (by URL), with its length, kept between launches (newest 300). */
    var videoProgress by mutableStateOf(emptyMap<String, List<Long>>())
        private set

    fun videoPosition(url: String): Long = videoProgress[url]?.getOrNull(0) ?: 0L

    fun saveVideoPosition(url: String, position: Long, duration: Long) {
        if (duration <= 0) return
        // Watched to the end: start over next time.
        val pos = if (position >= duration * 0.95) 0L else position
        videoProgress = (videoProgress - url + (url to listOf(pos, duration))).entries.toList().takeLast(300).associate { it.toPair() }
        viewModelScope.launch(Dispatchers.IO) { runCatching { Databases.user.userQueries.putProgress(url, json.encodeToString(listOf(pos, duration)), nowMillis()) } }
    }

    /** One mute switch for every video; starts muted. */
    var videoMuted by mutableStateOf(settings.getBoolean("videoMuted", true))
        private set

    fun toggleVideoMuted() {
        videoMuted = !videoMuted
        settings.edit { putBoolean("videoMuted", videoMuted) }
    }

    // ---------- understanding posts (on the device) ----------

    /** Topics and emotion from the text; [understandImages] also looks at pictures (contents and nudity). */
    var understandPosts by mutableStateOf(settings.getBoolean("understandPosts", true))
        private set
    var understandImages by mutableStateOf(settings.getBoolean("understandImages", true))
        private set

    /** Topic and emotion chips above every post's comments. */
    var commentFilters by mutableStateOf(settings.getBoolean("commentFilters", true))
        private set

    /** Crowd control for replies to your own posts. */
    var commentRules by mutableStateOf(settings.getString("commentRules", null)?.let { runCatching { json.decodeFromString<CommentRules>(it) }.getOrNull() } ?: CommentRules())
        private set

    fun changeUnderstanding(posts: Boolean = understandPosts, images: Boolean = understandImages, comments: Boolean = commentFilters) {
        understandPosts = posts; understandImages = images; commentFilters = comments
        settings.edit { putBoolean("understandPosts", posts); putBoolean("understandImages", images); putBoolean("commentFilters", comments) }
    }

    fun updateCommentRules(r: CommentRules) {
        commentRules = r
        settings.edit(commit = true) { putString("commentRules", json.encodeToString(r)) }
        host.scheduleGuard()
    }

    // Private networks can add features after you sign in; re-read each one's description at startup.
    init {
        viewModelScope.launch(Dispatchers.IO) {
            accounts.filter { it.network == Network.Private }.forEach { a ->
                runCatching { PrivateNet.discover(a.host).second }.getOrNull()?.let { m ->
                    withContext(Dispatchers.Main) { replaceAccount(a.copy(extra = json.encodeToString(NetManifest.serializer(), m))) }
                }
            }
        }
    }

    // While the app is open, comment rules are checked every 2 minutes; in the background every 15 ([GuardWorker]).
    init {
        host.scheduleGuard()
        viewModelScope.launch {
            kotlinx.coroutines.delay(5_000) // let the app finish starting first
            while (true) {
                if (commentRules.on && commentRules.action == RuleAction.Remove) runCatching { CommentGuard.run(accounts) }
                kotlinx.coroutines.delay(120_000)
            }
        }
    }

    /** Labels posts on the device; trusted people and servers are left alone. */
    suspend fun labelled(posts: List<Post>): List<Post> {
        if (!understandPosts || posts.isEmpty()) return posts
        val f = filter
        val done = runCatching { Classify.tag(posts.filterNot(f::trusts), understandImages) }.getOrNull()?.associateBy { it.id } ?: return posts
        return posts.map { done[it.id] ?: it }
    }

    fun setTrusted(p: Post, on: Boolean) = personKey(p.network, p.handle).let { k ->
        updateFilter(filter.copy(trustedPeople = if (on) filter.trustedPeople + k else filter.trustedPeople - k))
        message = if (on) "${p.handle} is trusted." else "${p.handle} is no longer trusted."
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
                todo.forEach { c -> if (io { PostActions.removeReply(a, root, c) } != null) removedReplies += c.id }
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
        act(p, { it }, pick = { x -> accounts.firstOrNull { it.network == Network.Misskey && it.key == x.via } ?: accounts.firstOrNull { it.network == Network.Misskey } }) { a, x ->
            MisskeyClient.react(a, x, emoji, on)
        }
    }

    fun toggleBookmark(p0: Post) {
        val p = shown(p0)
        if (!p.bookmarked) learn(p, ForYou.Action.Bookmark)
        act(p, { it.copy(bookmarked = !it.bookmarked) }) { a, x -> PostActions.setBookmarked(a, x, !x.bookmarked) }
    }

    fun vote(p0: Post, choices: Set<Int>) {
        val p = shown(p0)
        act(p, { it }) { a, x -> PostActions.vote(a, x, choices) }
    }

    /** Bookmarks from every account at once, newest first, kept current through [show] (see [gradually]). Returns the errors. */
    suspend fun bookmarks(show: (List<Post>) -> Unit): List<String> = gradually(
        accounts.filter { PostActions.canBookmark(it.network) }, { it.handle }, { it.id }, { l -> l.sortedByDescending { it.createdAt } },
        { a -> PostActions.bookmarks(a) }, show,
    )

    /**
     * Runs [load] for every one of [sources] at once and keeps [show] up to date. What answers within the first second
     * is put in [order] together; what answers later goes below, so nothing already on screen moves. Returns the errors.
     */
    private suspend fun <S, T> gradually(
        sources: List<S>, label: (S) -> String, key: (T) -> Any, order: (List<T>) -> List<T>,
        load: suspend (S) -> List<T>, show: (List<T>) -> Unit,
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
        val window = launch { kotlinx.coroutines.delay(1_000); gathering = false; if (early.isNotEmpty()) { add(early.toList()); early.clear() } }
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

    @kotlinx.serialization.Serializable
    data class SavedDraft(val text: String, val cw: String = "", val title: String = "", val community: String = "", val savedAt: Long = nowMillis())

    var drafts by mutableStateOf(emptyList<SavedDraft>())
        private set

    fun saveDraft(d: SavedDraft) {
        if (d.text.isBlank() && d.title.isBlank()) return
        val replaced = drafts.filter { it.text == d.text && it.title == d.title }
        drafts = (listOf(d) + drafts - replaced.toSet()).take(30)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val u = Databases.user.userQueries
                u.transaction { replaced.forEach { u.deleteDraft(it.savedAt.toString()) }; u.putDraft(d.savedAt.toString(), "", json.encodeToString(d), d.savedAt) }
            }
        }
    }

    fun deleteDraft(d: SavedDraft) {
        drafts = drafts - d
        viewModelScope.launch(Dispatchers.IO) { runCatching { Databases.user.userQueries.deleteDraft(d.savedAt.toString()) } }
    }

    /** A post whose ⋯ menu was asked for by right-clicking it (computers); its menu opens and clears this. */
    var contextMenuFor by mutableStateOf<String?>(null)

    // ---------- the sentence encoder on the device ----------

    var modelTest by mutableStateOf<ModelTest.Result?>(null)
        private set
    var modelTesting by mutableStateOf(false)
        private set

    /** Measures the sentence encoder: time and battery per post, and filters matched. */
    fun testModel() {
        if (modelTesting) return
        modelTesting = true
        viewModelScope.launch { modelTest = io { ModelTest.run() }; modelTesting = false }
    }

    // ---------- messages, lists, profile tools ----------

    fun account(key: String) = accounts.firstOrNull { it.key == key }

    /** Conversations from every account at once, newest first, kept current through [show] (see [gradually]). Returns the errors. */
    /**
     * Conversations from every account at once, newest first, kept current through [show]; [next] gets each account's
     * cursor for [moreConversations]. Returns the errors.
     */
    suspend fun conversations(show: (List<Conversation>) -> Unit, next: MutableMap<String, String?>): List<String> = kotlinx.coroutines.coroutineScope {
        val sources = accounts.filter { Messages.supported(it.network) && it.network.client.capabilities(it).canWrite }
        // What each account last fetched draws at once; each account's fresh list replaces its own as it arrives.
        val byAccount = sources.associate { a -> a.key to withContext(Dispatchers.IO) { runCatching { Messages.cached(a) }.getOrDefault(emptyList()) } }.toMutableMap()
        val errors = mutableListOf<String>()
        fun emit() = show(visibleChats(byAccount.values.flatten()))
        if (byAccount.values.any { it.isNotEmpty() }) emit()
        sources.map { a ->
            launch {
                runCatching { withContext(Dispatchers.IO) { Messages.conversations(a) } }
                    .onSuccess { byAccount[a.key] = it.items; next[a.key] = it.next; emit() }
                    .onFailure { if (it is CancellationException) throw it; errors += "${a.handle}: ${it.friendly}" }
            }
        }.joinAll()
        emit()
        errors
    }

    /** The next page from every account that has one, added below [shown]. */
    suspend fun moreConversations(shown: List<Conversation>, next: MutableMap<String, String?>): List<Conversation> = kotlinx.coroutines.coroutineScope {
        next.filterValues { it != null }.map { (key, cursor) ->
            async {
                val a = account(key) ?: return@async emptyList()
                runCatching { withContext(Dispatchers.IO) { Messages.conversations(a, cursor) } }
                    .onSuccess { next[key] = it.next }.onFailure { if (it is CancellationException) throw it; next[key] = null }
                    .getOrNull()?.items.orEmpty()
            }
        }.awaitAll().flatten().let { more -> shown + visibleChats(more).filter { m -> shown.none { it.account == m.account && it.ref == m.ref } } }
    }

    private fun visibleChats(l: List<Conversation>) =
        l.filterNot { c -> c.people.any { filter.hidesAuthor(it.network, it.handle, it.host, it.id) } }.distinctBy { it.account + it.ref }.sortedByDescending { it.at }

    suspend fun cachedMessages(c: Conversation) = withContext(Dispatchers.IO) { runCatching { Messages.cachedMessages(account(c.account)!!, c) }.getOrDefault(emptyList()) }
    suspend fun messages(c: Conversation, cursor: String? = null) = withContext(Dispatchers.IO) { Messages.messages(account(c.account)!!, c, cursor) }
    suspend fun sendMessage(c: Conversation, text: String) = io { Messages.send(account(c.account)!!, c, text) } != null

    /** Accepts or declines a message request; true when done. */
    suspend fun answerRequest(c: Conversation, accept: Boolean) = io { Messages.answerRequest(account(c.account)!!, c, accept) } != null

    suspend fun leaveConversation(c: Conversation) = io { Messages.leave(account(c.account)!!, c) } != null

    /** Accounts whose network starts chats by address (Matrix IDs), for New chat. */
    val addressAccounts get() = accounts.filter { it.network.client.messages?.startsByAddress == true }

    /** Opens a new chat (or the existing direct one) with [people] from [a]; a [name] makes it a named group. */
    fun startChat(a: Account, people: List<String>, name: String?) {
        viewModelScope.launch { io { Messages.startWith(a, people, name) }?.let { push(Route.ChatOf(it)) } }
    }

    /** Opens a chat with [person] from your account on their network. */
    fun messagePerson(person: Person) {
        val a = accountOn(person.network, person.host)?.takeIf { Messages.supported(it.network) }
            ?: return run { askAccount(Res.string.add_account_to_message, networkName(person.network, person.host)) }
        viewModelScope.launch { io { Messages.start(a, person) }?.let { push(Route.ChatOf(it)) } }
    }

    suspend fun lists(a: Account) = withContext(Dispatchers.IO) { Lists.lists(a) }
    suspend fun createList(a: Account, title: String) = io { Lists.create(a, title) } != null
    suspend fun deleteList(a: Account, l: UserList) = io { Lists.delete(a, l) } != null
    suspend fun listMembers(a: Account, l: UserList) = withContext(Dispatchers.IO) { Lists.members(a, l) }
    suspend fun removeFromList(a: Account, l: UserList, ref: String) = io { Lists.remove(a, l, ref) } != null
    suspend fun addToList(person: Person, l: UserList) = accountOn(person.network)?.let { a -> io { Lists.add(a, l, person) }?.let { say(Res.string.added_to, (l.title).toString()); true } } ?: false
    suspend fun listsFor(person: Person) = accountOn(person.network)?.takeIf { Lists.supported(it.network) }?.let { io { Lists.lists(it) } }
        ?: run { askAccount(Res.string.lists_need_account, networkName(person.network, person.host)); null }

    suspend fun followRequests(a: Account) = withContext(Dispatchers.IO) { AccountTools.followRequests(a) }
    suspend fun answerRequest(a: Account, p: Person, accept: Boolean) = io { AccountTools.answer(a, p, accept) } != null
    suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) =
        io { AccountTools.updateImages(a, avatar, banner) }?.also { refreshAvatars() } != null

    suspend fun setNostrImages(a: Account, picture: String, banner: String) = io { NostrAccount.setImages(a, picture, banner) } != null

    private fun connectionAccount(ref: ProfileRef) = accounts.firstOrNull { it.key == ref.via } ?: accounts.firstOrNull { it.network == ref.network && it.host == ref.host }
        ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }

    suspend fun connections(ref: ProfileRef, kind: Connection, cursor: String?) =
        withContext(Dispatchers.IO) { Connections.page(ref, kind, connectionAccount(ref), cursor) }

    suspend fun mutuals(ref: ProfileRef, show: (List<Person>) -> Unit = {}) =
        Connections.mutuals(ref, connectionAccount(ref)) { found -> withContext(Dispatchers.Main) { show(found) } }

    suspend fun updateProfile(a: Account, name: String, bio: String) = io { AccountTools.updateProfile(a, name, bio) }?.let { say(Res.string.profile_saved); true } ?: false

    fun setPreferred(a: Account) {
        accounts = accounts.map { if (it.network == a.network) it.copy(preferred = it.key == a.key) else it }
        store.save(accounts)
        say(Res.string.now_acts_for_posts_from_discover_and_all, (a.handle).toString(), (networkName(a.network, a.host)).toString())
    }

    // ---------- settings ----------

    fun updateRelays(list: List<String>) {
        relays = list.map { it.trim() }.filter { it.startsWith("wss://") || it.startsWith("ws://") }.distinct().ifEmpty { defaultRelays }
        nostrRelays = relays
        settings.edit { putString("relays", relays.joinToString("\n")) }
    }

    fun setBrowseHost(n: Network, host: String) {
        browseHosts = browseHosts + (n to cleanHost(host))
        Browse.hosts = browseHosts
        settings.edit { putString("browse", json.encodeToString(browseHosts)) }
        discover = discover - n
        say(Res.string.browsing_from, (n.label).toString(), (cleanHost(host)).toString())
        refresh(AllTab)
    }

    // ---------- onboarding ----------

    /** First run: no accounts and never finished. Updating from earlier builds (accounts saved) skips it. */
    var onboarding by mutableStateOf(!settings.getBoolean("onboarded", false) && accounts.isEmpty())
        private set

    /** The "Hide" choices from onboarding, written into the filters you can change later in Settings. */
    fun finishOnboarding(hide: Set<String>) {
        // NSFW and adult content start hidden for everyone; Settings can turn them on.
        var f = filter.copy(showSensitive = false, hiddenTopics = filter.hiddenTopics + "adult")
        if ("hostile" in hide) f = f.copy(hiddenEmotions = f.hiddenEmotions + "anger")
        f = f.copy(hiddenTopics = f.hiddenTopics + listOfNotNull("news".takeIf { "politics" in hide }, "crypto".takeIf { "crypto" in hide }))
        f = f.copy(hiddenLanguages = f.hiddenLanguages + hide.filter { it.startsWith("lang:") }.map { it.removePrefix("lang:") })
        if ("threads" in hide) f = f.copy(blockedDomains = f.blockedDomains + threadsDomains)
        updateFilter(f)
        settings.edit { putBoolean("onboarded", true) }
        onboarding = false
        nav.clear()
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

    fun setNotifications(on: Boolean) {
        notificationsOn = on
        settings.edit { putBoolean("notifications", on) }
        host.scheduleInbox(on)
    }

    // ---------- servers and sign-up ----------

    suspend fun serverDirectory(n: Network) = withContext(Dispatchers.IO) { Servers.directory(n) }
    suspend fun serverDetails(n: Network, host: String) = withContext(Dispatchers.IO) { Servers.details(n, host) }
    suspend fun lemmyCaptcha(host: String) = withContext(Dispatchers.IO) { LemmyDirectory.captcha(host) }

    /** Runs a sign-up; signs in when the server allows it straight away. Returns the message to show, or null on failure. */
    suspend fun signUp(block: suspend () -> SignUpResult): String? = auth(Res.string.creating_your_account) { block() }?.let { r ->
        when (r) {
            is SignUpResult.SignedIn -> { addAccount(r.account); org.jetbrains.compose.resources.getString(Res.string.welcome_signed_in_as, r.account.handle) }
            is SignUpResult.Pending -> { authMessage = r.message; r.message }
        }
    }

    fun createNostr(name: String, about: String) = viewModelScope.launch {
        auth(Res.string.creating_your_key) { NostrClient.create(name, about) }?.let(::addAccount)
    }

    /** Adds a private key to a read-only Nostr account so it can post. */
    fun addNostrKey(a: Account, nsec: String): Boolean {
        val secret = nostrSecretHex(nsec) ?: return run { say(Res.string.that_isn_t_a_valid_nsec); false }
        if (NostrSign.pubkey(secret) != a.token) return run { say(Res.string.that_key_belongs_to_a_different_account); false }
        replaceAccount(a.copy(secret = secret))
        say(Res.string.nostr_posting_is_on_for, (a.handle).toString())
        return true
    }

    // ---------- accounts ----------

    var authMessage by mutableStateOf<String?>(null)
    var authBusy by mutableStateOf(false)
        private set

    suspend fun browserSignInUrl(n: Network, host: String): String? = auth(Res.string.opening_x, cleanHost(host)) {
        val h = cleanHost(host)
        try {
            n.client.signIn?.authorizeUrl(h, store) ?: error("${n.label} doesn't sign in through the browser.")
        } catch (e: Sources.NeedsPassword) {
            // This server signs in here with a password; the sign-in form switches to it.
            passwordHosts = passwordHosts + h
            null
        }
    }?.also { authMessage = org.jetbrains.compose.resources.getString(Res.string.finish_in_browser) }

    /** Servers of browser-sign-in networks that take a password instead (Matrix servers without a sign-in service). */
    var passwordHosts by mutableStateOf(emptySet<String>())
        private set

    /** Called when the browser redirects back to marumaru://auth. */
    fun handleRedirect(uri: String) {
        // Other app links (marumaru://join) aren't sign-ins.
        if (uri.startsWith("marumaru:") && !uri.startsWith("marumaru://auth")) return
        val pending = store.pending ?: return
        viewModelScope.launch {
            auth(Res.string.finishing_sign_in) { Sources.finishRedirect(uri, pending) }?.let(::addAccount)
            store.pending = null
        }
    }

    /** Lemmy asked for a two-factor code; the sign-in dialog shows a code field while this is true. */
    var needsCode by mutableStateOf(false)

    fun signIn(n: Network, host: String, user: String, password: String, code: String? = null) = viewModelScope.launch {
        auth(Res.string.signing_in) {
            val part = n.client.signIn ?: error("${n.label} signs in through the browser.")
            try {
                part.signIn(cleanHost(host), user, password, code).also { needsCode = false }
            } catch (e: Sources.NeedsCode) {
                needsCode = true
                throw e
            }
        }?.let(::addAccount)
    }

    /** Looks up a private network by address or invite link. */
    suspend fun discoverNetwork(input: String): Pair<String, NetManifest>? = auth(Res.string.looking_up_x, PrivateNet.hostOf(input)) { PrivateNet.discover(input) }
        ?.also { authMessage = null }

    fun joinPrivate(host: String, m: NetManifest, user: String, password: String, signUp: Boolean, invite: String?) = viewModelScope.launch {
        auth(if (signUp) Res.string.creating_your_account else Res.string.signing_in) { PrivateNet.authenticate(host, m, user, password, signUp, invite) }?.let { a ->
            addAccount(a)
            pop()
        }
    }

    fun remove(a: Account) {
        accounts = accounts.filterNot { it.key == a.key }
        viewModelScope.launch(Dispatchers.IO) { FeedCache.forget(a.key); runCatching { a.network.client.forget(a) } }
        PrivateNet.useAccounts(accounts)
        pinned = pinned.filterNot { it.account == a.key }
        save()
        store.save(accounts)
        // Its push registration goes with it (after saving: the registration reads the saved accounts).
        if (notificationsOn) host.scheduleInbox(true)
        refresh(FollowingTab)
        forgetDiscover(a.network)
    }

    private fun addAccount(a: Account) {
        accounts = accounts.filterNot { it.key == a.key } + a
        // Shown once after sign-in: without it, messages from before sign-in can't be decrypted.
        if (a.network.client.verifiesDevices) push(Route.Trust(a.key))
        // An account added now (not during onboarding) is the moment to offer phone notifications.
        if (!onboarding && !notificationsAsked && !notificationsOn) askNotifications = true
        PrivateNet.useAccounts(accounts)
        forgetDiscover(a.network)
        // A private network gets its own Home tab with everything posted there.
        if (a.network == Network.Private) runCatching {
            // Its own tab, first by default (you can still reorder it in Home feeds).
            val src = Feeds.privateNetworkTab(a)
            setPinned(src, true)
            tabOrder = listOf(src.key) + allTabs.map { it.key }.filter { it != src.key }
            prefs.edit { putString("tabOrder", tabOrder.joinToString("\n")) }
            homePage = 0
        }.onFailure { say(Res.string.signed_in_but_couldn_t_add_its_home_tab, (it.friendly).toString()) }
        refreshAvatars()
        store.save(accounts)
        // A new account gets its push registration where its server pushes (after saving: it reads the saved accounts).
        if (notificationsOn) host.scheduleInbox(true)
        viewModelScope.launch { authMessage = org.jetbrains.compose.resources.getString(Res.string.signed_in_as_on, a.handle, networkName(a.network, a.host)) }
        refresh(FollowingTab)
        if (a.network == Network.Lemmy) loadModerates()
    }

    internal fun replaceAccount(a: Account) {
        store.replace(a)
        accounts = store.accounts.value
    }

    private suspend fun <T> auth(progress: org.jetbrains.compose.resources.StringResource, vararg args: String, block: suspend () -> T): T? {
        authBusy = true
        authMessage = org.jetbrains.compose.resources.getString(progress, *args)
        return try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: Exception) {
            authMessage = if (e is HttpError && e.code == 401) org.jetbrains.compose.resources.getString(Res.string.wrong_username_or_password) else e.friendly
            null
        } finally {
            authBusy = false
        }
    }

    // Last, so every property above is ready. Everything starts as the app opens, before anything is tapped: the saved
    // labels and languages load, every Home tab and Discover fetch, and their pictures get checked and downloaded.
    init {
        Classify.warmUp()
        // Each account's blocks, mutes and muted words from its own network: now, whenever accounts change, and every half hour.
        viewModelScope.launch {
            // After the first screen: the saved blocks already apply, so nothing shows unfiltered meanwhile.
            firstScreenReady()
            androidx.compose.runtime.snapshotFlow { accounts.map { it.key }.toSet() }.distinctUntilChanged().collectLatest {
                while (true) {
                    syncAccountBlocks()
                    kotlinx.coroutines.delay(30 * 60_000L)
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            Migration.done.await()
            val u = Databases.user.userQueries
            runCatching { u.seenIds(5_000).executeAsList() }.getOrNull()?.let { ids -> ids.forEach { seenIds[it] = Unit } }
            val progress = runCatching { u.recentProgress(300).executeAsList().associate { it.post_id to json.decodeFromString<List<Long>>(it.json) } }.getOrNull().orEmpty()
            val saved = runCatching { u.drafts().executeAsList().map { json.decodeFromString<SavedDraft>(it.json) } }.getOrNull().orEmpty()
            // Inbox draws its saved notifications at once; fresh ones come after Home's first posts.
            // (A removed account's notifications went with it.)
            val inbox = NoticeCache.load()
            withContext(Dispatchers.Main) {
                if (notices.isEmpty() && accounts.isNotEmpty()) { notices = inbox.sortedByDescending { it.at }; prefetchNotices(notices) }
                videoProgress = progress + videoProgress
                drafts = (drafts + saved).distinctBy { it.savedAt }.sortedByDescending { it.savedAt }
            }
        }
        refresh(ForYouTab)
        viewModelScope.launch {
            firstScreenReady()
            // Right behind Home's first posts: the inbox (saved, so Inbox opens on it with nothing to wait for).
            if (accounts.isNotEmpty()) refreshInbox()
            // Then your own profiles, so You opens on them.
            accounts.forEach { a -> launch { runCatching { ownProfile(a) } } }
            launch(Dispatchers.IO) { Migration.done.await(); Databases.evict() }
            // The phone answers whether it has a model within moments of launch; asked a few times, then kept.
            launch { repeat(10) { if (OnDevice.describesImages) { onDeviceAi = true; return@launch }; kotlinx.coroutines.delay(1_000) } }
            loadDiscover()
            loadModerates()
        }
    }
}

/** How often checked pictures land in the feed. */
private const val CHECKED_EVERY_MS = 300L

/** Runs [block] once, [CHECKED_EVERY_MS] after it's first asked for, however many times it's asked meanwhile. */
private class Coalesced(private val block: () -> Unit) {
    private var job: kotlinx.coroutines.Job? = null
    fun ask(scope: kotlinx.coroutines.CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch { kotlinx.coroutines.delay(CHECKED_EVERY_MS); block() }
    }
}
