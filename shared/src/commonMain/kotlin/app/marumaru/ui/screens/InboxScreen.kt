package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.ui.components.RefreshBox
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.marumaru.ui.theme.main
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.first
import app.marumaru.config.Has
import app.marumaru.ui.theme.mainText
import app.marumaru.config.Brand
import app.marumaru.ui.platform.rememberNotificationPermission
import app.marumaru.features.Message
import app.marumaru.features.Messages
import app.marumaru.model.Network
import app.marumaru.model.Notice
import app.marumaru.model.NoticeKind
import app.marumaru.model.Reaction
import app.marumaru.model.TimeStyle
import app.marumaru.model.filtered
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.padding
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
import androidx.compose.runtime.Composable
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.AppBarActions
import app.marumaru.ui.components.CheckboxItem
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import app.marumaru.ui.components.TabbedDialog
import app.marumaru.ui.components.TabbedDialogPaddings
import app.marumaru.ui.components.secondaryItemAlpha

private val NoticeKind.icon: ImageVector @Composable get() = when (this) {
    NoticeKind.Mention -> Ix.Mention
    NoticeKind.Reply -> Ix.Message
    NoticeKind.Reaction -> Ix.HeartBold
    NoticeKind.Repost -> Ix.Repeat
    NoticeKind.Follow -> Ix.UserAdd
    NoticeKind.Other -> Ix.Notification
}

private val NoticeKind.title get() = when (this) {
    NoticeKind.Mention -> uiText.mentions
    NoticeKind.Reply -> uiText.replies
    NoticeKind.Reaction -> uiText.likesAndReactions
    NoticeKind.Repost -> uiText.reposts
    NoticeKind.Follow -> uiText.follows
    NoticeKind.Other -> uiText.other
}

private fun Notice.headline(): String {
    val who = who?.name ?: uiText.someone
    return when (kind) {
        NoticeKind.Mention -> uiText.noticeMention(who)
        NoticeKind.Reply -> uiText.noticeReply(who)
        NoticeKind.Reaction -> if (network == Network.Lemmy) uiText.noticeUpvoted(who) else uiText.noticeLiked(who)
        NoticeKind.Repost -> when (network) {
            Network.Mastodon -> uiText.noticeBoosted(who)
            Network.Misskey -> uiText.noticeRenoted(who)
            else -> uiText.noticeReposted(who)
        }
        NoticeKind.Follow -> uiText.noticeFollow(who)
        NoticeKind.Other -> who
    }
}

/** Notifications from every signed-in account in one list. */
@Composable
fun InboxScreen(vm: FeedViewModel, bottom: PaddingValues, filterOpen: Boolean, onFilter: (Boolean) -> Unit, onAddAccount: () -> Unit) {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val covered = LocalCovered.current
    val cadence = remember(vm, vm.feedGeneration) { app.marumaru.ui.state.InboxCadence() }
    LaunchedEffect(cadence, lifecycle, covered, vm.savingData) {
        if (!covered && vm.accounts.isNotEmpty()) {
            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                val remaining = cadence.remaining()
                if (vm.savingData && remaining > 0) return@repeatOnLifecycle
                kotlinx.coroutines.delay(remaining)
                while (true) {
                    // Resuming must not cancel a page the reader just requested.
                    if (!vm.inboxLoadingMore) vm.refreshInbox()
                    val delayMs = cadence.next(vm.notices.firstOrNull()?.id)
                    if (vm.savingData) break
                    kotlinx.coroutines.delay(delayMs)
                }
            }
        }
    }
    // First visit with an account: offer notifications (Android 13+ asks for permission).
    val ask = rememberNotificationPermission { granted ->
        if (granted) vm.setNotifications(true)
    }
    LaunchedEffect(Unit) {
        if (Brand.NOTIFICATIONS && !vm.notificationsAsked && vm.accounts.isNotEmpty() && !vm.notificationsOn) {
            vm.markNotificationsAsked()
            ask()
        }
    }
    val filtered = vm.inboxKinds != NoticeKind.entries.toSet()
    // What came in since your last visit is marked, for as long as you're here.
    val seenBefore = remember { vm.inboxSeen }
    LaunchedEffect(vm.notices) { vm.markInboxSeen() }
    // The spinner answers a pull, and goes when the answer is in.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(pulled) { if (pulled) { androidx.compose.runtime.snapshotFlow { vm.inboxLoading }.first { !it }; pulled = false } }

    Scaffold(
        modifier = Modifier.padding(bottom),
        topBar = {
            AppBar(
                title = uiText.inbox,
                actions = {
                    AppBarActions(
                        listOfNotNull(
                            app.marumaru.ui.components.AppBar.Action(uiText.messages, Ix.Messages, onClick = { vm.push(Route.Messages) }).takeIf { Has.messages },
                            app.marumaru.ui.components.AppBar.Action(uiText.filter, Ix.Filter, iconTint = if (filtered) MaterialTheme.colorScheme.mainText else null, onClick = { onFilter(true) }),
                        ),
                    )
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            when {
                vm.accounts.isEmpty() -> EmptyScreen(uiText.signedOutInbox, actions = listOf(EmptyScreenAction(uiText.addAccount, Ix.UserAdd, onAddAccount)))
                else -> {
                    if (!pulled && vm.inboxLoading && vm.notices.isEmpty()) Loading()
                    val showErrors = vm.inboxErrors.isNotEmpty() && vm.notices.isNotEmpty()
                    // Nothing from people or servers you've blocked or muted.
                    val shown = vm.notices.filter { it.kind in vm.inboxKinds && !vm.filter.hidesNotice(it) }
                    val list = androidx.compose.foundation.lazy.rememberLazyListState()
                    val pages = vm.inboxPages
                    val canPage = pages.hasOlder && vm.inboxKinds.isNotEmpty()
                    val active = !filterOpen && !covered && canPage
                    androidx.compose.runtime.DisposableEffect(vm, vm.inboxKinds, vm.filter, vm.feedGeneration) {
                        onDispose { vm.cancelInboxPaging(resetBudget = true) }
                    }
                    // A filtered page can advance the raw cursor without growing the list.
                    if (active && pages.automatic && !vm.savingData && !vm.inboxLoading && !vm.inboxLoadingMore) {
                        LaunchedEffect(list, pages, shown.size, showErrors) {
                            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                                androidx.compose.runtime.snapshotFlow {
                                    val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                                    shown.isEmpty() || last >= shown.size - 5 + (if (showErrors) 1 else 0)
                                }.first { it }
                                vm.loadMoreInbox()
                            }
                        }
                    }
                    RefreshBox(isRefreshing = pulled, onRefresh = { vm.refreshInbox(); pulled = true }, modifier = Modifier.fillMaxSize()) {
                        if (vm.notices.isEmpty() && (!vm.inboxLoading || pulled) && vm.inboxErrors.isNotEmpty()) {
                            NothingHere(vm, "", vm.inboxErrors, vm::refreshInbox)
                        } else if (shown.isEmpty() && !canPage && !vm.inboxLoading && showErrors) {
                            NothingHere(vm, "", vm.inboxErrors, vm::refreshInbox)
                        } else if (shown.isEmpty() && !canPage && !vm.inboxLoading) {
                            EmptyScreen(if (filtered) uiText.nothingMatchesTheInboxFilter else uiText.noNotificationsYet)
                        } else {
                            LazyColumn(Modifier.fillMaxSize(), list) {
                                // Keep errors inside the keyed list. Changing its outer height shifts the
                                // notification being read whenever a foreground check fails or recovers.
                                if (showErrors) item(key = "inbox-sources") {
                                    Text(uiText.couldntLoadSources(vm.inboxErrors.joinToString("; ")),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).secondaryItemAlpha())
                                }
                                items(shown, key = { it.id }) { n -> NoticeRow(vm, n, new = n.at.toEpochMilliseconds() > seenBefore) }
                                if (canPage && pages.failures.isNotEmpty()) item(key = "inbox-retry") {
                                    PageRetryItem(pages.failures.values.joinToString("\n"), vm.inboxLoadingMore) {
                                        vm.loadMoreInbox(manual = true)
                                    }
                                } else if (vm.inboxLoadingMore) item { Loading() }
                                else if (canPage && (!pages.automatic || vm.savingData)) item(key = "inbox-older") {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        app.marumaru.ui.components.TextButton(onClick = { vm.loadMoreInbox(manual = true) }) {
                                            Text(uiText.loadOlder)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (filterOpen) {
        TabbedDialog(onDismissRequest = { onFilter(false) }, tabTitles = listOf(uiText.filter)) {
            Column(Modifier.padding(vertical = TabbedDialogPaddings.Vertical).verticalScroll(rememberScrollState())) {
                NoticeKind.entries.forEach { k ->
                    val on = k in vm.inboxKinds
                    CheckboxItem(k.title, on) { vm.inboxKinds = if (on) vm.inboxKinds - k else vm.inboxKinds + k }
                }
            }
        }
    }
}

@Composable
private fun NoticeRow(vm: FeedViewModel, n: Notice, new: Boolean) {
    // "Kim liked your post" says all of it, so under it is the post, not the same again.
    val about = n.post?.text?.takeIf { it.isNotBlank() && (n.kind == NoticeKind.Reaction || n.kind == NoticeKind.Repost) } ?: n.text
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
                // Some notifications come from the network itself, not from anyone.
                n.who?.let { PersonPicture(it, Modifier.size(40.dp)) } ?: NetworkMark(n.network, 40)
                Box(
                    Modifier.align(Alignment.BottomEnd).size(20.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(n.kind.icon, n.kind.title, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            }
        },
        headlineContent = { Text(n.headline(), maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = if (new) FontWeight.SemiBold else null) },
        supportingContent = if (about.isBlank()) null else ({ Text(about, maxLines = 2, overflow = TextOverflow.Ellipsis) }),
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    if (new) Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.main, CircleShape).semantics { contentDescription = uiText.newLabel })
                    Text(timeLabel(n.at, TimeStyle.Relative), style = MaterialTheme.typography.labelSmall)
                }
                NetworkLogo(n.network, Modifier.size(14.dp))
            }
        },
    )
}
