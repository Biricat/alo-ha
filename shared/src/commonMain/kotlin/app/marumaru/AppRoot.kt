package app.marumaru

import app.marumaru.features.Links

import app.marumaru.i18n.uiText
import androidx.lifecycle.repeatOnLifecycle
import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.platform.LocalReduceMotion
import app.marumaru.ui.platform.systemReduceMotion
import app.marumaru.ui.platform.iosNavigation
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import app.marumaru.model.Account
import app.marumaru.ui.components.Portrait
import app.marumaru.ui.components.RouteStack
import app.marumaru.ui.components.LogoName
import app.marumaru.ui.components.HeaderRefresh
import app.marumaru.ui.components.RefreshBox
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.marumaru.ui.theme.main
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import app.marumaru.config.Has
import app.marumaru.ui.platform.SystemBars
import app.marumaru.ui.theme.mainText
import app.marumaru.ui.theme.readableLabels
import app.marumaru.ui.theme.readableOn
import app.marumaru.ui.theme.readableText
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.ColorScheme
import app.marumaru.config.Brand
import app.marumaru.ui.platform.BackHandler
import app.marumaru.ui.platform.appVersion
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.marumaru.features.CustomFeed
import app.marumaru.features.Discover
import app.marumaru.features.Feeds
import app.marumaru.features.Messages
import app.marumaru.features.Moderation
import app.marumaru.features.Servers
import app.marumaru.model.CommentRules
import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.ThemeMode
import app.marumaru.model.cleanHost
import app.marumaru.model.filtered
import app.marumaru.net.post
import app.marumaru.net.time
import app.marumaru.ui.screens.AccountsScreen
import app.marumaru.ui.screens.AddNetworkScreen
import app.marumaru.ui.screens.ResetPasswordScreen
import app.marumaru.ui.screens.AppearanceScreen
import app.marumaru.ui.screens.BookmarksScreen
import app.marumaru.ui.screens.BrowseServersScreen
import app.marumaru.ui.screens.ChatScreen
import app.marumaru.ui.screens.CommentRulesScreen
import app.marumaru.ui.screens.ComposeScreen
import app.marumaru.ui.screens.OutboxStatus
import app.marumaru.ui.screens.ConnectionsScreen
import app.marumaru.ui.screens.CustomFeedEditor
import app.marumaru.ui.screens.CustomFeedExpansion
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
import app.marumaru.ui.screens.LateLoading
import app.marumaru.ui.screens.Loading
import app.marumaru.ui.screens.LocalCovered
import app.marumaru.ui.screens.LocalFollowsScreen
import app.marumaru.ui.screens.MediaViewer
import app.marumaru.ui.screens.MessagesScreen
import app.marumaru.ui.screens.ModerationScreen
import app.marumaru.ui.screens.NetworkLogo
import app.marumaru.ui.screens.NothingHere
import app.marumaru.ui.screens.OnboardingScreen
import app.marumaru.ui.screens.PostFeed
import app.marumaru.ui.screens.PageInfo
import app.marumaru.ui.screens.pageRetry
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
import app.marumaru.ui.state.AllTab
import app.marumaru.ui.state.FeedUpdates
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.FollowingTab
import app.marumaru.ui.state.ForYouTab
import app.marumaru.ui.state.HomeTab
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Typography
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import app.marumaru.ui.components.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import app.marumaru.ui.components.TabText
import kotlinx.coroutines.launch

// The app's frame: theme, tabs, Home and the pushed screens. The Android activity (MainActivity) and the iOS
// view controller only host it.

private val Ink = Color(0xFFF3F5F7)
// #8A8A8A on #101010 is 5.7:1, above WCAG AA for small text (the old #777777 was 4.2:1).
private val Muted = Color(0xFF8A8A8A)
private val LinkBlue = Color(0xFF4CA4F5)

internal val DarkScheme = darkColorScheme(
    background = Color(0xFF101010), surface = Color(0xFF101010), surfaceDim = Color(0xFF101010), surfaceBright = Color(0xFF1C1C1C),
    surfaceContainerLowest = Color(0xFF0A0A0A), surfaceContainerLow = Color(0xFF161616), surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF181818), surfaceContainerHighest = Color(0xFF262626), surfaceVariant = Color(0xFF1E1E1E),
    onBackground = Ink, onSurface = Ink, onSurfaceVariant = Muted,
    primary = Ink, onPrimary = Color(0xFF101010), primaryContainer = Color(0xFF262626), onPrimaryContainer = Ink,
    secondary = Ink, onSecondary = Color(0xFF101010), secondaryContainer = Color(0xFF262626), onSecondaryContainer = Ink,
    tertiary = LinkBlue, outline = Color(0xFF2A2A2A), outlineVariant = Color(0xFF1E1E1E), surfaceTint = Color.Transparent,
    error = Color(0xFFFF453A),
)

internal val LightScheme = lightColorScheme(
    background = Color.White, surface = Color.White, surfaceDim = Color(0xFFF5F5F5), surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F7F7), surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF5F5F5), surfaceContainerHighest = Color(0xFFEDEDED), surfaceVariant = Color(0xFFF2F2F2),
    onBackground = Color.Black, onSurface = Color.Black, onSurfaceVariant = Color(0xFF6B6B6B), // 5.3:1 on white
    primary = Color.Black, onPrimary = Color.White, primaryContainer = Color(0xFFEDEDED), onPrimaryContainer = Color.Black,
    secondary = Color.Black, onSecondary = Color.White, secondaryContainer = Color(0xFFEDEDED), onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF0095F6), outline = Color(0xFFE0E0E0), outlineVariant = Color(0xFFF0F0F0), surfaceTint = Color.Transparent,
)

/** This scheme in an app's own colors ([Brand]); what it leaves out stays, and the shades between are mixed from the ones it has. */
internal fun ColorScheme.branded(background: Long?, text: Long?, muted: Long?): ColorScheme {
    val accent = Brand.accent?.let { Color(it) } ?: tertiary
    if (background == null && text == null && muted == null) return copy(tertiary = accent)
    val bg = background?.let { Color(it) } ?: this.background
    val ink = (text?.let { Color(it) } ?: onBackground).readableOn(bg, bg.readableText())
    fun shade(amount: Float) = lerp(bg, ink, amount)
    return copy(
        background = bg, surface = bg, surfaceDim = bg, surfaceBright = shade(0.05f), surfaceContainerLowest = bg, surfaceContainerLow = shade(0.025f),
        surfaceContainer = bg, surfaceContainerHigh = shade(0.04f), surfaceContainerHighest = shade(0.09f), surfaceVariant = shade(0.06f),
        onBackground = ink, onSurface = ink, onSurfaceVariant = muted?.let { Color(it) } ?: shade(0.62f),
        primary = ink, onPrimary = bg, primaryContainer = shade(0.09f), onPrimaryContainer = ink,
        secondary = ink, onSecondary = bg, secondaryContainer = shade(0.09f), onSecondaryContainer = ink,
        tertiary = accent, outline = shade(0.12f), outlineVariant = shade(0.06f),
    )
}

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
fun AlohaTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark, ThemeMode.AMOLED -> true
    }
    val scheme = remember(mode, dark) {
        when {
            mode == ThemeMode.AMOLED -> DarkScheme.branded(Brand.darkBackground, Brand.darkText, Brand.darkMuted)
                .copy(background = Color.Black, surface = Color.Black, surfaceContainer = Color.Black, surfaceDim = Color.Black)
            dark -> DarkScheme.branded(Brand.darkBackground, Brand.darkText, Brand.darkMuted)
            else -> LightScheme.branded(Brand.lightBackground, Brand.lightText, Brand.lightMuted)
        }.readableLabels()
    }
    MaterialTheme(colorScheme = scheme, typography = premiumType()) {
        // Material controls and the theme's default clickable indication share this setting.
        // Keep the focus indicator for people navigating with a keyboard.
        val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
        CompositionLocalProvider(
            LocalReduceMotion provides systemReduceMotion(),
            LocalRippleConfiguration provides if (keyboard) LocalRippleConfiguration.current else null,
            content = content,
        )
    }
}

@Composable
fun App(vm: FeedViewModel, openInbox: String? = null, onInboxOpened: () -> Unit = {}) {
    if (vm.accountsLocked) {
        AlohaTheme(vm.view.display.theme) {
            androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize()) {
                EmptyScreen(
                    if (vm.retryFailed) uiText.savedAccountsStillLocked else uiText.savedAccountsLocked,
                    actions = listOf(EmptyScreenAction(uiText.retry, Ix.Refresh, vm::retryAccounts)),
                )
            }
        }
        return
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { vm.flushReplyDrafts() }
    LaunchedEffect(vm, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            launch { vm.checkCommentsWhileVisible() }
            launch { vm.syncBlocksWhileVisible() }
        }
    }
    val language = androidx.compose.ui.text.intl.Locale.current.toLanguageTag()
    androidx.compose.runtime.SideEffect { app.marumaru.i18n.useInterfaceLanguage(language) }
    // Every link in the app goes through here: tags, mentions and post links open in Alo-ha, the rest in the browser.
    val browser = androidx.compose.ui.platform.LocalUriHandler.current
    var external by remember { mutableStateOf<String?>(null) }
    val handler = remember(vm, browser) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                if (vm.openInApp(uri)) return
                when (Links.external(uri)) {
                    Links.External.Open -> runCatching { browser.openUri(uri) }
                    Links.External.Confirm -> external = uri
                    Links.External.Block -> Unit
                }
            }
        }
    }
    external?.let { link ->
        AlohaTheme(vm.view.display.theme) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { external = null },
                title = { Text(uiText.openAnotherApp) },
                text = { Text(link, maxLines = 5, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                confirmButton = { app.marumaru.ui.components.TextButton(onClick = {
                    external = null
                    runCatching { browser.openUri(link) }
                }) { Text(uiText.openLabel) } },
                dismissButton = { app.marumaru.ui.components.TextButton(onClick = { external = null }) { Text(uiText.cancel) } },
            )
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides handler) { AppContent(vm, openInbox, onInboxOpened) }
}

@Composable
private fun AppContent(vm: FeedViewModel, openInbox: String?, onInboxOpened: () -> Unit) {
    // Setup is always on black.
    SystemBars(if (vm.onboarding) ThemeMode.Dark else vm.view.display.theme)
    AlohaTheme(vm.view.display.theme) {
        vm.newNostrAccount?.let { key ->
            vm.accounts.firstOrNull { it.key == key }?.let { account ->
                app.marumaru.ui.screens.BackupKeyDialog(vm, account) { vm.newNostrAccount = null }
            }
        }
        var tab by rememberSaveable { mutableStateOf(Tab.Home) }
        val live = rememberFeedUpdates(vm)
        // Keep the header and You on the same profile, independent of posting preferences.
        val profile = vm.accounts.firstOrNull { it.key == vm.profileKey } ?: vm.accounts.firstOrNull()
        var sheetOpen by rememberSaveable { mutableStateOf(false) }
        var sheetPage by rememberSaveable { mutableStateOf(SheetPage.Display) }
        var inboxFilterOpen by rememberSaveable { mutableStateOf(false) }
        var scrollToTop by remember { mutableIntStateOf(0) }
        val snackbar = remember { SnackbarHostState() }
        val top = vm.stack.lastOrNull()
        val scope = rememberCoroutineScope()
        var alertError by remember(openInbox) { mutableStateOf<String?>(null) }
        LaunchedEffect(openInbox) {
            val target = openInbox ?: return@LaunchedEffect
            sheetOpen = false
            inboxFilterOpen = false
            // Cover the current route so an edit or reading position survives a notification tap.
            val fromTabs = vm.stack.isEmpty()
            if (target.isNotEmpty()) alertError = vm.openAlert(target)
            if (alertError == null) {
                if (fromTabs || target.isEmpty()) tab = Tab.Inbox
                onInboxOpened()
            }
        }

        val version = appVersion()
        LaunchedEffect(Unit) { vm.checkForUpdate(version) }

        LaunchedEffect(vm.message, vm.undo) {
            val pending = vm.undo
            vm.message?.let {
                val undo = pending?.takeIf { u -> u.first == it }?.second
                val tapped = snackbar.showSnackbar(it, uiText.undo.takeIf { undo != null }, duration = if (undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
                vm.message = null
                if (tapped == SnackbarResult.ActionPerformed) undo?.invoke()
            }
            pending?.let { vm.finishUndo(it.second) }
        }
        // Writing covers the tabs like any other screen, so it closes like one.
        val open: (Tab) -> Unit = { t -> if (t == Tab.Compose) vm.push(Route.Compose(null)) else tab = t }
        // Each tab keeps its place (scroll, search, page) while you're on another.
        val places = rememberSaveableStateHolder()
        // Keep editors mounted while resolving the target. A stale alert never opens the combined inbox.
        if (!openInbox.isNullOrEmpty()) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = onInboxOpened,
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    val failure = alertError
                    if (failure == null) LateLoading()
                    else EmptyScreen(failure, actions = listOf(EmptyScreenAction(uiText.close, Ix.Close, onInboxOpened)))
                }
            }
        }
        vm.needAccount?.let { why ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { vm.needAccount = null },
                title = { Text(uiText.signIn) },
                text = { Text(why) },
                confirmButton = { app.marumaru.ui.components.TextButton(onClick = { vm.needAccount = null; vm.push(Route.Accounts) }) { Text(uiText.addAccount) } },
                dismissButton = { app.marumaru.ui.components.TextButton(onClick = { vm.needAccount = null }) { Text(uiText.notNow) } },
            )
        }
        BackHandler(enabled = top == null && tab != Tab.Home) { tab = Tab.Home }

        // Custom bars handle the keyboard and home indicator themselves. Keep their controls
        // clear of the notch in either landscape orientation, leaving full-screen media edge to edge.
        val insetSides = iosNavigation && top !is Route.MediaOf && top !is Route.Watch && top !is Route.YouTube
        val sides = if (insetSides) Modifier
            .background(if (vm.onboarding) Color.Black else MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)) else Modifier
        Box(Modifier.fillMaxSize().then(sides)) {
            // While a screen covers the tabs, their videos stop (or you'd hear two at once).
            if (vm.onboarding) OnboardingScreen(vm) else androidx.compose.runtime.CompositionLocalProvider(LocalCovered provides (top != null || sheetOpen || vm.needAccount != null)) {
            Scaffold(
                // What's covered isn't read out, or offered to a screen reader, under the screen over it.
                modifier = if (top != null) Modifier.clearAndSetSemantics { } else Modifier,
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    NavBar(
                        current = tab,
                        news = if (vm.inboxHasNew) Tab.Inbox else null,
                        onTap = { t -> if (t == tab && t == Tab.Home) scrollToTop++ else open(t) },
                        onLongPress = { t ->
                            open(t)
                            when (t) {
                                Tab.Home -> sheetOpen = true
                                Tab.Inbox -> inboxFilterOpen = true
                                else -> Unit
                            }
                        },
                    )
                },
            ) { pad ->
                places.SaveableStateProvider(tab.name) {
                    when (tab) {
                        Tab.Home -> HomeScreen(vm, profile, pad, scrollToTop, live, onOpenSheet = { sheetOpen = true }, onAddAccount = { vm.push(Route.Accounts) })
                        Tab.Discover -> DiscoverScreen(vm, pad)
                        Tab.Compose -> Unit // opens over the tabs
                        Tab.Inbox -> InboxScreen(vm, pad, inboxFilterOpen, { inboxFilterOpen = it }, onAddAccount = { vm.push(Route.Accounts) })
                        Tab.Settings -> SettingsScreen(vm, pad)
                    }
                }
            }
            }

            RouteStack(vm.stack.toList(), onBack = { if (vm.stack.lastOrNull() === top) vm.pop() }) { top ->
                when (top) {
                    is Route.ThreadOf -> ThreadScreen(vm, top.post)
                    is Route.ProfileOf -> ProfileScreen(vm, top.ref, top.known)
                    is Route.Compose -> ComposeScreen(vm, top.replyTo, top.quote, top.editing, onClose = { vm.pop() }, onAddAccount = { vm.push(Route.Accounts) }, startText = top.text, startCommunity = top.community, startGroup = top.group, only = top.only, photos = top.photos, draftId = top.draftId,
                        // Written from the tabs: to the feed, to see it.
                        onPosted = { if (vm.stack.isEmpty()) { tab = Tab.Home; scope.launch { withFrameNanos { }; scrollToTop++ } } })
                    is Route.MediaOf -> MediaViewer(vm, top.post, top.index, top.coverSensitive)
                    Route.You -> YouScreen(vm, profile, vm::selectProfile)
                    Route.Accounts -> AccountsScreen(vm)
                    Route.Feeds -> FeedsScreen(vm)
                    is Route.ShowcaseOf -> ShowcaseScreen(vm, top.showcase)
                    is Route.GroupAdmin -> GroupAdminScreen(vm, top.showcase)
                    Route.Moderation -> ModerationScreen(vm)
                    Route.SmartFilters -> SmartFiltersScreen(vm)
                    Route.Appearance -> AppearanceScreen(vm)
                    Route.Trusted -> TrustedScreen(vm)
                    is Route.AddNetwork -> AddNetworkScreen(vm, top)
                    is Route.ResetPassword -> ResetPasswordScreen(vm, top.host, top.user)
                    Route.BrowseServers -> BrowseServersScreen(vm)
                    Route.CommentRules -> CommentRulesScreen(vm)
                    Route.ForYouSettings -> ForYouScreen(vm)
                    is Route.ForYouPart -> ForYouPartScreen(vm, top.part)
                    Route.LocalFollows -> LocalFollowsScreen(vm)
                    Route.Translation -> TranslationScreen(vm)
                    is Route.Tag -> TagScreen(vm, top.tag, top.network)
                    is Route.ConnectionsOf -> ConnectionsScreen(vm, top.ref, top.name, top.kind)
                    is Route.Reader -> ReaderScreen(vm, top.url, top.feed)
                    is Route.Wiki -> WikiScreen(vm, top.host, top.title)
                    is Route.OpenLink -> OpenLinkScreen(vm, top)
                    is Route.YouTube -> YoutubeScreen(vm, top.id)
                    is Route.Watch -> WatchScreen(vm, top.post, top.index, snackbarVisible = snackbar.currentSnackbarData != null)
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

            val statusPosition = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(bottom = 88.dp)
            if (!vm.onboarding && top !is Route.Compose && top !is Route.MediaOf && top !is Route.Watch && top !is Route.YouTube) {
                OutboxStatus(vm, statusPosition, snackbar.currentSnackbarData != null)
            }
            SnackbarHost(snackbar, statusPosition) { m ->
                // Flat: Material's own message has a shadow.
                Surface(Modifier.padding(12.dp).fillMaxWidth(), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(m.visuals.message, Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyMedium)
                        m.visuals.actionLabel?.let { label ->
                            Text(label, Modifier.clickable(role = Role.Button) { m.performAction() }.padding(horizontal = 16.dp, vertical = 14.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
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

/** Post opens a composer. It never becomes the selected destination. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NavBar(current: Tab, news: Tab? = null, onTap: (Tab) -> Unit, onLongPress: (Tab) -> Unit) {
    val c = MaterialTheme.colorScheme
    val ios = iosNavigation
    val tabs = Tab.entries.filter { it != Tab.Discover || Has.discover }
    val labels = tabs.map { it.label }
    val labelStyle = androidx.compose.material3.LocalTextStyle.current.copy(
        lineHeight = if (ios) 13.sp else 16.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    val measure = androidx.compose.ui.text.rememberTextMeasurer()
    BoxWithConstraints(
        Modifier.fillMaxWidth().background(if (ios) c.background else c.surfaceContainerLow)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        // Keep all icons on one baseline. Share surplus space before reducing the labels together.
        val width = constraints.maxWidth
        val fit = remember(width, labels, labelStyle, density, measure, ios) {
            val normal = if (ios) 11 else 12
            val smallest = (normal / density.fontScale).let { kotlin.math.ceil(it).toInt().coerceIn(9, normal) }
            val minimum = with(density) { (if (ios) 44.dp else 58.dp).roundToPx() }
            val gap = with(density) { 8.dp.roundToPx() }
            (normal downTo smallest).firstNotNullOfOrNull { size ->
                val style = labelStyle.copy(fontSize = size.sp)
                val widths = labels.map { measure.measure(it, style, maxLines = 1).size.width + gap }
                tabWidths(width, minimum, widths)?.let { style to it }
            }
        }
        if (ios) HorizontalDivider(thickness = 0.5.dp, color = c.outline)
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (ios) 54.dp else 72.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, t ->
                val post = t == Tab.Compose
                val active = t == current && !post
                val menu = t == Tab.Home || t == Tab.Inbox
                val source = remember(t) { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                val tint = if (active) c.mainText else c.onSurfaceVariant
                Column(
                    Modifier.weight(fit?.second?.get(index) ?: 1f)
                        .semantics {
                            if (!post) selected = active
                            if (t == news) stateDescription = uiText.newLabel
                        }
                        .combinedClickable(
                            interactionSource = source, indication = null,
                            role = if (post) Role.Button else Role.Tab,
                            onClickLabel = if (post) uiText.newPost else uiText.openTab(t.label),
                            onLongClickLabel = t.longPress.takeIf { menu },
                            onClick = { onTap(t) },
                            // combinedClickable already performs the platform long-press feedback.
                            onLongClick = if (!menu) null else ({ onLongPress(t) }),
                        )
                        .heightIn(min = if (ios) 54.dp else 72.dp)
                        .alpha(if (!pressed) 1f else if (ios) .55f else .72f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (ios) 1.dp else 3.dp, Alignment.CenterVertically),
                ) {
                    val indicator = if (ios) Modifier else Modifier.size(58.dp, 32.dp)
                        .background(if (active) c.main.copy(alpha = .15f) else Color.Transparent, CircleShape)
                    Box(indicator, contentAlignment = Alignment.Center) {
                        Box {
                            Icon(if (active) t.selectedIcon else t.icon, if (fit == null) t.label else null, Modifier.size(if (ios) 25.dp else 24.dp), tint)
                            if (t == news) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(c.background, CircleShape).padding(1.5.dp).background(c.mainText, CircleShape))
                        }
                    }
                    if (fit != null) Text(
                        t.label, color = tint, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        style = fit.first,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** Keep the three main tabs and at most one selected private network ready. FeedPage still owns
 * polling, so leaving Home cancels every outstanding check. Never save posts in the activity bundle. */
@Composable
private fun rememberFeedUpdates(vm: FeedViewModel): Map<String, FeedUpdates> {
    val selected by remember(vm) {
        androidx.compose.runtime.derivedStateOf {
            vm.homeTabs.getOrNull(vm.homePage)?.takeIf { it.source?.network == Network.Private && it.source.kind == "network" }
        }
    }
    return listOfNotNull(FollowingTab, AllTab, ForYouTab, selected).associate { tab ->
        val version by remember(vm, tab.key) { androidx.compose.runtime.derivedStateOf { vm.feed(tab).version } }
        val follows = if (tab == AllTab) null else vm.localFollows
        val updates = remember(vm, tab.key, vm.feedGeneration, version, vm.profileKey, vm.filter, vm.checkRevision, vm.view.display, vm.browseHosts, follows) {
            vm.updatesFor(tab)
        }
        androidx.compose.runtime.DisposableEffect(updates) { onDispose { updates.retire() } }
        tab.key to updates
    }
}

/** Home: the app bar, then Following / All tabs that swipe sideways. */
@Composable
private fun HomeScreen(
    vm: FeedViewModel, profile: Account?, bottom: PaddingValues, scrollToTop: Int,
    live: Map<String, FeedUpdates>, onOpenSheet: () -> Unit, onAddAccount: () -> Unit,
) {
    val tabs = vm.homeTabs
    // Remember the open tab across bottom-tab switches, which dispose this screen.
    val still = reduceMotion()
    val pager = remember { androidx.compose.foundation.pager.PagerState(vm.homePage.coerceAtMost(tabs.lastIndex)) { vm.homeTabs.size } }
    LaunchedEffect(pager.currentPage) { vm.homePage = pager.currentPage }
    val scope = rememberCoroutineScope()
    val refresh = remember(tabs.map { it.key }) { tabs.associate { it.key to HeaderRefresh() } }
    val currentTab = tabs[pager.currentPage.coerceIn(tabs.indices)]
    // Only what this button's sheet changes: blocks and hidden languages have their own places in Settings.
    val filtered = vm.filter.let { f -> FilterSpec().let { d -> f.networks != d.networks || f.reposts != d.reposts || f.replies != d.replies || f.mediaOnly != d.mediaOnly } }

    Scaffold(
        modifier = Modifier.padding(bottom),
        topBar = {
            Column {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.statusBars).height(56.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onOpenSheet) {
                        Icon(Ix.Filter, uiText.filterAndDisplay, tint = if (filtered) MaterialTheme.colorScheme.mainText else MaterialTheme.colorScheme.onSurface)
                    }
                    LogoName(refresh.getValue(currentTab.key), Modifier.weight(1f))
                    IconButton(onClick = { vm.push(Route.You) }) {
                        Portrait(profile, Modifier.size(32.dp).clip(CircleShape), profile?.let { uiText.youHandle(it.handle) } ?: uiText.you)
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
                            onClick = { scope.launch { if (still) pager.scrollToPage(i) else pager.animateScrollToPage(i) } },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    t.source?.takeIf { it.account != CustomFeed.CUSTOM }?.let { NetworkLogo(it.network, Modifier.size(16.dp)) }
                                    // The same feed from two accounts: whose it is tells them apart.
                                    val whose = t.source?.let { s -> vm.account(s.account)?.handle }?.takeIf { tabs.count { o -> o.title == t.title } > 1 }
                                    TabText(if (whose != null) "${t.title} $whose" else t.title)
                                }
                            },
                            unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
    ) { pad ->
        HorizontalPager(pager, Modifier.fillMaxSize().padding(pad), key = { tabs.getOrNull(it)?.key ?: it }) { page ->
            val t = tabs.getOrNull(page) ?: return@HorizontalPager
            val current = page == pager.currentPage && page == pager.settledPage
            val updates = live[t.key] ?: remember(t.key) { FeedUpdates { false } }
            FeedPage(vm, t, scrollToTop, current, refresh.getValue(t.key), updates, onOpenSheet, onAddAccount)
        }
    }
}

@Composable
private fun FeedPage(vm: FeedViewModel, tab: HomeTab, homeTaps: Int, current: Boolean, refresh: HeaderRefresh, updates: FeedUpdates, onOpenSheet: () -> Unit, onAddAccount: () -> Unit) {
    // Up to the top when Home is tapped while this page is showing; not when you only come back to it.
    var scrollToTop by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableIntStateOf(homeTaps) }
    LaunchedEffect(homeTaps) { if (homeTaps != lastTap) { lastTap = homeTaps; if (current) scrollToTop++ } }
    val state = vm.feed(tab)
    // Pinned feeds load the first time their tab is shown.
    LaunchedEffect(tab.key, vm.feedGeneration, vm.browseHosts, if (tab == ForYouTab) vm.profileKey else null) {
        vm.restoreFeed(tab)
        if (!state.loaded && !state.loading && (tab != FollowingTab || vm.accounts.isNotEmpty() || vm.localFollows.isNotEmpty())) {
            vm.refresh(tab)
        }
    }
    val visible = current && !LocalCovered.current
    if (visible) CustomFeedExpansion(vm, tab)
    if (visible && tab == ForYouTab) {
        // A pull can finish after a thread, another tab or a background transition.
        androidx.lifecycle.compose.LifecycleResumeEffect(vm) {
            val visit = Any()
            vm.visibleForYou = visit
            onPauseOrDispose { if (vm.visibleForYou === visit) vm.visibleForYou = null }
        }
    }
    val active = visible && state.loaded && !state.loading && updates.isCurrent()
    if (active && vm.canPrepareFeed) {
        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(updates, lifecycle) {
            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { vm.prepareUpdates(tab, updates) }
        }
    }
    val available by remember(updates) {
        androidx.compose.runtime.derivedStateOf { vm.readyUpdates(tab, updates).isNotEmpty() }
    }
    // A deliberate reveal opens on the new first row, even if the reader was pages down.
    var revealId by remember(tab.key) { mutableIntStateOf(0) }
    fun reveal(): Boolean {
        if (!vm.revealUpdates(tab, updates)) return false
        scrollToTop = 0
        revealId++
        return true
    }
    Column(Modifier.fillMaxSize()) {
        // A thumbnail or classification can update the post list while the request is still running.
        var pulled by remember(tab.key) { mutableStateOf(false) }
        LaunchedEffect(pulled, state.loading, current) {
            if (pulled && (!state.loading || !current)) pulled = false
            if (!current) refresh.pull?.cancelDrag()
        }
        if (state.errors.isNotEmpty() && !state.loading && state.posts.isNotEmpty()) {
            state.updatedAt?.let { time ->
                val stamp = app.marumaru.ui.screens.timeLabel(
                    kotlin.time.Instant.fromEpochMilliseconds(time), app.marumaru.model.TimeStyle.Absolute,
                )
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(uiText.feedLastUpdated(stamp), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    app.marumaru.ui.components.TextButton(onClick = { vm.refresh(tab, force = true) }) { Text(uiText.retry) }
                }
            }
        }
        RefreshBox(
            isRefreshing = pulled && state.loading,
            onRefresh = { if (!reveal()) { pulled = true; vm.refresh(tab, force = true) } },
            modifier = Modifier.fillMaxSize(),
            header = refresh,
        ) {
            // For you is already ranked; everything else follows the chosen sort.
            // Feeds are stored in display order (see FeedViewModel.inOrder), so new posts never reshuffle them.
            val matching = remember(state.posts, vm.filter) { state.posts.filtered(vm.filter, keepOrder = true) }
            // Late picture checks keep their place. Explicit changes of sort start a new order.
            val posts = androidx.compose.runtime.key(tab.key, vm.feedGeneration, if (tab == ForYouTab) null else vm.filter.sort) {
                rememberSteady(matching, state.leadIds, state.settledTail)
            }
            val pending = remember(state.posts) { state.posts.any { it.picturesPending } }
            when {
                tab == FollowingTab && vm.accounts.isEmpty() && vm.localFollows.isEmpty() -> EmptyScreen(
                    if (Has.deviceFollows) uiText.emptyFollowingLocal else uiText.emptyFollowing,
                    actions = listOfNotNull(EmptyScreenAction(uiText.followSomeone, Ix.UserAdd) { vm.push(Route.LocalFollows) }.takeIf { Has.deviceFollows }, EmptyScreenAction(uiText.addAccount, Ix.Accounts, onAddAccount)),
                )
                // A fast failure is provisional until every source has answered.
                posts.isEmpty() && state.loading -> { if (!pulled) LateLoading() }
                posts.isEmpty() && state.pageFailures.isNotEmpty() -> NothingHere(vm, "", state.pageFailures.values.toList()) {
                    vm.loadMore(tab, retry = true)
                }
                posts.isEmpty() && matching.isEmpty() && state.hasMore && !state.loading ->
                    PostFeed(vm, posts, vm.view.display, vm.filter.cw, resetKey = state.version,
                        onLoadMore = { vm.loadMore(tab) }, loadingMore = state.loadingMore,
                        current = current, pageInfo = PageInfo(true, vm.pageLatencyMs(tab), state.completedPages, current))
                state.posts.isEmpty() && state.errors.isNotEmpty() -> NothingHere(vm, "", state.errors) { vm.refresh(tab, force = true) }
                state.posts.isEmpty() -> EmptyScreen(
                    when {
                        !state.loaded -> uiText.pullDownToLoad
                        tab == ForYouTab -> uiText.youreAllCaughtUpPullRefresh
                        else -> uiText.nothingHereYet
                    },
                    actions = listOf(EmptyScreenAction(uiText.retry, Ix.Refresh) { vm.refresh(tab, force = true) }),
                )
                // Posts that match but whose pictures are still being checked: in a feed of pictures that can take a while.
                posts.isEmpty() && matching.isNotEmpty() -> LateLoading()
                posts.isEmpty() -> EmptyScreen(
                    uiText.nothingMatchesYourFilters,
                    actions = listOf(EmptyScreenAction(uiText.filters, Ix.Filter, onOpenSheet)),
                )
                else -> PostFeed(
                    vm, posts, vm.view.display, vm.filter.cw, scrollToTop = scrollToTop,
                    onLoadMore = { vm.loadMore(tab) }, loadingMore = state.loadingMore,
                    groupCopies = true, forYou = tab == ForYouTab,
                    onSeen = if (tab == ForYouTab) vm::seen else { post -> vm.markSeen(tab, post) },
                    onDwell = if (tab == ForYouTab) vm::dwelled else null,
                    resetKey = state.version, revealId = revealId, onScrolling = updates::scrolling,
                    current = current, pageRetry = vm.pageRetry(tab),
                    pageInfo = PageInfo(state.hasMore || pending, vm.pageLatencyMs(tab), state.completedPages, current && !state.loading),
                )
            }
            if (active && available) {
                Surface(
                    onClick = { reveal() },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                    shape = CircleShape, color = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        Modifier.heightIn(min = 44.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Ix.ArrowUp, null, Modifier.size(16.dp))
                        Text(if (tab == ForYouTab) uiText.morePosts else uiText.newPosts, style = MaterialTheme.typography.labelLarge)
                    }
                }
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
            error?.let { EmptyScreen(it, actions = listOf(EmptyScreenAction(uiText.openInBrowser, Ix.Open) { vm.pop(); runCatching { uri.openUri(route.url) } })) } ?: Loading()
        }
    }
}
