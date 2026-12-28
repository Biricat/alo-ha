package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.ui.components.hideKeyboardOnDrag
import app.marumaru.ui.platform.durationLabel
import app.marumaru.model.Layout
import app.marumaru.model.MediaMode
import app.marumaru.model.Post
import app.marumaru.model.TimeStyle
import app.marumaru.model.sortReplies
import app.marumaru.net.friendly
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.text.compact
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.text.PostBody
import app.marumaru.ui.text.RichName
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.secondaryItemAlpha

/**
 * A video post as YouTube shows one: the player pinned at the top (with controls), then the title,
 * the channel, actions, the description, and the comments underneath, scrolling below the video.
 */
@Composable
fun WatchScreen(vm: FeedViewModel, post0: Post, index: Int, snackbarVisible: Boolean) {
    val post = vm.shown(post0)
    val m = post.media.getOrNull(index)?.takeIf { it.video } ?: post.media.firstOrNull { it.video }
    val paging = rememberConversation(vm, post)
    val thread = paging.result
    var expanded by remember { mutableStateOf(false) }
    // The comment box answers the video, or the comment whose Reply you tapped.
    var replyTo by remember { mutableStateOf<Post?>(null) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val choice = rememberCommentChoice(vm, thread?.getOrNull())
    val aspect = (m?.aspect ?: (16f / 9f)).coerceIn(1f, 2.39f)
    val covered = LocalCovered.current
    val resumed = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
        .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val video = m?.let { rememberWatchVideo(vm, post, it, !covered && (resumed || Pip.active)) }
    // Leaving the app while watching shrinks the video into a floating window; it stops when that window closes.
    DisposableEffect(aspect, covered) {
        Pip.aspect = aspect.takeIf { !covered }
        onDispose { Pip.aspect = null }
    }
    if (Pip.active && video != null) {
        // In the floating window: only the picture.
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            WatchVideoSurface(video, Modifier.fillMaxSize(), controls = false)
        }
        return
    }
    val display = vm.view.display.copy(layout = Layout.Timeline, media = MediaMode.Full)
    var opened by remember(post.id) { mutableStateOf(setOf<String>()) }
    val t = thread
    val replies = t?.getOrNull()?.replies.orEmpty()
    val all = remember(replies, vm.replySort) { sortReplies(replies.distinctBy { it.first.id }, vm.replySort) }
    val layout = rememberCommentLayout(vm, all, choice, opened)
    val shown = layout.shown
    val env = rememberPostEnv(vm, display, vm.filter.cw, op = post, onReply = { p -> replyTo = p.takeIf { it.id != post.id }; runCatching { focus.requestFocus() } })

    val playerAndComments: @Composable ColumnScope.() -> Unit = {
        Box(
            Modifier.fillMaxWidth().background(Color.Black).windowInsetsPadding(WindowInsets.statusBars),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.aspectRatio(aspect)) {
                if (video != null) {
                    val url = video.url
                    val failed = video.failed
                    if (failed != null) Text(failed, color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                    else if (url != null) WatchVideoSurface(video, Modifier.fillMaxSize(), controls = true)
                    else Loading(Modifier.align(Alignment.Center))
                    androidx.compose.foundation.layout.Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (Pip.supported()) Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable(onClickLabel = "Picture in picture") { Pip.enter() },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Ix.PictureFrame, "Picture in picture", Modifier.size(18.dp), tint = Color.White) }
                        MuteButton(vm)
                    }
                }
                Box(
                    Modifier.align(Alignment.TopStart).padding(8.dp).size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                        .clickable(onClickLabel = "Close") { vm.pop() },
                    contentAlignment = Alignment.Center,
                ) { Icon(Ix.ArrowLeft, "Back", Modifier.size(18.dp), tint = Color.White) }
            }
        }
        ScaledText(display) {
            CompositionLocalProvider(LocalPostEnv provides env) {
                LazyColumn(Modifier.fillMaxWidth().weight(1f).hideKeyboardOnDrag()) {
                    item(key = "details") {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(post.title ?: post.text.lineSequence().firstOrNull().orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    post.views?.let { uiText.countViews(it, compact(it)) },
                                    timeLabel(post.createdAt, TimeStyle.Relative).let { if (it == uiText.now) it else uiText.timeAgo(it) },
                                    m?.durationSec?.let { durationLabel(it.toLong()) },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClickLabel = "Open channel") { vm.openProfile(post) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Avatar(post, 36)
                                Column(Modifier.weight(1f)) {
                                    RichName(post.author, post, style = MaterialTheme.typography.titleSmall)
                                    Text(post.handle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Counts(post)
                            if (post.text.isNotBlank() && post.title != null) {
                                Column(
                                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable(onClickLabel = if (expanded) "Show less" else "Show more") { expanded = !expanded }.padding(12.dp),
                                ) {
                                    PostBody(post, maxLines = if (expanded) Int.MAX_VALUE else 3, style = MaterialTheme.typography.bodyMedium)
                                    if (!expanded) Text("more", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp)
                    }
                    when {
                        t == null -> item { Loading() }
                        t.isFailure -> item { RepliesFailed(t.exceptionOrNull()?.friendly.orEmpty()) { paging.retry() } }
                        else -> {
                            // The same replies layout as every other thread.
                            if (all.isNotEmpty()) item(key = "sort") { ReplySortBar(shown.list.size, vm.replySort, vm::changeReplySort) }
                            if (all.isNotEmpty()) item(key = "chips") { CommentControls(vm, all, choice.picked, { choice.picked = it }, shown.ruled) { choice.showRuled = true } }
                            val loaded = t.getOrNull()
                            if (all.isEmpty() && loaded?.next == null) item { Text(app.marumaru.i18n.uiText.noReplies, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp).secondaryItemAlpha()) }
                            comments(vm, layout, display.spacing) { opened = opened + it }
                            if (loaded?.next != null) item(key = "next-replies") {
                                NextReplies(paging, loaded, layout.rows.size)
                            }
                        }
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Reserve the reply controls first. A short window or keyboard can shrink the player,
        // but a failed send must remain reachable without covering the next reply.
        Column(Modifier.weight(1f).fillMaxWidth(), content = playerAndComments)
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            if (!covered) OutboxStatus(vm, Modifier.align(Alignment.CenterHorizontally), snackbarVisible)
            ReplyBar(vm, replyTo ?: post, focus, onCleared = if (replyTo != null) ({ replyTo = null }) else null)
        }
    }
}
