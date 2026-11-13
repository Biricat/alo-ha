package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.LogoHeader
import app.marumaru.mihon.PreferenceGroupHeader
import app.marumaru.mihon.SwitchPreferenceWidget
import app.marumaru.mihon.TextPreferenceWidget
import app.marumaru.mihon.secondaryItemAlpha

/** App settings, laid out like Mihon's More screen: logo, switches, then destinations, split by dividers. */
@Composable
fun SettingsScreen(vm: FeedViewModel) {
    val version = remember { appVersion() }
    var showLicenses by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.settings), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { PreferenceGroupHeader(stringResource(Res.string.accounts_and_feeds)) }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.accounts),
                    subtitle = if (vm.accounts.isEmpty()) stringResource(Res.string.not_signed_in) else vm.accounts.joinToString(", ") { it.handle },
                    icon = Ix.Accounts.vec(),
                    onPreferenceClick = { vm.push(Route.Accounts) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.following_on_this_device),
                    subtitle = if (vm.localFollows.isEmpty()) stringResource(Res.string.follow_anyone_on_any_server_no_account_n) else stringResource(Res.string.people, (vm.localFollows.size).toString()),
                    icon = Ix.UserAdd.vec(),
                    onPreferenceClick = { vm.push(Route.LocalFollows) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.home_feeds),
                    subtitle = if (vm.pinned.isEmpty()) stringResource(Res.string.add_and_arrange_home_tabs) else stringResource(Res.string.pinned_to_home, (vm.pinned.size).toString()),
                    icon = Ix.Feeds.vec(),
                    onPreferenceClick = { vm.push(Route.Feeds) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.for_you),
                    subtitle = stringResource(Res.string.see_and_change_what_it_s_based_on),
                    icon = Ix.Magic.vec(),
                    onPreferenceClick = { vm.push(Route.ForYouSettings) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.browse_without_an_account),
                    subtitle = stringResource(Res.string.servers_and_relays_for_networks_you_have),
                    icon = Ix.Server.vec(),
                    onPreferenceClick = { vm.push(Route.BrowseServers) },
                )
            }
            item { PreferenceGroupHeader(stringResource(Res.string.display)) }
            item {
                val t = vm.view.display.theme
                TextPreferenceWidget(
                    title = stringResource(Res.string.appearance),
                    subtitle = when (t) { ThemeMode.System -> stringResource(Res.string.match_system); ThemeMode.Light -> stringResource(Res.string.light); ThemeMode.Dark -> stringResource(Res.string.dark); ThemeMode.AMOLED -> stringResource(Res.string.black_amoled) } + " · text ${vm.view.display.textSize} sp",
                    icon = Ix.Brush.vec(),
                    onPreferenceClick = { vm.push(Route.Appearance) },
                )
            }
            item {
                var open by remember { mutableStateOf(false) }
                TextPreferenceWidget(
                    title = stringResource(Res.string.autoplay_videos),
                    subtitle = stringResource(Res.string.autoplay_summary, vm.autoplay.text()),
                    icon = Ix.Video.vec(),
                    onPreferenceClick = { open = true },
                )
                val names = AutoplayMode.entries.associateWith { it.text() }
                if (open) ChoiceDialog(stringResource(Res.string.autoplay_videos), AutoplayMode.entries, vm.autoplay, { names.getValue(it) }, { open = false }, vm::changeAutoplay)
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.show_emoji_reactions),
                    subtitle = stringResource(Res.string.the_emoji_people_react_with_on_misskey_a),
                    icon = Ix.Emoji.vec(),
                    checked = vm.showReactions,
                    onCheckedChanged = vm::changeShowReactions,
                )
            }
            item { PreferenceGroupHeader(stringResource(Res.string.content)) }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.show_sensitive_content),
                    subtitle = stringResource(Res.string.posts_and_media_marked_nsfw_or_sensitive),
                    icon = Ix.Eye.vec(),
                    checked = vm.filter.showSensitive,
                    onCheckedChanged = { vm.updateFilter(vm.filter.copy(showSensitive = it)) },
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.blur_sensitive_media),
                    subtitle = stringResource(Res.string.cover_it_until_tapped),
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
                TextPreferenceWidget(title = stringResource(Res.string.content_warnings), subtitle = label(cw), icon = Ix.Danger.vec(), onPreferenceClick = { open = true })
                if (open) ChoiceDialog(stringResource(Res.string.content_warnings), CwMode.entries, cw, label, { open = false }) { vm.updateFilter(vm.filter.copy(cw = it)) }
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.languages),
                    subtitle = if (vm.filter.hiddenLanguages.isEmpty()) stringResource(Res.string.hide_posts_by_language) else stringResource(Res.string.hiding) + vm.filter.hiddenLanguages.joinToString(", ") { Lang.name(it) },
                    icon = Ix.Language.vec(),
                    onPreferenceClick = { vm.push(Route.Languages) },
                )
            }
            item {
                val hidden = vm.filter.hiddenTopics.size + vm.filter.hiddenEmotions.size
                TextPreferenceWidget(
                    title = stringResource(Res.string.topics_and_emotions),
                    subtitle = when {
                        !vm.understandPosts -> stringResource(Res.string.off)
                        hidden > 0 -> stringResource(Res.string.hiding) + (vm.filter.hiddenEmotions.map { Emotions[it] } + vm.filter.hiddenTopics.map { Topics[it] ?: it }).joinToString(", ").lowercase()
                        else -> stringResource(Res.string.hide_posts_and_comments_by_topic_emotion)
                    },
                    icon = Ix.Magic.vec(),
                    onPreferenceClick = { vm.push(Route.SmartFilters) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.muted_and_blocked),
                    subtitle = listOfNotNull(
                        vm.filter.muted.size.takeIf { it > 0 }?.let { stringResource(Res.string.words, (it).toString()) },
                        vm.filter.hiddenPeople.size.takeIf { it > 0 }?.let { stringResource(Res.string.people, (it).toString()) },
                        vm.filter.blockedDomains.size.takeIf { it > 0 }?.let { stringResource(Res.string.servers, (it).toString()) },
                    ).joinToString(", ").ifEmpty { stringResource(Res.string.muted_words_people_and_servers) },
                    icon = Ix.Shield.vec(),
                    onPreferenceClick = { vm.push(Route.Moderation) },
                )
            }
            item {
                val shown = threadsDomains.none { it in vm.filter.blockedDomains }
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.show_threads_accounts),
                    subtitle = stringResource(Res.string.people_on_meta_s_threads_who_share_their),
                    icon = Ix.Global.vec(),
                    checked = shown,
                    onCheckedChanged = { on ->
                        vm.updateFilter(vm.filter.copy(blockedDomains = if (on) vm.filter.blockedDomains - threadsDomains else vm.filter.blockedDomains + threadsDomains))
                    },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.comment_rules),
                    subtitle = if (vm.commentRules.on) stringResource(Res.string.rules_on, (vm.commentRules.action.label.lowercase()).toString()) else stringResource(Res.string.no_pictures_links_topics_or_emotions_you),
                    icon = Ix.Messages.vec(),
                    onPreferenceClick = { vm.push(Route.CommentRules) },
                )
            }
            item { PreferenceGroupHeader(stringResource(Res.string.translation_and_ai)) }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.translation),
                    subtitle = stringResource(Res.string.into_auto_translate, (Lang.name(vm.translateTo)).toString()) + if (vm.autoTranslate) "on" else "off",
                    icon = Ix.Translate.vec(),
                    onPreferenceClick = { vm.push(Route.Translation) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.ai_models),
                    subtitle = when (vm.readyAi.size) {
                        0 -> stringResource(Res.string.add_your_own_api_keys)
                        1 -> vm.readyAi[0].title
                        else -> stringResource(Res.string.models, (vm.readyAi.size).toString())
                    },
                    icon = Ix.Magic.vec(),
                    onPreferenceClick = { vm.push(Route.AiSettings) },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.alt_text),
                    subtitle = if (vm.ai.ready) stringResource(Res.string.photo_descriptions_by, (vm.ai.title).toString()) else stringResource(Res.string.add_an_ai_model_to_write_photo_descripti),
                    icon = Ix.Gallery.vec(),
                    onPreferenceClick = { vm.push(Route.AltText) },
                )
            }
            item { PreferenceGroupHeader(stringResource(Res.string.notifications)) }
            item { NotificationsSwitch(vm) }
            item { PreferenceGroupHeader(stringResource(Res.string.about)) }
            item { TextPreferenceWidget(title = stringResource(Res.string.about), subtitle = stringResource(Res.string.hiroba, (version).toString()), icon = Ix.Info.vec()) }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.source_code),
                    subtitle = stringResource(Res.string.gitlab_com_2d2cat_marumaru),
                    icon = Ix.Link.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://gitlab.com/2d2cat/marumaru") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.report_a_bug),
                    subtitle = stringResource(Res.string.open_an_issue_on_gitlab),
                    icon = Ix.Flag.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://gitlab.com/2d2cat/marumaru/-/issues/new") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.privacy_policy),
                    subtitle = stringResource(Res.string.no_analytics_no_ads_what_the_app_sends_a),
                    icon = Ix.Shield.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://gitlab.com/2d2cat/marumaru/-/blob/main/PRIVACY.md") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.terms),
                    icon = Ix.Note.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://gitlab.com/2d2cat/marumaru/-/blob/main/TERMS.md") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.support_marumaru),
                    subtitle = stringResource(Res.string.ko_fi_com_2d2cat),
                    icon = Ix.Heart.vec(),
                    onPreferenceClick = { runCatching { uri.openUri("https://ko-fi.com/2d2cat") } },
                )
            }
            item {
                TextPreferenceWidget(
                    title = stringResource(Res.string.open_source_licenses),
                    subtitle = if (showLicenses) stringResource(Res.string.ui_components_from_mihon_apache_2_0_icon) else null,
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
    val ask = rememberNotificationPermission { granted ->
        if (granted) vm.setNotifications(true) else vm.say(Res.string.allow_notifications_for_marumaru_in_sett)
    }
    SwitchPreferenceWidget(
        title = stringResource(Res.string.notifications),
        subtitle = stringResource(Res.string.checks_your_accounts_every_15_minutes_fo),
        icon = Ix.Notification.vec(),
        checked = vm.notificationsOn,
        onCheckedChanged = { on ->
            if (on) ask() else vm.setNotifications(false)
        },
    )
}

/** Where Hiroba reads networks you haven't signed in to: a server per network, and Nostr's relays. */
@Composable
fun BrowseServersScreen(vm: FeedViewModel) {
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.browse_without_an_account), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            items(Network.entries.filter { it != Network.Bluesky && it != Network.Nostr }) { n ->
                TextPreferenceWidget(
                    title = n.label,
                    subtitle = stringResource(Res.string.from) + Browse.host(n) + if (vm.accounts.any { it.network == n }) " (your account's server is used instead)" else "",
                    icon = Ix.Server.vec(),
                    onPreferenceClick = { vm.push(Route.Servers(n, signUp = false)) },
                )
            }
            item {
                TextPreferenceWidget(title = stringResource(Res.string.nostr_relays), subtitle = vm.relays.joinToString(", ") { it.removePrefix("wss://") }, icon = Ix.Server.vec(), onPreferenceClick = { vm.push(Route.Relays) })
            }
        }
    }
}
