package app.marumaru.ui.screens

import app.marumaru.R
import app.marumaru.features.Message
import app.marumaru.model.Comments
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.net.get
import app.marumaru.net.post
import app.marumaru.text.compact
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.theme.vec
import app.marumaru.ui.components.DropdownMenu
import app.marumaru.ui.components.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.flow.distinctUntilChanged

/** Taller than wide: what the Shorts view shows. Videos whose shape the network doesn't give are left out. */
fun Media.isVertical() = video && aspect != null && aspect!! < 0.9f

/** The vertical video a post would play in Shorts, if it has one. */
fun Post.shortVideo() = media.firstOrNull { it.isVertical() }

/**
 * The Shorts view: vertical videos only, one per screen, swiped up and down. The one on screen plays, looping;
 * tapping it pauses. Who posted it and what they wrote sit at the bottom, the actions down the right.
 */
@Composable
fun ShortsFeed(
    vm: FeedViewModel,
    posts: List<Post>,
    scrollToTop: Int,
    resetKey: Int,
    loadingMore: Boolean,
    onLoadMore: (() -> Unit)?,
    onSeen: ((Post) -> Unit)?,
    onDwell: ((Post, Long) -> Unit)?,
) {
    val pager = rememberPagerState { posts.size }
    val loadMore by rememberUpdatedState(onLoadMore)
    val seen by rememberUpdatedState(onSeen)
    val dwell by rememberUpdatedState(onDwell)
    LaunchedEffect(scrollToTop) { if (scrollToTop > 0) pager.animateScrollToPage(0) }
    LaunchedEffect(resetKey) { if (resetKey > 0 && pager.currentPage < 2) pager.scrollToPage(0) }
    // The next page well before the end; with no vertical videos yet this keeps asking until some come (or the feed ends).
    LaunchedEffect(pager, posts.size, loadingMore) {
        snapshotFlow { pager.currentPage >= posts.size - 4 }.distinctUntilChanged().collect { if (it && !loadingMore) loadMore?.invoke() }
    }
    // For you learns from what you watch: seen when it comes on screen, and for how long.
    LaunchedEffect(pager, posts) {
        var shown: Pair<Post, Long>? = null
        snapshotFlow { pager.settledPage }.collect { i ->
            shown?.let { (p, at) -> dwell?.invoke(p, System.currentTimeMillis() - at) }
            shown = posts.getOrNull(i)?.also { seen?.invoke(it) }?.let { it to System.currentTimeMillis() }
        }
    }
    if (posts.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (loadingMore) Loading() else Text("No vertical videos here.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
        }
        return
    }
    // Home keeps the tabs beside this one ready, each with its own Shorts: only the one actually on screen plays,
    // or their first videos would play underneath with sound.
    var onScreen by remember { mutableStateOf(false) }
    val covered = LocalCovered.current
    VerticalPager(
        pager,
        Modifier.fillMaxSize().background(Color.Black).onGloballyPositioned { c ->
            onScreen = c.size.width > 0 && c.boundsInWindow().width >= c.size.width * 0.6f
        },
        beyondViewportPageCount = 1, key = { posts[it].id },
    ) { i ->
        ShortPage(vm, posts[i], playing = onScreen && !covered && i == pager.settledPage)
    }
}

@Composable
private fun ShortPage(vm: FeedViewModel, p: Post, playing: Boolean) {
    val env = LocalPostEnv.current
    val m = p.shortVideo() ?: return
    val covered = m.sensitive && env.display.blurSensitive && "media:${p.id}" !in env.revealed
    // Not while another screen is on top, nor while the app is in the background.
    val resumed = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    var paused by remember(p.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        // The picture fills the screen, cropped, like the video over it; it stays until the first frame is drawn.
        MediaImage(p, m, Modifier.fillMaxSize())
        if (playing && resumed && !covered) ShortVideo(vm, p, m, paused)
        if (!covered) Box(Modifier.fillMaxSize().clickable(onClickLabel = if (paused) "Play" else "Pause") { paused = !paused })
        if (paused) Icon(Ix.PlayBold.vec(), null, Modifier.align(Alignment.Center).size(64.dp), tint = Color.White.copy(alpha = 0.8f))
        // Words over the bottom of the picture stay readable on a dark fade.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).padding(top = 120.dp))
        ShortInfo(p, Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 88.dp, bottom = 20.dp))
        ShortActions(vm, p, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 20.dp))
    }
}

@Composable
private fun ShortVideo(vm: FeedViewModel, p: Post, m: Media, paused: Boolean) {
    val (player, url, failed) = rememberVideoPlayer(vm, p, m, loop = true)
    var firstFrame by remember(m.url) { mutableStateOf(false) }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onRenderedFirstFrame() { firstFrame = true } }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(paused, url) { if (url != null) player.playWhenReady = !paused }
    Box(Modifier.fillMaxSize()) {
        if (url != null) AndroidView(
            factory = { c -> (android.view.LayoutInflater.from(c).inflate(R.layout.inline_player, null) as PlayerView).apply { this.player = player } },
            modifier = Modifier.fillMaxSize(),
        )
        if (!firstFrame) coil3.compose.AsyncImage(m.thumb ?: m.url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        failed?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center).padding(32.dp)) }
    }
}

@Composable
private fun ShortInfo(p: Post, modifier: Modifier) {
    val env = LocalPostEnv.current
    var open by remember(p.id) { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.clickable(onClickLabel = "View profile") { env.openProfile(p) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Avatar(p, 36)
            Column {
                Text(p.author, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.handle, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val words = listOfNotNull(p.title, p.text.takeIf { it.isNotBlank() }).joinToString("\n")
        if (words.isNotBlank()) Text(
            words, color = Color.White, style = MaterialTheme.typography.bodyMedium,
            maxLines = if (open) 12 else 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClickLabel = if (open) "Show less" else "Show more") { open = !open },
        )
    }
}

@Composable
private fun ShortActions(vm: FeedViewModel, p: Post, modifier: Modifier) {
    val env = LocalPostEnv.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ShortAction(if (p.liked) p.network.appreciatedIcon else p.network.appreciateIcon, p.appreciations, "Like", if (p.liked) Color(0xFFFF3040) else Color.White) { env.like(p) }
        ShortAction(Ix.Message.vec(), p.replies, "Comments", Color.White) { env.open(p) }
        if (p.network != Network.Private) {
            Box {
                var menu by remember { mutableStateOf(false) }
                ShortAction(if (p.reposted) Ix.RepeatBold.vec() else Ix.Repeat.vec(), p.forwards, "Boost or quote", if (p.reposted) Color(0xFF3DDC84) else Color.White) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(if (p.reposted) "Undo" else "Boost") }, onClick = { menu = false; env.repost(p) })
                    DropdownMenuItem(text = { Text("Quote") }, onClick = { menu = false; vm.push(Route.Compose(null, quote = p)) })
                }
            }
            ShortAction(Ix.Send.vec(), null, "Share", Color.White) { env.share(p) }
        }
        MuteButton(vm)
    }
}

@Composable
private fun ShortAction(icon: ImageVector, n: Int?, label: String, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClickLabel = label, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = n?.let { "$label, $it" } ?: label }.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(30.dp), tint = tint)
        if (n != null && n > 0) Text(compact(n), color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}
