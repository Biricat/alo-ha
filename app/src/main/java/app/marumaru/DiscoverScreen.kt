package app.marumaru

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.TabText
import app.marumaru.mihon.secondaryItemAlpha
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * Discover: one search across every network, then a tab per network with what that network offers —
 * trends, people, feeds/communities/channels, news and popular posts. "All" mixes the best of each.
 */
@Composable
fun DiscoverScreen(vm: FeedViewModel, bottom: PaddingValues) {
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    // A trend tapped on one network's tab searches that network only.
    var scope by rememberSaveable { mutableStateOf<Network?>(null) }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    // Results show as each network answers; [searching] until they all have.
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadDiscover() }
    val load = remember(submitted, scope) { submitted?.takeIf { it.isNotBlank() }?.let { q -> vm.searchLoad(q, scope) { results = it } } }
    LaunchedEffect(load) {
        results = null
        load?.let {
            searching = true
            try { it.start() } finally { searching = false }
        }
    }
    val search: (String) -> Unit = { q -> query = q; scope = null; submitted = q.trim() }

    Scaffold(
        modifier = Modifier.padding(bottom),
        topBar = {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (submitted == null) Text("Discover", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(bottom = 10.dp))
                SearchField(query, { query = it }, onSearch = search, onClear = { query = ""; submitted = null }, active = submitted != null)
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            when {
                submitted.isNullOrBlank() -> Browse(vm, onTopic = { t -> t.feed?.let { vm.push(Route.ShowcaseOf(it)) } ?: if (t.name.startsWith("#")) vm.push(Route.Tag(t.name.removePrefix("#"), t.network)) else run { query = t.name; scope = t.network; submitted = t.name } })
                results == null -> Loading()
                else -> Results(vm, results!!, "$submitted|$scope", searching, hasMore = { load?.hasMore == true }) { load?.more() }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onSearch: (String) -> Unit, onClear: () -> Unit, active: Boolean) {
    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Ix.Search.vec(), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search people, posts, tags, groups",color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            BasicTextField(
                value, onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); if (value.isNotBlank()) onSearch(value) }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty() || active) {
            Icon(Ix.Close.vec(), "Clear search", Modifier.size(40.dp).clip(CircleShape).clickable { focus.clearFocus(); onClear() }.padding(11.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "All" plus one tab per network, each a page of sections. */
@Composable
private fun Browse(vm: FeedViewModel, onTopic: (Topic) -> Unit) {
    val tabs: List<Network?> = listOf(null) + publicNetworks
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    PrimaryScrollableTabRow(
        selectedTabIndex = pager.currentPage,
        edgePadding = 8.dp,
        containerColor = MaterialTheme.colorScheme.background,
        divider = { HorizontalDivider(thickness = 0.5.dp) },
    ) {
        tabs.forEachIndexed { i, n ->
            Tab(
                selected = pager.currentPage == i,
                onClick = { scope.launch { pager.animateScrollToPage(i) } },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        n?.let { NetworkLogo(it, Modifier.size(16.dp)) }
                        TabText(n?.label ?: "All")
                    }
                },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { i ->
        val n = tabs[i]
        val page = if (n == null) mixed(vm) else vm.discover[n]?.getOrNull()
        val failed = n != null && vm.discover[n]?.isFailure == true
        when {
            failed -> EmptyScreen("${n!!.label} didn't answer: ${vm.discover[n]?.exceptionOrNull()?.message}")
            page == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
            else -> DiscoverPageView(vm, page, n, onTopic)
        }
    }
}

/**
 * The "All" tab: a few of the best from each network, interleaved so no single network dominates. Whatever is on
 * screen keeps its place; what arrives later is added after it.
 */
@Composable
private fun mixed(vm: FeedViewModel): DiscoverPage? {
    val pages = publicNetworks.mapNotNull { vm.discover[it]?.getOrNull() }
    if (pages.isEmpty()) return null
    val seen = remember { mutableMapOf<String, LinkedHashSet<Any>>() }
    fun <T> steady(section: String, items: List<T>, key: (T) -> Any): List<T> {
        val order = seen.getOrPut(section) { LinkedHashSet() }
        items.forEach { order += key(it) }
        val byKey = items.associateBy(key)
        return order.mapNotNull { byKey[it] }
    }
    fun <T> weave(pick: (DiscoverPage) -> List<T>, each: Int): List<T> {
        val lists = pages.map { pick(it).take(each) }
        return (0 until each).flatMap { k -> lists.mapNotNull { it.getOrNull(k) } }
    }
    return DiscoverPage(
        // The whole fediverse's trends first, then each network's.
        topics = steady("topics", (vm.fediverseTrends + weave({ it.topics }, 5)).distinctBy { it.name.lowercase() }) { it.name.lowercase() },
        people = steady("people", weave({ it.people }, 3)) { "${it.network}:${it.id}" },
        showcases = steady("showcases", weave({ it.showcases }, 2)) { "${it.network}:${it.kind}:${it.param}" },
        links = steady("links", weave({ it.links }, 4)) { it.url },
        // Every network's popular posts, interleaved one by one, including pages loaded while scrolling.
        posts = steady("posts", publicNetworks.mapNotNull { n -> vm.discover[n]?.getOrNull()?.let { it.posts + vm.discoverMore[n].orEmpty() } }
            .let { lists -> (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { k -> lists.mapNotNull { it.getOrNull(k) } } }) { it.id },
    )
}

@Composable
private fun DiscoverPageView(vm: FeedViewModel, page: DiscoverPage, n: Network?, onTopic: (Topic) -> Unit) {
    val uri = LocalUriHandler.current
    val display = vm.view.display.copy(layout = Layout.Timeline)
    val env = rememberPostEnv(vm, display, vm.filter.cw)
    // Discover ignores the Home network filter but still honours sensitive content and muted words.
    val all = if (n == null) page.posts else page.posts + vm.discoverMore[n].orEmpty()
    val posts = rememberSteady(all.distinctBy { it.id }.filtered(vm.filter.copy(networks = Network.entries.toSet(), sort = Sort.Latest), keepOrder = true))
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    // Keep loading Popular posts as the list nears its end.
    LaunchedEffect(state, posts.size) {
        androidx.compose.runtime.snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 6 }
            .collect { if (it && posts.isNotEmpty()) vm.loadMoreDiscover(n) }
    }
    ScaledText(display) {
        CompositionLocalProvider(LocalPostEnv provides env, LocalAutoplay provides remember { AutoplayFocus() }) {
            LazyColumn(Modifier.fillMaxSize(), state) {
                if (page.topics.isNotEmpty()) {
                    section("Trending")
                    item {
                        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            page.topics.forEach { t -> TopicChip(t) { onTopic(t) } }
                        }
                    }
                }
                if (page.people.isNotEmpty()) {
                    section("People to follow")
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(page.people.distinctBy { "${it.network}:${it.id}" }, key = { "${it.network}:${it.id}" }) { p -> PersonCard(vm, p) }
                        }
                    }
                }
                // Your groups on this network (ones you joined or moderate) come first, then what it suggests.
                val mine = if (n == null) emptyList() else vm.myGroups(n)
                val creates = n == Network.Lemmy && vm.accounts.any { it.network == Network.Lemmy }
                if (page.showcases.isNotEmpty() || mine.isNotEmpty() || creates) {
                    section(if (n == null) "Feeds, groups and channels" else Discover.showcaseTitle(n))
                    items(mine, key = { "mine:${it.network}:${it.param}" }) { s -> ShowcaseRow(s) { vm.push(Route.ShowcaseOf(s)) } }
                    if (creates) item { StartCommunityRow(vm) }
                    items(page.showcases.filter { s -> mine.none { it.param == s.param || (it.name.isNotEmpty() && it.name == s.name) } }.distinctBy { "${it.network}:${it.kind}:${it.param}" }, key = { "${it.network}:${it.kind}:${it.param}" }) { s -> ShowcaseRow(s) { vm.push(Route.ShowcaseOf(s)) } }
                }
                if (page.links.isNotEmpty()) {
                    section("In the news")
                    items(page.links.distinctBy { it.url }, key = { it.url }) { l -> NewsRow(l) { runCatching { uri.openUri(l.url) } } }
                }
                if (posts.isNotEmpty()) {
                    section("Popular posts")
                    items(posts, key = { "p:" + it.id }) { p -> TimelinePost(vm.shown(p)) }
                    if (if (n == null) vm.discoverLoading.isNotEmpty() else n in vm.discoverLoading) item { Loading() }
                }
            }
        }
    }
}

private fun LazyListScope.section(title: String) = item(key = "h:$title") {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
    )
}

@Composable
private fun TopicChip(t: Topic, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        t.network?.let { NetworkLogo(it, Modifier.size(14.dp)) } ?: Icon(Ix.Global.vec(), null, Modifier.size(14.dp))
        Column {
            Text(t.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            t.detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun PersonCard(vm: FeedViewModel, initial: Person) {
    var p by remember(initial) { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Anyone can be followed: through your account there, or on this device when you have none.
    val canFollow = vm.canFollow(p)
    Column(
        Modifier.width(148.dp).clip(RoundedCornerShape(16.dp)).border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .clickable { vm.openProfile(p) }.padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            PersonPicture(p.avatar, p.name, p.handle, Modifier.size(64.dp))
            NetworkBadge(p.network, Modifier.align(Alignment.BottomEnd))
        }
        RichName(p.name, Post("", p.network, p.name, p.handle, null, java.time.Instant.EPOCH, "", host = p.host), style = MaterialTheme.typography.titleSmall)
        Text(p.handle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (canFollow) {
            val following = vm.isFollowing(p)
            Text(
                if (following) "Following" else "Follow",
                style = MaterialTheme.typography.labelLarge,
                color = if (following) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(top = 4.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .then(if (following) Modifier.border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)) else Modifier.background(MaterialTheme.colorScheme.primary))
                    .clickable(enabled = !busy) {
                        busy = true
                        scope.launch { vm.follow(p, !following)?.let { p = it }; busy = false }
                    }
                    .padding(vertical = 6.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun ShowcaseRow(s: Showcase, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            AsyncImage(s.image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(s.network.tint.copy(alpha = 0.25f)))
            NetworkBadge(s.network, Modifier.align(Alignment.BottomEnd))
        }
        Column(Modifier.weight(1f)) {
            Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (s.locked) "Private · " else "") + s.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Ix.ArrowRight.vec(), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NewsRow(l: NewsLink, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(l.source, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(l.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        l.image?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) }
    }
}

/** A feed, community or channel: its posts, with a button to pin it to Home. */
@Composable
fun ShowcaseScreen(vm: FeedViewModel, s: Showcase) {
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var next by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun load(cursor: String?) {
        loading = true
        scope.launch {
            runCatching { vm.showcasePosts(s, cursor) }
                .onSuccess { p -> posts = (posts + p.posts).distinctBy { it.id }; next = p.next?.takeIf { it != cursor } }
                .onFailure { error = it.message; next = null }
            loading = false
        }
    }
    LaunchedEffect(s) { load(null) }
    // A group opened from a post knows only its address; its name and picture fill in.
    var shown by remember(s) { mutableStateOf(s) }
    LaunchedEffect(s) { shown = vm.groupDetails(s) }

    Scaffold(
        topBar = { Column(Modifier.background(MaterialTheme.colorScheme.background)) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.statusBars).height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.pop() }) { Icon(Ix.ArrowLeft.vec(), "Back") }
                Column(Modifier.weight(1f)) {
                    Text(shown.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(shown.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (s.network == Network.Lemmy) s.name.ifBlank { s.param.takeIf { '@' in it } }?.let { name ->
                    var adding by remember { mutableStateOf(false) }
                    IconButton(onClick = { adding = true }) { Icon(Ix.Feeds.vec(), "Add to a custom feed") }
                    if (adding) AddToCustomFeedDialog(vm, CustomSource(CustomSource.Kind.Community, name)) { adding = false }
                }
                val group = s.kind == "group" || s.kind == "community"
                if (group) GroupButtons(vm, shown)
                // Joining a group pins it; Pin is for feeds, and for groups none of your accounts can join.
                if (!group || Groups.joiners(s, vm.accounts).isEmpty()) {
                    val pinned = vm.isPinned(shown)
                    Text(
                        if (pinned) "Pinned" else "Pin",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (pinned) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(end = 12.dp).clip(RoundedCornerShape(10.dp))
                            .then(if (pinned) Modifier.border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)) else Modifier.background(MaterialTheme.colorScheme.primary))
                            .clickable(enabled = !pinned) { scope.launch { vm.pin(shown) } }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
        } },
    ) { pad ->
        when {
            posts.isEmpty() && loading -> Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
            posts.isEmpty() -> Box(Modifier.padding(pad)) { EmptyScreen(error ?: "Nothing here yet.") }
            else -> PostFeed(
                vm, posts.filtered(vm.filter.copy(networks = Network.entries.toSet(), sort = Sort.Latest)),
                vm.view.display.copy(layout = if (s.network == Network.PeerTube) Layout.Adaptive else Layout.Timeline), vm.filter.cw,
                contentPadding = pad,
                onLoadMore = { if (!loading && next != null) load(next) },
                loadingMore = loading,
            )
        }
    }
}

@Composable
// The loader comes as two functions: an inner class as a parameter crashes Compose's release build (no $stable).
private fun Results(vm: FeedViewModel, all: SearchResults, search: String, searching: Boolean, hasMore: () -> Boolean, more: suspend () -> Unit) {
    var loadingMore by remember(search) { mutableStateOf(false) }
    // Narrows what's already found to one network, without searching again (kept while more results arrive).
    var only by remember(search) { mutableStateOf<Network?>(null) }
    val found = (all.posts.map { it.network } + all.people.map { it.network } + all.feeds.map { it.network }).toSet()
    val r = only?.let { n -> all.copy(posts = all.posts.filter { it.network == n }, people = all.people.filter { it.network == n }, feeds = all.feeds.filter { it.network == n }) } ?: all
    if (found.size > 1) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(selected = only == null, onClick = { only = null }, label = { Text("All") }) }
            items(publicNetworks.filter { it in found }) { n ->
                FilterChip(
                    selected = only == n,
                    onClick = { only = if (only == n) null else n },
                    label = { Text(n.label) },
                    leadingIcon = { NetworkLogo(n, Modifier.size(16.dp)) },
                )
            }
        }
    }
    // Groups (Lemmy communities, Friendica groups, Hubzilla forums) get their own tab; Feeds keeps feeds and channels.
    val groups = r.feeds.filter { it.kind == "group" || it.kind == "community" }
    val feeds = r.feeds - groups.toSet()
    val titles = listOf("Posts" to r.posts.size, "People" to r.people.size) +
        (if (all.feeds.any { it.kind == "group" || it.kind == "community" }) listOf("Groups" to groups.size) else emptyList()) +
        (if (all.feeds.any { it.kind != "group" && it.kind != "community" }) listOf("Feeds" to feeds.size) else emptyList())
    val pager = rememberPagerState { titles.size }
    val scope = rememberCoroutineScope()
    PrimaryScrollableTabRow(
        selectedTabIndex = pager.currentPage,
        edgePadding = 8.dp,
        containerColor = MaterialTheme.colorScheme.background,
        divider = { HorizontalDivider(thickness = 0.5.dp) },
    ) {
        titles.forEachIndexed { i, (t, n) ->
            Tab(
                selected = pager.currentPage == i,
                onClick = { scope.launch { pager.animateScrollToPage(i) } },
                text = { TabText(t, n) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
        when (titles[page].first) {
            // Search obeys your filters too: sensitive content, muted words, hidden topics, blocks.
            "Posts" -> rememberSteady(r.posts.filtered(vm.filter.copy(networks = Network.entries.toSet(), sort = Sort.Latest), keepOrder = true)).let { posts ->
                if (posts.isEmpty()) { if (searching) Loading() else EmptyScreen("No posts found.") } else PostFeed(
                    vm, posts, vm.view.display.copy(layout = Layout.Timeline), vm.filter.cw, loadingMore = searching || loadingMore,
                    onLoadMore = { if (!loadingMore && hasMore()) { loadingMore = true; scope.launch { runCatching { more() }; loadingMore = false } } },
                )
            }
            "Groups" -> if (groups.isEmpty()) { if (searching) Loading() else EmptyScreen("No groups found.") } else LazyColumn(Modifier.fillMaxSize()) {
                items(groups, key = { "${it.network}:${it.kind}:${it.param}" }) { s -> ShowcaseRow(s) { vm.push(Route.ShowcaseOf(s)) } }
            }
            "Feeds" -> if (feeds.isEmpty()) { if (searching) Loading() else EmptyScreen("No feeds found.") } else LazyColumn(Modifier.fillMaxSize()) {
                items(feeds, key = { "${it.network}:${it.kind}:${it.param}" }) { s -> ShowcaseRow(s) { vm.push(Route.ShowcaseOf(s)) } }
            }
            else -> if (r.people.isEmpty()) { if (searching) Loading() else EmptyScreen("No people found.") } else LazyColumn(Modifier.fillMaxSize()) {
                items(r.people.distinctBy { "${it.network}:${it.host}:${it.id}" }, key = { "${it.network}:${it.host}:${it.id}" }) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.openProfile(p) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box {
                            PersonPicture(p.avatar, p.name, p.handle, Modifier.size(44.dp))
                            NetworkBadge(p.network, Modifier.align(Alignment.BottomEnd))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.handle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
