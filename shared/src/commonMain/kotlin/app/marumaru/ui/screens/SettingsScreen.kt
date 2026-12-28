package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.components.PreferencePicker
import app.marumaru.ui.components.Preferences
import app.marumaru.model.publicNetworks
import app.marumaru.config.Has
import app.marumaru.config.Brand
import app.marumaru.ui.platform.appVersion
import app.marumaru.ui.platform.rememberNotificationPermission
import app.marumaru.ui.platform.rememberOpenExternally
import app.marumaru.features.Browse
import app.marumaru.features.Feeds
import app.marumaru.features.Lang
import app.marumaru.features.Messages
import app.marumaru.features.Moderation
import app.marumaru.features.Servers
import app.marumaru.features.Updates
import app.marumaru.model.CommentRules
import app.marumaru.model.CwMode
import app.marumaru.model.Emotions
import app.marumaru.model.Network
import app.marumaru.model.ThemeMode
import app.marumaru.model.Topics
import app.marumaru.model.threadsDomains
import app.marumaru.net.get
import app.marumaru.ui.state.Background
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.components.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.SwitchPreferenceWidget
import app.marumaru.ui.components.TextPreferenceWidget


/** Accounts, display and content preferences shared by all feeds. */
@Composable
fun SettingsScreen(vm: FeedViewModel, bottom: PaddingValues) {
    val version = appVersion()
    var showLicenses by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val openExternally = rememberOpenExternally()
    Scaffold(Modifier.padding(bottom), topBar = { if (!iosNavigation) AppBar(title = uiText.settings) }) { pad ->
        Preferences(pad, largeTitle = uiText.settings) {
            section(uiText.accountsAndFeeds)
            item {
                TextPreferenceWidget(
                    title = uiText.accounts,
                    subtitle = if (vm.accounts.isEmpty()) uiText.notSignedIn else vm.accounts.joinToString(", ") { it.handle },
                    icon = Ix.Accounts,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Accounts) },
                )
            }
            if (Has.deviceFollows) item {
                TextPreferenceWidget(
                    title = uiText.followingOnThisDevice,
                    subtitle = if (vm.localFollows.isEmpty()) uiText.followAnyoneAnyServerNoAccount else uiText.countPeople(vm.localFollows.size),
                    icon = Ix.UserAdd,
                    disclosure = true, onPreferenceClick = { vm.push(Route.LocalFollows) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = uiText.homeFeeds,
                    subtitle = if (iosNavigation && vm.pinned.isEmpty()) null else if (vm.pinned.isEmpty()) uiText.addAndArrangeHomeTabs else uiText.countPinnedToHome(vm.pinned.size),
                    icon = Ix.Feeds,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Feeds) },
                )
            }
            if (Has.forYou) item {
                TextPreferenceWidget(
                    title = uiText.forYou,
                    subtitle = if (iosNavigation) null else uiText.seeChangeWhatItsBased,
                    icon = Ix.Magic,
                    disclosure = true, onPreferenceClick = { vm.push(Route.ForYouSettings) },
                )
            }
            if (Has.publicNetworks) item {
                TextPreferenceWidget(
                    title = uiText.browseWithoutAnAccount,
                    subtitle = if (iosNavigation) null else uiText.serversRelaysNetworksHaventSigned,
                    icon = Ix.Server,
                    disclosure = true, onPreferenceClick = { vm.push(Route.BrowseServers) },
                )
            }
            section(uiText.display)
            item {
                val t = vm.view.display.theme
                TextPreferenceWidget(
                    title = uiText.appearance,
                    trailingValue = when (t) { ThemeMode.System -> uiText.system; ThemeMode.Light -> uiText.light; ThemeMode.Dark -> uiText.dark; ThemeMode.AMOLED -> uiText.black },
                    subtitle = if (iosNavigation) null else uiText.themeTextSize(when (t) { ThemeMode.System -> uiText.matchSystem; ThemeMode.Light -> uiText.light; ThemeMode.Dark -> uiText.dark; ThemeMode.AMOLED -> uiText.blackAMOLED }, vm.view.display.textSize),
                    icon = Ix.Brush,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Appearance) },
                )
            }
            item {
                var open by remember { mutableStateOf(false) }
                TextPreferenceWidget(
                    title = uiText.autoplayVideos,
                    subtitle = if (iosNavigation) uiText.mutedInTheFeed else uiText.mutedAutoplay(vm.autoplay.label),
                    trailingValue = vm.autoplay.label,
                    icon = Ix.Video,
                    onPreferenceClick = { open = true },
                )
                if (open) PreferencePicker(
                    uiText.autoplayVideos, AutoplayMode.entries, vm.autoplay, { it.label }, { open = false }, vm::changeAutoplay,
                )
            }
            if (Network.Misskey in publicNetworks) item {
                SwitchPreferenceWidget(
                    title = uiText.showEmojiReactions,
                    subtitle = uiText.emojiPeopleReactMisskeyItsForks,
                    icon = Ix.Emoji,
                    checked = vm.showReactions,
                    onCheckedChanged = vm::changeShowReactions,
                )
            }
            section(uiText.content)
            if (Has.client.sensitiveContent) item {
                SwitchPreferenceWidget(
                    title = uiText.showSensitiveContent,
                    subtitle = uiText.postsMediaMarkedNSFWSensitive,
                    icon = Ix.Eye,
                    checked = vm.filter.showSensitive,
                    onCheckedChanged = { vm.updateFilter(vm.filter.copy(showSensitive = it)) },
                )
            }
            if (Has.client.sensitiveContent) item {
                SwitchPreferenceWidget(
                    title = uiText.blurSensitiveMedia,
                    subtitle = uiText.coverItUntilTapped,
                    icon = Ix.Blur,
                    checked = vm.views.all { it.display.blurSensitive },
                    enabled = vm.filter.showSensitive,
                    onCheckedChanged = { on -> vm.setBlurEverywhere(on) },
                )
            }
            item {
                var open by remember { mutableStateOf(false) }
                val cw = vm.filter.cw
                val label = { m: CwMode -> when (m) { CwMode.Collapse -> uiText.collapseBehindATap; CwMode.Show -> uiText.show; CwMode.Hide -> uiText.hideThosePosts } }
                TextPreferenceWidget(title = uiText.contentWarnings, subtitle = if (iosNavigation) null else label(cw),
                    trailingValue = when (cw) { CwMode.Collapse -> uiText.collapse; CwMode.Show -> uiText.show; CwMode.Hide -> uiText.hide }, icon = Ix.Danger, onPreferenceClick = { open = true })
                if (open) PreferencePicker(
                    uiText.contentWarnings, CwMode.entries, cw, label, { open = false }, { vm.updateFilter(vm.filter.copy(cw = it)) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = uiText.languages,
                    subtitle = if (vm.filter.hiddenLanguages.isEmpty()) uiText.hidePostsByLanguage else uiText.hidingLanguages(vm.filter.hiddenLanguages.joinToString(", ") { Lang.name(it) }),
                    icon = Ix.Language,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Languages) },
                )
            }
            if (Brand.TOPICS || Brand.PICTURE_CHECKS) item {
                val hidden = vm.filter.hiddenTopics.size + vm.filter.hiddenEmotions.size
                TextPreferenceWidget(
                    title = uiText.topicsAndEmotions,
                    subtitle = when {
                        !vm.understandPosts -> uiText.offLabel
                        vm.filter.accountContent.values.any { it.hasLabels } -> uiText.accountFiltersActive
                        hidden > 0 -> uiText.moderationSummary((vm.filter.hiddenEmotions.map { Emotions[it] } + vm.filter.hiddenTopics.map { Topics[it] }).joinToString(", ").lowercase())
                        else -> uiText.hidePostsCommentsByTopicEmotion
                    },
                    icon = Ix.Magic,
                    disclosure = true, onPreferenceClick = { vm.push(Route.SmartFilters) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = uiText.mutedAndBlocked,
                    subtitle = listOfNotNull(
                        (vm.filter.muted.size + vm.filter.accountContent.values.sumOf { it.muted.size }).takeIf { it > 0 }?.let { uiText.countWords(it) },
                        vm.filter.hiddenPeople.size.takeIf { it > 0 }?.let { uiText.countPeople(it) },
                        vm.filter.blockedDomains.size.takeIf { it > 0 }?.let { uiText.countServers(it) },
                    ).joinToString(", ").ifEmpty { uiText.mutedWordsPeopleAndServers },
                    icon = Ix.Shield,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Moderation) },
                )
            }
            if (Has.fediverse) item {
                val shown = threadsDomains.none { it in vm.filter.blockedDomains }
                SwitchPreferenceWidget(
                    title = uiText.showThreadsAccounts,
                    subtitle = uiText.threadsHint,
                    icon = Ix.Global,
                    checked = shown,
                    onCheckedChanged = { on ->
                        vm.updateFilter(vm.filter.copy(blockedDomains = if (on) vm.filter.blockedDomains - threadsDomains else vm.filter.blockedDomains + threadsDomains))
                    },
                )
            }
            item {
                TextPreferenceWidget(
                    title = uiText.commentRules,
                    subtitle = if (vm.commentRules.on) uiText.rulesOnAction(vm.commentRules.action.label.lowercase()) else uiText.noPicturesLinksTopicsEmotionsDont,
                    icon = Ix.Messages,
                    disclosure = true, onPreferenceClick = { vm.push(Route.CommentRules) },
                )
            }
            if (Brand.TRANSLATION) section(uiText.translation)
            if (Brand.TRANSLATION) item {
                TextPreferenceWidget(
                    title = uiText.translation,
                    subtitle = if (vm.autoTranslate) uiText.automaticTranslationOn(Lang.name(vm.translateTo)) else uiText.automaticTranslationOff(Lang.name(vm.translateTo)),
                    icon = Ix.Translate,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Translation) },
                )
            }
            section(uiText.dataAndStorage)
            item {
                SwitchPreferenceWidget(
                    title = uiText.dataSaver,
                    subtitle = uiText.dataSaverSummary,
                    icon = Ix.ArrowDown,
                    checked = vm.dataSaver,
                    onCheckedChanged = vm::changeDataSaver,
                )
            }
            item {
                var confirm by remember { mutableStateOf(false) }
                TextPreferenceWidget(
                    title = uiText.clearImageCache,
                    subtitle = uiText.imageCacheSummary,
                    icon = Ix.Trash, onPreferenceClick = { confirm = true },
                )
                if (confirm) ConfirmDialog(
                    uiText.clearImageCache, uiText.clearImageCacheHint, uiText.clearImages,
                    { confirm = false }, vm::clearImageCache,
                )
            }
            if (Brand.NOTIFICATIONS) section(uiText.notifications)
            if (Brand.NOTIFICATIONS) item { NotificationsSwitch(vm) }
            section(uiText.about)
            item { TextPreferenceWidget(title = uiText.about, subtitle = "${Brand.NAME} $version", icon = Ix.Info) }
            if (Updates.supported) {
                item {
                    val new = vm.update
                    if (new != null) TextPreferenceWidget(
                        title = uiText.updateToVersion(new.version),
                        subtitle = uiText.installUpdateHint,
                        icon = Ix.ArrowDown,
                        onPreferenceClick = { openExternally(new.url) },
                    ) else TextPreferenceWidget(
                        title = uiText.checkForUpdatesNow,
                        icon = Ix.Refresh,
                        onPreferenceClick = { vm.checkForUpdate(version, asked = true) },
                    )
                }
                item {
                    SwitchPreferenceWidget(
                        title = uiText.lookForUpdates,
                        subtitle = uiText.asksGitHubNewVersionOnceDay,
                        icon = Ix.Clock,
                        checked = vm.updateChecks,
                        onCheckedChanged = { vm.changeUpdateChecks(it) },
                    )
                }
            }
            contactUri()?.let { address ->
                item {
                    var support by remember { mutableStateOf(false) }
                    TextPreferenceWidget(
                        title = uiText.contactSupport, subtitle = Brand.CONTACT.removePrefix("https://"),
                        icon = Ix.Messages, onPreferenceClick = { support = true },
                    )
                    if (support) SupportDialog(address) { support = false }
                }
            }
            // The app's own pages, each only where its address is set (config/app.properties).
            listOf(
                Triple(uiText.website, Brand.WEBSITE, Ix.Global),
                Triple(uiText.sourceCode, Brand.REPO.let { if (it.isEmpty()) "" else "https://github.com/$it" }, Ix.Link),
                Triple(uiText.reportABug, Brand.ISSUES, Ix.Flag),
                Triple(uiText.privacyPolicy, Brand.PRIVACY, Ix.Shield),
                Triple(uiText.terms, Brand.TERMS, Ix.Note),
                Triple(uiText.supportApp(Brand.NAME), if (iosNavigation) "" else Brand.SUPPORT, Ix.Heart),
            ).filter { it.second.isNotEmpty() }.forEach { (title, address, icon) ->
                item {
                    TextPreferenceWidget(
                        title = title,
                        subtitle = when (icon) {
                            Ix.Shield -> uiText.whatTheAppSendsAndWhere
                            Ix.Note -> null
                            else -> address.removePrefix("https://").removePrefix("mailto:").removeSuffix("/new")
                        },
                        icon = icon,
                        onPreferenceClick = { runCatching { uri.openUri(address) } },
                    )
                }
            }
            item {
                TextPreferenceWidget(
                    title = uiText.openSourceLicenses,
                    subtitle = if (showLicenses) uiText.licenseCredits else null,
                    icon = Ix.Document,
                    onPreferenceClick = { showLicenses = !showLicenses },
                )
            }
        }
    }
}

/** Turns on the background inbox check, asking for Android's notification permission first. */
@Composable
private fun NotificationsSwitch(vm: FeedViewModel) {
    val ask = rememberNotificationPermission { granted ->
        if (granted) vm.setNotifications(true) else vm.message = uiText.notificationPermissionHint(Brand.NAME)
    }
    SwitchPreferenceWidget(
        title = uiText.notifications,
        subtitle = uiText.timedInboxHint,
        icon = Ix.Notification,
        checked = vm.notificationsOn,
        onCheckedChanged = { on ->
            if (on) ask() else vm.setNotifications(on)
        },
    )
    if (Background.push != null && vm.notificationsOn && vm.accounts.any { it.network == Network.Private && it.host == Brand.PRIVATE_SERVER }) {
        SwitchPreferenceWidget(
            title = uiText.fasterNotifications,
            subtitle = uiText.fasterInboxPrivacy,
            icon = Ix.Notification,
            checked = vm.pushOn,
            onCheckedChanged = vm::setPrivatePush,
        )
    }
}

/** Where Alo-ha reads networks you haven't signed in to: a server per network, and Nostr's relays. */
@Composable
fun BrowseServersScreen(vm: FeedViewModel) {
    Scaffold(topBar = { AppBar(title = uiText.browseWithoutAnAccount, navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            items(publicNetworks.filter { it != Network.Bluesky && it != Network.Nostr }) { n ->
                TextPreferenceWidget(
                    title = n.label,
                    subtitle = if (vm.accounts.any { it.network == n }) uiText.browseFromAccount(Browse.host(n)) else uiText.browseFrom(Browse.host(n)),
                    icon = Ix.Server,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Servers(n, signUp = false)) },
                )
            }
            if (Network.Nostr in publicNetworks) item {
                TextPreferenceWidget(title = uiText.nostrRelays, subtitle = vm.relays.joinToString(", ") { it.removePrefix("wss://") }, icon = Ix.Server, disclosure = true, onPreferenceClick = { vm.push(Route.Relays) })
            }
        }
    }
}
