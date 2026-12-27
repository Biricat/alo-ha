package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.platform.localizedInteger
import app.marumaru.ui.text.isolateHandle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.style.TextDirection
import app.marumaru.ui.components.ChoiceChip

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.marumaru.ui.components.hideKeyboardOnDrag
import app.marumaru.networks.private.networkName
import app.marumaru.model.Account
import app.marumaru.ui.components.Portrait
import app.marumaru.ui.theme.mainText
import app.marumaru.features.Draft
import app.marumaru.features.Message
import app.marumaru.features.ProfileRef
import app.marumaru.features.Social
import app.marumaru.features.Thread
import app.marumaru.features.target
import app.marumaru.model.Comments
import app.marumaru.model.Layout
import app.marumaru.model.MediaMode
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.ReplySort
import app.marumaru.model.Spacing
import app.marumaru.model.commentLabels
import app.marumaru.model.filtered
import app.marumaru.model.passesContent
import app.marumaru.model.labelName
import app.marumaru.model.personKey
import app.marumaru.model.pickComments
import app.marumaru.model.sortReplies
import app.marumaru.networks.private.sourceName
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.send
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.navigationBarsPadding
import kotlinx.coroutines.launch
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.AppBarActions
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import app.marumaru.ui.components.secondaryItemAlpha

private val ThreadIndent = 36.dp

/** A post with what it replies to above it and its replies, indented by depth, below. */
@Composable
fun ThreadScreen(vm: FeedViewModel, post: Post) {
    val uri = LocalUriHandler.current
    val paging = rememberConversation(vm, post)

    // Threads always read as a timeline, in the reader's chosen text size and density.
    val display = vm.view.display.copy(layout = Layout.Timeline, media = MediaMode.Full)
    // The reply box answers the post, or the comment whose Reply you tapped.
    var replyTo by remember { mutableStateOf<Post?>(null) }
    var opened by remember { mutableStateOf(setOf<String>()) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }

    Scaffold(
        bottomBar = { ReplyBar(vm, replyTo ?: post, focus, onCleared = if (replyTo != null) ({ replyTo = null }) else null) },
        topBar = {
            AppBar(
                title = if (post.network == Network.PeerTube && !post.isReply) uiText.video else uiText.post,
                subtitle = post.sourceName,
                navigateUp = { vm.pop() },
                actions = {
                    AppBarActions(
                        listOfNotNull(
                            post.url?.let { u -> app.marumaru.ui.components.AppBar.Action(uiText.openInBrowser, Ix.Open, onClick = { runCatching { uri.openUri(u) } }) },
                        ),
                    )
                },
            )
        },
    ) { pad ->
        val r = paging.result
        // The post you tapped shows at once; what it answers lands above it and the replies below.
        val t = r?.getOrNull() ?: Thread(emptyList(), post, emptyList())
        val choice = rememberCommentChoice(vm, t)
        val all = remember(t.replies, t.ancestors, t.focus.id, vm.replySort) {
            val excluded = t.ancestors.mapTo(HashSet()) { it.id }
            excluded += t.focus.id
            sortReplies(t.replies.filter { excluded.add(it.first.id) }, vm.replySort)
        }
        val layout = rememberCommentLayout(vm, all, choice, opened)
        val shown = layout.shown
        val env = rememberPostEnv(vm, display, vm.filter.cw, op = t.focus, onReply = { p -> replyTo = p.takeIf { it.id != post.id }; runCatching { focus.requestFocus() } })
        ScaledText(display) {
            CompositionLocalProvider(LocalPostEnv provides env, LocalAutoplay provides remember { AutoplayFocus() }) {
                LazyColumn(Modifier.fillMaxSize().hideKeyboardOnDrag(), contentPadding = pad) {
                    // What it answers appears once its pictures are checked (above the post, so nothing below moves).
                    items(t.ancestors.distinctBy { it.id }.filter { it.id != t.focus.id && !it.picturesPending }.filtered(vm.filter.copy(networks = Network.entries.toSet(), reposts = true, replies = true, mediaOnly = false), keepOrder = true), key = { "up:" + it.id }) { TimelinePost(vm.shown(it)) }
                    item(key = "focus") {
                        Box {
                            // The copy you tapped was already checked; the thread's own copy may still be.
                            val f = if (t.focus.picturesPending) post else t.focus
                            if (vm.filter.hidesSensitive(f) || vm.filter.hidesSensitive(post)) Text(
                                uiText.hiddenSensitive,
                                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp).secondaryItemAlpha(),
                            ) else if (!f.passesContent(vm.filter) || !post.passesContent(vm.filter)) {
                                EmptyItem(uiText.hiddenByFilters, uiText.filters) { vm.push(Route.Moderation) }
                            } else TimelinePost(vm.shown(f)) {
                                FollowPill(vm, t.focus, Modifier)
                            }
                        }
                    }
                    if (r == null) item(key = "loading") { Loading() }
                    // The post stays; only what's missing says so.
                    r?.exceptionOrNull()?.let { e -> item(key = "failed") { RepliesFailed(e.friendly) { paging.retry() } } }
                    if (t.replies.isNotEmpty()) item(key = "sort") { ReplySortBar(shown.list.size, vm.replySort, vm::changeReplySort) }
                    if (all.isNotEmpty()) item(key = "chips") { CommentControls(vm, all, choice.picked, { choice.picked = it }, shown.ruled) { choice.showRuled = true } }
                    if (r?.isSuccess == true && t.next == null && t.replies.isEmpty()) {
                        item {
                            Text(
                                uiText.noReplies,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(24.dp).secondaryItemAlpha(),
                            )
                        }
                    }
                    comments(vm, layout, display.spacing) { opened = opened + it }
                    // Near the end, the next page of replies (networks that page them).
                    if (t.next != null) item(key = "next-replies") {
                        NextReplies(paging, t, layout.rows.size)
                    }
                }
            }
        }
    }
}

internal class CommentLayout(val shown: Comments, val rows: List<CommentRow>, val lines: List<Lines>)

/** Expanding a fold changes the rows, but not filtering or who each comment replies to.
 * Reactions are still read by individual visible items, outside this calculation. */
@Composable
internal fun rememberCommentLayout(
    vm: FeedViewModel, all: List<Pair<Post, Int>>, choice: CommentChoice, opened: Set<String>,
): CommentLayout {
    val shown = remember(all, vm.filter, choice.ruled, choice.showRuled, choice.picked) {
        pickComments(all, vm.filter, choice.ruled, choice.showRuled, choice.picked)
    }
    val filtered = choice.picked.isNotEmpty()
    val answered = remember(all, shown, filtered) { displayedReplies(all, shown, filtered) }
    return remember(shown, answered, opened) {
        val rows = commentRows(answered, opened)
        CommentLayout(shown, rows, threadLines(rows.map { it.level }))
    }
}

/** A chip flattens matching replies. Resolve their handles before flattening, and keep only allowed rows. */
internal fun displayedReplies(all: List<Pair<Post, Int>>, shown: Comments, filtered: Boolean): List<Pair<Post, Int>> {
    if (!filtered) return answeredReplies(shown.list)
    val visible = shown.list.mapTo(hashSetOf()) { it.first.id }
    return answeredReplies(all).mapNotNull { (post, _) -> if (post.id in visible) post to 0 else null }
}

/** Depth is one-based. The nearest earlier reply one level up supplies the handle.
 * Preserve the true parent at any depth, even when indentation stops growing. */
internal fun answeredReplies(replies: List<Pair<Post, Int>>): List<Pair<Post, Int>> {
    val latest = mutableMapOf<Int, String>()
    return replies.map { (post, depth) ->
        val parent = if (depth > 1) latest[depth - 1] else null
        latest[depth] = post.handle
        val reply = if (post.replyingTo == parent) post else post.copy(replyingTo = parent)
        reply to (depth - 1).coerceIn(0, 3)
    }
}

internal fun androidx.compose.foundation.lazy.LazyListScope.comments(
    vm: FeedViewModel, layout: CommentLayout, spacing: Spacing, onOpen: (String) -> Unit,
) {
    val rows = layout.rows
    val lines = layout.lines
    items(rows.size, key = { rows[it].slot }) { i ->
        val r = rows[i]
        // Keep the same accessibility node at the fold when its first reply replaces the button.
        // The rest of the post, including its actions, stays independently navigable.
        val disclosure = when {
            r.post == null -> Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = uiText.showMoreReplies(r.hidden.size)) { onOpen(r.key) }
                .semantics {
                    stateDescription = uiText.hidden
                    expand { onOpen(r.key); true }
                }
            r.revealed > 0 -> Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
                stateDescription = uiText.countReplies(r.revealed)
            }
            else -> Modifier
        }
        Box(Modifier.fillMaxWidth().threadLines(r.level, lines[i], spacing).padding(start = ThreadIndent * r.level).then(disclosure)) {
            if (r.post != null) key(r.key) {
                val current = vm.shown(r.post)
                val post = if (current.replyingTo == r.post.replyingTo) current else current.copy(replyingTo = r.post.replyingTo)
                TimelinePost(post, divider = rows.getOrNull(i + 1)?.level?.let { it == 0 } ?: true)
            } else ShowReplies(r.hidden)
        }
    }
}

/** "12 replies" and how they're ordered. */
@Composable
internal fun ReplySortBar(count: Int, sort: ReplySort, onSort: (ReplySort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(uiText.countReplies(count), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Box {
            app.marumaru.ui.components.TextButton(onClick = { open = true }) {
                Text(sort.label, color = MaterialTheme.colorScheme.onSurface)
                app.marumaru.ui.components.MenuArrow()
            }
            app.marumaru.ui.components.Menu(open, { open = false }) {
                ReplySort.entries.forEach { s ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(s.label) },
                        trailingIcon = { if (s == sort) androidx.compose.material3.Icon(Ix.Tick, uiText.selected, Modifier.size(18.dp)) },
                        onClick = { onSort(s); open = false },
                    )
                }
            }
        }
    }
}

/**
 * Above a post's comments: chips to narrow them by emotion or topic (when that's on in Settings), and a note
 * when your crowd-control rules hid some.
 */
@Composable
fun CommentControls(vm: FeedViewModel, replies: List<Pair<Post, Int>>, picked: Set<String>, onPick: (Set<String>) -> Unit, ruled: Int, onShowRuled: () -> Unit) {
    val labels = remember(replies) { commentLabels(replies) }
    androidx.compose.foundation.layout.Column {
        if (vm.commentFilters && labels.isNotEmpty()) {
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                items(labels, key = { it.first }) { (id, n) ->
                    val on = id in picked
                    ChoiceChip(
                        selected = on,
                        onClick = { onPick(if (on) picked - id else picked + id) },
                        label = { Text(uiText.topicCount(labelName(id), localizedInteger(n))) },
                    )
                }
            }
        }
        if (ruled > 0) {
            app.marumaru.ui.components.TextButton(onClick = onShowRuled, modifier = Modifier.padding(start = 8.dp)) {
                Text(uiText.showRuledComments(ruled), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** What [CommentControls] needs, kept per screen: the picked chips, the rule-breakers, whether to show them anyway. */
class CommentChoice {
    var picked by mutableStateOf(setOf<String>())
    var ruled by mutableStateOf(mapOf<String, String>())
    var showRuled by mutableStateOf(false)
}

/** Remembers a [CommentChoice] for [t], applying your crowd-control rules when the thread is under your own post. */
@Composable
fun rememberCommentChoice(vm: FeedViewModel, t: Thread?): CommentChoice {
    val c = remember { CommentChoice() }
    LaunchedEffect(t, vm.commentRules) { if (t != null) c.ruled = vm.enforceRules(t.ancestors.firstOrNull() ?: t.focus, t.replies.map { it.first }) }
    return c
}

/** Under a post whose replies didn't load. */
@Composable
internal fun RepliesFailed(why: String, onRetry: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
    Text(uiText.repliesFailed(why), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).secondaryItemAlpha())
    app.marumaru.ui.components.TextButton(onClick = onRetry) { Text(uiText.retry) }
}

/**
 * The reply box pinned under a thread, as on Threads: who you reply as (tap to switch when you have several accounts that
 * can), what you write and how long it is, and send. Photos and the full composer (content warnings, polls) are one tap
 * away. [onCleared] is there while it answers a comment, and goes back to answering the post.
 */
@Composable
internal fun ReplyBar(vm: FeedViewModel, target: Post, focus: androidx.compose.ui.focus.FocusRequester, onCleared: (() -> Unit)?) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val accounts = remember(target, vm.accounts) { vm.repliers(target) }
    val saved = vm.replyDraft(target)
    val account = accounts.firstOrNull { it.key in saved?.selected.orEmpty() } ?: vm.replier(target)
    val text = saved?.text.orEmpty()
    var sending by remember { mutableStateOf(false) }
    if (account == null) {
        // No account can answer here: say so where the reply box would be, with the way to add one.
        Text(
            uiText.signInToReply,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { vm.needAccount = uiText.replyAccount(target.sourceName) }
                .padding(horizontal = 20.dp, vertical = 14.dp),
        )
        return
    }
    LaunchedEffect(account.key) { vm.loadLimits(listOf(account)) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    androidx.compose.material3.Surface(
        // The pushed-screen container already lifts this above the keyboard (imePadding there).
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        androidx.compose.foundation.layout.Column {
            // Which comment it answers, and how long it is: still there once you're typing.
            if (onCleared != null || text.isNotEmpty()) Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 8.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.weight(1f), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    if (onCleared != null) {
                        Text(uiText.replyingTo(isolateHandle(target.handle)), style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Box(
                            Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(enabled = !sending, onClickLabel = uiText.replyToRoot, onClick = onCleared),
                            contentAlignment = androidx.compose.ui.Alignment.Center,
                        ) { androidx.compose.material3.Icon(Ix.Close, uiText.replyToRoot, Modifier.size(16.dp), tint = muted) }
                    }
                }
                if (text.isNotEmpty()) LengthCounts(vm, text, null, listOf(account))
            }
            Row(Modifier.padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                ReplyAs(vm, account, accounts) {
                    vm.replyFrom(target, it)
                    if (saved != null) vm.changeReply(target, it, text)
                }
                var typed by app.marumaru.ui.components.rememberTyped(text)
                androidx.compose.foundation.text.BasicTextField(
                    typed, { typed = it; vm.changeReply(target, account, it.text) },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 10.dp).focusRequester(focus)
                        .semantics { contentDescription = uiText.replyToHandle(isolateHandle(target.handle)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, textDirection = TextDirection.Content),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f) 2 else 6,
                    decorationBox = { inner ->
                        // The editable field already announces the recipient, including while typing.
                        if (text.isEmpty()) Text(
                            if (onCleared != null) uiText.writeReply else uiText.replyToHandle(isolateHandle(target.handle)),
                            modifier = Modifier.clearAndSetSemantics {},
                            style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = muted,
                        )
                        inner()
                    },
                )
                if (text.isBlank() && vm.photoLimit(account, replying = true) > 0) androidx.compose.material3.IconButton(onClick = { vm.push(Route.Compose(target, photos = true)) }) {
                    androidx.compose.material3.Icon(Ix.Gallery, uiText.addPhoto, Modifier.size(22.dp))
                }
                // What's written so far goes along.
                androidx.compose.material3.IconButton(enabled = !sending, onClick = { vm.push(Route.Compose(target)) }) {
                    androidx.compose.material3.Icon(Ix.Maximize, uiText.openFullComposer, Modifier.size(22.dp))
                }
                if (text.isNotBlank()) androidx.compose.material3.IconButton(enabled = !sending && vm.limit(account)?.let { app.marumaru.features.Limits.length(text, account.network) > it } != true, onClick = {
                    if (saved != null && (saved.hasMedia || saved.parts.isNotEmpty() || saved.cw.isNotBlank() || saved.review.isNotEmpty())) {
                        vm.push(Route.Compose(target))
                        return@IconButton
                    }
                    val draft = Draft(text.trim(), replyTo = target)
                    Social.blocker(account, draft)?.let {
                        vm.message = it
                        return@IconButton
                    }
                    sending = true
                    scope.launch {
                        val pending = saved?.copy(review = setOf(account.key))
                        if (pending != null) vm.saveDraft(pending)
                        val result = vm.publish(draft, listOf(account))
                        sending = false
                        if (result.failed.isEmpty()) {
                            // A later edit belongs to the next reply.
                            if (saved != null && vm.replyDraft(target) == pending) {
                                vm.deleteDraft(saved)
                                onCleared?.invoke()
                                focusManager.clearFocus()
                            }
                            vm.message = uiText.replySent
                        } else {
                            if (pending != null && vm.replyDraft(target) == pending) vm.saveDraft(pending.copy(review = result.review))
                            vm.message = uiText.replyFailed(result.failed.values.first())
                        }
                    }
                }) {
                    if (sending) app.marumaru.ui.components.ActivityIndicator(Modifier.size(18.dp), label = uiText.sending)
                    else androidx.compose.material3.Icon(Ix.Send, uiText.sendReply, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.mainText)
                }
            }
        }
    }
}

/** Who a reply comes from: your picture there, and with several accounts that can reply, a menu to switch. */
@Composable
private fun ReplyAs(vm: FeedViewModel, account: Account, all: List<Account>, onPick: (Account) -> Unit) {
    var open by remember { mutableStateOf(false) }
    @Composable
    fun face(a: Account, size: Int) = Box {
        Portrait(a, Modifier.size(size.dp).clip(androidx.compose.foundation.shape.CircleShape))
    }
    if (all.size < 2) return Box(Modifier.padding(start = 6.dp, end = 4.dp).semantics(mergeDescendants = true) { contentDescription = uiText.replyingAs(isolateHandle(account.handle)) }) { face(account, 32) }
    Box {
        Box(
            Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = uiText.changeReplyAccount) { open = true }
                .semantics(mergeDescendants = true) { contentDescription = uiText.replyingAs(isolateHandle(account.handle)) },
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            face(account, 32)
        }
        app.marumaru.ui.components.Menu(open, { open = false }) {
            Text(uiText.replyAs, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            all.forEach { a ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        androidx.compose.foundation.layout.Column {
                            Text(isolateHandle(a.handle), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(networkName(a.network, a.host), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    },
                    leadingIcon = { face(a, 32) },
                    trailingIcon = if (a.key == account.key) ({ androidx.compose.material3.Icon(Ix.Tick, uiText.selected, Modifier.size(18.dp)) }) else null,
                    onClick = { open = false; onPick(a) },
                )
            }
        }
    }
}

/** One row under a post: a comment, or a fold standing in for the [hidden] replies under the comment above. */
internal data class CommentRow(
    val key: String, val level: Int, val post: Post? = null, val hidden: List<Post> = emptyList(),
    // Only the first visible child inherits the fold's list slot. Post state is still keyed by post ID.
    val slot: String = key, val revealed: Int = 0,
)

/** Comments at level 2 and deeper fold away under their level-1 comment until its key is in [opened]. */
internal fun commentRows(comments: List<Pair<Post, Int>>, opened: Set<String>): List<CommentRow> {
    val out = mutableListOf<CommentRow>()
    var folded: MutableList<Post>? = null
    var foldKey: String? = null
    var firstRevealed = -1
    fun flush() {
        folded?.let { out += CommentRow(requireNotNull(foldKey), 2, hidden = it) }
        if (firstRevealed in out.indices) {
            out[firstRevealed] = out[firstRevealed].copy(slot = requireNotNull(foldKey), revealed = out.size - firstRevealed)
        }
        firstRevealed = -1
        folded = null
        foldKey = null
    }
    for ((p, level) in comments) {
        if (level >= 2 && foldKey != null && firstRevealed < 0) {
            val hidden = folded ?: mutableListOf<Post>().also { folded = it }
            hidden += p
            continue
        }
        if (level <= 1) flush()
        out += CommentRow("down:" + p.id, level, p)
        if (level == 1) {
            val slot = "more:" + p.id
            foldKey = slot
            if (slot in opened) firstRevealed = out.size
        }
    }
    flush()
    return out
}

/** Per row, which columns carry a line: [down] from its own avatar, and [through] for each ancestor column with more replies below. */
internal data class Lines(val down: Boolean, val through: Set<Int>)

internal fun threadLines(levels: List<Int>): List<Lines> {
    // Work backwards. A row closes all deeper columns and starts its parent's line for
    // the preceding rows. At most three ancestor columns are visible at any time.
    val continuing = mutableSetOf<Int>()
    val out = ArrayList<Lines>(levels.size)
    var next = 0
    for (i in levels.indices.reversed()) {
        val level = levels[i]
        continuing.removeAll { it >= level }
        out += Lines(next > level, continuing.toSet())
        if (level > 0) continuing += level - 1
        next = level
    }
    out.reverse()
    return out
}

/** Threads-style lines: down from the avatar to its replies, and a curve from the parent's line into this avatar. */
private fun Modifier.threadLines(level: Int, l: Lines, spacing: Spacing) = drawBehind {
    // Mirror the connector canvas only. Avatars and text already use start-relative padding.
    scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
        val color = androidx.compose.ui.graphics.Color.Gray.copy(alpha = 0.45f)
        val stroke = 2.dp.toPx()
        val col = { j: Int -> (j * ThreadIndent.value + 32f).dp.toPx() }
        val top = when (spacing) { Spacing.Compact -> 6.dp; Spacing.Default -> 12.dp; Spacing.Roomy -> 18.dp }.toPx()
        val centerY = top + 18.dp.toPx()
        l.through.forEach { j -> drawLine(color, Offset(col(j), 0f), Offset(col(j), size.height), stroke) }
        if (l.down) drawLine(color, Offset(col(level), top + 40.dp.toPx()), Offset(col(level), size.height), stroke)
        if (level > 0) {
            // Down the parent's column, then round into this avatar's leading edge.
            val x = col(level - 1)
            val end = col(level) - 18.dp.toPx()
            val r = (end - x).coerceAtMost(centerY)
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(x, 0f); lineTo(x, centerY - r)
                quadraticTo(x, centerY, x + r, centerY); lineTo(end - 4.dp.toPx(), centerY)
            }
            drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
    }
}

/** The fold: who replied, as a small stack of faces, and "Show replies". */
@Composable
private fun ShowReplies(hidden: List<Post>) {
    Row(
        // Keep the button's touch bounds inside its row so expansion preserves the focus position.
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Box(Modifier.width(36.dp)) {
            hidden.distinctBy { it.handle }.take(2).forEachIndexed { i, p ->
                Portrait(p, Modifier.padding(start = (i * 12).dp).size(22.dp).clip(androidx.compose.foundation.shape.CircleShape))
            }
        }
        Text(
            uiText.showReplies(hidden.size),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** Follow the opened post's author, right on the post: shown at once, hidden for you and for people you follow. */
@Composable
private fun FollowPill(vm: FeedViewModel, p: Post, modifier: Modifier) {
    if (p.network == Network.Private || vm.owner(p) != null) return
    val address = personKey(p.network, p.handle, p.host)
    val key = "$address|${p.via.orEmpty()}"
    // Followed on this device before the post opened: nothing to offer. Followed from here: stays, so you can undo.
    val localBefore = remember(key) { vm.localFollows.any { personKey(it.network, it.handle, it.host) == address } }
    if (localBefore) return
    // Following when the post opened (as far as we know): nothing to offer. Followed from here: stays, so you can undo.
    val followedBefore = remember(key) { vm.followKnown[key] == true }
    if (followedBefore) return
    var person by remember(key) { mutableStateOf<Person?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    suspend fun load(say: Boolean = false) = person ?: runCatching { vm.person(ProfileRef(p.network, p.host, p.authorId, p.via)) }
        .onFailure { if (say) vm.message = uiText.followFailed(isolateHandle(p.handle), it.friendly) }.getOrNull()?.also { person = it }
    var already by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { load()?.isFollowing?.let { vm.followKnown[key] = it; already = it } }
    if (already) return
    val following = vm.followKnown[key] == true
    val toggle: () -> Unit = {
        busy = true
        scope.launch {
            load(say = true)?.let { who -> vm.follow(who, !following)?.let { person = it; vm.followKnown[key] = it.isFollowing ?: !following } }
            busy = false
        }
    }
    if (following) androidx.compose.material3.OutlinedButton(onClick = toggle, enabled = !busy, modifier = modifier.heightIn(min = 34.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) { Text(uiText.following) }
    else androidx.compose.material3.Button(
        onClick = toggle, enabled = !busy, modifier = modifier.heightIn(min = 34.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface),
    ) { Text(uiText.follow) }
}
