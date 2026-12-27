package app.marumaru.ui.screens

import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.components.ChoiceChip

import app.marumaru.ui.components.AppField

import app.marumaru.ui.components.whenDone
import app.marumaru.ui.components.plainKeyboard
import app.marumaru.config.Has
import app.marumaru.ui.theme.mainText
import app.marumaru.model.networks
import app.marumaru.networks.private.networkName
import app.marumaru.Tab
import app.marumaru.ai.ForYou
import app.marumaru.features.CustomFeed
import app.marumaru.features.CustomSource
import app.marumaru.features.FeedStep
import app.marumaru.features.Feeds
import app.marumaru.features.Lang
import app.marumaru.features.Links
import app.marumaru.features.Servers
import app.marumaru.model.Account
import app.marumaru.model.FeedSource
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.Sort
import app.marumaru.model.cleanHost
import app.marumaru.model.filtered
import app.marumaru.model.publicNetworks
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.query
import app.marumaru.ui.state.AllTab
import app.marumaru.ui.state.FeedState
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.FollowingTab
import app.marumaru.ui.state.ForYouTab
import app.marumaru.ui.state.HomeTab
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.Slider
import app.marumaru.ui.components.SwitchPreferenceWidget
import app.marumaru.ui.components.header
import app.marumaru.ui.components.padding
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import app.marumaru.i18n.uiText
import app.marumaru.ui.components.TextButton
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
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.PreferenceGroupHeader
import app.marumaru.ui.components.secondaryItemAlpha
import kotlinx.coroutines.launch

// ---------------- Home feeds ----------------

/** Home's tabs in order (built-ins, then pinned feeds you can move or remove), and each account's feeds to add, folded away until opened. */
@Composable
fun FeedsScreen(vm: FeedViewModel) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(topBar = { AppBar(title = "Home feeds", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { PreferenceGroupHeader("Tabs on Home") }
            val tabs = vm.allTabs
            itemsIndexed(tabs, key = { _, t -> "tab:${t.key}" }) { i, t ->
                val f = t.source
                val custom = f?.account == CustomFeed.CUSTOM
                val hidden = t.key in vm.hiddenTabs
                FeedRow(
                    if (f == null || custom) null else f.network,
                    t.title + if (hidden) " (hidden)" else "",
                    when {
                        t == FollowingTab -> "Your timelines from every account"
                        t == ForYouTab -> "Ranked for you on your phone"
                        t == AllTab -> "Popular on every network"
                        custom -> "Custom feed · ${f!!.subtitle}"
                        else -> vm.viewers(f!!).joinToString(", ") { it.handle }.ifEmpty { f.subtitle }
                    },
                    builtIn = f == null,
                ) {
                    IconButton(onClick = { vm.moveTab(t.key, -1) }, enabled = i > 0) { Icon(Ix.ChevronUp, "Move ${t.title} left", Modifier.size(20.dp)) }
                    IconButton(onClick = { vm.moveTab(t.key, 1) }, enabled = i < tabs.lastIndex) { Icon(Ix.ChevronDown, "Move ${t.title} right", Modifier.size(20.dp)) }
                    when {
                        f == null -> IconButton(onClick = { vm.setTabHidden(t.key, !hidden) }) {
                            Icon(if (hidden) Ix.EyeSlash else Ix.Eye, if (hidden) "Show ${t.title}" else "Hide ${t.title}", Modifier.size(20.dp))
                        }
                        custom -> IconButton(onClick = { vm.push(Route.EditCustomFeed(f!!.param)) }) { Icon(Ix.Edit, "Edit ${t.title}", Modifier.size(20.dp)) }
                        else -> IconButton(onClick = { vm.setPinned(f!!, false) }) { Icon(Ix.Minus, "Remove ${t.title} from Home", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (vm.pinned.isEmpty()) item {
                Text("Add feeds, lists, communities or channels below and they appear as tabs on Home.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha())
            }

            if (Has.customFeeds) {
                item { PreferenceGroupHeader("Custom feeds") }
                item {
                    Text(
                        "Mix people, hashtags, servers and keywords from any network into one feed. No account needed.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).secondaryItemAlpha(),
                    )
                }
                vm.customFeeds.forEach { c ->
                    item(key = "custom:${c.id}") {
                        FeedRow(null, c.name, c.sources.joinToString(", ") { it.title }) {
                            IconButton(onClick = { vm.push(Route.EditCustomFeed(c.id)) }) { Icon(Ix.Edit, "Edit ${c.name}", Modifier.size(20.dp)) }
                        }
                    }
                }
                item {
                    TextButton(onClick = { vm.push(Route.EditCustomFeed(null)) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Icon(Ix.Add, null, Modifier.size(18.dp).padding(end = 4.dp))
                        Text("New custom feed")
                    }
                }
            }

            item { PreferenceGroupHeader("Add from your accounts") }
            if (vm.accounts.isEmpty()) item { EmptyItem("Sign in to add feeds from your networks.") }
            vm.accounts.forEach { a ->
                item(key = "acct:${a.key}") {
                    val expanded = open == a.key
                    val count = vm.pinned.count { p -> vm.viewers(p).any { it.key == a.key } }
                    Row(
                        Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "Hide feeds" else "Show feeds") { open = if (expanded) null else a.key }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        NetworkMark(a.network, 32)
                        Column(Modifier.weight(1f)) {
                            Text(a.handle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(networkName(a.network, a.host) + if (count > 0) " · $count on Home" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(if (expanded) Ix.Minus else Ix.Add, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (reduceMotion()) {
                        if (expanded) AccountFeeds(vm, a)
                    } else AnimatedVisibility(expanded) { AccountFeeds(vm, a) }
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
            builtIn -> Icon(Ix.Home, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> Icon(Ix.Feeds, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.mainText)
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
        val on = vm.isOnHome(f)
        FeedRow(f.network, f.title, f.subtitle) {
            IconButton(onClick = { vm.setPinned(f, !on) }) {
                Icon(if (on) Ix.Tick else Ix.Add, if (on) "Remove ${f.title} from Home" else "Add ${f.title} to Home", Modifier.size(22.dp),
                    tint = if (on) MaterialTheme.colorScheme.mainText else MaterialTheme.colorScheme.onSurface)
            }
        }
    }

    Column(Modifier.padding(bottom = 8.dp)) {
        if (a.network == Network.Bluesky) {
            AppField(
                query, { query = it }, singleLine = true,
                placeholder = { Text("Search Bluesky feeds") },
                leadingIcon = { Icon(Ix.Search, null) },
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
                    f.isFailure -> Note("Search failed: ${f.exceptionOrNull()?.friendly}")
                    f.getOrThrow().isEmpty() -> Note("No feeds match \"$query\".")
                    else -> f.getOrThrow().forEach { row(it) }
                }
                return@Column
            }
        }
        val r = result
        when {
            r == null -> Loading()
            r.isFailure -> Note("Couldn't load feeds: ${r.exceptionOrNull()?.friendly}")
            r.getOrThrow().isEmpty() -> Note("Nothing to add from this account yet.")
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
    Scaffold(topBar = { AppBar(title = "For you", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Note(
                    "Your timelines mixed with what's popular across the fediverse, ranked by a model that runs only on your phone. " +
                        "It has learned from ${s.updates} things you did. Changes apply as you scroll and when you pull to refresh.",
                )
            }
            item { Part("Show me", uiText.rankingControls) { vm.push(Route.ForYouPart("show")) } }
            item { Part("Networks and servers", count(s.servers.size, "server you engage with", "servers you engage with")) { vm.push(Route.ForYouPart("sources")) } }
            item {
                Part("Posts it learned from", count(memories.count { it.kind != "Opened" }, "post you engaged with", "posts you engaged with") +
                    memories.count { it.kind == "Opened" }.takeIf { it > 0 }?.let { " · $it opened" }.orEmpty()) { vm.push(Route.ForYouPart("posts")) }
            }
            item { Part("Things you like in pictures", s.objects.take(4).joinToString(", ") { it.first }.ifBlank { "None yet" }) { vm.push(Route.ForYouPart("things")) } }
            item { Part("People", count(s.authors.size, "person you engage with", "people you engage with") + s.lessAuthors.size.takeIf { it > 0 }?.let { " · $it not recommended" }.orEmpty()) { vm.push(Route.ForYouPart("people")) } }
            item { Part("Not interested in", count(s.disliked.count { it.isNotBlank() }, "post", "posts")) { vm.push(Route.ForYouPart("less")) } }
            item {
                OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("Start over", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (confirmReset) ConfirmDialog("Start For you over?", "Forgets everything it learned and your settings here. None of it ever left your phone.", "Start over", { confirmReset = false }) { vm.resetForYou() }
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
    Icon(Ix.ArrowRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** One part of For you's settings, on its own screen. */
@Composable
fun ForYouPartScreen(vm: FeedViewModel, part: String) {
    val s = vm.forYouSummary
    var expanded by remember { mutableStateOf(setOf<String>()) }
    val title = when (part) {
        "show" -> "Show me"; "sources" -> "Networks and servers"; "posts" -> "Posts it learned from"
        "things" -> "Things you like in pictures"; "people" -> "People"; else -> "Not interested in"
    }
    Scaffold(topBar = { AppBar(title = title, navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            when (part) {
                "show" -> {
                    ForYou.Knob.entries.forEach { k ->
                        item(key = "k:${k.name}") {
                            val label = when (k) {
                                ForYou.Knob.Topics -> uiText.topicsYouLike
                                ForYou.Knob.Following -> uiText.fromTimelines
                                else -> k.label
                            }
                            Tuner(label, s.knobs[k] ?: 0.0) { v -> vm.tuneForYou { setKnob(k, v) } }
                        }
                    }
                    item {
                        TextButton(
                            onClick = { vm.tuneForYou { resetKnobs() } },
                            enabled = s.knobs.values.any { it != 0.0 },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) { Text(uiText.resetRankingControls) }
                    }
                }
                "sources" -> {
                    item { PreferenceGroupHeader("Networks") }
                    networks.forEach { n ->
                        item(key = "n:${n.name}") {
                            val learned = s.networks[n] ?: 0.0
                            Tuner(n.label, s.networkBias[n] ?: 0.0, note = if (learned > 0) "${learned.toInt()} interactions" else null, network = n) { v -> vm.tuneForYou { setNetworkBias(n, v) } }
                        }
                    }
                    item { PreferenceGroupHeader("Servers") }
                    if (s.servers.isEmpty()) item { Note("Servers show up here as you engage with people on them.") }
                    s.servers.forEach { (server, learned) ->
                        item(key = "s:$server") { Tuner(server, s.serverBias[server] ?: 0.0, note = "${learned.toInt().coerceAtLeast(1)} interactions") { v -> vm.tuneForYou { setServerBias(server, v) } } }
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
                            item(key = "m:$key:${m.index}") { Removable(m.text, "Forget this", note = m.kind) { vm.tuneForYou { forgetLiked(m.index) } } }
                        }
                        if (key !in expanded && items.size > 15) item(key = "more:$key") {
                            TextButton(onClick = { expanded = expanded + key }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Show all ${items.size}") }
                        }
                    }
                    section("liked", "Because you liked", "Nothing yet. Like, reply to, repost or bookmark posts and they show up here.",
                        memories.filter { it.kind != "Opened" && it.tone != "negative" })
                    section("negative", "Upsetting posts you engaged with", null, memories.filter { it.kind != "Opened" && it.tone == "negative" })
                    section("opened", "Posts you opened · these count much less", null, memories.filter { it.kind == "Opened" })
                }
                "things" -> {
                    if (s.objects.isEmpty()) item { Note("Like posts with pictures and what's in them (cats, birds, mountains…) shows up here, and you'll see more of it.") }
                    s.objects.forEach { (name, _) ->
                        item(key = "o:$name") { Removable(name.replaceFirstChar { it.uppercase() }, "Forget this") { vm.tuneForYou { forgetObject(name) } } }
                    }
                }
                "people" -> {
                    item { PreferenceGroupHeader("People you engage with") }
                    if (s.authors.isEmpty()) item { Note("Nobody yet.") }
                    s.authors.forEach { (key, score) ->
                        item(key = "a:$key") {
                            val (net, handle) = key.split(':', limit = 2).let { (a, b) -> runCatching { Network.valueOf(a) }.getOrNull() to b }
                            Removable("@$handle", "Stop boosting", note = "${score.toInt()} interactions", network = net) { vm.tuneForYou { forgetAuthor(key) } }
                        }
                    }
                    if (s.lessAuthors.isNotEmpty()) {
                        item { PreferenceGroupHeader("Not recommended") }
                        s.lessAuthors.forEach { key ->
                            item(key = "x:$key") {
                                val (net, handle) = key.split(':', limit = 2).let { (a, b) -> runCatching { Network.valueOf(a) }.getOrNull() to b }
                                Removable("@$handle", "Recommend again", network = net) { vm.tuneForYou { allowAuthor(key) } }
                            }
                        }
                    }
                }
                else -> {
                    val disliked = s.disliked.withIndex().filter { it.value.isNotBlank() }
                    if (disliked.isEmpty()) item { Note("Nothing yet. Tap ⋯ › Not interested on a post and it shows up here.") }
                    disliked.forEach { (i, text) -> item(key = "d:$i:$text") { Removable(text, "Forget this") { vm.tuneForYou { forgetDisliked(i) } } } }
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
    Scaffold(topBar = { AppBar(title = "Following on this device", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Note("Follow anyone on any server or network without an account. It stays on this phone; their posts come into Following and For you. You can also tap Follow on any profile.")
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppField(
                        handle, { handle = it; error = null }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("@user@server, a Bluesky handle or an npub") },
                        isError = error != null, supportingText = error?.let { { Text(it) } },
                        keyboardOptions = plainKeyboard(androidx.compose.ui.text.input.KeyboardType.Email, ::add), keyboardActions = whenDone(::add),
                    )
                    androidx.compose.material3.Button(onClick = ::add, enabled = handle.isNotBlank() && !busy) { Text("Follow") }
                }
            }
            if (vm.localFollows.isNotEmpty()) item { PreferenceGroupHeader(if (vm.localFollows.size == 1) "1 person" else "${vm.localFollows.size} people") }
            vm.localFollows.forEach { f ->
                item(key = "f:${f.network}:${f.handle}") {
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.openProfile(f.person()) }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box {
                            PersonPicture(f.person(), Modifier.size(40.dp))
                            NetworkBadge(f.network, Modifier.align(Alignment.BottomEnd))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(f.handle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { vm.unfollowLocally(f) }) { Text("Unfollow") }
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
                when { v <= -0.75f -> "Much less"; v < -0.1f -> "Less"; v >= 0.75f -> "Much more"; v > 0.1f -> "More"; else -> "As learned" },
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = v, onValueChange = { v = it }, onValueChangeFinished = { onChange(v.toDouble()) },
            valueRange = -1f..1f, steps = 3,
            modifier = Modifier.semantics { contentDescription = "$label: less or more" },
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
    IconButton(onClick = onRemove) { Icon(Ix.Close, "$action: $text", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

// ---------------- custom feed editor ----------------

/** An offscreen first page may finish normally, but only its visible reader can start a directory search. */
@Composable
internal fun CustomFeedExpansion(vm: FeedViewModel, tab: HomeTab) {
    if (tab.source?.account != CustomFeed.CUSTOM || LocalCovered.current || !vm.canPrepareFeed) return
    val state = vm.feed(tab)
    if (!state.loaded || state.loading) return
    androidx.lifecycle.compose.LifecycleResumeEffect(vm, tab.key, state.version) {
        val stop = vm.widenCustom(tab)
        onPauseOrDispose { stop() }
    }
}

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
    tab?.let { CustomFeedExpansion(vm, it) }
    val state = tab?.let { vm.feed(it) }
    val still = reduceMotion()
    val pager = androidx.compose.foundation.pager.rememberPagerState { 2 }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val leave = rememberLeave(if (existing == null) draft.name.isNotBlank() || draft.sources.isNotEmpty() else draft != existing) { vm.pop() }
    val save: () -> Unit = {
        vm.saveCustomFeed(draft.copy(name = draft.name.trim().ifEmpty { draft.sources.first().title }))
        vm.message = "\"${draft.name.trim().ifEmpty { draft.sources.first().title }}\" is on Home."
        vm.pop()
    }
    Scaffold(topBar = {
        Column {
            AppBar(
                title = if (existing == null) "New custom feed" else "Edit feed", navigateUp = leave,
                actions = { TextButton(enabled = draft.sources.isNotEmpty(), onClick = save) { Text("Save") } },
            )
            androidx.compose.material3.PrimaryTabRow(selectedTabIndex = pager.currentPage, containerColor = MaterialTheme.colorScheme.background) {
                listOf("Steps", "Preview" + (state?.posts?.size?.takeIf { it > 0 }?.let { " · $it" } ?: "")).forEachIndexed { i, t ->
                    app.marumaru.ui.components.Tab(selected = pager.currentPage == i, onClick = { scope.launch { if (still) pager.scrollToPage(i) else pager.animateScrollToPage(i) } }, text = { Text(t) })
                }
            }
        }
    }) { pad ->
        androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize().padding(pad)) { page ->
            if (page == 0) Recipe(vm, draft, { draft = it }, onDelete = if (existing != null) ({ confirmDelete = true }) else null, onSave = save)
            else Preview(vm, draft, tab, state) { draft = it }
        }
    }
    if (confirmDelete && existing != null) ConfirmDialog("Delete \"${existing.name}\"?", "It's removed from Home too.", "Delete", { confirmDelete = false }) {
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
            AppField(draft.name, { onChange(draft.copy(name = it)) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp))
            Note("Steps run from the top. Leave out and Keep only act on what's brought in above them.")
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
            Text("Add a step", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FeedStep.Type.entries.forEach { t ->
                    androidx.compose.material3.AssistChip(onClick = { add(FeedStep(t)) }, label = { Text(t.label) }, leadingIcon = { Icon(Ix.Add, null, Modifier.size(16.dp)) })
                }
            }
        }
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.Button(enabled = draft.sources.isNotEmpty(), onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text("Save and pin to Home") }
                if (onDelete != null) OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) { Text("Delete feed", color = MaterialTheme.colorScheme.error) }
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
                Text(st.summary.ifEmpty { "Tap to set up" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                found?.let { r ->
                    val n = r.getOrNull()?.size ?: 0
                    Text(
                        when { r.isFailure -> r.exceptionOrNull()?.friendly ?: "Doesn't answer."; n == 0 -> "Nothing right now with these steps."; else -> "$n recent posts" },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (r.isFailure || n == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { onMove(-1) }, enabled = i > 0) { Icon(Ix.ChevronUp, "Move step ${i + 1} up", Modifier.size(20.dp)) }
            IconButton(onClick = { onMove(1) }, enabled = i < draft.steps.lastIndex) { Icon(Ix.ChevronDown, "Move step ${i + 1} down", Modifier.size(20.dp)) }
        }
        if (open) Column(Modifier.padding(bottom = 8.dp)) {
            when (st.type) {
                FeedStep.Type.Bring -> if (s == null) {
                    SmartAdd("#hashtags, words, @people, a community or server", { t -> CustomSource.readings(t).map { it.title to it.kind.label } }) { t, k ->
                        onChange(st.copy(source = CustomSource.readings(t)[k]))
                    }
                    Note("Separate several with commas: cat, kitten, kitty.")
                } else SourceBody(s, found?.getOrNull().orEmpty()) { onChange(st.copy(source = it)) }
                FeedStep.Type.Leave, FeedStep.Type.Keep -> RuleBody(st, onChange)
                FeedStep.Type.Sort -> androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FeedStep.Order.entries.forEach { o -> ChoiceChip(selected = st.order == o, onClick = { onChange(st.copy(order = o)) }, label = { Text(o.label) }) }
                }
            }
            TextButton(onClick = onRemove, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Remove step", color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** Leave out / Keep only: what it looks at, and the values. */
@Composable
private fun RuleBody(st: FeedStep, onChange: (FeedStep) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FeedStep.Field.entries.forEach { f ->
            ChoiceChip(selected = st.field == f, onClick = { if (st.field != f) onChange(st.copy(field = f, values = emptyList())) }, label = { Text(f.label) })
        }
    }
    @Composable
    fun choices(options: List<Pair<String, String>>, icon: (@Composable (String) -> Unit)? = null) =
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (v, label) ->
                val on = v in st.values
                ChoiceChip(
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
        Note(if (tag) "Posts with any of these hashtags." else "Posts with any of these words.")
        HostList(s.words, if (tag) "Add hashtags" else "Add words", clean = { w -> w.trim().removePrefix("#").let { if (tag) it.filter { c -> c.isLetterOrDigit() || c == '_' } else it } }, split = true) {
            if (it.isNotEmpty()) onChange(s.copy(value = it.joinToString(", ")))
        }
    }
    Note(if (s.networks.isEmpty()) "From every network. Pick some to take only those." else "Only from " + s.networks.joinToString { it.label } + ".")
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        publicNetworks.forEach { n ->
            ChoiceChip(
                selected = n in s.networks,
                onClick = { onChange(s.copy(networks = if (n in s.networks) s.networks - n else s.networks + n)) },
                label = { Text(n.label) }, leadingIcon = { NetworkLogo(n, Modifier.size(16.dp)) },
            )
        }
    }
    if (s.kind == CustomSource.Kind.Tag || s.kind == CustomSource.Kind.Keyword) {
        Note(if (s.servers.isEmpty()) "Looked up on every server. Add servers to look only on those." else "Looked up only on these servers.")
        HostList(s.servers, "pixelfed.social") { onChange(s.copy(servers = it)) }
        // The servers its posts come from now, busiest first: one tap to look only there.
        val seen = posts.groupingBy { it.authorDomain }.eachCount().filterKeys { '.' in it && it !in s.servers }.entries.sortedByDescending { it.value }.take(8)
        if (seen.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            seen.forEach { (h, n) ->
                androidx.compose.material3.AssistChip(onClick = { onChange(s.copy(servers = s.servers + h)) }, label = { Text("$h · $n") }, leadingIcon = { Icon(Ix.Add, null, Modifier.size(16.dp)) })
            }
        }
    }
    app.marumaru.ui.components.SwitchPreferenceWidget(title = "Only posts with pictures or video", checked = s.mediaOnly, onCheckedChanged = { onChange(s.copy(mediaOnly = it)) })
}

/** A field that offers what its text could be, as you type; picking one adds it. */
@Composable
private fun SmartAdd(hint: String, readings: (String) -> List<Pair<String, String>>, onPick: (String, Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val options = readings(text)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        AppField(
            text, { text = it }, singleLine = true, placeholder = { Text(hint) }, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (options.isNotEmpty()) { onPick(text, 0); text = "" } }),
        )
        options.forEachIndexed { i, (label, kind) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPick(text, i); text = "" }.padding(horizontal = 4.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ix.Add, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.mainText)
                Text(label, Modifier.padding(start = 12.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(kind, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The feed as it'll look, and where its posts come from: tap a network or server to keep it out. */
@Composable
private fun Preview(vm: FeedViewModel, draft: CustomFeed, tab: HomeTab?, state: FeedState?, onChange: (CustomFeed) -> Unit) {
    if (draft.sources.isEmpty() || tab == null || state == null) { EmptyScreen("Bring something in on the Steps tab, and the feed appears here."); return }
    val posts = rememberSteady(state.posts.filtered(vm.filter.copy(networks = Network.entries.toSet()), keepOrder = true))
    val networks = posts.groupingBy { it.network }.eachCount().entries.sortedByDescending { it.value }
    val servers = posts.groupingBy { it.authorDomain }.eachCount().filterKeys { '.' in it }.entries.sortedByDescending { it.value }.take(20)
    Column(Modifier.fillMaxSize()) {
        if (posts.isNotEmpty()) {
            Text("From · tap to leave out", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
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
        if (state.errors.isNotEmpty() && state.posts.isEmpty()) Note(state.errors.map(::plainError).distinct().joinToString("\n"))
        when {
            posts.isEmpty() && (state.loading || !state.loaded) -> Loading()
            posts.isEmpty() -> EmptyScreen("Nothing comes through with this recipe right now.")
            else -> PostFeed(vm, posts, vm.view.display, vm.filter.cw, onLoadMore = { vm.loadMore(tab) }, loadingMore = state.loadingMore, pageRetry = vm.pageRetry(tab))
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
        items.forEach { h -> Removable(h, "Remove") { onChange(items - h) } }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            AppField(
                text, { text = it }, singleLine = true, placeholder = { Text(hint) }, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            TextButton(enabled = text.isNotBlank(), onClick = add) { Text("Add") }
        }
    }
}

/** Pick a custom feed to add [source] to, or start a new one. */
@Composable
fun AddToCustomFeedDialog(vm: FeedViewModel, source: CustomSource, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add ${source.title} to a custom feed") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                vm.customFeeds.forEach { f ->
                    val has = source in f.sources
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = !has) { vm.addToCustomFeed(f, source); onDismiss() }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Ix.Feeds, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.mainText)
                        Text(f.name, Modifier.padding(start = 12.dp).weight(1f))
                        if (has) Text("Added", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                AppField(newName, { newName = it }, singleLine = true, placeholder = { Text("New feed name") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = newName.isNotBlank(), onClick = { vm.addToCustomFeed(null, source, newName.trim()); onDismiss() }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
