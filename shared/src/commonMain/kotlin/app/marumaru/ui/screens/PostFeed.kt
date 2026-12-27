package app.marumaru.ui.screens

import androidx.compose.runtime.SideEffect
import app.marumaru.platform.nowMillis
import app.marumaru.ui.platform.rememberShare
import app.marumaru.model.CwMode
import app.marumaru.model.DisplaySpec
import app.marumaru.model.Layout
import app.marumaru.model.Post
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.send
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.header
import app.marumaru.ui.components.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** An action that opens a sign-in prompt instead of changing the reaction gets no success cue. */
internal fun HapticFeedback.reactionChanged(before: Boolean, after: Boolean) {
    if (before != after) performHapticFeedback(if (after) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
}

/** Post actions wired to the ViewModel: open thread, open profile, reply, like, repost. */
@Composable
fun rememberPostEnv(vm: FeedViewModel, display: DisplaySpec, cw: CwMode, forYou: Boolean = false, op: Post? = null, onReply: ((Post) -> Unit)? = null): PostEnv {
    var revealed by rememberSaveable { mutableStateOf(setOf<String>()) }
    val share = rememberShare()
    val feedback = LocalHapticFeedback.current
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    return PostEnv(
        display = display,
        cwMode = cw,
        revealed = revealed,
        reveal = { revealed = revealed + it },
        open = { vm.push(Route.ThreadOf(it)) },
        openProfile = { vm.openProfile(it) },
        reply = onReply ?: { vm.push(Route.Compose(it)) },
        like = { p ->
            val before = vm.shown(p).liked
            vm.toggleLike(p)
            feedback.reactionChanged(before, vm.shown(p).liked)
        },
        downvote = { p ->
            val before = vm.shown(p).disliked
            vm.toggleDownvote(p)
            feedback.reactionChanged(before, vm.shown(p).disliked)
        },
        repost = vm::toggleRepost,
        // Videos open the watch page; photos the full-screen viewer.
        openMedia = { p, i ->
            // Swiping from a public photo must not bypass a cover on the next attachment.
            val hidden = p.media.any { p.hidesMedia(it, display.blurSensitive, revealed) }
            vm.push(if (p.media.getOrNull(i)?.video == true) Route.Watch(p, i) else Route.MediaOf(p, i, hidden))
        },
        share = { p ->
            vm.shared(p)
            p.url?.let { url -> share(url) }
        },
        openUrl = { runCatching { uri.openUri(it) } },
        vm = vm,
        forYou = forYou,
        op = op,
    )
}

/** Text size multiplies the system font scale, never replaces it. */
@Composable
fun ScaledText(display: DisplaySpec, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(base.density, base.fontScale * display.textSize / 15f), content = content)
}

/** How many posts past the screen get translated in advance. */
private const val TRANSLATE_AHEAD = 12

/**
 * A list of posts in any layout. [header] scrolls with the list (profile header etc.);
 * the Video layout pages full-screen and has no header.
 */
@Composable
fun PostFeed(
    vm: FeedViewModel,
    all: List<Post>,
    display: DisplaySpec,
    cw: CwMode,
    modifier: Modifier = Modifier,
    scrollToTop: Int = 0,
    contentPadding: PaddingValues = PaddingValues(),
    header: (@Composable () -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    forYou: Boolean = false,
    /** Changes on each refresh; the list then scrolls back to the top. */
    resetKey: Int = 0,
    /** Called once for each post that scrolls into view (For you learns from what you scroll past). */
    onSeen: ((Post) -> Unit)? = null,
    /** Called as a post leaves the screen, with how long it was on it. */
    onDwell: ((Post, Long) -> Unit)? = null,
) {
    val seen by rememberUpdatedState(onSeen)
    val dwell by rememberUpdatedState(onDwell)
    val loadMore by rememberUpdatedState(onLoadMore)
    val footer = @Composable {
        if (loadingMore) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
    }
    val env = rememberPostEnv(vm, display, cw, forYou)
    val visual = display.layout in setOf(Layout.Gallery, Layout.Grid, Layout.Video, Layout.Shorts)
    // One entry per post: the same post can arrive twice (a pinned post that's also in the timeline, a repost of
    // something already shown), and duplicate keys would crash the list.
    val posts = when {
        // The Video view is only videos.
        display.layout == Layout.Video -> all.filter { p -> p.media.any { it.video } }
        // Shorts is only vertical videos.
        display.layout == Layout.Shorts -> all.filter { it.shortVideo() != null }
        // Gallery and Grid are pictures only: text posts never show there.
        visual -> all.filter { it.media.isNotEmpty() }
        else -> all
    }.filter { it.id !in vm.deleted }.distinctBy { it.id }.map(vm::shown)

    ScaledText(display) {
        val autoplay = remember { AutoplayFocus() }
        CompositionLocalProvider(LocalPostEnv provides env, LocalAutoplay provides autoplay) {
            when (display.layout) {
                Layout.Shorts -> Box(modifier.fillMaxSize()) { ShortsFeed(vm, posts, scrollToTop, resetKey, loadingMore, onLoadMore, onSeen, onDwell) }
                Layout.Grid -> {
                    val state = rememberLazyGridState()
                    LaunchedEffect(scrollToTop) { if (scrollToTop > 0) state.animateScrollToItem(0) }
                    // Fresh posts that land on top are shown when you were at the top; further down, nothing moves. Asked for before the
                    // list is laid out again: afterwards it has already held on to the post that was first.
                    val was = remember { arrayOf(posts.firstOrNull()?.id) }
                    SideEffect {
                        val first = posts.firstOrNull()?.id
                        if (first != was[0]) {
                            was[0] = first
                            if (resetKey > 0 && state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 40) state.requestScrollToItem(0)
                        }
                    }
                    // Ask for the next page a few rows before the end, so scrolling doesn't hit a wall.
                    LaunchedEffect(state, posts.size, loadingMore) {
                        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 12 }
                            .distinctUntilChanged().collect { if (it) loadMore?.invoke() }
                    }
                    LazyVerticalGrid(GridCells.Fixed(3), modifier.fillMaxSize(), state, contentPadding) {
                        header?.let { h -> item(span = { GridItemSpan(maxLineSpan) }) { h() } }
                        items(posts, key = { it.id }) { Box(Modifier.padding(1.dp)) { GridTile(it) } }
                        item(span = { GridItemSpan(maxLineSpan) }) { footer() }
                    }
                }
                else -> {
                    val state = rememberLazyListState()
                    LaunchedEffect(scrollToTop) { if (scrollToTop > 0) state.animateScrollToItem(0) }
                    // Fresh posts that land on top are shown when you were at the top; further down, nothing moves. Asked for before the
                    // list is laid out again: afterwards it has already held on to the post that was first.
                    val was = remember { arrayOf(posts.firstOrNull()?.id) }
                    SideEffect {
                        val first = posts.firstOrNull()?.id
                        if (first != was[0]) {
                            was[0] = first
                            if (resetKey > 0 && state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 40) state.requestScrollToItem(0)
                        }
                    }
                    // Re-checked after every load too: a page that added nothing visible must still lead to the next one.
                    LaunchedEffect(state, posts.size, loadingMore) {
                        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 6 }
                            .distinctUntilChanged().collect { if (it) loadMore?.invoke() }
                    }
                    LaunchedEffect(state, posts) {
                        // Since when each post has been on screen; when it leaves, how long it stayed is the dwell.
                        val since = HashMap<Any, Long>()
                        snapshotFlow { state.layoutInfo.visibleItemsInfo.map { it.key } }.collect { keys ->
                            seen?.let { f -> keys.forEach { k -> posts.firstOrNull { it.id == k }?.let(f) } }
                            val now = nowMillis()
                            keys.forEach { if (it !in since) since[it] = now }
                            (since.keys - keys.toSet()).forEach { k ->
                                val t = since.remove(k) ?: return@forEach
                                dwell?.let { d -> posts.firstOrNull { it.id == k }?.let { d(it, now - t) } }
                            }
                        }
                    }
                    // Translate ahead: the next posts are checked and translated before they scroll into view.
                    LaunchedEffect(state, posts) {
                        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.distinctUntilChanged().collect { last ->
                            posts.drop((last - 1).coerceAtLeast(0)).take(TRANSLATE_AHEAD).forEach { p -> vm.ensureLang(p); p.quoted?.let(vm::ensureLang) }
                        }
                    }
                    LazyColumn(modifier.fillMaxSize(), state, contentPadding) {
                        header?.let { h -> item { h() } }
                        items(posts, key = { it.id }) { p -> ListPost(p, if (display.layout == Layout.Adaptive) p.network.nativeLayout else display.layout) }
                        item { footer() }
                    }
                }
            }
        }
    }
}

/**
 * An empty or error message inside a list. EmptyScreen scrolls by itself, and a scrolling view inside a list's
 * item crashes Compose (infinite height), so lists use this instead.
 */
@Composable
fun EmptyItem(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        androidx.compose.material3.Text(text, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null && onAction != null) androidx.compose.material3.OutlinedButton(onClick = onAction) { androidx.compose.material3.Text(action) }
    }
}

/** [Loading] in the middle of an empty screen, only once the wait is long enough to look like nothing's happening. */
@Composable
fun LateLoading() {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1_200); late = true }
    if (late) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Loading() }
}

/** The one loading indicator: a small spinner, centred, instead of a bar across the screen. */
@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            Modifier.size(22.dp).semantics { contentDescription = "Loading" },
            strokeWidth = 2.dp,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            trackColor = androidx.compose.ui.graphics.Color.Transparent,
        )
    }
}

/**
 * The posts of [all] that can be shown, in an order that never moves anything already on screen. A post shows as soon
 * as it's ready (no pictures to check, or checked); one that becomes ready after posts below it are showing joins at
 * the end instead of pushing in between, and one that comes before everything shown (a refresh) joins at the top.
 */
@Composable
fun rememberSteady(all: List<Post>): List<Post> {
    val order = remember { mutableListOf<String>() }
    return remember(all) {
        val ready = all.filter { !it.picturesPending }
        val byId = ready.associateBy { it.id }
        val place = all.withIndex().associate { (i, p) -> p.id to i }
        // Posts hidden since (someone muted, say) keep their place, so they're back in it when that's undone.
        val firstShown = order.minOfOrNull { id -> place[id]?.takeIf { id in byId } ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
        val known = order.toHashSet()
        val fresh = ready.filter { it.id !in known }
        val (above, below) = fresh.partition { (place[it.id] ?: 0) < firstShown && order.isNotEmpty() }
        order.addAll(0, above.map { it.id })
        order.addAll(below.map { it.id })
        order.mapNotNull { byId[it] }
    }
}

