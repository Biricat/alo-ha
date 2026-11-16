package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.AppBarActions
import app.marumaru.mihon.CheckboxItem
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction
import app.marumaru.mihon.TabbedDialog
import app.marumaru.mihon.TabbedDialogPaddings
import app.marumaru.mihon.secondaryItemAlpha
import coil3.compose.AsyncImage

private val NoticeKind.icon: ImageVector @Composable get() = when (this) {
    NoticeKind.Mention -> Ix.Mention.vec()
    NoticeKind.Reply -> Ix.Message.vec()
    NoticeKind.Reaction -> Ix.HeartBold.vec()
    NoticeKind.Repost -> Ix.Repeat.vec()
    NoticeKind.Follow -> Ix.UserAdd.vec()
    NoticeKind.Other -> Ix.Notification.vec()
}

private fun Notice.headline(): String {
    val who = who?.name ?: "Someone"
    return when (kind) {
        NoticeKind.Mention -> "$who mentioned you"
        NoticeKind.Reply -> "$who replied"
        NoticeKind.Reaction -> "$who ${if (network == Network.Lemmy) "upvoted" else "liked"} your post"
        NoticeKind.Repost -> "$who ${if (network == Network.Mastodon) "boosted" else if (network == Network.Misskey) "renoted" else "reposted"} your post"
        NoticeKind.Follow -> "$who followed you"
        NoticeKind.Other -> who
    }
}

/** Notifications from every signed-in account in one list. */
@Composable
fun InboxScreen(vm: FeedViewModel, bottom: PaddingValues, filterOpen: Boolean, onFilter: (Boolean) -> Unit, onAddAccount: () -> Unit) {
    LaunchedEffect(vm.accounts.size) { if (vm.accounts.isNotEmpty()) vm.refreshInbox() }
    // First visit with an account: offer notifications (Android 13+ asks for permission).
    // Looking at Inbox is seeing what's new: the tab's dot goes.
    LaunchedEffect(vm.notices.firstOrNull()?.id) { vm.markInboxSeen() }
    val filtered = vm.inboxKinds != NoticeKind.entries.toSet()

    Scaffold(
        modifier = Modifier.padding(bottom),
        topBar = {
            AppBar(
                title = stringResource(Res.string.inbox),
                actions = {
                    AppBarActions(
                        listOf(
                            app.marumaru.mihon.AppBar.Action(stringResource(Res.string.messages), Ix.Messages.vec(), onClick = { vm.push(Route.Messages) }),
                            app.marumaru.mihon.AppBar.Action(stringResource(Res.string.filter), Ix.Filter.vec(), iconTint = if (filtered) MaterialTheme.colorScheme.primary else null, onClick = { onFilter(true) }),
                            app.marumaru.mihon.AppBar.Action(stringResource(Res.string.refresh), Ix.Refresh.vec(), onClick = vm::refreshInbox, enabled = !vm.inboxLoading),
                        ),
                    )
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            when {
                vm.accounts.isEmpty() -> EmptyScreen(stringResource(Res.string.sign_in_to_see_mentions_replies_and_foll), actions = listOf(EmptyScreenAction(stringResource(Res.string.add_account), Ix.UserAdd.vec(), onAddAccount)))
                else -> {
                    if (vm.inboxLoading && vm.notices.isEmpty()) Loading()
                    LaunchedEffect(vm.inboxErrors, vm.notices.isNotEmpty()) { if (vm.notices.isNotEmpty()) vm.reportOnce(vm.inboxErrors) }
                    // Nothing from people or servers you've blocked or muted.
                    val shown = vm.notices.filter { it.kind in vm.inboxKinds && !vm.filter.hidesNotice(it) }
                    PullToRefreshBox(isRefreshing = false, onRefresh = vm::refreshInbox, modifier = Modifier.fillMaxSize()) {
                        if (vm.notices.isEmpty() && !vm.inboxLoading && vm.inboxErrors.isNotEmpty()) {
                            NothingHere(vm, "", vm.inboxErrors, vm::refreshInbox)
                        } else if (shown.isEmpty() && !vm.inboxLoading) {
                            EmptyScreen(if (filtered) stringResource(Res.string.nothing_matches_the_inbox_filter) else stringResource(Res.string.no_notifications_yet))
                        } else {
                            val list = androidx.compose.foundation.lazy.rememberLazyListState()
                            // Older notifications load as you near the bottom.
                            LaunchedEffect(list, shown.size) {
                                androidx.compose.runtime.snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 5 }
                                    .collect { if (it) vm.loadMoreInbox() }
                            }
                            LazyColumn(Modifier.fillMaxSize(), list) {
                                items(shown, key = { it.id }) { n -> NoticeRow(vm, n) }
                                if (vm.inboxLoadingMore) item { Loading() }
                            }
                        }
                    }
                }
            }
        }
    }

    if (filterOpen) {
        TabbedDialog(onDismissRequest = { onFilter(false) }, tabTitles = listOf(stringResource(Res.string.filter))) {
            Column(Modifier.padding(vertical = TabbedDialogPaddings.Vertical).verticalScroll(rememberScrollState())) {
                NoticeKind.entries.forEach { k ->
                    val on = k in vm.inboxKinds
                    CheckboxItem(k.text(), on) { vm.inboxKinds = if (on) vm.inboxKinds - k else vm.inboxKinds + k }
                }
            }
        }
    }
}

@Composable
private fun NoticeRow(vm: FeedViewModel, n: Notice) {
    ListItem(
        modifier = Modifier.clickable {
            when {
                n.post != null -> vm.push(Route.ThreadOf(n.post!!))
                n.who != null -> vm.openProfile(n.who!!)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Box(Modifier.size(44.dp)) {
                // A letter stands in until (or unless) the picture loads.
                Box(Modifier.size(40.dp).clip(CircleShape)) {
                    LetterAvatar(n.who?.name ?: n.network.label, n.who?.handle ?: n.id, Modifier.fillMaxSize())
                    n.who?.avatar?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                }
                Box(
                    Modifier.align(Alignment.BottomEnd).size(20.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(n.kind.icon, n.kind.text(), Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            }
        },
        headlineContent = { Text(n.headline(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (n.text.isBlank()) null else ({ Text(n.text, maxLines = 2, overflow = TextOverflow.Ellipsis) }),
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(timeLabel(n.at, TimeStyle.Relative), style = MaterialTheme.typography.labelSmall)
                NetworkLogo(n.network, Modifier.size(14.dp))
            }
        },
    )
}
