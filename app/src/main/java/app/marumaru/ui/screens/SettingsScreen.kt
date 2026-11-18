package app.marumaru.ui.screens

import app.marumaru.App
import app.marumaru.features.Browse
import app.marumaru.features.Feeds
import app.marumaru.features.Lang
import app.marumaru.features.Messages
import app.marumaru.features.Moderation
import app.marumaru.features.Servers
import app.marumaru.model.CommentRules
import app.marumaru.model.CwMode
import app.marumaru.model.Emotions
import app.marumaru.model.Network
import app.marumaru.model.ThemeMode
import app.marumaru.model.Topics
import app.marumaru.model.threadsDomains
import app.marumaru.net.get
import app.marumaru.platform.Bergamot
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.vec
import app.marumaru.ui.components.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.LogoHeader
import app.marumaru.ui.components.PreferenceGroupHeader
import app.marumaru.ui.components.SwitchPreferenceWidget
import app.marumaru.ui.components.TextPreferenceWidget
import app.marumaru.ui.components.secondaryItemAlpha

/** App settings: logo, switches, then destinations, split by dividers. */
@Composable
fun SettingsScreen(vm: FeedViewModel) {
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }
    var showLicenses by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    Scaffold(topBar = { AppBar(title = "Settings", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { PreferenceGroupHeader("Accounts and feeds") }
            item {
                TextPreferenceWidget(
                    title = "Accounts",
                    subtitle = if (vm.accounts.isEmpty()) "Not signed in" else vm.accounts.joinToString(", ") { it.handle },
                    icon = Ix.Accounts.vec(),
                    onPreferenceClick = { vm.push(Route.Accounts) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Following on this device",
                    subtitle = if (vm.localFollows.isEmpty()) "Follow anyone on any server, no account needed" else "${vm.localFollows.size} people",
                    icon = Ix.UserAdd.vec(),
                    onPreferenceClick = { vm.push(Route.LocalFollows) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Home feeds",
                    subtitle = if (vm.pinned.isEmpty()) "Add and arrange Home tabs" else "${vm.pinned.size} pinned to Home",
                    icon = Ix.Feeds.vec(),
                    onPreferenceClick = { vm.push(Route.Feeds) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "For you",
                    subtitle = "See and change what it's based on",
                    icon = Ix.Magic.vec(),
                    onPreferenceClick = { vm.push(Route.ForYouSettings) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Browse without an account",
                    subtitle = "Servers and relays for networks you haven't signed in to",
                    icon = Ix.Server.vec(),
                    onPreferenceClick = { vm.push(Route.BrowseServers) },
                )
            }
            item { PreferenceGroupHeader("Display") }
            item {
                val t = vm.view.display.theme
                TextPreferenceWidget(
                    title = "Appearance",
                    subtitle = when (t) { ThemeMode.System -> "Match system"; ThemeMode.Light -> "Light"; ThemeMode.Dark -> "Dark"; ThemeMode.AMOLED -> "Black (AMOLED)" } + " · text ${vm.view.display.textSize} sp",
                    icon = Ix.Brush.vec(),
                    onPreferenceClick = { vm.push(Route.Appearance) },
                )
            }
            item {
                var open by remember { mutableStateOf(false) }
                TextPreferenceWidget(
                    title = "Autoplay videos",
                    subtitle = vm.autoplay.label + " · muted, in the feed",
                    icon = Ix.Video.vec(),
                    onPreferenceClick = { open = true },
                )
                if (open) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { open = false },
                    title = { Text("Autoplay videos") },
                    text = {
                        androidx.compose.foundation.layout.Column {
                            AutoplayMode.entries.forEach { m ->
                                androidx.compose.foundation.layout.Row(
                                    Modifier.fillMaxWidth().selectable(m == vm.autoplay, role = androidx.compose.ui.semantics.Role.RadioButton) { vm.changeAutoplay(m); open = false }.padding(vertical = 12.dp),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                ) {
                                    androidx.compose.material3.RadioButton(m == vm.autoplay, null)
                                    Text(m.label, Modifier.padding(start = 12.dp))
                                }
                            }
                        }
                    },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text("Done") } },
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = "Show emoji reactions",
                    subtitle = "The emoji people react with on Misskey and its forks",
                    icon = Ix.Emoji.vec(),
                    checked = vm.showReactions,
                    onCheckedChanged = vm::changeShowReactions,
                )
            }
            item { PreferenceGroupHeader("Content") }
            item {
                SwitchPreferenceWidget(
                    title = "Show sensitive content",
                    subtitle = "Posts and media marked NSFW or sensitive",
                    icon = Ix.Eye.vec(),
                    checked = vm.filter.showSensitive,
                    onCheckedChanged = { vm.updateFilter(vm.filter.copy(showSensitive = it)) },
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = "Blur sensitive media",
                    subtitle = "Cover it until tapped",
                    icon = Ix.Blur.vec(),
                    checked = vm.views.all { it.display.blurSensitive },
                    enabled = vm.filter.showSensitive,
                    onCheckedChanged = { on -> vm.setBlurEverywhere(on) },
                )
            }
            item {
                var open by remember { mutableStateOf(false) }
                val cw = vm.filter.cw
                val label = { m: CwMode -> when (m) { CwMode.Collapse -> "Collapse behind a tap"; CwMode.Show -> "Show"; CwMode.Hide -> "Hide those posts" } }
                TextPreferenceWidget(title = "Content warnings", subtitle = label(cw), icon = Ix.Danger.vec(), onPreferenceClick = { open = true })
                if (open) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { open = false },
                    title = { Text("Content warnings") },
                    text = {
                        androidx.compose.foundation.layout.Column {
                            CwMode.entries.forEach { m ->
                                androidx.compose.foundation.layout.Row(
                                    Modifier.fillMaxWidth().selectable(m == cw, role = androidx.compose.ui.semantics.Role.RadioButton) { vm.updateFilter(vm.filter.copy(cw = m)); open = false }.padding(vertical = 12.dp),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                ) {
                                    androidx.compose.material3.RadioButton(m == cw, null)
                                    Text(label(m), Modifier.padding(start = 12.dp))
                                }
                            }
                        }
                    },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text("Done") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Languages",
                    subtitle = if (vm.filter.hiddenLanguages.isEmpty()) "Hide posts by language" else "Hiding " + vm.filter.hiddenLanguages.joinToString(", ") { Lang.name(it) },
                    icon = Ix.Language.vec(),
                    onPreferenceClick = { vm.push(Route.Languages) },
                )
            }
            item {
                val hidden = vm.filter.hiddenTopics.size + vm.filter.hiddenEmotions.size
                TextPreferenceWidget(
                    title = "Topics and emotions",
                    subtitle = when {
                        !vm.understandPosts -> "Off"
                        hidden > 0 -> "Hiding " + (vm.filter.hiddenEmotions.map { Emotions[it] } + vm.filter.hiddenTopics.map { Topics[it] }).joinToString(", ").lowercase()
                        else -> "Hide posts and comments by topic, emotion or picture"
                    },
                    icon = Ix.Magic.vec(),
                    onPreferenceClick = { vm.push(Route.SmartFilters) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Muted and blocked",
                    subtitle = listOfNotNull(
                        vm.filter.muted.size.takeIf { it > 0 }?.let { "$it words" },
                        vm.filter.hiddenPeople.size.takeIf { it > 0 }?.let { "$it people" },
                        vm.filter.blockedDomains.size.takeIf { it > 0 }?.let { "$it servers" },
                    ).joinToString(", ").ifEmpty { "Muted words, people and servers" },
                    icon = Ix.Shield.vec(),
                    onPreferenceClick = { vm.push(Route.Moderation) },
                )
            }
            item {
                val shown = threadsDomains.none { it in vm.filter.blockedDomains }
                SwitchPreferenceWidget(
                    title = "Show Threads accounts",
                    subtitle = "People on Meta's Threads who share their posts with the fediverse",
                    icon = Ix.Global.vec(),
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
                    icon = Ix.Messages.vec(),
                    onPreferenceClick = { vm.push(Route.CommentRules) },
                )
            }
            item { PreferenceGroupHeader("Translation and AI") }
            item {
                TextPreferenceWidget(
                    title = "Translation",
                    subtitle = "Into ${Lang.name(vm.translateTo)} · auto-translate " + if (vm.autoTranslate) "on" else "off",
                    icon = Ix.Translate.vec(),
                    onPreferenceClick = { vm.push(Route.Translation) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "AI models",
                    subtitle = when (vm.readyAi.size) {
                        0 -> "Add your own API keys"
                        1 -> vm.readyAi[0].title
                        else -> "${vm.readyAi.size} models"
                    },
                    icon = Ix.Magic.vec(),
                    onPreferenceClick = { vm.push(Route.AiSettings) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Alt text",
                    subtitle = if (vm.ai.ready) "Photo descriptions by ${vm.ai.title}" else "Add an AI model to write photo descriptions",
                    icon = Ix.Gallery.vec(),
                    onPreferenceClick = { vm.push(Route.AltText) },
                )
            }
            item { PreferenceGroupHeader("Notifications") }
            item { NotificationsSwitch(vm) }
            item { PreferenceGroupHeader("About") }
            item { TextPreferenceWidget(title = "About", subtitle = "Hiroba $version", icon = Ix.Info.vec()) }
            item {
                TextPreferenceWidget(
                    title = "Source code",
                    subtitle = "gitlab.com/2d2cat/marumaru",
                    icon = Ix.Link.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://gitlab.com/2d2cat/marumaru") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Report a bug",
                    subtitle = "Open an issue on GitLab",
                    icon = Ix.Flag.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://gitlab.com/2d2cat/marumaru/-/issues/new") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Privacy policy",
                    subtitle = "No analytics, no ads; what the app sends and where",
                    icon = Ix.Shield.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://gitlab.com/2d2cat/marumaru/-/blob/main/PRIVACY.md") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Terms",
                    icon = Ix.Note.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://gitlab.com/2d2cat/marumaru/-/blob/main/TERMS.md") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Support Hiroba",
                    subtitle = "ko-fi.com/2d2cat",
                    icon = Ix.Heart.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://ko-fi.com/2d2cat") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = "Open source licenses",
                    subtitle = if (showLicenses) "UI components from Mihon (Apache 2.0). Icons from Iconsax (MIT). Network logos from Simple Icons (CC0); trademarks belong to their owners. On-device ML: Bergamot with Firefox Translations models (MPL 2.0), fastText with lid.176 (MIT, CC BY-SA 3.0), EfficientNet-Lite (Apache 2.0), LiteRT and MediaPipe with Universal Sentence Encoder (Apache 2.0), NSFW model by GantMan (MIT). secp256k1-kmp (Apache 2.0)." else null,
                    icon = Ix.Document.vec(),
                    onPreferenceClick = { showLicenses = !showLicenses },
                )
            }
        }
    }
}

/** Turns on the background inbox check, asking for Android's notification permission first. */
@Composable
private fun NotificationsSwitch(vm: FeedViewModel) {
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setNotifications(true) else vm.message = "Allow notifications for Hiroba in Android settings to turn this on."
    }
    SwitchPreferenceWidget(
        title = "Notifications",
        subtitle = "Checks your accounts every 15 minutes for mentions, replies and follows",
        icon = Ix.Notification.vec(),
        checked = vm.notificationsOn,
        onCheckedChanged = { on ->
            if (on && android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) else vm.setNotifications(on)
        },
    )
}

/** Where Hiroba reads networks you haven't signed in to: a server per network, and Nostr's relays. */
@Composable
fun BrowseServersScreen(vm: FeedViewModel) {
    Scaffold(topBar = { AppBar(title = "Browse without an account", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            items(Network.entries.filter { it != Network.Bluesky && it != Network.Nostr }) { n ->
                TextPreferenceWidget(
                    title = n.label,
                    subtitle = "From " + Browse.host(n) + if (vm.accounts.any { it.network == n }) " (your account's server is used instead)" else "",
                    icon = Ix.Server.vec(),
                    onPreferenceClick = { vm.push(Route.Servers(n, signUp = false)) },
                )
            }
            item {
                TextPreferenceWidget(title = "Nostr relays", subtitle = vm.relays.joinToString(", ") { it.removePrefix("wss://") }, icon = Ix.Server.vec(), onPreferenceClick = { vm.push(Route.Relays) })
            }
        }
    }
}
