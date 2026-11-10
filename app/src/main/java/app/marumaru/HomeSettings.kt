package app.marumaru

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
                        else -> vm.account(f!!.account)?.handle ?: f.subtitle
                    },
                    builtIn = f == null,
                ) {
                    IconButton(onClick = { vm.moveTab(t.key, -1) }, enabled = i > 0) { Icon(Ix.ChevronUp.vec(), "Move ${t.title} left", Modifier.size(20.dp)) }
                    IconButton(onClick = { vm.moveTab(t.key, 1) }, enabled = i < tabs.lastIndex) { Icon(Ix.ChevronDown.vec(), "Move ${t.title} right", Modifier.size(20.dp)) }
                    when {
                        f == null -> IconButton(onClick = { vm.setTabHidden(t.key, !hidden) }) {
                            Icon(if (hidden) Ix.EyeSlash.vec() else Ix.Eye.vec(), if (hidden) "Show ${t.title}" else "Hide ${t.title}", Modifier.size(20.dp))
                        }
                        custom -> IconButton(onClick = { vm.push(Route.EditCustomFeed(f!!.param)) }) { Icon(Ix.Edit.vec(), "Edit ${t.title}", Modifier.size(20.dp)) }
                        else -> IconButton(onClick = { vm.setPinned(f!!, false) }) { Icon(Ix.Minus.vec(), "Remove ${t.title} from Home", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (vm.pinned.isEmpty()) item {
                Text("Add feeds, lists, communities or channels below and they appear as tabs after All.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha())
            }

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
                        IconButton(onClick = { vm.push(Route.EditCustomFeed(c.id)) }) { Icon(Ix.Edit.vec(), "Edit ${c.name}", Modifier.size(20.dp)) }
                    }
                }
            }
            item {
                TextButton(onClick = { vm.push(Route.EditCustomFeed(null)) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Icon(Ix.Add.vec(), null, Modifier.size(18.dp).padding(end = 4.dp))
                    Text("New custom feed")
                }
            }

            item { PreferenceGroupHeader("Add from your accounts") }
            if (vm.accounts.isEmpty()) item { EmptyItem("Sign in to add feeds from your networks.") }
            vm.accounts.forEach { a ->
                item(key = "acct:${a.key}") {
                    val expanded = open == a.key
                    val count = vm.pinned.count { it.account == a.key }
                    Row(
                        Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "Hide feeds" else "Show feeds") { open = if (expanded) null else a.key }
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
                Icon(if (on) Ix.Tick.vec() else Ix.Add.vec(), if (on) "Remove ${f.title} from Home" else "Add ${f.title} to Home", Modifier.size(22.dp),
                    tint = if (on) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }

    Column(Modifier.padding(bottom = 8.dp)) {
        if (a.network == Network.Bluesky) {
            OutlinedTextField(
                query, { query = it }, singleLine = true,
                placeholder = { Text("Search Bluesky feeds") },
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
                    f.isFailure -> Note("Search failed: ${f.exceptionOrNull()?.message}")
                    f.getOrThrow().isEmpty() -> Note("No feeds match \"$query\".")
                    else -> f.getOrThrow().forEach { row(it) }
                }
                return@Column
            }
        }
        val r = result
        when {
            r == null -> Loading()
            r.isFailure -> Note("Couldn't load feeds: ${r.exceptionOrNull()?.message}")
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
            item { Part("Show me", "Popular, newer, photos, replies, reposts") { vm.push(Route.ForYouPart("show")) } }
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
    Icon(Ix.ArrowRight.vec(), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
                "show" -> ForYou.Knob.entries.forEach { k ->
                    item(key = "k:${k.name}") { Tuner(k.label, s.knobs[k] ?: 0.0) { v -> vm.tuneForYou { setKnob(k, v) } } }
                }
                "sources" -> {
                    item { PreferenceGroupHeader("Networks") }
                    Network.entries.forEach { n ->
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
                    OutlinedTextField(
                        handle, { handle = it; error = null }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("@user@server, a Bluesky handle or an npub") },
                        isError = error != null, supportingText = error?.let { { Text(it) } },
                        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }),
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
                            PersonPicture(f.avatar, f.name, f.handle, Modifier.size(40.dp))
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
    IconButton(onClick = onRemove) { Icon(Ix.Close.vec(), "$action: $text", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

// ---------------- custom feed editor ----------------

/**
 * Name a feed, say what goes in it (people, hashtags, keywords, communities, servers), where to look (networks,
 * particular servers, servers to leave out) and what to keep. Each source says at once what it brings, or why
 * nothing. Saving pins it to Home.
 */
@Composable
fun CustomFeedEditor(vm: FeedViewModel, id: String?) {
    val existing = vm.customFeeds.firstOrNull { it.id == id }
    var draft by remember { mutableStateOf(existing ?: CustomFeed(java.util.UUID.randomUUID().toString(), "", emptyList())) }
    var kind by rememberSaveable { mutableStateOf(CustomSource.Kind.Tag) }
    var value by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val add = {
        if (value.isNotBlank()) draft = draft.copy(sources = (draft.sources + CustomSource.guess(value, kind)).distinct())
        value = ""
    }
    // What each source brings with the current where/what settings (the name doesn't matter).
    val scope = draft.copy(name = "")
    val previews = remember { mutableStateMapOf<Pair<CustomSource, CustomFeed>, Result<List<Post>>>() }
    Scaffold(topBar = { AppBar(title = if (existing == null) "New custom feed" else "Edit feed", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                OutlinedTextField(draft.name, { draft = draft.copy(name = it) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
            item { PreferenceGroupHeader("Add") }
            item {
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CustomSource.Kind.entries.forEach { k -> androidx.compose.material3.FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) }) }
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value, { value = it }, singleLine = true, placeholder = { Text(kind.hint) }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                    )
                    TextButton(enabled = value.isNotBlank(), onClick = add) { Text("Add") }
                }
                Note(
                    when (kind) {
                        CustomSource.Kind.Person -> "Their recent posts, from whichever network they're on: @name@server, a Bluesky handle, or an npub."
                        CustomSource.Kind.Tag -> "Posts with this tag, on every network that has tags, or only on the servers you pick below."
                        CustomSource.Kind.Server -> "Everything posted on that server: Mastodon, Pixelfed, Misskey, Lemmy or PeerTube."
                        CustomSource.Kind.Keyword -> "Posts matching these words in each network's search, or only on the servers you pick below."
                        CustomSource.Kind.Community -> "A Lemmy community, as name@server."
                    } + " Starting with # or @ picks the kind for you.",
                )
            }
            item { PreferenceGroupHeader("In this feed · ${draft.sources.size}") }
            if (draft.sources.isEmpty()) item { Note("Nothing yet.") }
            draft.sources.forEach { s ->
                item(key = "s:${s.kind}:${s.value}") {
                    val key = s to scope
                    LaunchedEffect(key) { if (key !in previews) previews[key] = vm.previewCustom(scope, s) }
                    val r = previews[key]
                    Removable(
                        s.title, "Remove",
                        note = s.kind.label + when {
                            r == null -> ""
                            r.isFailure -> " · " + (r.exceptionOrNull()?.message ?: "Doesn't answer.")
                            r.getOrNull().isNullOrEmpty() -> " · Nothing here with these settings."
                            else -> " · ${r.getOrNull()!!.size} recent posts" + r.getOrNull()!!.map { it.network }.distinct().let { ns -> if (ns.size <= 3) " from " + ns.joinToString { it.label } else "" }
                        },
                    ) { draft = draft.copy(sources = draft.sources - s) }
                }
            }

            item { PreferenceGroupHeader("Networks") }
            item {
                Note(if (draft.networks.isEmpty()) "All of them. Pick some to keep only those." else "Only " + draft.networks.joinToString { it.label } + ".")
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    publicNetworks.forEach { n ->
                        androidx.compose.material3.FilterChip(
                            selected = n in draft.networks,
                            onClick = { draft = draft.copy(networks = if (n in draft.networks) draft.networks - n else draft.networks + n) },
                            label = { Text(n.label) },
                            leadingIcon = { NetworkLogo(n, Modifier.size(16.dp)) },
                        )
                    }
                }
            }
            item { PreferenceGroupHeader("Only these servers") }
            item { Note("Hashtags and keywords are looked up on these servers only, e.g. pixelfed.social and pixelfed.de. None: everywhere.") }
            item { HostList(draft.servers, "pixelfed.social") { draft = draft.copy(servers = it) } }
            item { PreferenceGroupHeader("Leave out servers") }
            item { Note("Posts by people on these servers stay out, whatever brought them in.") }
            item { HostList(draft.skipServers, "lemmy.world") { draft = draft.copy(skipServers = it) } }

            item { PreferenceGroupHeader("Keep") }
            item { app.marumaru.mihon.SwitchPreferenceWidget(title = "Only posts with pictures or video", checked = draft.mediaOnly, onCheckedChanged = { draft = draft.copy(mediaOnly = it) }) }
            item { app.marumaru.mihon.SwitchPreferenceWidget(title = "Replies", checked = draft.replies, onCheckedChanged = { draft = draft.copy(replies = it) }) }
            item { app.marumaru.mihon.SwitchPreferenceWidget(title = "Reposts and boosts", checked = draft.reposts, onCheckedChanged = { draft = draft.copy(reposts = it) }) }
            item { PreferenceGroupHeader("Languages") }
            item {
                Note(if (draft.languages.isEmpty()) "Any language. Pick some to keep only those." else "Only " + draft.languages.joinToString { Lang.name(it) } + ".")
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(Lang.device.substringBefore('-')) + listOf("en", "ja", "es", "de", "fr", "pt", "ko", "zh", "it", "nl", "pl", "ru", "tr", "ar", "id", "hi")).distinct().forEach { code ->
                        androidx.compose.material3.FilterChip(
                            selected = code in draft.languages,
                            onClick = { draft = draft.copy(languages = if (code in draft.languages) draft.languages - code else draft.languages + code) },
                            label = { Text(Lang.name(code)) },
                        )
                    }
                }
            }
            item { PreferenceGroupHeader("Muted words") }
            item { Note("Posts containing any of these stay out of this feed.") }
            item { HostList(draft.muted, "spoilers", clean = { it.trim() }) { draft = draft.copy(muted = it) } }

            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Button(
                        enabled = draft.name.isNotBlank() && draft.sources.isNotEmpty(),
                        onClick = {
                            vm.saveCustomFeed(draft.copy(name = draft.name.trim()))
                            vm.message = "\"${draft.name.trim()}\" is on Home."
                            vm.pop()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Save and pin to Home") }
                    if (existing != null) OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete feed", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
    if (confirmDelete && existing != null) ConfirmDialog("Delete \"${existing.name}\"?", "It's removed from Home too.", "Delete", { confirmDelete = false }) {
        vm.deleteCustomFeed(existing); vm.pop()
    }
}

/** A list of servers (or words) with a field to add more. */
@Composable
private fun HostList(items: List<String>, hint: String, clean: (String) -> String = ::cleanHost, onChange: (List<String>) -> Unit) {
    var text by remember { mutableStateOf("") }
    val add = { clean(text).takeIf { it.isNotBlank() }?.let { onChange((items + it).distinct()) }; text = "" }
    Column {
        items.forEach { h -> Removable(h, "Remove") { onChange(items - h) } }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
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
                        Icon(Ix.Feeds.vec(), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                        Text(f.name, Modifier.padding(start = 12.dp).weight(1f))
                        if (has) Text("Added", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(newName, { newName = it }, singleLine = true, placeholder = { Text("New feed name") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = newName.isNotBlank(), onClick = { vm.addToCustomFeed(null, source, newName.trim()); onDismiss() }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
