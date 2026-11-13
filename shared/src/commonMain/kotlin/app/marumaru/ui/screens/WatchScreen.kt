package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import app.marumaru.mihon.secondaryItemAlpha

/**
 * A video post as YouTube shows one: the player pinned at the top (with controls), then the title,
 * the channel, actions, the description, and the comments underneath, scrolling below the video.
 */
@Composable
fun WatchScreen(vm: FeedViewModel, post0: Post, index: Int) {
    val post = vm.shown(post0)
    val m = post.media.getOrNull(index)?.takeIf { it.video } ?: post.media.firstOrNull { it.video }
    var thread by remember { mutableStateOf<Result<Thread>?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var attempt by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // Comments show as soon as they arrive; their language, topics and emotion, then their pictures, land on them after.
    LaunchedEffect(post.id, attempt) {
        thread = runCatching { vm.thread(post) }
        val t = thread?.getOrNull() ?: return@LaunchedEffect
        val labels = vm.labelled(t)
        thread = thread?.map { it.updated(labels) }
        val checked = thread?.getOrNull()?.let { vm.picturesChecked(it) }.orEmpty()
        if (checked.isNotEmpty()) thread = thread?.map { it.updated(checked) }
    }
    // The comment box answers the video, or the comment whose Reply you tapped.
    var replyTo by remember { mutableStateOf<Post?>(null) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val choice = rememberCommentChoice(vm, thread?.getOrNull())
    val aspect = (m?.aspect ?: (16f / 9f)).coerceIn(1f, 2.39f)
    val video = m?.let { rememberVideoPlayback(vm, post, it, loop = false) }
    // Leaving the app while watching shrinks the video into a floating window; it stops when that window closes.
    val covered = LocalCovered.current
    DisposableEffect(aspect, covered) {
        Pip.aspect = aspect.takeIf { !covered }
        onDispose { Pip.aspect = null }
    }
    // Under a picture you opened from here: stay quiet until you come back.
    LaunchedEffect(covered, video) { if (covered) video?.play(false) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, video) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) video?.play(false) }
        lifecycle.addObserver(o)
        onDispose { lifecycle.removeObserver(o) }
    }
    if (Pip.active && video != null) {
        // In the floating window: only the picture.
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            VideoSurface(video, Modifier.fillMaxSize(), controls = false)
        }
        return
    }
    BackHandler { vm.pop() }
    val display = vm.view.display.copy(layout = Layout.Timeline, media = MediaMode.Full)
    var opened by remember(post.id) { mutableStateOf(setOf<String>()) }
    val env = rememberPostEnv(vm, display, vm.filter.cw, op = post, onReply = { p -> replyTo = p.takeIf { it.id != post.id }; runCatching { focus.requestFocus() } })

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxWidth().background(Color.Black).windowInsetsPadding(WindowInsets.statusBars)) {
            Box(Modifier.fillMaxWidth().aspectRatio(aspect)) {
                if (video != null) {
                    val failed = video.failed
                    if (failed != null) Text(failed, color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                    else if (video.ready) VideoSurface(video, Modifier.fillMaxSize(), controls = true)
                    else coil3.compose.AsyncImage(m.thumb ?: m.url, null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    androidx.compose.foundation.layout.Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (Pip.supported()) Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable(onClickLabel = stringResource(Res.string.picture_in_picture)) { Pip.enter() },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Ix.PictureFrame.vec(), stringResource(Res.string.picture_in_picture), Modifier.size(18.dp), tint = Color.White) }
                        MuteButton(vm)
                    }
                }
                Box(
                    Modifier.align(Alignment.TopStart).padding(8.dp).size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                        .clickable(onClickLabel = stringResource(Res.string.close)) { vm.pop() },
                    contentAlignment = Alignment.Center,
                ) { Icon(Ix.ArrowLeft.vec(), stringResource(Res.string.back), Modifier.size(18.dp), tint = Color.White) }
            }
        }
        ScaledText(display) {
            CompositionLocalProvider(LocalPostEnv provides env) {
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    item(key = "details") {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(post.title ?: post.text.lineSequence().firstOrNull().orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    post.views?.let { stringResource(Res.string.views, (compact(it)).toString()) },
                                    timeLabel(post.createdAt, TimeStyle.Relative) + " ago",
                                    m?.durationSec?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClickLabel = stringResource(Res.string.open_channel)) { vm.openProfile(post) },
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
                                        .clickable(onClickLabel = if (expanded) stringResource(Res.string.show_less) else stringResource(Res.string.show_more)) { expanded = !expanded }.padding(12.dp),
                                ) {
                                    PostBody(post, maxLines = if (expanded) Int.MAX_VALUE else 3, style = MaterialTheme.typography.bodyMedium)
                                    if (!expanded) Text(stringResource(Res.string.more), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp)
                    }
                    val t = thread
                    when {
                        t == null -> Unit
                        t.isFailure -> item { Text(stringResource(Res.string.couldn_t_load_comments, (t.exceptionOrNull()?.friendly).toString()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha()) }
                        else -> {
                            val all = sortReplies(t.getOrThrow().replies.distinctBy { it.first.id }, vm.replySort)
                            val shown = pickComments(all, vm.filter, choice.ruled, choice.showRuled, choice.picked)
                            // The same replies layout as every other thread.
                            if (all.isNotEmpty()) item(key = "sort") { ReplySortBar(shown.list.size, vm.replySort, vm::changeReplySort) }
                            if (all.isNotEmpty()) item(key = "chips") { CommentControls(vm, all, choice.picked, { choice.picked = it }, shown.ruled) { choice.showRuled = true } }
                            if (all.isEmpty()) item { Text(stringResource(Res.string.no_replies_yet), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp).secondaryItemAlpha()) }
                            comments(vm, shown.list, opened, display.spacing) { opened = opened + it }
                            val loaded = t.getOrNull()
                            if (loaded?.next != null) item(key = "more:${loaded.next}") {
                                LaunchedEffect(loaded.next) { val more = vm.moreReplies(loaded); if (thread?.getOrNull()?.next == loaded.next) thread = Result.success(more) }
                                Box(Modifier.size(1.dp))
                            }
                        }
                    }
                }
            }
        }
        ReplyBar(vm, replyTo ?: post, focus, onCleared = { replyTo = null }) { attempt++ }
    }
}
