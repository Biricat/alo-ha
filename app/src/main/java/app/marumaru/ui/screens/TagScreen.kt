package app.marumaru.ui.screens

import app.marumaru.features.CustomSource
import app.marumaru.features.Feeds
import app.marumaru.model.Layout
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.Sort
import app.marumaru.model.filtered
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.networks.loops.Loops
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.vec
import app.marumaru.ui.components.AppBarActions
import app.marumaru.ui.components.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import kotlinx.coroutines.launch

/** Everything recent with a hashtag, from every network that can look tags up. */
@Composable
fun TagScreen(vm: FeedViewModel, tag: String, only: Network? = null) {
    var attempt by remember { mutableIntStateOf(0) }
    // Posts show as each server and network answers; [done] once they all have. Older pages load as you scroll.
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var done by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf(emptyList<String>()) }
    var loadingMore by remember { mutableStateOf(false) }
    val load = remember(tag, only, attempt) { vm.tagLoad(tag, only) { posts = it } }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(load) {
        posts = emptyList()
        done = false
        errors = runCatching { load.start() }.getOrElse { listOf(it.friendly) }
        done = true
    }
    var adding by remember { mutableStateOf(false) }
    if (adding) AddToCustomFeedDialog(vm, CustomSource(CustomSource.Kind.Tag, tag)) { adding = false }
    Scaffold(
        topBar = {
            AppBar(
                title = "#$tag", subtitle = only?.label ?: "Across your networks", navigateUp = { vm.pop() },
                actions = { app.marumaru.ui.components.AppBarActions(listOf(app.marumaru.ui.components.AppBar.Action("Add to custom feed", Ix.Feeds.vec(), onClick = { adding = true }))) },
            )
        },
    ) { pad ->
        when {
            posts.isEmpty() && !done -> Box(Modifier.padding(pad)) { Loading() }
            posts.isEmpty() -> Box(Modifier.padding(pad)) {
                NothingHere(vm, "No recent posts with #$tag.", errors) { attempt++ }
            }
            // A tag on Loops is short vertical video: it opens as the full-screen Shorts swiper.
            else -> Box(if (only == Network.Loops) Modifier.padding(pad) else Modifier) { PostFeed(
                vm, rememberSteady(posts.filtered(vm.filter.copy(networks = Network.entries.toSet(), sort = Sort.Latest), keepOrder = true)),
                vm.view.display.copy(layout = if (only == Network.Loops) Layout.Shorts else Layout.Adaptive), vm.filter.cw, contentPadding = pad, loadingMore = !done || loadingMore,
                onLoadMore = {
                    if (!loadingMore && load.hasMore) {
                        loadingMore = true
                        scope.launch { runCatching { load.more() }; loadingMore = false }
                    }
                },
            ) }
        }
    }
}
