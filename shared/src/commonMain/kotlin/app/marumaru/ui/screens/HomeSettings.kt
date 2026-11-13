package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.PreferenceGroupHeader
import app.marumaru.mihon.secondaryItemAlpha
import kotlinx.coroutines.launch

// ---------------- Home feeds ----------------

/** Home's tabs in order (built-ins, then pinned feeds you can move or remove), and each account's feeds to add, folded away until opened. */
@Composable
fun FeedsScreen(vm: FeedViewModel) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.home_feeds), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { PreferenceGroupHeader(stringResource(Res.string.tabs_on_home)) }
            val tabs = vm.allTabs
            itemsIndexed(tabs, key = { _, t -> "tab:${t.key}" }) { i, t ->
                val f = t.source
                val custom = f?.account == CustomFeed.CUSTOM
                val hidden = t.key in vm.hiddenTabs
                FeedRow(
                    if (f == null || custom) null else f.network,
                    t.title + if (hidden) " (hidden)" else "",
                    when {
                        t == FollowingTab -> stringResource(Res.string.your_timelines_from_every_account)
                        t == ForYouTab -> stringResource(Res.string.ranked_for_you_on_your_phone)
                        t == AllTab -> stringResource(Res.string.popular_on_every_network)
                        custom -> stringResource(Res.string.custom_feed, (f!!.subtitle).toString())
                        else -> vm.account(f!!.account)?.handle ?: f.subtitle
                    },
                    builtIn = f == null,
                ) {
                    IconButton(onClick = { vm.moveTab(t.key, -1) }, enabled = i > 0) { Icon(Ix.ChevronUp.vec(), stringResource(Res.string.move_left, (t.title).toString()), Modifier.size(20.dp)) }
                    IconButton(onClick = { vm.moveTab(t.key, 1) }, enabled = i < tabs.lastIndex) { Icon(Ix.ChevronDown.vec(), stringResource(Res.string.move_right, (t.title).toString()), Modifier.size(20.dp)) }
                    when {
                        f == null -> IconButton(onClick = { vm.setTabHidden(t.key, !hidden) }) {
                            Icon(if (hidden) Ix.EyeSlash.vec() else Ix.Eye.vec(), if (hidden) stringResource(Res.string.show_2, (t.title).toString()) else stringResource(Res.string.hide_2, (t.title).toString()), Modifier.size(20.dp))
                        }
                        custom -> IconButton(onClick = { vm.push(Route.EditCustomFeed(f!!.param)) }) { Icon(Ix.Edit.vec(), stringResource(Res.string.edit, (t.title).toString()), Modifier.size(20.dp)) }
                        else -> IconButton(onClick = { vm.setPinned(f!!, false) }) { Icon(Ix.Minus.vec(), stringResource(Res.string.remove_from_home, (t.title).toString()), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (vm.pinned.isEmpty()) item {
                Text(stringResource(Res.string.add_feeds_lists_communities_or_channels), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha())
            }

            item { PreferenceGroupHeader(stringResource(Res.string.custom_feeds)) }
            item {
                Text(
                    stringResource(Res.string.mix_people_hashtags_servers_and_keywords),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).secondaryItemAlpha(),
                )
            }
            vm.customFeeds.forEach { c ->
                item(key = "custom:${c.id}") {
                    FeedRow(null, c.name, c.sources.joinToString(", ") { it.title }) {
                        IconButton(onClick = { vm.push(Route.EditCustomFeed(c.id)) }) { Icon(Ix.Edit.vec(), stringResource(Res.string.edit, (c.name).toString()), Modifier.size(20.dp)) }
                    }
                }
            }
            item {
                TextButton(onClick = { vm.push(Route.EditCustomFeed(null)) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Icon(Ix.Add.vec(), null, Modifier.size(18.dp).padding(end = 4.dp))
                    Text(stringResource(Res.string.new_custom_feed))
                }
            }

            item { PreferenceGroupHeader(stringResource(Res.string.add_from_your_accounts)) }
            if (vm.accounts.isEmpty()) item { EmptyItem(stringResource(Res.string.sign_in_to_add_feeds_from_your_networks)) }
            vm.accounts.forEach { a ->
                item(key = "acct:${a.key}") {
                    val expanded = open == a.key
                    val count = vm.pinned.count { it.account == a.key }
                    Row(
                        Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) stringResource(Res.string.hide_feeds) else stringResource(Res.string.show_feeds)) { open = if (expanded) null else a.key }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        NetworkMark(a.network, 32)
                        Column(Modifier.weight(1f)) {
                            Text(a.handle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(a.network.label + if (count > 0) " · $count on Home" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(if (expanded) Ix.ChevronUp.vec() else Ix.ChevronDown.vec(), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AnimatedVisibility(expanded) { AccountFeeds(vm, a) }
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun FeedRow(n: Network?, title: String, subtitle: String, builtIn: Boolean = false, actions: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        when {
            n != null -> NetworkLogo(n, Modifier.size(20.dp))
            builtIn -> Icon(Ix.Home.vec(), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> Icon(Ix.Feeds.vec(), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
        }
    }
    Column(Modifier.weight(1f)) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    actions()
}

@Composable
private fun AccountFeeds(vm: FeedViewModel, a: Account) {
    val scope = rememberCoroutineScope()
    var result by remember(a.key) { mutableStateOf<Result<List<FeedSource>>?>(null) }
    var query by rememberSaveable(a.key) { mutableStateOf("") }
    var found by remember(a.key) { mutableStateOf<Result<List<FeedSource>>?>(null) }
    LaunchedEffect(a.key) { result = runCatching { vm.availableFeeds(a) } }

    @Composable
    fun row(f: FeedSource) {
        val on = vm.pinned.any { it.key == f.key }
        FeedRow(f.network, f.title, f.subtitle) {
            IconButton(onClick = { vm.setPinned(f, !on) }) {
                Icon(if (on) Ix.Tick.vec() else Ix.Add.vec(), if (on) stringResource(Res.string.remove_from_home, (f.title).toString()) else stringResource(Res.string.add_to_home, (f.title).toString()), Modifier.size(22.dp),
                    tint = if (on) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }

    Column(Modifier.padding(bottom = 8.dp)) {
        if (a.network == Network.Bluesky) {
            OutlinedTextField(
                query, { query = it }, singleLine = true,
                placeholder = { Text(stringResource(Res.string.search_bluesky_feeds)) },
                leadingIcon = { Icon(Ix.Search.vec(), null) },
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { scope.launch { found = runCatching { vm.searchBlueskyFeeds(a, query.trim()) } } }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LaunchedEffect(query) {
                if (query.isBlank()) found = null
                else { kotlinx.coroutines.delay(400); found = runCatching { vm.searchBlueskyFeeds(a, query.trim()) } }
            }
            found?.let { f ->
                when {
                    f.isFailure -> Note(stringResource(Res.string.search_failed, (f.exceptionOrNull()?.friendly).toString()))
                    f.getOrThrow().isEmpty() -> Note("No feeds match \"$query\".")
                    else -> f.getOrThrow().forEach { row(it) }
                }
                return@Column
            }
        }
        val r = result
        when {
            r == null -> Loading()
            r.isFailure -> Note(stringResource(Res.string.couldn_t_load_feeds, (r.exceptionOrNull()?.friendly).toString()))
            r.getOrThrow().isEmpty() -> Note(stringResource(Res.string.nothing_to_add_from_this_account_yet))
            else -> r.getOrThrow().forEach { row(it) }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha())

// ---------------- For you ----------------

/** What For you is based on, all of it on your phone, and the controls to steer it. */
/** For you's settings: a short list, each part on its own screen. */
@Composable
fun ForYouScreen(vm: FeedViewModel) {
    LaunchedEffect(Unit) { vm.tuneForYou { } } // pick up what it learned since the screen was last open
    val s = vm.forYouSummary
    var confirmReset by remember { mutableStateOf(false) }
    val memories = s.liked.filter { it.text.isNotBlank() }
    fun count(n: Int, one: String, many: String) = if (n == 0) "None yet" else "$n ${if (n == 1) one else many}"
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.for_you), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Note(
                    stringResource(Res.string.your_timelines_mixed_with_what_s_popular) +
                        stringResource(Res.string.it_has_learned_from_things_you_did_chang, (s.updates).toString()),
                )
            }
            item { Part(stringResource(Res.string.show_me), stringResource(Res.string.popular_newer_photos_replies_reposts)) { vm.push(Route.ForYouPart("show")) } }
            item { Part(stringResource(Res.string.networks_and_servers), count(s.servers.size, "server you engage with", "servers you engage with")) { vm.push(Route.ForYouPart("sources")) } }
            item {
                Part(stringResource(Res.string.posts_it_learned_from), count(memories.count { it.kind != "Opened" }, "post you engaged with", "posts you engaged with") +
                    memories.count { it.kind == "Opened" }.takeIf { it > 0 }?.let { " · $it opened" }.orEmpty()) { vm.push(Route.ForYouPart("posts")) }
            }
            item { Part(stringResource(Res.string.things_you_like_in_pictures), s.objects.take(4).joinToString(", ") { it.first }.ifBlank { stringResource(Res.string.none_yet) }) { vm.push(Route.ForYouPart("things")) } }
            item { Part(stringResource(Res.string.people_2), count(s.authors.size, "person you engage with", "people you engage with") + s.lessAuthors.size.takeIf { it > 0 }?.let { " · $it not recommended" }.orEmpty()) { vm.push(Route.ForYouPart("people")) } }
            item { Part(stringResource(Res.string.not_interested_in), count(s.disliked.count { it.isNotBlank() }, "post", "posts")) { vm.push(Route.ForYouPart("less")) } }
            item {
                OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text(stringResource(Res.string.start_over), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (confirmReset) ConfirmDialog(stringResource(Res.string.start_for_you_over), stringResource(Res.string.forgets_everything_it_learned_and_your_s), stringResource(Res.string.start_over), { confirmReset = false }) { vm.resetForYou() }
}

/** One row of the For you settings, opening its own screen. */
@Composable
private fun Part(title: String, summary: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Icon(Ix.ArrowRight.vec(), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** One part of For you's settings, on its own screen. */
@Composable
fun ForYouPartScreen(vm: FeedViewModel, part: String) {
    val s = vm.forYouSummary
    var expanded by remember { mutableStateOf(setOf<String>()) }
    val title = when (part) {
        "show" -> stringResource(Res.string.show_me); "sources" -> stringResource(Res.string.networks_and_servers); "posts" -> stringResource(Res.string.posts_it_learned_from)
        "things" -> stringResource(Res.string.things_you_like_in_pictures); "people" -> stringResource(Res.string.people_2); else -> stringResource(Res.string.not_interested_in)
    }
    Scaffold(topBar = { AppBar(title = title, navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            when (part) {
                "show" -> ForYou.Knob.entries.forEach { k ->
                    item(key = "k:${k.name}") { Tuner(k.label, s.knobs[k] ?: 0.0) { v -> vm.tuneForYou { setKnob(k, v) } } }
                }
                "sources" -> {
                    item { PreferenceGroupHeader(stringResource(Res.string.networks)) }
                    Network.entries.forEach { n ->
                        item(key = "n:${n.name}") {
                            val learned = s.networks[n] ?: 0.0
                            Tuner(n.label, s.networkBias[n] ?: 0.0, note = if (learned > 0) stringResource(Res.string.interactions, (learned.toInt()).toString()) else null, network = n) { v -> vm.tuneForYou { setNetworkBias(n, v) } }
                        }
                    }
                    item { PreferenceGroupHeader(stringResource(Res.string.servers_2)) }
                    if (s.servers.isEmpty()) item { Note(stringResource(Res.string.servers_show_up_here_as_you_engage_with)) }
                    s.servers.forEach { (server, learned) ->
                        item(key = "s:$server") { Tuner(server, s.serverBias[server] ?: 0.0, note = stringResource(Res.string.interactions, (learned.toInt().coerceAtLeast(1)).toString())) { v -> vm.tuneForYou { setServerBias(server, v) } } }
                    }
                }
                "posts" -> {
                    // Kept apart by what you did and by tone: liking something isn't opening it, and engaging with an
                    // upsetting post isn't asking for more of them.
                    val memories = s.liked.filter { it.text.isNotBlank() }
                    fun section(key: String, header: String, empty: String?, items: List<ForYou.Memory>) {
                        if (items.isEmpty() && empty == null) return
                        item(key = "h:$key") { PreferenceGroupHeader(header) }
                        if (items.isEmpty()) { item(key = "e:$key") { Note(empty!!) }; return }
                        (if (key in expanded) items else items.take(15)).forEach { m ->
                            item(key = "m:$key:${m.index}") { Removable(m.text, stringResource(Res.string.forget_this), note = m.kind) { vm.tuneForYou { forgetLiked(m.index) } } }
                        }
                        if (key !in expanded && items.size > 15) item(key = "more:$key") {
                            TextButton(onClick = { expanded = expanded + key }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(Res.string.show_all, (items.size).toString())) }
                        }
                    }
                    section("liked", "Because you liked", "Nothing yet. Like, reply to, repost or bookmark posts and they show up here.",
                        memories.filter { it.kind != "Opened" && it.tone != "negative" })
                    section("negative", "Upsetting posts you engaged with", null, memories.filter { it.kind != "Opened" && it.tone == "negative" })
                    section("opened", "Posts you opened · these count much less", null, memories.filter { it.kind == "Opened" })
                }
                "things" -> {
                    if (s.objects.isEmpty()) item { Note(stringResource(Res.string.like_posts_with_pictures_and_what_s_in_t)) }
                    s.objects.forEach { (name, _) ->
                        item(key = "o:$name") { Removable(name.replaceFirstChar { it.uppercase() }, stringResource(Res.string.forget_this)) { vm.tuneForYou { forgetObject(name) } } }
                    }
                }
                "people" -> {
                    item { PreferenceGroupHeader(stringResource(Res.string.people_you_engage_with)) }
                    if (s.authors.isEmpty()) item { Note(stringResource(Res.string.nobody_yet)) }
                    s.authors.forEach { (key, score) ->
                        item(key = "a:$key") {
                            val (net, handle) = key.split(':', limit = 2).let { (a, b) -> runCatching { Network.valueOf(a) }.getOrNull() to b }
                            Removable("@$handle", stringResource(Res.string.stop_boosting), note = stringResource(Res.string.interactions, (score.toInt()).toString()), network = net) { vm.tuneForYou { forgetAuthor(key) } }
                        }
                    }
                    if (s.lessAuthors.isNotEmpty()) {
                        item { PreferenceGroupHeader(stringResource(Res.string.not_recommended)) }
                        s.lessAuthors.forEach { key ->
                            item(key = "x:$key") {
                                val (net, handle) = key.split(':', limit = 2).let { (a, b) -> runCatching { Network.valueOf(a) }.getOrNull() to b }
                                Removable("@$handle", stringResource(Res.string.recommend_again), network = net) { vm.tuneForYou { allowAuthor(key) } }
                            }
                        }
                    }
                }
                else -> {
                    val disliked = s.disliked.withIndex().filter { it.value.isNotBlank() }
                    if (disliked.isEmpty()) item { Note(stringResource(Res.string.nothing_yet_tap_not_interested_on_a_post)) }
                    disliked.forEach { (i, text) -> item(key = "d:$i:$text") { Removable(text, stringResource(Res.string.forget_this)) { vm.tuneForYou { forgetDisliked(i) } } } }
                }
            }
        }
    }
}

/** Everyone followed on this device: add anyone by handle on any server or network, no account needed. */
@Composable
fun LocalFollowsScreen(vm: FeedViewModel) {
    var handle by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun add() {
        if (handle.isBlank() || busy) return
        busy = true
        error = null
        scope.launch {
            error = vm.followLocally(handle)
            if (error == null) handle = ""
            busy = false
        }
    }
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.following_on_this_device), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Note(stringResource(Res.string.follow_anyone_on_any_server_or_network_w))
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        handle, { handle = it; error = null }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text(stringResource(Res.string.user_server_a_bluesky_handle_or_an_npub)) },
                        isError = error != null, supportingText = error?.let { { Text(it) } },
                        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }),
                    )
                    androidx.compose.material3.Button(onClick = ::add, enabled = handle.isNotBlank() && !busy) { Text(stringResource(Res.string.follow)) }
                }
            }
            if (vm.localFollows.isNotEmpty()) item { PreferenceGroupHeader(if (vm.localFollows.size == 1) "1 person" else stringResource(Res.string.people, (vm.localFollows.size).toString())) }
            vm.localFollows.forEach { f ->
                item(key = "f:${f.network}:${f.handle}") {
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.openProfile(f.person()) }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box {
                            PersonPicture(f.avatar, f.name, f.handle, Modifier.size(40.dp))
                            NetworkBadge(f.network, Modifier.align(Alignment.BottomEnd))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(f.handle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { vm.unfollowLocally(f) }) { Text(stringResource(Res.string.unfollow)) }
                    }
                }
            }
        }
    }
}

/** Less ◀────●────▶ More, in five steps. */
@Composable
private fun Tuner(label: String, value: Double, note: String? = null, network: Network? = null, onChange: (Double) -> Unit) {
    var v by remember(value) { mutableStateOf(value.toFloat()) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            network?.let { NetworkLogo(it, Modifier.size(16.dp)) }
            Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text(
                when { v <= -0.75f -> stringResource(Res.string.much_less); v < -0.1f -> stringResource(Res.string.less); v >= 0.75f -> stringResource(Res.string.much_more); v > 0.1f -> stringResource(Res.string.more_2); else -> stringResource(Res.string.ui_as_learned) },
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = v, onValueChange = { v = it }, onValueChangeFinished = { onChange(v.toDouble()) },
            valueRange = -1f..1f, steps = 3,
            modifier = Modifier.describedAs(stringResource(Res.string.less_or_more, (label).toString())),
        )
    }
}

@Composable
private fun Removable(text: String, action: String, note: String? = null, network: Network? = null, onRemove: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    network?.let { NetworkLogo(it, Modifier.size(16.dp)) }
    Column(Modifier.weight(1f)) {
        Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    IconButton(onClick = onRemove) { Icon(Ix.Close.vec(), "$action: $text", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

// ---------------- custom feed editor ----------------

/**
 * A custom feed is a recipe: what it shows (hashtags, words, people, communities, servers, each limited to some
 * networks or servers if you like) and what it never shows. The Preview tab is the real feed, live as you change the
 * recipe, with where its posts come from: tap one of those to keep it out.
 */
@Composable
fun CustomFeedEditor(vm: FeedViewModel, id: String?) {
    val existing = vm.customFeeds.firstOrNull { it.id == id }
    var draft by remember { mutableStateOf(existing ?: CustomFeed(kotlin.uuid.Uuid.random().toString(), "", emptyList())) }
    var confirmDelete by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf<HomeTab?>(null) }
    // The preview follows the recipe, not the name.
    LaunchedEffect(draft.copy(name = "")) { tab = vm.previewFeed(draft.copy(name = "")) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { vm.endPreview() } }
    val state = tab?.let { vm.feed(it) }
    val pager = androidx.compose.foundation.pager.rememberPagerState { 2 }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val save: () -> Unit = {
        vm.saveCustomFeed(draft.copy(name = draft.name.trim().ifEmpty { draft.sources.first().title }))
        vm.message = "\"${draft.name.trim().ifEmpty { draft.sources.first().title }}\" is on Home."
        vm.pop()
    }
    Scaffold(topBar = {
        Column {
            AppBar(
                title = if (existing == null) stringResource(Res.string.new_custom_feed) else stringResource(Res.string.edit_feed), navigateUp = { vm.pop() },
                actions = { TextButton(enabled = draft.sources.isNotEmpty(), onClick = save) { Text(stringResource(Res.string.save)) } },
            )
            androidx.compose.material3.PrimaryTabRow(selectedTabIndex = pager.currentPage, containerColor = MaterialTheme.colorScheme.background) {
                listOf(stringResource(Res.string.steps), stringResource(Res.string.preview) + (state?.posts?.size?.takeIf { it > 0 }?.let { " · $it" } ?: "")).forEachIndexed { i, t ->
                    androidx.compose.material3.Tab(selected = pager.currentPage == i, onClick = { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(t) })
                }
            }
        }
    }) { pad ->
        androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize().padding(pad)) { page ->
            if (page == 0) Recipe(vm, draft, { draft = it }, onDelete = if (existing != null) ({ confirmDelete = true }) else null, onSave = save)
            else Preview(vm, draft, tab, state) { draft = it }
        }
    }
    if (confirmDelete && existing != null) ConfirmDialog("Delete \"${existing.name}\"?", stringResource(Res.string.it_s_removed_from_home_too), stringResource(Res.string.delete), { confirmDelete = false }) {
        vm.deleteCustomFeed(existing); vm.pop()
    }
}

@Composable
private fun Recipe(vm: FeedViewModel, draft: CustomFeed, onChange: (CustomFeed) -> Unit, onDelete: (() -> Unit)?, onSave: () -> Unit) {
    var opened by remember { mutableStateOf<Int?>(if (draft.steps.isEmpty()) null else -1) }
    fun setSteps(l: List<FeedStep>) = onChange(draft.copy(steps = l))
    fun add(st: FeedStep) { setSteps(draft.steps + st); opened = draft.steps.size }
    // A new feed starts with a Bring in step, open and ready to type into.
    LaunchedEffect(Unit) { if (draft.steps.isEmpty()) { setSteps(listOf(FeedStep(FeedStep.Type.Bring))); opened = 0 } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(draft.name, { onChange(draft.copy(name = it)) }, label = { Text(stringResource(Res.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp))
            Note(stringResource(Res.string.steps_run_from_the_top_leave_out_and_kee))
        }
        itemsIndexed(draft.steps, key = { i, _ -> "step:$i" }) { i, st ->
            StepCard(
                vm, draft, i, st, open = opened == i,
                onOpen = { opened = if (opened == i) null else i },
                onMove = { d ->
                    val j = i + d
                    if (j in draft.steps.indices) {
                        setSteps(draft.steps.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t })
                        opened = when (opened) { i -> j; j -> i; else -> opened }
                    }
                },
                onChange = { n -> setSteps(draft.steps.toMutableList().also { it[i] = n }) },
                onRemove = { setSteps(draft.steps.filterIndexed { k, _ -> k != i }); opened = null },
            )
        }
        item {
            Text(stringResource(Res.string.add_a_step), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FeedStep.Type.entries.forEach { t ->
                    androidx.compose.material3.AssistChip(onClick = { add(FeedStep(t)) }, label = { Text(t.label) }, leadingIcon = { Icon(Ix.Add.vec(), null, Modifier.size(16.dp)) })
                }
            }
        }
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.Button(enabled = draft.sources.isNotEmpty(), onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.save_and_pin_to_home)) }
                if (onDelete != null) OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.delete_feed), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

/** One step: its number, what it does, arrows to move it, and (opened) its settings. */
@Composable
private fun StepCard(vm: FeedViewModel, draft: CustomFeed, i: Int, st: FeedStep, open: Boolean, onOpen: () -> Unit, onMove: (Int) -> Unit, onChange: (FeedStep) -> Unit, onRemove: () -> Unit) {
    val s = st.source
    // A Bring in step says at once whether it finds anything, with the steps below it applied.
    var found by remember(s, draft.steps.drop(i + 1)) { mutableStateOf<Result<List<Post>>?>(null) }
    if (s != null) LaunchedEffect(s, draft.steps.drop(i + 1)) { found = vm.previewCustom(draft, s) }
    androidx.compose.material3.OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(st.type.label, style = MaterialTheme.typography.titleSmall)
                Text(st.summary.ifEmpty { stringResource(Res.string.tap_to_set_up) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                found?.let { r ->
                    val n = r.getOrNull()?.size ?: 0
                    Text(
                        when { r.isFailure -> r.exceptionOrNull()?.friendly ?: stringResource(Res.string.doesn_t_answer); n == 0 -> stringResource(Res.string.nothing_right_now_with_these_steps); else -> stringResource(Res.string.recent_posts, (n).toString()) },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (r.isFailure || n == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { onMove(-1) }, enabled = i > 0) { Icon(Ix.ChevronUp.vec(), stringResource(Res.string.move_step_up, (i + 1).toString()), Modifier.size(20.dp)) }
            IconButton(onClick = { onMove(1) }, enabled = i < draft.steps.lastIndex) { Icon(Ix.ChevronDown.vec(), stringResource(Res.string.move_step_down, (i + 1).toString()), Modifier.size(20.dp)) }
        }
        if (open) Column(Modifier.padding(bottom = 8.dp)) {
            when (st.type) {
                FeedStep.Type.Bring -> if (s == null) {
                    SmartAdd("#hashtags, words, @people, a community or server", { t -> CustomSource.readings(t).map { it.title to it.kind.label } }) { t, k ->
                        onChange(st.copy(source = CustomSource.readings(t)[k]))
                    }
                    Note(stringResource(Res.string.separate_several_with_commas_cat_kitten))
                } else SourceBody(s, found?.getOrNull().orEmpty()) { onChange(st.copy(source = it)) }
                FeedStep.Type.Leave, FeedStep.Type.Keep -> RuleBody(st, onChange)
                FeedStep.Type.Sort -> androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FeedStep.Order.entries.forEach { o -> androidx.compose.material3.FilterChip(selected = st.order == o, onClick = { onChange(st.copy(order = o)) }, label = { Text(o.label) }) }
                }
            }
            TextButton(onClick = onRemove, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(Res.string.remove_step), color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** Leave out / Keep only: what it looks at, and the values. */
@Composable
private fun RuleBody(st: FeedStep, onChange: (FeedStep) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FeedStep.Field.entries.forEach { f ->
            androidx.compose.material3.FilterChip(selected = st.field == f, onClick = { if (st.field != f) onChange(st.copy(field = f, values = emptyList())) }, label = { Text(f.label) })
        }
    }
    @Composable
    fun choices(options: List<Pair<String, String>>, icon: (@Composable (String) -> Unit)? = null) =
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (v, label) ->
                val on = v in st.values
                androidx.compose.material3.FilterChip(
                    selected = on, onClick = { onChange(st.copy(values = if (on) st.values - v else st.values + v)) }, label = { Text(label) },
                    leadingIcon = icon?.let { { it(v) } },
                )
            }
        }
    when (st.field) {
        FeedStep.Field.Networks -> choices(publicNetworks.map { it.name to it.label }) { NetworkLogo(Network.valueOf(it), Modifier.size(16.dp)) }
        FeedStep.Field.Kinds -> choices(FeedStep.kinds)
        FeedStep.Field.Languages -> choices((listOf(Lang.device.substringBefore('-')) + listOf("en", "ja", "es", "de", "fr", "pt", "ko", "zh", "it", "nl", "pl", "ru", "tr", "ar", "id", "hi")).distinct().map { it to Lang.name(it) })
        else -> {
            val clean: (String) -> String = when (st.field) {
                FeedStep.Field.Servers, FeedStep.Field.Links -> ::cleanHost
                FeedStep.Field.Tags -> { t -> t.trim().removePrefix("#").filter { it.isLetterOrDigit() || it == '_' } }
                FeedStep.Field.People -> { t -> t.trim().removePrefix("@") }
                else -> { t -> t.trim() }
            }
            // Several at once: commas split them.
            HostList(st.values, st.field.hint, clean = clean, split = true) { onChange(st.copy(values = it)) }
        }
    }
}

/** A Bring in step's source: its words or tags, and where to look. */
@Composable
private fun SourceBody(s: CustomSource, posts: List<Post>, onChange: (CustomSource) -> Unit) {
    if (s.kind == CustomSource.Kind.Tag || s.kind == CustomSource.Kind.Keyword) {
        val tag = s.kind == CustomSource.Kind.Tag
        Note(if (tag) stringResource(Res.string.posts_with_any_of_these_hashtags) else stringResource(Res.string.posts_with_any_of_these_words))
        HostList(s.words, if (tag) stringResource(Res.string.add_hashtags) else stringResource(Res.string.add_words), clean = { w -> w.trim().removePrefix("#").let { if (tag) it.filter { c -> c.isLetterOrDigit() || c == '_' } else it } }, split = true) {
            if (it.isNotEmpty()) onChange(s.copy(value = it.joinToString(", ")))
        }
    }
    Note(if (s.networks.isEmpty()) stringResource(Res.string.from_every_network_pick_some_to_take_onl) else stringResource(Res.string.only_from) + s.networks.joinToString { it.label } + ".")
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        publicNetworks.forEach { n ->
            androidx.compose.material3.FilterChip(
                selected = n in s.networks,
                onClick = { onChange(s.copy(networks = if (n in s.networks) s.networks - n else s.networks + n)) },
                label = { Text(n.label) }, leadingIcon = { NetworkLogo(n, Modifier.size(16.dp)) },
            )
        }
    }
    if (s.kind == CustomSource.Kind.Tag || s.kind == CustomSource.Kind.Keyword) {
        Note(if (s.servers.isEmpty()) stringResource(Res.string.looked_up_on_every_server_add_servers_to) else stringResource(Res.string.looked_up_only_on_these_servers))
        HostList(s.servers, "pixelfed.social") { onChange(s.copy(servers = it)) }
        // The servers its posts come from now, busiest first: one tap to look only there.
        val seen = posts.groupingBy { it.authorDomain }.eachCount().filterKeys { '.' in it && it !in s.servers }.entries.sortedByDescending { it.value }.take(8)
        if (seen.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            seen.forEach { (h, n) ->
                androidx.compose.material3.AssistChip(onClick = { onChange(s.copy(servers = s.servers + h)) }, label = { Text("$h · $n") }, leadingIcon = { Icon(Ix.Add.vec(), null, Modifier.size(16.dp)) })
            }
        }
    }
    app.marumaru.mihon.SwitchPreferenceWidget(title = stringResource(Res.string.only_posts_with_pictures_or_video), checked = s.mediaOnly, onCheckedChanged = { onChange(s.copy(mediaOnly = it)) })
}

/** A field that offers what its text could be, as you type; picking one adds it. */
@Composable
private fun SmartAdd(hint: String, readings: (String) -> List<Pair<String, String>>, onPick: (String, Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val options = readings(text)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        OutlinedTextField(
            text, { text = it }, singleLine = true, placeholder = { Text(hint) }, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (options.isNotEmpty()) { onPick(text, 0); text = "" } }),
        )
        options.forEachIndexed { i, (label, kind) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPick(text, i); text = "" }.padding(horizontal = 4.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ix.Add.vec(), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(label, Modifier.padding(start = 12.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(kind, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The feed as it'll look, and where its posts come from: tap a network or server to keep it out. */
@Composable
private fun Preview(vm: FeedViewModel, draft: CustomFeed, tab: HomeTab?, state: FeedState?, onChange: (CustomFeed) -> Unit) {
    if (draft.sources.isEmpty() || tab == null || state == null) { EmptyScreen(stringResource(Res.string.bring_something_in_on_the_steps_tab_and)); return }
    val posts = rememberSteady(state.posts.filtered(vm.filter.copy(networks = Network.entries.toSet()), keepOrder = true))
    val networks = posts.groupingBy { it.network }.eachCount().entries.sortedByDescending { it.value }
    val servers = posts.groupingBy { it.authorDomain }.eachCount().filterKeys { '.' in it }.entries.sortedByDescending { it.value }.take(20)
    Column(Modifier.fillMaxSize()) {
        if (posts.isNotEmpty()) {
            Text(stringResource(Res.string.from_tap_to_leave_out), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
            androidx.compose.foundation.lazy.LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(networks.size) { i ->
                    val (n, c) = networks[i]
                    androidx.compose.material3.AssistChip(onClick = { onChange(draft.leaveOut(FeedStep.Field.Networks, n.name)) }, label = { Text("${n.label} · $c") }, leadingIcon = { NetworkLogo(n, Modifier.size(16.dp)) })
                }
                items(servers.size) { i ->
                    val (h, c) = servers[i]
                    androidx.compose.material3.AssistChip(onClick = { onChange(draft.leaveOut(FeedStep.Field.Servers, h)) }, label = { Text("$h · $c") })
                }
            }
        }
        if (state.errors.isNotEmpty()) Note(state.errors.joinToString("\n"))
        when {
            posts.isEmpty() && (state.loading || !state.loaded) -> Loading()
            posts.isEmpty() -> EmptyScreen(stringResource(Res.string.nothing_comes_through_with_this_recipe_r))
            else -> PostFeed(vm, posts, vm.view.display, vm.filter.cw, onLoadMore = { vm.loadMore(tab) }, loadingMore = state.loadingMore)
        }
    }
}

/** A list of servers (or words) with a field to add more. */
@Composable
private fun HostList(items: List<String>, hint: String, clean: (String) -> String = ::cleanHost, split: Boolean = false, onChange: (List<String>) -> Unit) {
    var text by remember { mutableStateOf("") }
    val add = {
        val added = (if (split) text.split(',') else listOf(text)).map(clean).filter { it.isNotBlank() }
        if (added.isNotEmpty()) onChange((items + added).distinct())
        text = ""
    }
    Column {
        items.forEach { h -> Removable(h, stringResource(Res.string.remove)) { onChange(items - h) } }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { text = it }, singleLine = true, placeholder = { Text(hint) }, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            TextButton(enabled = text.isNotBlank(), onClick = add) { Text(stringResource(Res.string.add)) }
        }
    }
}

/** Pick a custom feed to add [source] to, or start a new one. */
@Composable
fun AddToCustomFeedDialog(vm: FeedViewModel, source: CustomSource, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.add_to_a_custom_feed, (source.title).toString())) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                vm.customFeeds.forEach { f ->
                    val has = source in f.sources
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = !has) { vm.addToCustomFeed(f, source); onDismiss() }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Ix.Feeds.vec(), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                        Text(f.name, Modifier.padding(start = 12.dp).weight(1f))
                        if (has) Text(stringResource(Res.string.added), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(newName, { newName = it }, singleLine = true, placeholder = { Text(stringResource(Res.string.new_feed_name)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = newName.isNotBlank(), onClick = { vm.addToCustomFeed(null, source, newName.trim()); onDismiss() }) { Text(stringResource(Res.string.create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
