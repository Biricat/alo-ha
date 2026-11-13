package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.widthIn
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.AppBarActions
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction
import app.marumaru.mihon.TabText
import app.marumaru.mihon.secondaryItemAlpha
import kotlinx.coroutines.launch

enum class Tab(val icon: DrawableResource, val selectedIcon: DrawableResource, val longPress: String) {
    Home(Ix.Home, Ix.HomeBold, "Filters"),
    Discover(Ix.Search, Ix.SearchBold, "Search"),
    Messages(Ix.Messages, Ix.MessagesBold, "New chat"),
    Inbox(Ix.Notification, Ix.NotificationBold, "Filter notifications"),
}

@Composable
fun App(vm: FeedViewModel, openInbox: Boolean = false, onInboxOpened: () -> Unit = {}) {
    // Every link in the app goes through here: tags, mentions and post links open in Hiroba, the rest in the browser.
    val browser = androidx.compose.ui.platform.LocalUriHandler.current
    val handler = remember(vm, browser) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) { if (!vm.openInApp(uri)) browser.openUri(uri) }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides handler) { AppContent(vm, openInbox, onInboxOpened) }
}

/** How wide the window is: phones (compact), tablets (medium), desktops and wide windows (expanded). */
enum class Width { Compact, Medium, Expanded }

@Composable
private fun windowWidth(): Width {
    val c = androidx.compose.material3.adaptive.currentWindowAdaptiveInfo().windowSizeClass
    return when {
        c.isWidthAtLeastBreakpoint(androidx.window.core.layout.WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) -> Width.Expanded
        c.isWidthAtLeastBreakpoint(androidx.window.core.layout.WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) -> Width.Medium
        else -> Width.Compact
    }
}

@Composable
private fun AppContent(vm: FeedViewModel, openInbox: Boolean, onInboxOpened: () -> Unit) {
    MaruMaruTheme(vm.view.display.theme) {
        val nav = vm.nav
        val tab = nav.tab
        val width = windowWidth()
        val compact = width == Width.Compact
        var sheetOpen by rememberSaveable { mutableStateOf(false) }
        var sheetPage by rememberSaveable { mutableStateOf(SheetPage.Display) }
        var inboxFilterOpen by rememberSaveable { mutableStateOf(false) }
        var scrollToTop by remember { mutableIntStateOf(0) }
        val snackbar = remember { SnackbarHostState() }
        val top = nav.top
        LaunchedEffect(openInbox) { if (openInbox) { nav.tab = Tab.Inbox; nav.clear(); onInboxOpened() } }

        LaunchedEffect(vm.message) {
            vm.message?.let {
                snackbar.showSnackbar(it)
                vm.message = null
            }
        }
        vm.needAccount?.let { why ->
            ConfirmDialog(stringResource(Res.string.sign_in), why, stringResource(Res.string.add_account), { vm.needAccount = null }, dismiss = stringResource(Res.string.not_now), danger = false) { vm.push(Route.Accounts) }
        }
        BackHandler(enabled = top != null) { vm.pop() }
        BackHandler(enabled = top == null && tab != Tab.Home) { nav.tab = Tab.Home }

        val onTap: (Tab) -> Unit = { t -> if (t == tab && t == Tab.Home) scrollToTop++ else nav.tab = t }
        val onLongPress: (Tab) -> Unit = { t ->
            nav.tab = t
            when (t) {
                Tab.Home -> sheetOpen = true
                Tab.Inbox -> inboxFilterOpen = true
                else -> Unit
            }
        }
        val newPost = { vm.push(Route.Compose(null)) }
        // Phone notifications are offered when an account is added, or when the first new notification arrives for
        // someone signed in who was never asked; never over onboarding.
        val askPermission = rememberNotificationPermission { granted -> if (granted) vm.setNotifications(true) }
        LaunchedEffect(vm.askNotifications) { if (vm.askNotifications) { vm.askedForNotifications(); askPermission() } }

        val open = nav.open

        // Keyboards (desktop, tablets): F5 or Ctrl/⌘-R refreshes, Ctrl/⌘-N writes a post, Esc goes back, Ctrl/⌘-1…4 switch tabs.
        val keys = Modifier.onPreviewKeyEvent { e ->
            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || vm.onboarding) return@onPreviewKeyEvent false
            val cmd = e.isCtrlPressed || e.isMetaPressed
            when {
                e.key == Key.F5 || (cmd && e.key == Key.R) -> {
                    when (tab) {
                        Tab.Home -> vm.homeTabs.getOrNull(vm.homePage)?.let { vm.refresh(it, force = true) }
                        Tab.Inbox -> vm.refreshInbox()
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }
                cmd && e.key == Key.N -> { newPost(); true }
                e.key == Key.Escape && top != null -> { vm.pop(); true }
                cmd && e.key in listOf(Key.One, Key.Two, Key.Three, Key.Four) -> {
                    nav.tab = Tab.entries[listOf(Key.One, Key.Two, Key.Three, Key.Four).indexOf(e.key)]
                    true
                }
                else -> false
            }
        }
        Box(Modifier.fillMaxSize().then(keys)) {
            if (vm.onboarding) OnboardingScreen(vm) else Row(Modifier.fillMaxSize()) {
                // Tablets and wider: a slim rail and one focused column (no sidebar, no panes side by side).
                if (!compact) NavRail(tab, onTap, onLongPress, newPost, vm.inboxUnread)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalCovered provides (top != null)) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            contentWindowInsets = WindowInsets(0),
                            bottomBar = { if (compact) NavBar(tab, onTap, onLongPress, newPost, vm.inboxUnread) },
                        ) { pad ->
                            Crossfade(tab, animationSpec = tween(200), label = "tab") { t ->
                                when (t) {
                                    Tab.Home -> HomeScreen(vm, pad, scrollToTop, onOpenSheet = { sheetOpen = true }, onAddAccount = { vm.push(Route.Accounts) })
                                    Tab.Discover -> DiscoverScreen(vm, pad)
                                    Tab.Inbox -> InboxScreen(vm, pad, inboxFilterOpen, { inboxFilterOpen = it }, onAddAccount = { vm.push(Route.Accounts) })
                                    Tab.Messages -> MessagesScreen(vm, pad)
                                }
                            }
                        }
                    }

                    // Opened screens cover the tab. Each keeps its place in the tree by its id, so its posts and scroll
                    // survive a resize; screens under the top one stay alive, hidden.
                    open.forEachIndexed { i, e ->
                        val isTop = i == open.lastIndex
                        val visible = isTop
                        // A YouTube page can't be told to stay quiet, so it's rebuilt when you come back to it.
                        if (!visible && e.route is Route.YouTube) return@forEachIndexed
                        key(e.id) {
                            val place = when {
                                !visible -> Modifier.fillMaxSize().graphicsLayer { alpha = 0f }
                                isTop && e.route.role == RouteRole.Modal && width == Width.Expanded ->
                                    Modifier.align(Alignment.Center).widthIn(max = 640.dp).fillMaxWidth(0.7f).fillMaxHeight(0.9f).clip(RoundedCornerShape(16.dp))
                                else -> Modifier.fillMaxSize()
                            }
                            if (isTop && e.route.role == RouteRole.Modal && width == Width.Expanded) {
                                // New post and the viewers open as a dialog over the window on wide screens.
                                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.4f)).clickable(interactionSource = null, indication = null) { vm.pop() })
                            }
                            androidx.compose.runtime.CompositionLocalProvider(LocalCovered provides !visible) {
                                // imePadding: screens opened over the tabs shrink above the keyboard, so the focused field stays visible.
                                Surface(place.imePadding()) { RouteScreen(vm, e.route) }
                            }
                        }
                    }
                }
            }

            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = if (compact) 88.dp else 16.dp))
        }

        if (sheetOpen) {
            FilterDisplaySheet(
                view = vm.view,
                filter = vm.filter,
                page = sheetPage,
                onPage = { sheetPage = it },
                onChange = vm::updateView,
                onFilter = vm::updateFilter,
                onDismiss = { sheetOpen = false },
            )
        }
    }
}

/** The screen for one opened route. */
@Composable
private fun RouteScreen(vm: FeedViewModel, top: Route) {
    when (top) {
            is Route.ThreadOf -> ThreadScreen(vm, top.post)
            is Route.ProfileOf -> ProfileScreen(vm, top.ref, top.known)
            is Route.Compose -> ComposeScreen(vm, top.replyTo, top.quote, top.editing, onClose = { vm.pop() }, onAddAccount = { vm.push(Route.Accounts) }, startText = top.text, startCommunity = top.community, only = top.only)
            is Route.MediaOf -> MediaViewer(vm, top.post, top.index)
            Route.Settings -> SettingsScreen(vm)
            Route.Accounts -> AccountsScreen(vm)
            Route.Feeds -> FeedsScreen(vm)
            is Route.ShowcaseOf -> ShowcaseScreen(vm, top.showcase)
            is Route.GroupAdmin -> GroupAdminScreen(vm, top.showcase)
            Route.Moderation -> ModerationScreen(vm)
            Route.SmartFilters -> SmartFiltersScreen(vm)
            Route.Appearance -> AppearanceScreen(vm)
            Route.Trusted -> TrustedScreen(vm)
            is Route.AddNetwork -> AddNetworkScreen(vm, top.input)
            Route.AltText -> AltTextScreen(vm)
            Route.BrowseServers -> BrowseServersScreen(vm)
            is Route.AiModel -> AiModelScreen(vm, top.id)
            Route.CommentRules -> CommentRulesScreen(vm)
            Route.ForYouSettings -> ForYouScreen(vm)
            is Route.ForYouPart -> ForYouPartScreen(vm, top.part)
            Route.LocalFollows -> LocalFollowsScreen(vm)
            Route.AiSettings -> AiSettingsScreen(vm)
            Route.Translation -> TranslationScreen(vm)
            is Route.Tag -> TagScreen(vm, top.tag, top.network)
            is Route.ConnectionsOf -> ConnectionsScreen(vm, top.ref, top.name, top.kind)
            is Route.Reader -> ReaderScreen(vm, top.url, top.feed)
            is Route.Wiki -> WikiScreen(vm, top.host, top.title)
            is Route.OpenLink -> OpenLinkScreen(vm, top)
            is Route.YouTube -> YoutubeScreen(vm, top.id)
            is Route.Watch -> WatchScreen(vm, top.post, top.index)
            is Route.EditCustomFeed -> CustomFeedEditor(vm, top.id)
            Route.Languages -> LanguagesScreen(vm)
            Route.Relays -> RelaysScreen(vm)
            Route.Messages -> MessagesScreen(vm)
            Route.You -> YouScreen(vm, PaddingValues(0.dp), navigateUp = { vm.pop() })
            is Route.ChatOf -> ChatScreen(vm, top.conversation)
            is Route.Trust -> TrustScreen(vm, top.account)
            Route.Bookmarks -> BookmarksScreen(vm)
            is Route.ListsOf -> ListsScreen(vm, top.account)
            is Route.FollowRequests -> FollowRequestsScreen(vm, top.account)
            is Route.EditProfile -> EditProfileScreen(vm, top.account)
            is Route.Servers -> ServersScreen(vm, top.network, top.signUp)
            is Route.ServerOf -> ServerScreen(vm, top.network, top.host)
            is Route.SignUp -> SignUpScreen(vm, top.network, top.host)
    }
}

/** The tabs down the side on tablets and computers, in the bottom bar's order with New post in the middle. */
@Composable
private fun NavRail(current: Tab, onTap: (Tab) -> Unit, onLongPress: (Tab) -> Unit, onNewPost: () -> Unit, unread: Boolean = false) {
    androidx.compose.material3.NavigationRail(
        containerColor = MaterialTheme.colorScheme.background,
        windowInsets = WindowInsets.statusBars,
    ) {
        Tab.entries.forEach { t ->
            if (t == Tab.Messages) androidx.compose.material3.NavigationRailItem(
                selected = false,
                onClick = onNewPost,
                icon = { Icon(Ix.AddSquare.vec(), stringResource(Res.string.new_post), Modifier.size(24.dp)) },
                label = { Text(stringResource(Res.string.post)) },
            )
            val selected = t == current
            androidx.compose.material3.NavigationRailItem(
                selected = selected,
                onClick = { onTap(t) },
                icon = {
                    androidx.compose.material3.BadgedBox(badge = { if (t == Tab.Inbox && unread) androidx.compose.material3.Badge() }) {
                        Icon((if (selected) t.selectedIcon else t.icon).vec(), t.text(), Modifier.size(24.dp))
                    }
                },
                label = { Text(t.text()) },
            )
        }
    }
}

/**
 * Material 3 navigation bar, drawn by hand because NavigationBarItem has no long-press.
 * Same metrics as the stock bar: 80dp tall, 64x32 indicator, filled icon when selected.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NavBar(current: Tab, onTap: (Tab) -> Unit, onLongPress: (Tab) -> Unit, onNewPost: () -> Unit, unread: Boolean = false) {
    val haptics = LocalHapticFeedback.current
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).height(60.dp)) {
            Tab.entries.forEach { t ->
                // New post sits in the middle of the bar; it opens the composer rather than a tab.
                if (t == Tab.Messages) Box(
                    Modifier.weight(1f).fillMaxHeight().clickable(onClickLabel = stringResource(Res.string.new_post), onClick = onNewPost),
                    contentAlignment = Alignment.Center,
                ) { Icon(Ix.AddSquare.vec(), stringResource(Res.string.new_post), Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurface) }
                val selected = t == current
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            role = Role.Tab
                            this.selected = selected
                        }
                        .combinedClickable(
                            onClickLabel = stringResource(Res.string.open, (t.text()).toString()),
                            onLongClickLabel = t.longPress, // TalkBack lists this as an action
                            onClick = { onTap(t) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress(t)
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    androidx.compose.material3.BadgedBox(badge = { if (t == Tab.Inbox && unread) androidx.compose.material3.Badge() }) {
                        Icon(
                            (if (selected) t.selectedIcon else t.icon).vec(),
                            contentDescription = if (t == Tab.Inbox && unread) stringResource(Res.string.new, (t.text()).toString()) else t.text(),
                            modifier = Modifier.size(26.dp),
                            tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Home: Mihon's app bar, then Following / All tabs that swipe like Mihon's library categories. */
@Composable
fun HomeScreen(vm: FeedViewModel, bottom: PaddingValues, scrollToTop: Int, onOpenSheet: () -> Unit, onAddAccount: () -> Unit) {
    val tabs = vm.homeTabs
    // Remember the open tab across bottom-tab switches, which dispose this screen.
    val pager = rememberPagerState(initialPage = vm.homePage.coerceAtMost(tabs.lastIndex)) { vm.homeTabs.size }
    LaunchedEffect(pager.currentPage) { vm.homePage = pager.currentPage }
    val scope = rememberCoroutineScope()
    val tab = tabs[pager.currentPage.coerceAtMost(tabs.lastIndex)]
    val filtered = vm.filter != FilterSpec()

    Scaffold(
        modifier = Modifier.padding(bottom),
        topBar = {
            Column {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.statusBars).height(56.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onOpenSheet) {
                        Icon(Ix.Filter.vec(), stringResource(Res.string.filters), tint = if (filtered) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
                    }
                    // As wide as the two buttons on the right, so the title sits in the middle.
                    Spacer(Modifier.size(48.dp))
                    Text(
                        stringResource(Res.string.marumaru),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    // Your profile and Settings, top right.
                    IconButton(onClick = { vm.push(Route.Settings) }) { Icon(Ix.Setting.vec(), stringResource(Res.string.settings)) }
                    IconButton(onClick = { vm.push(Route.You) }) {
                        val me = vm.accounts.firstOrNull()
                        val avatar = me?.let { vm.avatars[it.key] }
                        if (avatar != null) coil3.compose.AsyncImage(avatar, stringResource(Res.string.you), contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape))
                        else Icon(Ix.User.vec(), stringResource(Res.string.you))
                    }
                }
                PrimaryScrollableTabRow(
                    selectedTabIndex = pager.currentPage,
                    edgePadding = 8.dp,
                    containerColor = MaterialTheme.colorScheme.background,
                    divider = { HorizontalDivider(thickness = 0.5.dp) },
                ) {
                    tabs.forEachIndexed { i, t ->
                        Tab(
                            selected = pager.currentPage == i,
                            onClick = { scope.launch { pager.animateScrollToPage(i) } },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    t.source?.takeIf { it.account != CustomFeed.CUSTOM }?.let { NetworkLogo(it.network, Modifier.size(16.dp)) }
                                    TabText(t.title)
                                }
                            },
                            unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
    ) { pad ->
        HorizontalPager(pager, Modifier.fillMaxSize().padding(pad), beyondViewportPageCount = 1) { page ->
            val t = vm.homeTabs.getOrNull(page) ?: return@HorizontalPager
            FeedPage(vm, t, if (page == pager.currentPage) scrollToTop else 0, onOpenSheet, onAddAccount)
        }
    }
}

@Composable
private fun FeedPage(vm: FeedViewModel, tab: HomeTab, scrollToTop: Int, onOpenSheet: () -> Unit, onAddAccount: () -> Unit) {
    val state = vm.feed(tab)
    // Pinned feeds load the first time their tab is shown.
    LaunchedEffect(tab.key) { if (!state.loaded && !state.loading && (tab != FollowingTab || vm.accounts.isNotEmpty() || vm.localFollows.isNotEmpty())) vm.refresh(tab) }
    Column(Modifier.fillMaxSize()) {
        LaunchedEffect(state.errors, state.posts.isNotEmpty()) { if (state.posts.isNotEmpty()) vm.reportOnce(state.errors) }
        // The spinner only answers a pull: it shows from the pull until fresh posts are on screen (or nothing comes).
        // Loading that carries on underneath, and the automatic first load, don't show it.
        var pulled by remember(tab.key) { mutableStateOf(false) }
        var postsAtPull by remember(tab.key) { mutableStateOf<List<Post>?>(null) }
        LaunchedEffect(state.posts, state.loading) { if (pulled && (state.posts !== postsAtPull || !state.loading)) pulled = false }
        PullToRefreshBox(isRefreshing = pulled, onRefresh = { postsAtPull = state.posts; pulled = true; vm.refresh(tab, force = true) }, modifier = Modifier.fillMaxSize()) {
            // For you is already ranked; everything else follows the chosen sort.
            // Feeds are stored in display order (see FeedViewModel.inOrder), so new posts never reshuffle them.
            val matching = remember(state.posts, vm.filter) { state.posts.filtered(vm.filter, keepOrder = true) }
            val posts = rememberSteady(matching)
            // The blank states (first load, pictures being checked) sit in a scrollable box so a pull still registers;
            // EmptyScreen scrolls by itself.
            val pullable = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            when {
                tab == FollowingTab && vm.accounts.isEmpty() && vm.localFollows.isEmpty() -> EmptyScreen(
                    stringResource(Res.string.follow_people_from_their_profile_no_acco),
                    actions = listOf(EmptyScreenAction(stringResource(Res.string.follow_someone), Ix.UserAdd.vec()) { vm.push(Route.LocalFollows) }, EmptyScreenAction(stringResource(Res.string.add_account), Ix.Accounts.vec(), onAddAccount)),
                )
                state.posts.isEmpty() && state.loading -> Box(pullable) // the first posts land within about a second
                state.posts.isEmpty() && state.errors.isNotEmpty() -> NothingHere(vm, "", state.errors) { vm.refresh(tab, force = true) }
                state.posts.isEmpty() -> EmptyScreen(
                    when {
                        !state.loaded -> stringResource(Res.string.pull_down_to_load)
                        tab == ForYouTab -> stringResource(Res.string.you_re_all_caught_up_pull_to_refresh_for)
                        else -> stringResource(Res.string.nothing_here_yet)
                    },
                    actions = listOf(EmptyScreenAction(stringResource(Res.string.retry), Ix.Refresh.vec()) { vm.refresh(tab, force = true) }),
                )
                // Posts that match but whose pictures are still being checked: they appear in a moment.
                posts.isEmpty() && matching.isNotEmpty() -> Box(pullable)
                posts.isEmpty() -> EmptyScreen(
                    stringResource(Res.string.nothing_matches_your_filters),
                    actions = listOf(EmptyScreenAction(stringResource(Res.string.filters), Ix.Filter.vec(), onOpenSheet)),
                )
                else -> PostFeed(
                    vm, posts, vm.view.display, vm.filter.cw, scrollToTop = scrollToTop, onLoadMore = { vm.loadMore(tab) }, loadingMore = state.loadingMore,
                    forYou = tab == ForYouTab, onSeen = if (tab == ForYouTab) vm::seen else vm::markSeen, onDwell = if (tab == ForYouTab) vm::dwelled else null, resetKey = state.version,
                )
            }
        }
    }
}


/** Shown the moment a post or profile link is tapped, while it's looked up; then it becomes that post or profile. */
@Composable
private fun OpenLinkScreen(vm: FeedViewModel, route: Route.OpenLink) {
    var error by remember(route) { mutableStateOf<String?>(null) }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    LaunchedEffect(route) { error = vm.resolveLink(route) }
    Scaffold(topBar = { AppBar(title = cleanHost(route.url), navigateUp = { vm.pop() }) }) { pad ->
        Box(Modifier.padding(pad)) {
            error?.let { EmptyScreen(it, actions = listOf(EmptyScreenAction(stringResource(Res.string.open_in_browser), Ix.Open.vec()) { vm.pop(); runCatching { uri.openUri(route.url) } })) } ?: Loading()
        }
    }
}
