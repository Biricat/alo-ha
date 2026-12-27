package app.marumaru.ui.screens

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

private fun count(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

/** Accounts, display and content preferences shared by all feeds. */
@Composable
fun SettingsScreen(vm: FeedViewModel, bottom: PaddingValues) {
    val version = appVersion()
    var showLicenses by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val openExternally = rememberOpenExternally()
    Scaffold(Modifier.padding(bottom), topBar = { if (!iosNavigation) AppBar(title = "Settings") }) { pad ->
        Preferences(pad, largeTitle = "Settings") {
            section("Accounts and feeds")
            item {
                TextPreferenceWidget(
                    title = "Accounts",
                    subtitle = if (vm.accounts.isEmpty()) "Not signed in" else vm.accounts.joinToString(", ") { it.handle },
                    icon = Ix.Accounts,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Accounts) },
                )
            }
            if (Has.deviceFollows) item {
                TextPreferenceWidget(
                    title = "Following on this device",
                    subtitle = if (vm.localFollows.isEmpty()) "Follow anyone on any server, no account needed" else count(vm.localFollows.size, "person", "people"),
                    icon = Ix.UserAdd,
                    disclosure = true, onPreferenceClick = { vm.push(Route.LocalFollows) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Home feeds",
                    subtitle = if (iosNavigation && vm.pinned.isEmpty()) null else if (vm.pinned.isEmpty()) "Add and arrange Home tabs" else "${vm.pinned.size} pinned to Home",
                    icon = Ix.Feeds,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Feeds) },
                )
            }
            if (Has.forYou) item {
                TextPreferenceWidget(
                    title = "For you",
                    subtitle = if (iosNavigation) null else "See and change what it's based on",
                    icon = Ix.Magic,
                    disclosure = true, onPreferenceClick = { vm.push(Route.ForYouSettings) },
                )
            }
            if (Has.publicNetworks) item {
                TextPreferenceWidget(
                    title = "Browse without an account",
                    subtitle = if (iosNavigation) null else "Servers and relays for networks you haven't signed in to",
                    icon = Ix.Server,
                    disclosure = true, onPreferenceClick = { vm.push(Route.BrowseServers) },
                )
            }
            section("Display")
            item {
                val t = vm.view.display.theme
                TextPreferenceWidget(
                    title = "Appearance",
                    trailingValue = when (t) { ThemeMode.System -> "System"; ThemeMode.Light -> "Light"; ThemeMode.Dark -> "Dark"; ThemeMode.AMOLED -> "Black" },
                    subtitle = if (iosNavigation) null else when (t) { ThemeMode.System -> "Match system"; ThemeMode.Light -> "Light"; ThemeMode.Dark -> "Dark"; ThemeMode.AMOLED -> "Black (AMOLED)" } + " · text ${vm.view.display.textSize} sp",
                    icon = Ix.Brush,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Appearance) },
                )
            }
            item {
                var open by remember { mutableStateOf(false) }
                TextPreferenceWidget(
                    title = "Autoplay videos",
                    subtitle = if (iosNavigation) "Muted in the feed" else vm.autoplay.label + " · muted, in the feed",
                    trailingValue = vm.autoplay.label,
                    icon = Ix.Video,
                    onPreferenceClick = { open = true },
                )
                if (open) PreferencePicker(
                    "Autoplay videos", AutoplayMode.entries, vm.autoplay, { it.label }, { open = false }, vm::changeAutoplay,
                )
            }
            if (Network.Misskey in publicNetworks) item {
                SwitchPreferenceWidget(
                    title = "Show emoji reactions",
                    subtitle = "The emoji people react with on Misskey and its forks",
                    icon = Ix.Emoji,
                    checked = vm.showReactions,
                    onCheckedChanged = vm::changeShowReactions,
                )
            }
            section("Content")
            item {
                SwitchPreferenceWidget(
                    title = "Show sensitive content",
                    subtitle = "Posts and media marked NSFW or sensitive",
                    icon = Ix.Eye,
                    checked = vm.filter.showSensitive,
                    onCheckedChanged = { vm.updateFilter(vm.filter.copy(showSensitive = it)) },
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = "Blur sensitive media",
                    subtitle = "Cover it until tapped",
                    icon = Ix.Blur,
                    checked = vm.views.all { it.display.blurSensitive },
                    enabled = vm.filter.showSensitive,
                    onCheckedChanged = { on -> vm.setBlurEverywhere(on) },
                )
            }
            item {
                var open by remember { mutableStateOf(false) }
                val cw = vm.filter.cw
                val label = { m: CwMode -> when (m) { CwMode.Collapse -> "Collapse behind a tap"; CwMode.Show -> "Show"; CwMode.Hide -> "Hide those posts" } }
                TextPreferenceWidget(title = "Content warnings", subtitle = if (iosNavigation) null else label(cw),
                    trailingValue = when (cw) { CwMode.Collapse -> "Collapse"; CwMode.Show -> "Show"; CwMode.Hide -> "Hide" }, icon = Ix.Danger, onPreferenceClick = { open = true })
                if (open) PreferencePicker(
                    "Content warnings", CwMode.entries, cw, label, { open = false }, { vm.updateFilter(vm.filter.copy(cw = it)) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Languages",
                    subtitle = if (vm.filter.hiddenLanguages.isEmpty()) "Hide posts by language" else "Hiding " + vm.filter.hiddenLanguages.joinToString(", ") { Lang.name(it) },
                    icon = Ix.Language,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Languages) },
                )
            }
            if (Brand.TOPICS || Brand.PICTURE_CHECKS) item {
                val hidden = vm.filter.hiddenTopics.size + vm.filter.hiddenEmotions.size
                TextPreferenceWidget(
                    title = "Topics and emotions",
                    subtitle = when {
                        !vm.understandPosts -> "Off"
                        hidden > 0 -> "Hiding " + (vm.filter.hiddenEmotions.map { Emotions[it] } + vm.filter.hiddenTopics.map { Topics[it] }).joinToString(", ").lowercase()
                        else -> "Hide posts and comments by topic, emotion or picture"
                    },
                    icon = Ix.Magic,
                    disclosure = true, onPreferenceClick = { vm.push(Route.SmartFilters) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Muted and blocked",
                    subtitle = listOfNotNull(
                        vm.filter.muted.size.takeIf { it > 0 }?.let { count(it, "word", "words") },
                        vm.filter.hiddenPeople.size.takeIf { it > 0 }?.let { count(it, "person", "people") },
                        vm.filter.blockedDomains.size.takeIf { it > 0 }?.let { count(it, "server", "servers") },
                    ).joinToString(", ").ifEmpty { "Muted words, people and servers" },
                    icon = Ix.Shield,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Moderation) },
                )
            }
            if (Has.fediverse) item {
                val shown = threadsDomains.none { it in vm.filter.blockedDomains }
                SwitchPreferenceWidget(
                    title = "Show Threads accounts",
                    subtitle = "People on Meta's Threads who share their posts with the fediverse",
                    icon = Ix.Global,
                    checked = shown,
                    onCheckedChanged = { on ->
                        vm.updateFilter(vm.filter.copy(blockedDomains = if (on) vm.filter.blockedDomains - threadsDomains else vm.filter.blockedDomains + threadsDomains))
                    },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Comment rules",
                    subtitle = if (vm.commentRules.on) "Rules on · ${vm.commentRules.action.label.lowercase()}" else "No pictures, links, topics or emotions you don't want",
                    icon = Ix.Messages,
                    disclosure = true, onPreferenceClick = { vm.push(Route.CommentRules) },
                )
            }
            if (Brand.TRANSLATION) section("Translation")
            if (Brand.TRANSLATION) item {
                TextPreferenceWidget(
                    title = "Translation",
                    subtitle = "Into ${Lang.name(vm.translateTo)} · auto-translate " + if (vm.autoTranslate) "on" else "off",
                    icon = Ix.Translate,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Translation) },
                )
            }
            if (Brand.NOTIFICATIONS) section("Notifications")
            if (Brand.NOTIFICATIONS) item { NotificationsSwitch(vm) }
            section("About")
            item { TextPreferenceWidget(title = "About", subtitle = "${Brand.NAME} $version", icon = Ix.Info) }
            if (Updates.supported) {
                item {
                    val new = vm.update
                    if (new != null) TextPreferenceWidget(
                        title = "Update to ${new.version}",
                        subtitle = "Downloads the APK from GitHub. Open it to install; your accounts and settings stay",
                        icon = Ix.ArrowDown,
                        onPreferenceClick = { openExternally(new.url) },
                    ) else TextPreferenceWidget(
                        title = "Check for updates now",
                        icon = Ix.Refresh,
                        onPreferenceClick = { vm.checkForUpdate(version, asked = true) },
                    )
                }
                item {
                    SwitchPreferenceWidget(
                        title = "Look for updates",
                        subtitle = "Asks GitHub for a new version once a day",
                        icon = Ix.Clock,
                        checked = vm.updateChecks,
                        onCheckedChanged = { vm.changeUpdateChecks(it) },
                    )
                }
            }
            // The app's own pages, each only where its address is set (config/app.properties).
            listOf(
                Triple("Website", Brand.WEBSITE, Ix.Global),
                Triple("Source code", Brand.REPO.let { if (it.isEmpty()) "" else "https://github.com/$it" }, Ix.Link),
                Triple("Report a bug", Brand.ISSUES, Ix.Flag),
                Triple("Contact", Brand.CONTACT.let { if ('@' in it && "://" !in it) "mailto:$it" else it }, Ix.Messages),
                Triple("Privacy policy", Brand.PRIVACY, Ix.Shield),
                Triple("Terms", Brand.TERMS, Ix.Note),
                Triple("Support ${Brand.NAME}", Brand.SUPPORT, Ix.Heart),
            ).filter { it.second.isNotEmpty() }.forEach { (title, address, icon) ->
                item {
                    TextPreferenceWidget(
                        title = title,
                        subtitle = when (title) {
                            "Privacy policy" -> "What the app sends and where"
                            "Terms" -> null
                            else -> address.removePrefix("https://").removePrefix("mailto:").removeSuffix("/new")
                        },
                        icon = icon,
                        onPreferenceClick = { runCatching { uri.openUri(address) } },
                    )
                }
            }
            item {
                TextPreferenceWidget(
                    title = "Open source licenses",
                    subtitle = if (showLicenses) "UI components from Mihon (Apache 2.0). Network logos from Simple Icons (CC0); trademarks belong to their owners. On-device ML: Bergamot with Firefox Translations models (MPL 2.0), fastText with lid.176 (MIT, CC BY-SA 3.0), EfficientNet-Lite (Apache 2.0), LiteRT and MediaPipe with Universal Sentence Encoder (Apache 2.0), NSFW model by GantMan (MIT). secp256k1-kmp (Apache 2.0)." else null,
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
        if (granted) vm.setNotifications(true) else vm.message = "Allow notifications for ${Brand.NAME} in your phone's settings to turn this on."
    }
    SwitchPreferenceWidget(
        title = "Notifications",
        subtitle = "Checks your accounts every 15 minutes for mentions, replies and follows",
        icon = Ix.Notification,
        checked = vm.notificationsOn,
        onCheckedChanged = { on ->
            if (on) ask() else vm.setNotifications(on)
        },
    )
    if (Background.push != null && vm.notificationsOn && vm.accounts.any { it.network == Network.Private && it.host == Brand.PRIVATE_SERVER }) {
        SwitchPreferenceWidget(
            title = "Faster notifications",
            subtitle = "Use Firebase to check your inbox sooner. Google receives a device identifier and delivery times. Your phone adds the sender and message preview.",
            icon = Ix.Notification,
            checked = vm.pushOn,
            onCheckedChanged = vm::setPrivatePush,
        )
    }
}

/** Where Alo-ha reads networks you haven't signed in to: a server per network, and Nostr's relays. */
@Composable
fun BrowseServersScreen(vm: FeedViewModel) {
    Scaffold(topBar = { AppBar(title = "Browse without an account", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            items(publicNetworks.filter { it != Network.Bluesky && it != Network.Nostr }) { n ->
                TextPreferenceWidget(
                    title = n.label,
                    subtitle = "From " + Browse.host(n) + if (vm.accounts.any { it.network == n }) " (your account's server is used instead)" else "",
                    icon = Ix.Server,
                    disclosure = true, onPreferenceClick = { vm.push(Route.Servers(n, signUp = false)) },
                )
            }
            if (Network.Nostr in publicNetworks) item {
                TextPreferenceWidget(title = "Nostr relays", subtitle = vm.relays.joinToString(", ") { it.removePrefix("wss://") }, icon = Ix.Server, disclosure = true, onPreferenceClick = { vm.push(Route.Relays) })
            }
        }
    }
}
