package app.marumaru

import app.marumaru.config.AppConfig
import app.marumaru.features.CustomFeed
import app.marumaru.features.Discover
import app.marumaru.features.Feeds
import app.marumaru.features.Messages
import app.marumaru.features.Moderation
import app.marumaru.features.Servers
import app.marumaru.model.CommentRules
import app.marumaru.model.FilterSpec
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.ThemeMode
import app.marumaru.model.cleanHost
import app.marumaru.model.filtered
import app.marumaru.net.get
import app.marumaru.net.post
import app.marumaru.net.time
import app.marumaru.networks.private.PrivateNet
import app.marumaru.ui.screens.AccountsScreen
import app.marumaru.ui.screens.AddNetworkScreen
import app.marumaru.ui.screens.AiModelScreen
import app.marumaru.ui.screens.AiSettingsScreen
import app.marumaru.ui.screens.AltTextScreen
import app.marumaru.ui.screens.AppearanceScreen
import app.marumaru.ui.screens.BookmarksScreen
import app.marumaru.ui.screens.BrowseServersScreen
import app.marumaru.ui.screens.ChatScreen
import app.marumaru.ui.screens.CommentRulesScreen
import app.marumaru.ui.screens.ComposeScreen
import app.marumaru.ui.screens.ConnectionsScreen
import app.marumaru.ui.screens.CustomFeedEditor
import app.marumaru.ui.screens.DiscoverScreen
import app.marumaru.ui.screens.EditProfileScreen
import app.marumaru.ui.screens.FeedsScreen
import app.marumaru.ui.screens.FilterDisplaySheet
import app.marumaru.ui.screens.FollowRequestsScreen
import app.marumaru.ui.screens.ForYouPartScreen
import app.marumaru.ui.screens.ForYouScreen
import app.marumaru.ui.screens.GroupAdminScreen
import app.marumaru.ui.screens.InboxScreen
import app.marumaru.ui.screens.LanguagesScreen
import app.marumaru.ui.screens.ListsScreen
import app.marumaru.ui.screens.Loading
import app.marumaru.ui.screens.LocalCovered
import app.marumaru.ui.screens.LocalFollowsScreen
import app.marumaru.ui.screens.MediaViewer
import app.marumaru.ui.screens.MessagesScreen
import app.marumaru.ui.screens.ModerationScreen
import app.marumaru.ui.screens.NetworkLogo
import app.marumaru.ui.screens.NothingHere
import app.marumaru.ui.screens.OnboardingScreen
import app.marumaru.ui.screens.Pip
import app.marumaru.ui.screens.PostFeed
import app.marumaru.ui.screens.ProfileScreen
import app.marumaru.ui.screens.ReaderScreen
import app.marumaru.ui.screens.RelaysScreen
import app.marumaru.ui.screens.ServerScreen
import app.marumaru.ui.screens.ServersScreen
import app.marumaru.ui.screens.SettingsScreen
import app.marumaru.ui.screens.SheetPage
import app.marumaru.ui.screens.ShowcaseScreen
import app.marumaru.ui.screens.SignUpScreen
import app.marumaru.ui.screens.SmartFiltersScreen
import app.marumaru.ui.screens.TagScreen
import app.marumaru.ui.screens.ThreadScreen
import app.marumaru.ui.screens.TranslationScreen
import app.marumaru.ui.screens.TrustedScreen
import app.marumaru.ui.screens.WatchScreen
import app.marumaru.ui.screens.WikiScreen
import app.marumaru.ui.screens.YouScreen
import app.marumaru.ui.screens.YoutubeScreen
import app.marumaru.ui.screens.rememberSteady
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.FollowingTab
import app.marumaru.ui.state.ForYouTab
import app.marumaru.ui.state.HomeTab
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.theme.vec
import app.marumaru.ui.components.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Typography
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.AppBarActions
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import app.marumaru.ui.components.TabText
import app.marumaru.ui.components.secondaryItemAlpha
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: FeedViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Animated GIFs (and animated WebP) play instead of showing their first frame.
        coil3.SingletonImageLoader.setSafe { ctx ->
            coil3.ImageLoader.Builder(ctx).components {
                // Private networks may only serve pictures to signed-in members.
                // Many pictures at once, and many from the same server (OkHttp's default is 5 per server, which made
                // checks and scrolling queue behind each other).
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = {
                    okhttp3.OkHttpClient.Builder().dispatcher(okhttp3.Dispatcher().apply { maxRequests = AppConfig.MAX_REQUESTS; maxRequestsPerHost = AppConfig.MAX_REQUESTS_PER_SERVER })
                        .addInterceptor(app.marumaru.networks.private.imageAuth).build()
                }))
                if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory()) else add(coil3.gif.GifDecoder.Factory())
            }.build()
        }
        Pip.activity = java.lang.ref.WeakReference(this)
        if (savedInstanceState == null) handleAuthRedirect(intent)
        if (intent?.getStringExtra("tab") == "inbox") openInbox = true
        setContent { App(vm, openInbox) { openInbox = false } }
    }

    // Going home while a video is open floats it (picture in picture).
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        Pip.enter()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        Pip.active = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthRedirect(intent)
        if (intent.getStringExtra("tab") == "inbox") openInbox = true
    }

    /** Set when a notification opened the app, so it lands on Inbox. */
    private var openInbox by androidx.compose.runtime.mutableStateOf(false)

    private fun handleAuthRedirect(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "marumaru" && uri.host == "auth") vm.handleRedirect(uri)
        if (uri.scheme == "marumaru" && uri.host == "join") uri.getQueryParameter("network")?.let { n ->
            vm.push(Route.AddNetwork(n + (uri.getQueryParameter("code")?.let { "?code=$it" } ?: "")))
        }
    }
}

enum class Tab(val label: String, val icon: Int, val selectedIcon: Int, val longPress: String) {
    Home("Home", Ix.Home, Ix.HomeBold, "Filter and display"),
    Discover("Discover", Ix.Search, Ix.SearchBold, "Search"),
    Compose("Post", Ix.AddSquare, Ix.AddSquareBold, "New post"),
    Inbox("Inbox", Ix.Notification, Ix.NotificationBold, "Filter notifications"),
    You("You", Ix.User, Ix.UserBold, "Accounts"),
}

private val Ink = Color(0xFFF3F5F7)
// #8A8A8A on #101010 is 5.7:1, above WCAG AA for small text (the old #777777 was 4.2:1).
private val Muted = Color(0xFF8A8A8A)
private val LinkBlue = Color(0xFF4CA4F5)

private val DarkScheme = darkColorScheme(
    background = Color(0xFF101010), surface = Color(0xFF101010), surfaceDim = Color(0xFF101010), surfaceBright = Color(0xFF1C1C1C),
    surfaceContainerLowest = Color(0xFF0A0A0A), surfaceContainerLow = Color(0xFF161616), surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF181818), surfaceContainerHighest = Color(0xFF262626), surfaceVariant = Color(0xFF1E1E1E),
    onBackground = Ink, onSurface = Ink, onSurfaceVariant = Muted,
    primary = Ink, onPrimary = Color(0xFF101010), primaryContainer = Color(0xFF262626), onPrimaryContainer = Ink,
    secondary = Ink, onSecondary = Color(0xFF101010), secondaryContainer = Color(0xFF262626), onSecondaryContainer = Ink,
    tertiary = LinkBlue, outline = Color(0xFF2A2A2A), outlineVariant = Color(0xFF1E1E1E), surfaceTint = Color.Transparent,
    error = Color(0xFFFF453A),
)

private val LightScheme = lightColorScheme(
    background = Color.White, surface = Color.White, surfaceDim = Color(0xFFF5F5F5), surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F7F7), surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF5F5F5), surfaceContainerHighest = Color(0xFFEDEDED), surfaceVariant = Color(0xFFF2F2F2),
    onBackground = Color.Black, onSurface = Color.Black, onSurfaceVariant = Color(0xFF6B6B6B), // 5.3:1 on white
    primary = Color.Black, onPrimary = Color.White, primaryContainer = Color(0xFFEDEDED), onPrimaryContainer = Color.Black,
    secondary = Color.Black, onSecondary = Color.White, secondaryContainer = Color(0xFFEDEDED), onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF0095F6), outline = Color(0xFFE0E0E0), outlineVariant = Color(0xFFF0F0F0), surfaceTint = Color.Transparent,
)

/** Tighter, slightly heavier type than the Material defaults: 15sp body, semibold names. */
private fun premiumType(): Typography {
    val t = Typography()
    return t.copy(
        titleSmall = t.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        bodyLarge = t.bodyLarge.copy(fontSize = 16.sp, letterSpacing = 0.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
        labelMedium = t.labelMedium.copy(letterSpacing = 0.sp),
    )
}

@Composable
fun HirobaTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark, ThemeMode.AMOLED -> true
    }
    val scheme = when {
        mode == ThemeMode.AMOLED -> DarkScheme.copy(background = Color.Black, surface = Color.Black, surfaceContainer = Color.Black, surfaceDim = Color.Black)
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme, typography = premiumType(), content = content)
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

@Composable
private fun AppContent(vm: FeedViewModel, openInbox: Boolean, onInboxOpened: () -> Unit) {
    HirobaTheme(vm.view.display.theme) {
        var tab by rememberSaveable { mutableStateOf(Tab.Home) }
        var sheetOpen by rememberSaveable { mutableStateOf(false) }
        var sheetPage by rememberSaveable { mutableStateOf(SheetPage.Display) }
        var inboxFilterOpen by rememberSaveable { mutableStateOf(false) }
        var scrollToTop by remember { mutableIntStateOf(0) }
        val snackbar = remember { SnackbarHostState() }
        val top = vm.stack.lastOrNull()
        LaunchedEffect(openInbox) { if (openInbox) { tab = Tab.Inbox; vm.stack.clear(); onInboxOpened() } }

        LaunchedEffect(vm.message) {
            vm.message?.let {
                snackbar.showSnackbar(it)
                vm.message = null
            }
        }
        vm.needAccount?.let { why ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { vm.needAccount = null },
                title = { Text("Sign in") },
                text = { Text(why) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.needAccount = null; vm.push(Route.Accounts) }) { Text("Add account") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { vm.needAccount = null }) { Text("Not now") } },
            )
        }
        BackHandler(enabled = top != null) { vm.pop() }
        BackHandler(enabled = top == null && tab != Tab.Home) { tab = Tab.Home }

        Box(Modifier.fillMaxSize()) {
            // While a screen covers the tabs, their videos stop (or you'd hear two at once).
            if (vm.onboarding) OnboardingScreen(vm) else androidx.compose.runtime.CompositionLocalProvider(LocalCovered provides (top != null)) {
            Scaffold(
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    NavBar(
                        current = tab,
                        onTap = { t -> if (t == tab && t == Tab.Home) scrollToTop++ else tab = t },
                        onLongPress = { t ->
                            tab = t
                            when (t) {
                                Tab.Home -> sheetOpen = true
                                Tab.Inbox -> inboxFilterOpen = true
                                else -> Unit
                            }
                        },
                    )
                },
            ) { pad ->
                Crossfade(tab, animationSpec = tween(200), label = "tab") { t ->
                    when (t) {
                        Tab.Home -> HomeScreen(vm, pad, scrollToTop, onOpenSheet = { sheetOpen = true }, onAddAccount = { vm.push(Route.Accounts) })
                        Tab.Discover -> DiscoverScreen(vm, pad)
                        Tab.Compose -> ComposeScreen(vm, replyTo = null, bottom = pad, onClose = null, onAddAccount = { vm.push(Route.Accounts) }, onPosted = { tab = Tab.Home })
                        Tab.Inbox -> InboxScreen(vm, pad, inboxFilterOpen, { inboxFilterOpen = it }, onAddAccount = { vm.push(Route.Accounts) })
                        Tab.You -> YouScreen(vm, pad)
                    }
                }
            }
            }

            // Pushed screens cover the tabs.
            // Screens under the top one stay alive (hidden, nothing plays), so coming back keeps their posts and scroll.
            vm.stack.toList().forEachIndexed { i, top ->
                val covered = i < vm.stack.lastIndex
                // A YouTube page can't be told to stay quiet, so it's rebuilt when you come back to it.
                if (!covered || top !is Route.YouTube) key(i, top) { androidx.compose.runtime.CompositionLocalProvider(LocalCovered provides covered) {
                // imePadding: screens opened over the tabs shrink above the keyboard, so the focused field stays visible.
                Surface(Modifier.fillMaxSize().imePadding().then(if (covered) Modifier.graphicsLayer { alpha = 0f } else Modifier)) {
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
                            is Route.ChatOf -> ChatScreen(vm, top.conversation)
                            Route.Bookmarks -> BookmarksScreen(vm)
                            is Route.ListsOf -> ListsScreen(vm, top.account)
                            is Route.FollowRequests -> FollowRequestsScreen(vm, top.account)
                            is Route.EditProfile -> EditProfileScreen(vm, top.account)
                            is Route.Servers -> ServersScreen(vm, top.network, top.signUp)
                            is Route.ServerOf -> ServerScreen(vm, top.network, top.host)
                            is Route.SignUp -> SignUpScreen(vm, top.network, top.host)
                        }
                }
                } }
            }

            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 88.dp))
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

/**
 * Material 3 navigation bar, drawn by hand because NavigationBarItem has no long-press.
 * Same metrics as the stock bar: 80dp tall, 64x32 indicator, filled icon when selected.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NavBar(current: Tab, onTap: (Tab) -> Unit, onLongPress: (Tab) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).height(60.dp)) {
            Tab.entries.forEach { t ->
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
                            onClickLabel = "Open ${t.label}",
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
                    Icon(
                        (if (selected) t.selectedIcon else t.icon).vec(),
                        contentDescription = t.label,
                        modifier = Modifier.size(26.dp),
                        tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Home: the app bar, then Following / All tabs that swipe sideways. */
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
                        Icon(Ix.Filter.vec(), "Filter and display", tint = if (filtered) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        "Hiroba",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { vm.refresh(tab, force = true) }) { Icon(Ix.Refresh.vec(), "Refresh") }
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
        if (state.errors.isNotEmpty() && state.posts.isNotEmpty()) {
            Text(
                "Couldn't load " + state.errors.joinToString("; "),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).secondaryItemAlpha(),
            )
        }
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
            when {
                tab == FollowingTab && vm.accounts.isEmpty() && vm.localFollows.isEmpty() -> EmptyScreen(
                    "Follow people from their profile (no account needed) or sign in, and their posts show up here.",
                    actions = listOf(EmptyScreenAction("Follow someone", Ix.UserAdd.vec()) { vm.push(Route.LocalFollows) }, EmptyScreenAction("Add account", Ix.Accounts.vec(), onAddAccount)),
                )
                state.posts.isEmpty() && state.loading -> Unit // the first posts land within about a second
                state.posts.isEmpty() && state.errors.isNotEmpty() -> NothingHere(vm, "", state.errors) { vm.refresh(tab, force = true) }
                state.posts.isEmpty() -> EmptyScreen(
                    when {
                        !state.loaded -> "Pull down to load."
                        tab == ForYouTab -> "You're all caught up. Pull to refresh for more."
                        else -> "Nothing here yet."
                    },
                    actions = listOf(EmptyScreenAction("Retry", Ix.Refresh.vec()) { vm.refresh(tab, force = true) }),
                )
                // Posts that match but whose pictures are still being checked: they appear in a moment.
                posts.isEmpty() && matching.isNotEmpty() -> Unit
                posts.isEmpty() -> EmptyScreen(
                    "Nothing matches your filters.",
                    actions = listOf(EmptyScreenAction("Filters", Ix.Filter.vec(), onOpenSheet)),
                )
                else -> PostFeed(
                    vm, posts, vm.view.display, vm.filter.cw, scrollToTop = scrollToTop, onLoadMore = { vm.loadMore(tab) }, loadingMore = state.loadingMore,
                    forYou = tab == ForYouTab, onSeen = if (tab == ForYouTab) vm::seen else vm::markSeen, onDwell = if (tab == ForYouTab) vm::dwelled else null, resetKey = state.version,
                )
            }
        }
    }
}

/**
 * Switch colours with a visible thumb in every state. Material's defaults draw the off thumb in `outline`,
 * which this theme keeps very faint for borders, so it all but vanished on dark backgrounds.
 */
@Composable
fun switchColors(): androidx.compose.material3.SwitchColors {
    val c = MaterialTheme.colorScheme
    return androidx.compose.material3.SwitchDefaults.colors(
        checkedThumbColor = c.surface,
        checkedTrackColor = c.onSurface,
        checkedBorderColor = c.onSurface,
        uncheckedThumbColor = c.onSurfaceVariant,
        uncheckedTrackColor = c.surfaceContainerHighest,
        uncheckedBorderColor = c.onSurfaceVariant,
        disabledCheckedThumbColor = c.surface,
        disabledCheckedTrackColor = c.onSurface.copy(alpha = 0.38f),
        disabledCheckedBorderColor = c.onSurface.copy(alpha = 0.38f),
        disabledUncheckedThumbColor = c.onSurfaceVariant.copy(alpha = 0.6f),
        disabledUncheckedTrackColor = c.surfaceContainerHighest.copy(alpha = 0.6f),
        disabledUncheckedBorderColor = c.onSurfaceVariant.copy(alpha = 0.4f),
    )
}

/** Shown the moment a post or profile link is tapped, while it's looked up; then it becomes that post or profile. */
@Composable
private fun OpenLinkScreen(vm: FeedViewModel, route: Route.OpenLink) {
    var error by remember(route) { mutableStateOf<String?>(null) }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    LaunchedEffect(route) { error = vm.resolveLink(route) }
    Scaffold(topBar = { AppBar(title = cleanHost(route.url), navigateUp = { vm.pop() }) }) { pad ->
        Box(Modifier.padding(pad)) {
            error?.let { EmptyScreen(it, actions = listOf(EmptyScreenAction("Open in browser", Ix.Open.vec()) { vm.pop(); runCatching { uri.openUri(route.url) } })) } ?: Loading()
        }
    }
}
