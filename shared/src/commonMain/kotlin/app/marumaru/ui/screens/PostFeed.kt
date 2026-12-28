package app.marumaru.ui.screens

import androidx.compose.runtime.SideEffect
import app.marumaru.features.PublicCopies
import app.marumaru.features.publicCopies
import app.marumaru.i18n.uiText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.time.TimeSource
import app.marumaru.ui.platform.rememberShare
import app.marumaru.model.CwMode
import app.marumaru.model.DisplaySpec
import app.marumaru.model.Layout
import app.marumaru.model.Post
import app.marumaru.networks.private.sourceName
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import app.marumaru.ui.components.ActivityIndicator
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.onSizeChanged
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
        reply = { post ->
            // Thread and Watch have no focusable reply editor without an eligible account.
            when {
                onReply == null -> vm.push(Route.Compose(post))
                vm.replier(post) == null -> vm.needAccount = uiText.replyAccount(post.sourceName)
                else -> onReply(post)
            }
        },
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

/** A laid-out page can be offscreen, underneath a thread or in a suspended app. */
@Composable
internal fun TrackVisiblePosts(
    current: Boolean,
    onSeen: ((Post) -> Unit)?,
    onDwell: ((Post, Long) -> Unit)?,
    rows: () -> List<Post>,
) {
    if (onSeen == null && onDwell == null) return
    val visible = remember { VisiblePosts() }
    val clock = remember { TimeSource.Monotonic.markNow() }
    if (!current || LocalCovered.current) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestRows by rememberUpdatedState(rows)
    val seen by rememberUpdatedState(onSeen)
    val dwell by rememberUpdatedState(onDwell)
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                snapshotFlow { latestRows() }.collect {
                    visible.update(it, clock.elapsedNow().inWholeMilliseconds, seen, dwell)
                }
            } finally {
                visible.pause(clock.elapsedNow().inWholeMilliseconds)
            }
        }
    }
}

/** A manual reveal goes to the first new row without tearing down the list or its image loaders. */
@Composable
internal fun FeedViewport(
    revealId: Int, onScrolling: ((Boolean) -> Unit)?, scrolling: () -> Boolean, toTop: () -> Unit,
) {
    val previous = remember { intArrayOf(revealId) }
    SideEffect {
        if (previous[0] != revealId) {
            previous[0] = revealId
            toTop()
        }
    }
    if (onScrolling != null) {
        val moving by rememberUpdatedState(scrolling)
        LaunchedEffect(onScrolling) {
            try { snapshotFlow { moving() }.collect(onScrolling) }
            finally { onScrolling(false) }
        }
    }
}

/** An error in an older page keeps the existing rows and their scroll state on screen. */
class PageRetry(val message: String, val retry: () -> Unit)

/** At the bottom of a list, shrinking the error row to a spinner moves the post being read. */
@Composable
internal fun PageRetryItem(message: String, loading: Boolean, retry: () -> Unit) {
    var height by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val bounds = if (loading) Modifier.heightIn(min = height)
    else Modifier.onSizeChanged { height = with(density) { it.height.toDp() } }
    // Keep the retry node mounted so a second failure doesn't strand accessibility focus.
    Box(bounds) {
        EmptyItem(message, uiText.retry, loading, retry)
    }
}

internal fun FeedViewModel.pageRetry(tab: app.marumaru.ui.state.HomeTab): PageRetry? =
    feed(tab).pageFailures.values.takeIf { it.isNotEmpty() }?.let { errors ->
        PageRetry(errors.distinct().joinToString("\n")) { loadMore(tab, retry = true) }
    }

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
    pageRetry: PageRetry? = null,
    pageInfo: PageInfo? = null,
    forYou: Boolean = false,
    groupCopies: Boolean = false,
    /** Changes on each refresh; the list then scrolls back to the top. */
    resetKey: Int = 0,
    revealId: Int = 0,
    onScrolling: ((Boolean) -> Unit)? = null,
    /** Called once for each post that scrolls into view (For you learns from what you scroll past). */
    onSeen: ((Post) -> Unit)? = null,
    /** Called as a post leaves the screen, with how long it was on it. */
    onDwell: ((Post, Long) -> Unit)? = null,
    current: Boolean = true,
) {
    val still = app.marumaru.ui.platform.reduceMotion()
    val loadMore by rememberUpdatedState(onLoadMore.takeIf { pageRetry == null })
    val paging = remember(resetKey, revealId, vm.feedGeneration, display.layout) { PageLookahead() }
    val headerRows = if (header == null) 0 else 1
    val footer = @Composable {
        if (pageRetry != null) PageRetryItem(pageRetry.message, loadingMore, pageRetry.retry)
        else if (loadingMore) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { ActivityIndicator(Modifier.size(24.dp)) }
        else if (paging.manual && pageInfo?.hasNext != false && loadMore != null) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                app.marumaru.ui.components.TextButton(onClick = { loadMore?.invoke() }) { androidx.compose.material3.Text(uiText.loadOlder) }
            }
        }
    }
    val env = rememberPostEnv(vm, display, cw, forYou)
    val rows = remember(all, display.layout, vm.deleted, vm.overrides) {
        feedRows(all, display.layout, vm.deleted, vm.overrides)
    }
    val grouped = if (groupCopies && display.layout != Layout.Grid && display.layout != Layout.Shorts) {
        remember(rows, vm.profileLinks) { publicCopies(rows, vm.profileLinks) }
    } else PublicCopies(rows)
    val posts = grouped.rows

    ScaledText(display) {
        val autoplay = remember { AutoplayFocus() }
        CompositionLocalProvider(LocalPostEnv provides env, LocalAutoplay provides autoplay) {
            when (display.layout) {
                Layout.Shorts -> Box(modifier.fillMaxSize()) {
                    ShortsFeed(vm, posts, scrollToTop, resetKey, loadingMore, loadMore, onSeen, onDwell,
                        current, pageInfo, paging, revealId, onScrolling)
                    if (!loadingMore && (pageRetry != null || paging.manual && pageInfo?.hasNext == true)) {
                        androidx.compose.material3.Surface(Modifier.align(Alignment.BottomCenter)) { footer() }
                    }
                }
                Layout.Grid -> {
                    val state = rememberLazyGridState()
                    FeedViewport(revealId, onScrolling, { state.isScrollInProgress }) { state.requestScrollToItem(0) }
                    PreparePreviews(vm, posts, display, current) {
                        if (state.isScrollInProgress) null else state.layoutInfo.let { info ->
                            val rows = info.visibleItemsInfo
                            previewWindow(rows.firstOrNull()?.index, rows.lastOrNull()?.index, header != null,
                                state.lastScrolledBackward, info.viewportSize.width / 3)
                        }
                    }
                    LaunchedEffect(scrollToTop) { if (scrollToTop > 0) { if (still) state.scrollToItem(0) else state.animateScrollToItem(0) } }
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
                    paging.Observe(pageInfo, posts.size, loadingMore, vm.savingData, loadMore) {
                        val layout = state.layoutInfo
                        val items = layout.visibleItemsInfo
                        if (layout.viewportSize.height <= 0 || layout.totalItemsCount != posts.size + headerRows + 1) null
                        else PageViewport(
                            ((items.firstOrNull()?.index ?: 0) - headerRows).coerceAtLeast(0),
                            ((items.lastOrNull()?.index ?: 0) - headerRows).coerceAtMost(posts.lastIndex),
                            posts.size, 3, state.lastScrolledBackward,
                        )
                    }
                    TrackVisiblePosts(current, onSeen, onDwell) {
                        state.layoutInfo.visibleItemsInfo.mapNotNull { posts.visiblePost(it.index, it.key, headerRows) }
                    }
                    LazyVerticalGrid(GridCells.Fixed(3), modifier.fillMaxSize(), state, contentPadding) {
                        header?.let { h -> item(span = { GridItemSpan(maxLineSpan) }) { h() } }
                        items(posts, key = { it.id }) { Box(Modifier.padding(1.dp)) { GridTile(it) } }
                        item(span = { GridItemSpan(maxLineSpan) }) { footer() }
                    }
                }
                else -> {
                    val state = rememberLazyListState()
                    FeedViewport(revealId, onScrolling, { state.isScrollInProgress }) { state.requestScrollToItem(0) }
                    PreparePreviews(vm, posts, display, current) {
                        if (state.isScrollInProgress) null else state.layoutInfo.let { info ->
                            val rows = info.visibleItemsInfo
                            previewWindow(rows.firstOrNull()?.index, rows.lastOrNull()?.index, header != null,
                                state.lastScrolledBackward, info.viewportSize.width / 1)
                        }
                    }
                    LaunchedEffect(scrollToTop) { if (scrollToTop > 0) { if (still) state.scrollToItem(0) else state.animateScrollToItem(0) } }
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
                    paging.Observe(pageInfo, posts.size, loadingMore, vm.savingData, loadMore) {
                        val layout = state.layoutInfo
                        val items = layout.visibleItemsInfo
                        if (layout.viewportSize.height <= 0 || layout.totalItemsCount != posts.size + headerRows + 1) null
                        else PageViewport(
                            ((items.firstOrNull()?.index ?: 0) - headerRows).coerceAtLeast(0),
                            ((items.lastOrNull()?.index ?: 0) - headerRows).coerceAtMost(posts.lastIndex),
                            posts.size, 1, state.lastScrolledBackward,
                        )
                    }
                    TrackVisiblePosts(current, onSeen, onDwell) {
                        state.layoutInfo.visibleItemsInfo.mapNotNull { posts.visiblePost(it.index, it.key, headerRows) }
                    }
                    // Read a fixed window. Copying the entire tail of the feed here gets expensive on long lists.
                    LaunchedEffect(state, posts, headerRows) {
                        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
                            for (i in translationWindow(last - headerRows, posts.size)) {
                                val post = posts[i]
                                vm.ensureLang(post)
                                post.quoted?.let(vm::ensureLang)
                            }
                        }
                    }
                    LazyColumn(modifier.fillMaxSize(), state, contentPadding) {
                        header?.let { h -> item { h() } }
                        items(posts, key = { it.id }) { p ->
                            ListPost(p, if (display.layout == Layout.Adaptive) p.network.nativeLayout else display.layout)
                            grouped.sources[p.id]?.let { sources -> OriginalPosts(vm, sources) }
                        }
                        item { footer() }
                    }
                }
            }
        }
    }
}

@Composable
private fun OriginalPosts(vm: FeedViewModel, sources: List<Post>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        app.marumaru.ui.components.TextButton(onClick = { expanded = !expanded }) {
            androidx.compose.material3.Text(if (expanded) uiText.hideOriginals else uiText.showOriginals)
        }
        if (expanded) sources.forEach { post ->
            app.marumaru.ui.components.TextButton(onClick = { vm.push(Route.ThreadOf(post)) }) {
                androidx.compose.material3.Text("${post.sourceName} · ${post.handle}")
            }
        }
    }
}

/**
 * An empty or error message inside a list. EmptyScreen scrolls by itself, and a scrolling view inside a list's
 * item crashes Compose (infinite height), so lists use this instead.
 */
@Composable
fun EmptyItem(text: String, action: String? = null, loading: Boolean = false, onAction: (() -> Unit)? = null) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        androidx.compose.material3.Text(
            text, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (action == null) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (action != null && onAction != null) {
            androidx.compose.material3.OutlinedButton(
                onClick = onAction, enabled = !loading,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) { androidx.compose.material3.Text(if (loading) uiText.loading else action) }
        }
    }
}

/** [Loading] in the middle of an empty screen, only once the wait is long enough to look like nothing's happening. */
@Composable
fun LateLoading() {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1_200); late = true }
    if (late) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Loading() }
}

/** The standalone loading state can use text when motion is reduced. */
@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
        if (app.marumaru.ui.platform.reduceMotion()) {
            androidx.compose.material3.Text(app.marumaru.i18n.uiText.loading)
        } else ActivityIndicator(Modifier.size(22.dp))
    }
}

/** Reorder ready, unseen slots once. Keep delayed pictures, hidden IDs and the read prefix in place. */
internal class TailOrder {
    private var applied: List<String> = emptyList()

    fun apply(order: MutableList<String>, tail: List<String>) {
        if (tail == applied) return
        applied = tail
        if (tail.isEmpty()) return
        val movable = tail.toHashSet()
        // A delayed picture can be below its original position. Never sort across that anchor.
        val start = order.indexOfLast { it !in movable } + 1
        if (start >= order.lastIndex) return
        val slots = order.subList(start, order.size)
        val present = slots.toHashSet()
        var index = 0
        for (id in tail) if (id in present) slots[index++] = id
    }
}

/**
 * The posts of [all] that can be shown, in an order that never moves anything already on screen. A post shows as soon
 * as it's ready (no pictures to check, or checked); one that becomes ready after posts below it are showing joins at
 * the end instead of pushing in between, and one that comes before everything shown (a refresh) joins at the top.
 */
@Composable
fun rememberSteady(
    all: List<Post>, leadIds: Set<String> = emptySet(), settledTail: List<String> = emptyList(),
): List<Post> {
    val settled = remember { TailOrder() }
    val order = remember { mutableListOf<String>() }
    val pending = remember { mutableSetOf<String>() }
    return remember(all, leadIds, settledTail) {
        val ready = all.filter { !it.picturesPending }
        val byId = ready.associateBy { it.id }
        val place = all.withIndex().associate { (i, p) -> p.id to i }
        // Posts hidden since (someone muted, say) keep their place, so they're back in it when that's undone.
        val firstShown = order.minOfOrNull { id -> place[id]?.takeIf { id in byId } ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
        val known = order.toHashSet()
        val fresh = ready.filter { it.id !in known }
        val (above, below) = fresh.partition { (place[it.id] ?: 0) < firstShown && order.isNotEmpty() }
        order.addAll(0, above.map { it.id })
        // Only newly arrived rows can continue the leading response. A delayed photo
        // still joins at the end, so it cannot move existing text.
        val end = if (leadIds.isEmpty()) -1 else order.indexOfLast { it in leadIds }
        if (end >= 0 && below.isNotEmpty()) {
            val (more, late) = below.partition { it.id in leadIds && it.id !in pending }
            order.addAll(end + 1, more.map { it.id })
            order.addAll(late.map { it.id })
        } else order.addAll(below.map { it.id })
        pending.clear()
        if (leadIds.isNotEmpty()) all.forEach { if (it.picturesPending && it.id in leadIds) pending += it.id }
        settled.apply(order, settledTail)
        order.mapNotNull { byId[it] }
    }
}

