package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.ui.components.ChoiceChip

import app.marumaru.ui.components.AppField

import app.marumaru.ui.components.RefreshBox
import app.marumaru.ui.components.PickedPortrait
import app.marumaru.ui.components.hideKeyboardOnDrag
import app.marumaru.ui.components.Portrait
import kotlinx.coroutines.IO
import app.marumaru.ui.platform.prepareImage
import app.marumaru.ui.platform.rememberPicker
import app.marumaru.ui.platform.PickKind
import app.marumaru.ui.platform.PickedFile
import app.marumaru.features.AccountTools
import app.marumaru.features.Connection
import app.marumaru.features.Conversation
import app.marumaru.features.Feeds
import app.marumaru.features.Lists
import app.marumaru.features.Message
import app.marumaru.features.Messages
import app.marumaru.features.ProfileRef
import app.marumaru.features.UserList
import app.marumaru.model.Account
import app.marumaru.model.Layout
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.TimeStyle
import app.marumaru.net.Pixelfed
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.send
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import app.marumaru.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import app.marumaru.ui.components.PreferenceGroupHeader
import app.marumaru.ui.components.secondaryItemAlpha
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * A list that fills in as its sources answer ([load] calls its argument with the list so far and returns the errors):
 * the first items show as soon as there are any, a spinner sits below while more may come.
 */
@Composable
private fun <T> Gradual(load: suspend ((List<T>) -> Unit) -> List<String>, content: @Composable (items: List<T>, errors: List<String>, done: Boolean, retry: () -> Unit) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(emptyList<T>()) }
    var errors by remember { mutableStateOf(emptyList<String>()) }
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        done = false
        errors = runCatching { load { items = it } }.getOrElse { listOf(it.friendly) }
        done = true
    }
    content(items, errors, done) { attempt++ }
}

/** Loads something once (and again on Retry), showing progress and errors the same way everywhere. */
@Composable
private fun <T> Loaded(key: Any, pad: androidx.compose.foundation.layout.PaddingValues, load: suspend () -> T, content: @Composable (T, () -> Unit) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(key) { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(key, attempt) { result = runCatching { load() } }
    val r = result
    when {
        r == null -> Box(Modifier.padding(pad)) { Loading() }
        r.isFailure -> Box(Modifier.padding(pad)) { EmptyScreen(r.exceptionOrNull()?.friendly ?: "Couldn't load.", actions = listOf(EmptyScreenAction("Retry", Ix.Refresh) { attempt++ })) }
        else -> content(r.getOrThrow()) { attempt++ }
    }
}

@Composable
private fun PersonAvatar(p: Person?, size: Int = 44) = if (p != null) PersonPicture(p, Modifier.size(size.dp)) else Box(Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh))

// ---------------- messages ----------------

@Composable
fun MessagesScreen(vm: FeedViewModel) {
    Scaffold(topBar = { AppBar(title = "Messages", navigateUp = { vm.pop() }) }) { pad ->
        if (vm.accounts.none { Messages.supported(it.network) }) {
            Box(Modifier.padding(pad)) { EmptyScreen("Sign in to Mastodon, Bluesky, Misskey, Lemmy, Pixelfed or Nostr to send messages.") }
            return@Scaffold
        }
        Gradual<Conversation>({ show -> vm.conversations(show) }) { convs, errors, done, retry ->
            var pulled by remember { mutableStateOf(false) }
            if (convs.isEmpty() && !done && !pulled) { Box(Modifier.padding(pad)) { Loading() }; return@Gradual }
            RefreshBox(isRefreshing = pulled && !done, onRefresh = { pulled = true; retry() }, modifier = Modifier.fillMaxSize().padding(pad)) {
                LazyColumn(Modifier.fillMaxSize()) {
                    if (errors.isNotEmpty()) item { Text("Couldn't load " + errors.joinToString("; "), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha()) }
                    if (convs.isEmpty() && errors.isEmpty()) item { EmptyItem("No conversations yet. Start one from someone's profile.") }
                    items(convs.distinctBy { it.account + it.ref }, key = { it.account + it.ref }) { c ->
                        ListItem(
                            modifier = Modifier.clickable(onClickLabel = "Open conversation") { vm.push(Route.ChatOf(c)) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                Box {
                                    PersonAvatar(c.people.firstOrNull())
                                    NetworkBadge(c.network, Modifier.align(Alignment.BottomEnd))
                                }
                            },
                            headlineContent = { Text(c.people.joinToString { it.name }.ifBlank { "Conversation" }, fontWeight = if (c.unread) FontWeight.Bold else null, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(c.last, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingContent = { Text(timeLabel(c.at, TimeStyle.Relative), style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChatScreen(vm: FeedViewModel, c: Conversation) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    val title = c.people.joinToString { it.name }.ifBlank { "Conversation" }
    Scaffold(topBar = { AppBar(title = title, subtitle = c.people.firstOrNull()?.handle ?: c.network.label, navigateUp = { vm.pop() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            Box(Modifier.weight(1f)) {
                Loaded(c.ref + reload, androidx.compose.foundation.layout.PaddingValues(), { if (c.ref == "new") emptyList() else vm.messages(c) }) { msgs, _ ->
                    val state = rememberLazyListState()
                    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) state.scrollToItem(msgs.lastIndex) }
                    LazyColumn(Modifier.fillMaxSize().hideKeyboardOnDrag(), state, contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (msgs.isEmpty() && c.network != Network.Nostr) item { Text("Say hello. Messages on ${c.network.label} " + if (c.network in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica)) "are private posts that mention only the people in the conversation; their server admins can read them." else "can be read by server admins.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha()) }
                        items(msgs.distinctBy { it.id }, key = { it.id }) { m ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
                                Column(
                                    Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp))
                                        .background(if (m.mine) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest)
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Text(m.text, color = if (m.mine) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface)
                                    Text(timeLabel(m.at, TimeStyle.Absolute), style = MaterialTheme.typography.labelSmall, color = (if (m.mine) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface).copy(alpha = 0.6f))
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
            if (c.network == Network.Nostr) {
                Text(uiText.nostrMessagePrivacy, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppField(text, { text = it }, placeholder = { Text("Message") }, shape = RoundedCornerShape(24.dp), maxLines = 5, modifier = Modifier.weight(1f))
                IconButton(
                    enabled = text.isNotBlank() && !sending,
                    onClick = {
                        sending = true
                        scope.launch {
                            if (vm.sendMessage(c, text.trim())) { text = ""; if (c.ref == "new") vm.pop() else reload++ }
                            sending = false
                        }
                    },
                ) { Icon(Ix.Send, "Send") }
            }
        }
    }
}

// ---------------- bookmarks ----------------

@Composable
fun BookmarksScreen(vm: FeedViewModel) {
    Scaffold(topBar = { AppBar(title = "Bookmarks", navigateUp = { vm.pop() }) }) { pad ->
        Gradual<Post>({ show -> vm.bookmarks(show) }) { posts, errors, done, retry ->
            when {
                posts.isEmpty() && !done -> Box(Modifier.padding(pad)) { Loading() }
                posts.isEmpty() -> Box(Modifier.padding(pad)) { EmptyScreen(if (errors.isEmpty()) "Nothing bookmarked yet. Bookmark posts from their ⋯ menu." else "Couldn't load " + errors.joinToString("; "), actions = if (errors.isEmpty()) null else listOf(EmptyScreenAction("Retry", Ix.Refresh, retry))) }
                else -> PostFeed(vm, posts, vm.view.display.copy(layout = Layout.Adaptive), vm.filter.cw, contentPadding = pad, loadingMore = !done)
            }
        }
    }
}

// ---------------- lists ----------------

@Composable
fun ListsScreen(vm: FeedViewModel, key: String) {
    val a = vm.account(key) ?: return
    val scope = rememberCoroutineScope()
    var newTitle by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf<UserList?>(null) }
    deleting?.let { l -> ConfirmDialog("Delete \"${l.title}\"?", "The list goes from ${a.handle}'s account too. The people on it stay as they are.", "Delete", { deleting = null }) { scope.launch { if (vm.deleteList(a, l)) version++ } } }
    Scaffold(topBar = { AppBar(title = "Lists", subtitle = a.handle, navigateUp = { vm.pop() }) }) { pad ->
        Loaded(key to version, pad, { vm.lists(a) }) { lists, _ ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
                item {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppField(newTitle, { newTitle = it }, singleLine = true, placeholder = { Text("New list name") }, modifier = Modifier.weight(1f))
                        TextButton(enabled = newTitle.isNotBlank(), onClick = { scope.launch { if (vm.createList(a, newTitle.trim())) { newTitle = ""; version++ } } }) { Text("Create") }
                    }
                    Text("Add people to a list from the ⋯ menu on their profile. Pin a list as a Home tab in Settings › Home feeds.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha())
                }
                items(lists.distinctBy { it.id }, key = { it.id }) { l ->
                    Column {
                        ListItem(
                            modifier = Modifier.clickable(onClickLabel = if (open == l.id) "Hide members" else "Show members") { open = if (open == l.id) null else l.id },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = { Icon(Ix.People, null) },
                            headlineContent = { Text(l.title) },
                            trailingContent = { IconButton(onClick = { deleting = l }) { Icon(Ix.Trash, "Delete ${l.title}") } },
                        )
                        if (open == l.id) ListMembers(vm, a, l)
                    }
                }
            }
        }
    }
}

@Composable
private fun ListMembers(vm: FeedViewModel, a: Account, l: UserList) {
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    Loaded(l.id to version, androidx.compose.foundation.layout.PaddingValues(), { vm.listMembers(a, l) }) { members, _ ->
        Column(Modifier.padding(start = 40.dp)) {
            if (members.isEmpty()) Text("No one yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha())
            members.forEach { (p, ref) ->
                ListItem(
                    modifier = Modifier.clickable { vm.openProfile(p) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { PersonAvatar(p, 36) },
                    headlineContent = { Text(p.name, maxLines = 1) },
                    supportingContent = { Text(p.handle, maxLines = 1) },
                    trailingContent = { IconButton(onClick = { scope.launch { if (vm.removeFromList(a, l, ref)) version++ } }) { Icon(Ix.UserMinus, "Remove ${p.name}") } },
                )
            }
        }
    }
}

// ---------------- follow requests ----------------

@Composable
fun FollowRequestsScreen(vm: FeedViewModel, key: String) {
    val a = vm.account(key) ?: return
    val scope = rememberCoroutineScope()
    var answered by remember { mutableStateOf(setOf<String>()) }
    Scaffold(topBar = { AppBar(title = "Follow requests", subtitle = a.handle, navigateUp = { vm.pop() }) }) { pad ->
        Loaded(key, pad, { vm.followRequests(a) }) { people, _ ->
            val waiting = people.filterNot { it.id in answered }
            if (waiting.isEmpty()) Box(Modifier.padding(pad)) { EmptyScreen("No one's waiting.") }
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
                items(waiting.distinctBy { it.id }, key = { it.id }) { p ->
                    ListItem(
                        modifier = Modifier.clickable { vm.openProfile(p) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { PersonAvatar(p) },
                        headlineContent = { Text(p.name, maxLines = 1) },
                        supportingContent = { Text(p.handle, maxLines = 1) },
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(onClick = { scope.launch { if (vm.answerRequest(a, p, false)) answered = answered + p.id } }) { Text("Decline") }
                                Button(onClick = { scope.launch { if (vm.answerRequest(a, p, true)) answered = answered + p.id } }) { Text("Accept") }
                            }
                        },
                    )
                }
            }
        }
    }
}

// ---------------- edit profile ----------------

@Composable
fun EditProfileScreen(vm: FeedViewModel, key: String) {
    val a = vm.account(key) ?: return
    val scope = rememberCoroutineScope()
    var changed by remember { mutableStateOf(false) }
    val leave = rememberLeave(changed) { vm.pop() }
    Scaffold(topBar = { AppBar(title = "Edit profile", subtitle = a.handle, navigateUp = leave) }) { pad ->
        Loaded(key, pad, { vm.person(vm.ownProfile(a)) }) { person, _ ->
            var name by remember { mutableStateOf(person.name) }
            var bio by remember { mutableStateOf(person.bio) }
            var avatar by remember { mutableStateOf<PickedFile?>(null) }
            var banner by remember { mutableStateOf<PickedFile?>(null) }
            var pictureUrl by remember { mutableStateOf(person.avatar.orEmpty()) }
            var bannerUrl by remember { mutableStateOf("") }
            var saving by remember { mutableStateOf(false) }
            val pickAvatar = rememberPicker(PickKind.Image) { avatar = it.first() }
            val pickBanner = rememberPicker(PickKind.Image) { banner = it.first() }
            val upload = AccountTools.canUploadImages(a.network)
            changed = name != person.name || bio != person.bio || avatar != null || banner != null || pictureUrl != person.avatar.orEmpty() || bannerUrl.isNotEmpty()
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
                // Banner with the picture overlapping it, like the profile itself; tap either to change it.
                Box {
                    Box(
                        Modifier.fillMaxWidth().height(140.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .then(if (upload && AccountTools.hasBanner(a.network)) Modifier.clickable(onClickLabel = "Change banner") { pickBanner() } else Modifier),
                    ) {
                        AsyncImage(banner?.ref ?: bannerUrl.ifBlank { null }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        if (upload && AccountTools.hasBanner(a.network)) Edit(Modifier.align(Alignment.Center))
                    }
                    Box(
                        Modifier.padding(start = 16.dp, top = 96.dp).size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(3.dp).clip(CircleShape)
                            .then(if (upload) Modifier.clickable(onClickLabel = "Change profile picture") { pickAvatar() } else Modifier),
                    ) {
                        avatar?.let { PickedPortrait(it.ref, Modifier.fillMaxSize().clip(CircleShape)) } ?: Portrait(person, Modifier.fillMaxSize().clip(CircleShape))
                        if (upload) Edit(Modifier.align(Alignment.Center))
                    }
                }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    AppField(bio, { bio = it }, label = { Text("Bio") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                    if (!upload) {
                        Text("Nostr pictures are links to images hosted elsewhere.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                        AppField(pictureUrl, { pictureUrl = it }, label = { Text("Picture URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        AppField(bannerUrl, { bannerUrl = it }, label = { Text("Banner URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    Button(
                        enabled = !saving,
                        onClick = {
                            saving = true
                            scope.launch {
                                val images = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    runCatching { avatar?.let { prepareImage(it) } to banner?.let { prepareImage(it) } }.getOrNull()
                                }
                                val ok = when {
                                    images == null -> { vm.message = "Couldn't read that image."; false }
                                    !upload -> vm.setNostrImages(a, pictureUrl.trim(), bannerUrl.trim())
                                    else -> vm.updateImages(a, images.first, images.second)
                                } && vm.updateProfile(a, name, bio)
                                saving = false
                                if (ok) vm.pop()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (saving) "Saving…" else "Save") }
                }
            }
        }
    }
}

@Composable
private fun Edit(modifier: Modifier) = Box(modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
    Icon(Ix.Edit, null, Modifier.size(18.dp), tint = Color.White)
}

// ---------------- followers, following, mutuals ----------------

@Composable
fun ConnectionsScreen(vm: FeedViewModel, ref: ProfileRef, name: String, initial: Connection) {
    var kind by remember { mutableStateOf(initial) }
    Scaffold(topBar = { AppBar(title = name, subtitle = kind.label, navigateUp = { vm.pop() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Connection.entries.forEach { k -> ChoiceChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) }) }
            }
            androidx.compose.runtime.key(kind) { PeopleList(vm, ref, kind) }
        }
    }
}

@Composable
private fun PeopleList(vm: FeedViewModel, ref: ProfileRef, kind: Connection) {
    var people by remember { mutableStateOf<List<Person>>(emptyList()) }
    var next by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun load(cursor: String?) {
        loading = true
        scope.launch {
            // Mutuals show as they're found, while both lists are still being paged through.
            runCatching { if (kind == Connection.Mutuals) vm.mutuals(ref) { people = it } to null else vm.connections(ref, kind, cursor) }
                .onSuccess { (list, n) -> people = (people + list).distinctBy { it.handle }; next = n?.takeIf { it != cursor } }
                .onFailure { error = it.friendly; next = null }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load(null) }
    val state = rememberLazyListState()
    LaunchedEffect(state, people.size, loading) {
        androidx.compose.runtime.snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 8 }
            .collect { if (it && !loading && next != null) load(next) }
    }
    when {
        people.isEmpty() && loading -> Column {
            Loading()
        }
        people.isEmpty() -> EmptyScreen(error ?: when (kind) { Connection.Mutuals -> "0 mutuals"; else -> "No one here yet." })
        else -> LazyColumn(Modifier.fillMaxSize(), state) {
            if (kind == Connection.Mutuals) item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("${people.size} ${if (people.size == 1) "mutual" else "mutuals"}", style = MaterialTheme.typography.titleSmall)
                    Text("People they follow who follow them back.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                }
            }
            items(people.distinctBy { it.network.name + it.handle }, key = { it.network.name + it.handle }) { p ->
                ListItem(
                    modifier = Modifier.clickable { vm.openProfile(p) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { PersonAvatar(p) },
                    headlineContent = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(p.handle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            if (loading) item { Loading() }
        }
    }
}
