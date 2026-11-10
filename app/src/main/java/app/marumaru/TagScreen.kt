package app.marumaru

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
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction

/** Everything recent with a hashtag, from every network that can look tags up. */
@Composable
fun TagScreen(vm: FeedViewModel, tag: String, only: Network? = null) {
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Pair<List<Post>, List<String>>?>(null) }
    LaunchedEffect(tag, attempt) { result = runCatching { vm.tagPosts(tag, only) }.getOrElse { emptyList<Post>() to listOf(it.message.orEmpty()) } }
    var adding by remember { mutableStateOf(false) }
    if (adding) AddToCustomFeedDialog(vm, CustomSource(CustomSource.Kind.Tag, tag)) { adding = false }
    Scaffold(
        topBar = {
            AppBar(
                title = "#$tag", subtitle = only?.label ?: "Across your networks", navigateUp = { vm.pop() },
                actions = { app.marumaru.mihon.AppBarActions(listOf(app.marumaru.mihon.AppBar.Action("Add to custom feed", Ix.Feeds.vec(), onClick = { adding = true }))) },
            )
        },
    ) { pad ->
        val r = result
        when {
            r == null -> Box(Modifier.padding(pad)) { Loading() }
            r.first.isEmpty() -> Box(Modifier.padding(pad)) {
                EmptyScreen("No recent posts with #$tag.", actions = listOf(EmptyScreenAction("Retry", Ix.Refresh.vec()) { attempt++ }))
            }
            else -> PostFeed(
                vm, r.first.filtered(vm.filter.copy(networks = Network.entries.toSet(), sort = Sort.Latest)),
                vm.view.display.copy(layout = Layout.Adaptive), vm.filter.cw, contentPadding = pad,
            )
        }
    }
}
