package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.PreferenceGroupHeader
import app.marumaru.mihon.SwitchPreferenceWidget
import app.marumaru.mihon.secondaryItemAlpha

/** Hiding posts and comments by what they're about or how they feel, worked out on the device. */
@Composable
fun SmartFiltersScreen(vm: FeedViewModel) {
    val f = vm.filter
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.topics_and_emotions), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Text(
                    "MaruMaru reads posts and comments on your device to tell what they're about and how they come across. Nothing is sent anywhere. It's a small model, so it will sometimes guess wrong.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.understand_posts), subtitle = stringResource(Res.string.topics_and_emotions_from_the_text),
                    icon = Ix.Magic.vec(), checked = vm.understandPosts, onCheckedChanged = { vm.changeUnderstanding(posts = it) },
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.look_at_pictures), subtitle = stringResource(Res.string.what_s_in_them_counts_toward_topics_and),
                    icon = Ix.Gallery.vec(), checked = vm.understandImages, enabled = vm.understandPosts, onCheckedChanged = { vm.changeUnderstanding(images = it) },
                )
            }
            item {
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.comment_filters), subtitle = stringResource(Res.string.topic_and_emotion_chips_above_every_post),
                    icon = Ix.Filter.vec(), checked = vm.commentFilters, enabled = vm.understandPosts, onCheckedChanged = { vm.changeUnderstanding(comments = it) },
                )
            }
            if (vm.understandPosts) {
                item { PreferenceGroupHeader("Hide emotions") }
                item { Chips(Emotions, f.hiddenEmotions) { vm.updateFilter(f.copy(hiddenEmotions = it)) } }
                item { PreferenceGroupHeader(stringResource(Res.string.hide_posts_about)) }
                item { TopicFilters(f.hiddenTopics) { vm.updateFilter(f.copy(hiddenTopics = it)) } }
                item {
                    app.marumaru.mihon.TextPreferenceWidget(
                        title = stringResource(Res.string.trusted), subtitle = (vm.filter.trustedPeople.size + vm.filter.trustedServers.size).let { n -> if (n == 0) "People and servers these filters skip" else "$n trusted" },
                        icon = Ix.Shield.vec(), onPreferenceClick = { vm.push(Route.Trusted) },
                    )
                }
                item {
                    Text(
                        "Hidden posts and comments disappear from every feed and thread. A hidden comment takes its replies with it.",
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
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.comment_rules), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.comment_rules), subtitle = stringResource(Res.string.keep_unwelcome_replies_off_your_posts),
                    icon = Ix.Shield.vec(), checked = r.on, onCheckedChanged = { set(r.copy(on = it)) },
                )
            }
            if (r.on) item {
                SwitchPreferenceWidget(
                    title = stringResource(Res.string.on_everyone_s_posts), subtitle = stringResource(Res.string.also_hide_these_comments_under_other_peo),
                    icon = Ix.EyeSlash.vec(), checked = r.everywhere, onCheckedChanged = { set(r.copy(everywhere = it)) },
                )
            }
            if (r.on) {
                item { PreferenceGroupHeader("Not allowed") }
                item {
                    SwitchPreferenceWidget(title = stringResource(Res.string.pictures_and_videos), icon = Ix.Gallery.vec(), checked = r.noImages, onCheckedChanged = { set(r.copy(noImages = it)) })
                }
                item {
                    SwitchPreferenceWidget(title = stringResource(Res.string.links), icon = Ix.Link.vec(), checked = r.noLinks, onCheckedChanged = { set(r.copy(noLinks = it)) })
                }
                item { PreferenceGroupHeader("Emotions") }
                item { Chips(Emotions, r.emotions, enabled = vm.understandPosts) { set(r.copy(emotions = it)) } }
                item { PreferenceGroupHeader("Topics") }
                item { Chips(Topics, r.topics, enabled = vm.understandPosts) { set(r.copy(topics = it)) } }
                if (!vm.understandPosts) item {
                    Text(stringResource(Res.string.turn_on_understand_posts_in_topics_and_e), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha())
                }
                item { PreferenceGroupHeader("When a reply breaks them") }
                RuleAction.entries.forEach { a ->
                    item {
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().selectable(r.action == a, role = Role.RadioButton) { set(r.copy(action = a)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(r.action == a, null)
                            androidx.compose.foundation.layout.Column(Modifier.padding(start = 16.dp)) {
                                Text(a.label, style = MaterialTheme.typography.bodyLarge)
                                Text(a.detail, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                            }
                        }
                    }
                }
                item {
                    Text(
                        "With Remove, new replies to your posts are checked on their own: every 2 minutes while MaruMaru is open and every 15 minutes in the background. Your own replies are never touched.",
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
            FilterChip(selected = on, enabled = enabled, onClick = { onChange(if (on) selected - id else selected + id) }, label = { Text(label) })
        }
    }
}

/** People and servers whose posts skip nudity detection, topic and emotion filters and your comment rules. */
@Composable
fun TrustedScreen(vm: FeedViewModel) {
    val f = vm.filter
    var adding by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val privateHosts = vm.accounts.filter { it.network == Network.Private }.map { it.host }.distinct()
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.trusted), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Text(
                    "Posts and comments from these are shown as they are: no sensitive-content hiding, nudity detection, topic or emotion filters, and your comment rules leave them alone. Trust someone from a post's ⋯ menu.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                )
            }
            if (privateHosts.isNotEmpty()) {
                item { PreferenceGroupHeader("Your private networks") }
                privateHosts.forEach { h ->
                    item(key = "pn:$h") {
                        SwitchPreferenceWidget(
                            title = PrivateNet.manifest(h)?.name ?: h, subtitle = h, icon = Ix.Lock.vec(),
                            checked = h in f.trustedServers, onCheckedChanged = { vm.setTrustedServer(h, it) },
                        )
                    }
                }
            }
            item { PreferenceGroupHeader("Servers") }
            f.trustedServers.filterNot { it in privateHosts }.sorted().forEach { d ->
                item(key = "s:$d") {
                    app.marumaru.mihon.TextPreferenceWidget(
                        title = d, icon = Ix.Server.vec(),
                        widget = { androidx.compose.material3.TextButton(onClick = { vm.setTrustedServer(d, false) }) { Text(stringResource(Res.string.remove)) } },
                    )
                }
            }
            item {
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(
                        adding, { adding = it }, singleLine = true, label = { Text(stringResource(Res.string.add_a_server)) }, placeholder = { Text(stringResource(Res.string.example_social)) },
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.TextButton(enabled = adding.isNotBlank(), onClick = { vm.setTrustedServer(adding, true); adding = "" }) { Text(stringResource(Res.string.add)) }
                }
            }
            item { PreferenceGroupHeader("People") }
            if (f.trustedPeople.isEmpty()) item {
                Text(stringResource(Res.string.no_one_yet), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha())
            }
            f.trustedPeople.sorted().forEach { k ->
                item(key = "p:$k") {
                    app.marumaru.mihon.TextPreferenceWidget(
                        title = k.substringAfter(':'), subtitle = k.substringBefore(':'), icon = Ix.User.vec(),
                        widget = { androidx.compose.material3.TextButton(onClick = { vm.untrustPerson(k) }) { Text(stringResource(Res.string.remove)) } },
                    )
                }
            }
        }
    }
}

/** Filters in the person's own words ("crypto hype", "people dunking on others"); the on-device model checks posts against them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopicFilters(filters: Set<String>, onChange: (Set<String>) -> Unit) {
    var adding by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 16.dp)) {
        Text(stringResource(Res.string.hide_posts_about_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.OutlinedTextField(adding, { adding = it }, singleLine = true, placeholder = { Text(stringResource(Res.string.hide_posts_about_example)) }, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton({ onChange(filters + adding.trim()); adding = "" }, enabled = adding.isNotBlank()) { Text(stringResource(Res.string.add)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filters.forEach { t ->
                androidx.compose.material3.InputChip(selected = false, onClick = { onChange(filters - t) }, label = { Text(t) },
                    trailingIcon = { androidx.compose.material3.Icon(Ix.Close.vec(), stringResource(Res.string.remove), Modifier.size(16.dp)) })
            }
        }
    }
}
