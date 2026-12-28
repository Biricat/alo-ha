package app.marumaru.ui.screens

import app.marumaru.ui.components.ChoiceChip

import app.marumaru.ui.components.AppField

import app.marumaru.config.Brand
import app.marumaru.config.Has
import app.marumaru.ui.components.RadioMark
import app.marumaru.features.Links
import app.marumaru.features.Servers
import app.marumaru.features.Topic
import app.marumaru.model.Emotions
import app.marumaru.model.Network
import app.marumaru.model.RuleAction
import app.marumaru.model.Topics
import app.marumaru.net.post
import app.marumaru.networks.private.PrivateNet
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.components.TextPreferenceWidget
import app.marumaru.ui.components.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import app.marumaru.i18n.uiText
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.PreferenceGroupHeader
import app.marumaru.ui.components.SwitchPreferenceWidget
import app.marumaru.ui.components.secondaryItemAlpha

/** Hiding posts and comments by what they're about or how they feel, worked out on the device. */
@Composable
fun SmartFiltersScreen(vm: FeedViewModel) {
    val f = vm.filter
    var key by remember(vm.accounts.map { it.key }) { mutableStateOf<String?>(null) }
    val rules = f.rules(key)
    Scaffold(topBar = { AppBar(title = uiText.topicsAndEmotions, navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Text(
                    "${Brand.NAME} reads posts and comments on your device to tell what they're about and how they come across. Nothing is sent anywhere. It's a small model, so it will sometimes guess wrong.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                )
            }
            if (Brand.TOPICS) item {
                SwitchPreferenceWidget(
                    title = "Understand posts", subtitle = "Topics and emotions from the text",
                    icon = Ix.Magic, checked = vm.understandPosts, onCheckedChanged = { vm.changeUnderstanding(posts = it) },
                )
            }
            if (Brand.PICTURE_CHECKS) item {
                SwitchPreferenceWidget(
                    title = "Check pictures", subtitle = "Nudity is hidden as sensitive, and what's pictured counts toward topics. Slower on older phones",
                    icon = Ix.Gallery, checked = vm.understandImages, onCheckedChanged = { vm.changeUnderstanding(images = it) },
                )
            }
            if (Brand.TOPICS) item {
                SwitchPreferenceWidget(
                    title = "Comment filters", subtitle = "Topic and emotion chips above every post's comments",
                    icon = Ix.Filter, checked = vm.commentFilters, enabled = vm.understandPosts, onCheckedChanged = { vm.changeUnderstanding(comments = it) },
                )
            }
            if (vm.understandPosts) {
                item { FilterScope(vm.accounts, key) { key = it } }
                item { PreferenceGroupHeader(uiText.hideEmotions) }
                item { Chips(Emotions, rules.hiddenEmotions) { vm.updateFilter(f.withRules(key, rules.copy(hiddenEmotions = it))) } }
                item { PreferenceGroupHeader(uiText.hideTopics) }
                item {
                    val topics = if (Has.client.sensitiveContent) Topics else Topics - "adult"
                    Chips(topics, rules.hiddenTopics) { vm.updateFilter(f.withRules(key, rules.copy(hiddenTopics = it))) }
                }
                item {
                    app.marumaru.ui.components.TextPreferenceWidget(
                        title = "Trusted", subtitle = (vm.filter.trustedPeople.size + vm.filter.trustedServers.size).let { n -> if (n == 0) "People and servers these filters skip" else "$n trusted" },
                        icon = Ix.Shield, onPreferenceClick = { vm.push(Route.Trusted) },
                    )
                }
                item {
                    Text(
                        uiText.topicFilterExceptions,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                    )
                }
            }
        }
    }
}

/** Crowd control: what isn't welcome under your own posts, and what happens to it. */
@Composable
fun CommentRulesScreen(vm: FeedViewModel) {
    val r = vm.commentRules
    val set = vm::updateCommentRules
    Scaffold(topBar = { AppBar(title = "Comment rules", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                SwitchPreferenceWidget(
                    title = "Comment rules", subtitle = "Keep unwelcome replies off your posts",
                    icon = Ix.Shield, checked = r.on, onCheckedChanged = { set(r.copy(on = it)) },
                )
            }
            if (r.on) item {
                SwitchPreferenceWidget(
                    title = "On everyone's posts", subtitle = "Also hide these comments under other people's posts, just for you",
                    icon = Ix.EyeSlash, checked = r.everywhere, onCheckedChanged = { set(r.copy(everywhere = it)) },
                )
            }
            if (r.on) {
                item { PreferenceGroupHeader("Not allowed") }
                item {
                    SwitchPreferenceWidget(title = "Pictures and videos", icon = Ix.Gallery, checked = r.noImages, onCheckedChanged = { set(r.copy(noImages = it)) })
                }
                item {
                    SwitchPreferenceWidget(title = "Links", icon = Ix.Link, checked = r.noLinks, onCheckedChanged = { set(r.copy(noLinks = it)) })
                }
                item { PreferenceGroupHeader("Emotions") }
                item { Chips(Emotions, r.emotions, enabled = vm.understandPosts) { set(r.copy(emotions = it)) } }
                item { PreferenceGroupHeader("Topics") }
                item { Chips(Topics, r.topics, enabled = vm.understandPosts) { set(r.copy(topics = it)) } }
                if (!vm.understandPosts) item {
                    Text("Turn on Understand posts in Topics and emotions to use these.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha())
                }
                item { PreferenceGroupHeader("When a reply breaks them") }
                RuleAction.entries.forEach { a ->
                    item {
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().selectable(r.action == a, role = Role.RadioButton) { set(r.copy(action = a)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioMark(r.action == a)
                            androidx.compose.foundation.layout.Column(Modifier.padding(start = 16.dp)) {
                                Text(a.label, style = MaterialTheme.typography.bodyLarge)
                                Text(a.detail, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                            }
                        }
                    }
                }
                item {
                    Text(
                        "With Remove, new replies to your posts are checked on their own: every 2 minutes while ${Brand.NAME} is open and every 15 minutes in the background. Your own replies are never touched.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                    )
                }
            }
        }
    }
}

/** Selected chips are the hidden (or not allowed) ones. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(all: Map<String, String>, selected: Set<String>, enabled: Boolean = true, onChange: (Set<String>) -> Unit) {
    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { (id, label) ->
            val on = id in selected
            ChoiceChip(selected = on, enabled = enabled, onClick = { onChange(if (on) selected - id else selected + id) }, label = { Text(label) })
        }
    }
}

/** People and servers whose posts skip nudity detection, topic and emotion filters and your comment rules. */
@Composable
fun TrustedScreen(vm: FeedViewModel) {
    val f = vm.filter
    var adding by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val privateHosts = vm.accounts.filter { it.network == Network.Private }.map { it.host }.distinct()
    Scaffold(topBar = { AppBar(title = "Trusted", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Text(
                    if (Has.client.sensitiveContent) "Posts and comments from these are shown as they are: no sensitive-content hiding, nudity detection, topic or emotion filters, and your comment rules leave them alone. Trust someone from a post's ⋯ menu."
                    else uiText.trustedSensitiveHint,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                )
            }
            if (privateHosts.isNotEmpty()) {
                item { PreferenceGroupHeader("Your private networks") }
                privateHosts.forEach { h ->
                    item(key = "pn:$h") {
                        SwitchPreferenceWidget(
                            title = PrivateNet.manifest(h)?.name ?: h, subtitle = h, icon = Ix.Lock,
                            checked = h in f.trustedServers, onCheckedChanged = { vm.setTrustedServer(h, it) },
                        )
                    }
                }
            }
            item { PreferenceGroupHeader("Servers") }
            f.trustedServers.filterNot { it in privateHosts }.sorted().forEach { d ->
                item(key = "s:$d") {
                    app.marumaru.ui.components.TextPreferenceWidget(
                        title = d, icon = Ix.Server,
                        widget = { app.marumaru.ui.components.TextButton(onClick = { vm.setTrustedServer(d, false) }) { Text("Remove") } },
                    )
                }
            }
            item {
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppField(
                        adding, { adding = it }, singleLine = true, label = { Text("Add a server") }, placeholder = { Text("example.social") },
                        modifier = Modifier.weight(1f),
                    )
                    app.marumaru.ui.components.TextButton(enabled = adding.isNotBlank(), onClick = { vm.setTrustedServer(adding, true); adding = "" }) { Text("Add") }
                }
            }
            item { PreferenceGroupHeader("People") }
            if (f.trustedPeople.isEmpty()) item {
                Text("No one yet.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha())
            }
            f.trustedPeople.sorted().forEach { k ->
                item(key = "p:$k") {
                    app.marumaru.ui.components.TextPreferenceWidget(
                        title = k.substringAfter(':'), subtitle = k.substringBefore(':'), icon = Ix.User,
                        widget = { app.marumaru.ui.components.TextButton(onClick = { vm.untrustPerson(k) }) { Text("Remove") } },
                    )
                }
            }
        }
    }
}
