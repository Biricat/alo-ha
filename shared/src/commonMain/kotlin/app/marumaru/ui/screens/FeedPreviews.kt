package app.marumaru.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.marumaru.model.DisplaySpec
import app.marumaru.model.FilterSpec
import app.marumaru.model.Layout
import app.marumaru.model.MediaMode
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.passesContent
import app.marumaru.platform.isSlowPhone
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Preview
import app.marumaru.ui.state.publicPreview
import kotlin.math.roundToInt

internal data class PreviewWindow(val next: Int, val step: Int, val count: Int, val width: Int)

/** Shared by the feed's speculative loads and the visible row's automatic link cards and embeds. */
internal val Post.allowsAutomaticPreviews get() = network != Network.Private

/** Visible indices include the optional header and the loading footer. */
internal fun previewWindow(first: Int?, last: Int?, header: Boolean, reverse: Boolean, width: Int): PreviewWindow? {
    if (first == null || last == null || width <= 0) return null
    val offset = if (header) 1 else 0
    val next = if (reverse) first - 1 else last + 1
    return PreviewWindow(next - offset, if (reverse) -1 else 1, (last - first + 1).coerceIn(1, 12), width)
}

internal fun PreviewWindow.requests(posts: List<Post>, filter: FilterSpec, small: Boolean, thumbnail: Boolean): List<Preview> {
    val result = mutableListOf<Preview>()
    val w = width.coerceAtMost(if (thumbnail) 240 else if (small) 720 else 1080)
    for (i in 0 until count) {
        val post = posts.getOrNull(next + i * step) ?: break
        if (!post.allowsAutomaticPreviews || post.sensitive || post.picturesPending || post.unchecked ||
            post.covered || post.cw != null || !post.passesContent(filter)) continue
        // Only the first visible photo or poster. No originals, animations, quoted media or other embeds.
        val media = post.media.firstOrNull() ?: continue
        val url = media.preview ?: continue
        if (url != media.feedImage(false) || !publicPreview(url) || result.any { it.url == url }) continue
        val aspect = media.aspect?.takeIf { it.isFinite() && it > 0 } ?: 1f
        val h = (w / aspect.coerceIn(0.5f, 2f)).roundToInt().coerceIn(1, if (small) 960 else 1440)
        result += Preview(url, w, h)
        if (result.size == if (small) 2 else 6) break
    }
    return result
}

@Composable
internal fun PreparePreviews(
    vm: FeedViewModel,
    posts: List<Post>,
    display: DisplaySpec,
    current: Boolean,
    window: () -> PreviewWindow?,
) {
    if (!current || LocalCovered.current || display.media == MediaMode.Hidden || !vm.canPrepareFeed) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
    if (!lifecycle.isAtLeast(Lifecycle.State.RESUMED)) return
    val rows by rememberUpdatedState(posts)
    val viewport by rememberUpdatedState(window)
    val thumbnail = display.media == MediaMode.Thumbnails || display.layout == Layout.Compact
    LaunchedEffect(vm, vm.feedGeneration, thumbnail) {
        val owner = Any()
        val small = isSlowPhone()
        try {
            // A page append can fill the next screen even if the reader has not moved.
            snapshotFlow { viewport()?.requests(rows, vm.filter, small, thumbnail).orEmpty() }
                .collect { vm.previewQueue.update(owner, it) }
        } finally {
            vm.previewQueue.cancel(owner)
        }
    }
}
