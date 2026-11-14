package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.IO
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction
import app.marumaru.mihon.PreferenceGroupHeader
import app.marumaru.mihon.secondaryItemAlpha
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
        r.isFailure -> Box(Modifier.padding(pad)) { EmptyScreen(r.exceptionOrNull()?.friendly ?: stringResource(Res.string.couldn_t_load_2), actions = listOf(EmptyScreenAction(stringResource(Res.string.retry), Ix.Refresh.vec()) { attempt++ })) }
        else -> content(r.getOrThrow()) { attempt++ }
    }
}

@Composable
private fun PersonAvatar(p: Person?, size: Int = 44) = PersonPicture(p?.avatar, p?.name ?: "?", p?.handle ?: "", Modifier.size(size.dp))

// ---------------- messages ----------------

@Composable
fun MessagesScreen(vm: FeedViewModel, bottom: androidx.compose.foundation.layout.PaddingValues? = null) {
    var newChat by remember { mutableStateOf(false) }
    // A tab (with the bottom bar's padding) or an opened screen (with a way back).
    Scaffold(modifier = if (bottom != null) Modifier.padding(bottom) else Modifier, topBar = {
        AppBar(title = stringResource(Res.string.messages), navigateUp = if (bottom == null) ({ vm.pop() }) else null, actions = {
            if (vm.addressAccounts.isNotEmpty()) TextButton({ newChat = true }) { Text(stringResource(Res.string.new_chat)) }
        })
    }) { pad ->
        if (newChat) NewChatDialog(vm) { newChat = false }
        if (vm.accounts.none { Messages.supported(it.network) }) {
            Box(Modifier.padding(pad)) { EmptyScreen(stringResource(Res.string.sign_in_to_mastodon_bluesky_misskey_lemm)) }
            return@Scaffold
        }
        var attempt by remember { mutableIntStateOf(0) }
        var convs by remember { mutableStateOf(emptyList<Conversation>()) }
        var errors by remember { mutableStateOf(emptyList<String>()) }
        var done by remember { mutableStateOf(false) }
        val next = remember { mutableStateMapOf<String, String?>() }
        val covered by androidx.compose.runtime.rememberUpdatedState(LocalCovered.current)
        LaunchedEffect(attempt) {
            done = false
            errors = runCatching { vm.conversations({ convs = it }, next) }.getOrElse { listOf(it.friendly) }
            done = true
            // While the inbox is open, new conversations and messages come in on their own (quietly; errors aren't repeated).
            val every = vm.accounts.mapNotNull { it.network.client.messages?.liveEveryMs }.minOrNull() ?: return@LaunchedEffect
            while (true) {
                kotlinx.coroutines.delay(every)
                // Not while another screen covers the inbox: nothing here can be seen.
                if (covered) continue
                runCatching { vm.conversations({ fresh -> convs = (fresh + convs).distinctBy { it.account + it.ref } }, mutableMapOf()) }
            }
        }
        if (convs.isEmpty() && !done) { Box(Modifier.padding(pad)) { Loading() }; return@Scaffold }
        PullToRefreshBox(isRefreshing = false, onRefresh = { attempt++ }, modifier = Modifier.fillMaxSize().padding(pad)) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (convs.isNotEmpty()) item { LaunchedEffect(errors) { vm.reportOnce(errors) } }
                if (convs.isEmpty() && errors.isEmpty()) item { EmptyItem(stringResource(Res.string.no_conversations)) }
                // Nothing came back and something failed: say what, with a way to try again.
                if (convs.isEmpty() && errors.isNotEmpty()) item { EmptyItem(errors.joinToString("\n"), stringResource(Res.string.retry)) { attempt++ } }
                items(convs, key = { it.account + it.ref }) { c ->
                    ListItem(
                        modifier = Modifier.clickable(onClickLabel = stringResource(Res.string.open_conversation)) { vm.push(Route.ChatOf(c)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = {
                            Box {
                                PersonAvatar(c.people.firstOrNull())
                                NetworkBadge(c.network, Modifier.align(Alignment.BottomEnd))
                            }
                        },
                        headlineContent = { Text(c.people.joinToString { it.name }.ifBlank { stringResource(Res.string.conversation) }, fontWeight = if (c.unread) FontWeight.Bold else null, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(if (c.request) stringResource(Res.string.message_request) else c.last, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (c.privacy == Privacy.Encrypted) Icon(Ix.Lock.vec(), stringResource(c.privacy.res), Modifier.size(12.dp).padding(end = 2.dp).secondaryItemAlpha())
                                Text(timeLabel(c.at, TimeStyle.Relative), style = MaterialTheme.typography.labelSmall)
                            }
                        },
                    )
                }
                // Reaching the end asks every account with more for its next page.
                if (done && next.values.any { it != null }) item(key = "more") {
                    LaunchedEffect(next.toMap()) { convs = vm.moreConversations(convs, next) }
                    Box(Modifier.fillMaxWidth().height(56.dp))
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
    var msgs by remember(c.ref) { mutableStateOf<List<Message>?>(null) }
    var accepted by remember(c.ref) { mutableStateOf(!c.request) }
    var older by remember(c.ref) { mutableStateOf<String?>(null) }
    var error by remember(c.ref) { mutableStateOf<String?>(null) }
    // While the chat is open, new messages come in on their own.
    val covered by androidx.compose.runtime.rememberUpdatedState(LocalCovered.current)
    LaunchedEffect(c.ref) {
        val every = c.network.client.messages?.liveEveryMs ?: return@LaunchedEffect
        while (c.ref != "new") {
            kotlinx.coroutines.delay(every)
            // Not while another screen covers the chat: it catches up when it's on top again.
            if (covered) continue
            runCatching { vm.messages(c) }.onSuccess { page ->
                val known = msgs.orEmpty().mapTo(HashSet()) { it.id }
                if (page.items.any { it.id !in known }) msgs = (msgs.orEmpty() + page.items).distinctBy { it.id }.sortedBy { it.at }
            }
        }
    }
    LaunchedEffect(c.ref, reload) {
        if (c.ref == "new") { msgs = emptyList(); return@LaunchedEffect }
        error = null
        if (msgs == null) vm.cachedMessages(c).takeIf { it.isNotEmpty() }?.let { msgs = it }
        runCatching { vm.messages(c) }
            // The newest page replaces what it covers; anything shown from further back stays.
            .onSuccess { page ->
                val from = page.items.firstOrNull()?.at
                msgs = ((if (from == null) emptyList() else msgs.orEmpty().filter { it.at < from }) + page.items).distinctBy { it.id }
                if (reload == 0) older = page.next
            }
            .onFailure { if (msgs == null) error = it.friendly }
    }
    val title = c.people.joinToString { it.name }.ifBlank { stringResource(Res.string.conversation) }
    val other = c.people.singleOrNull()
    Scaffold(topBar = {
        AppBar(
            title = title, subtitle = c.people.firstOrNull()?.handle ?: c.network.label, navigateUp = { vm.pop() },
            actions = {
                // A chat with one person can block them (here, and on accounts that can); a group can be left.
                if (other != null && !c.group && c.ref != "new") TextButton({ vm.block(Target(other.network, other.host, other.id, other.handle, other.name), mute = false); vm.pop() }) { Text(stringResource(Res.string.block)) }
                if (c.group && c.network.client.messages?.canLeave == true) TextButton({ scope.launch { if (vm.leaveConversation(c)) vm.pop() } }) { Text(stringResource(Res.string.leave)) }
            },
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            Box(Modifier.weight(1f)) {
                // In rooms, messages from people blocked here or on an account stay hidden.
                val shown = msgs?.filterNot { m -> m.from != null && !m.mine && vm.filter.hidesAuthor(c.network, m.from!!, "", m.from!!) }
                when {
                    shown != null -> {
                        // Newest at the bottom: the list is laid out from the end, so older pages join at the top without moving anything.
                        LazyColumn(Modifier.fillMaxSize(), reverseLayout = true, contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(shown.asReversed(), key = { it.id }) { m ->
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
                            val cursor = older
                            if (cursor != null) item(key = "older") {
                                LaunchedEffect(cursor) {
                                    runCatching { vm.messages(c, cursor) }
                                        .onSuccess { page -> msgs = (page.items + msgs.orEmpty()).distinctBy { it.id }; older = page.next }
                                        .onFailure { older = null }
                                }
                                Box(Modifier.fillMaxWidth().height(48.dp))
                            } else item(key = "privacy") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    if (c.privacy == Privacy.Encrypted) Icon(Ix.Lock.vec(), null, Modifier.size(12.dp).secondaryItemAlpha())
                                    Text(stringResource(c.privacy.res), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 4.dp).secondaryItemAlpha())
                                }
                            }
                        }
                    }
                    error != null -> EmptyScreen(error!!, actions = listOf(EmptyScreenAction(stringResource(Res.string.retry), Ix.Refresh.vec()) { reload++ }))
                    else -> Loading()
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
            // A request is answered before anything can be sent.
            if (accepted == false) Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ scope.launch { if (vm.answerRequest(c, false)) vm.pop() } }, Modifier.weight(1f)) { Text(stringResource(Res.string.decline)) }
                Button({ scope.launch { if (vm.answerRequest(c, true)) { accepted = true; reload++ } } }, Modifier.weight(1f)) { Text(stringResource(Res.string.accept)) }
            } else Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, placeholder = { Text(stringResource(Res.string.message)) }, shape = RoundedCornerShape(24.dp), maxLines = 5, modifier = Modifier.weight(1f))
                IconButton(
                    enabled = text.isNotBlank() && !sending,
                    onClick = {
                        sending = true
                        scope.launch {
                            if (vm.sendMessage(c, text.trim())) { text = ""; if (c.ref == "new") vm.pop() else reload++ }
                            sending = false
                        }
                    },
                ) { Icon(Ix.Send.vec(), stringResource(Res.string.send)) }
            }
        }
    }
}

// ---------------- bookmarks ----------------

@Composable
fun BookmarksScreen(vm: FeedViewModel) {
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.bookmarks), navigateUp = { vm.pop() }) }) { pad ->
        Gradual<Post>({ show -> vm.bookmarks(show) }) { posts, errors, done, _ ->
            when {
                posts.isEmpty() && !done -> Box(Modifier.padding(pad)) { Loading() }
                posts.isEmpty() -> Box(Modifier.padding(pad)) { EmptyScreen(if (errors.isEmpty()) stringResource(Res.string.nothing_bookmarked_yet_bookmark_posts_fr) else stringResource(Res.string.couldn_t_load_3) + errors.joinToString("; ")) }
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
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.lists), subtitle = a.handle, navigateUp = { vm.pop() }) }) { pad ->
        Loaded(key to version, pad, { vm.lists(a) }) { lists, _ ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
                item {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newTitle, { newTitle = it }, singleLine = true, placeholder = { Text(stringResource(Res.string.new_list_name)) }, modifier = Modifier.weight(1f))
                        TextButton(enabled = newTitle.isNotBlank(), onClick = { scope.launch { if (vm.createList(a, newTitle.trim())) { newTitle = ""; version++ } } }) { Text(stringResource(Res.string.create)) }
                    }
                    Text(stringResource(Res.string.add_people_to_a_list_from_the_menu_on_th), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha())
                }
                items(lists.distinctBy { it.id }, key = { it.id }) { l ->
                    Column {
                        ListItem(
                            modifier = Modifier.clickable(onClickLabel = if (open == l.id) stringResource(Res.string.hide_members) else stringResource(Res.string.show_members)) { open = if (open == l.id) null else l.id },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = { Icon(Ix.People.vec(), null) },
                            headlineContent = { Text(l.title) },
                            trailingContent = { IconButton(onClick = { scope.launch { if (vm.deleteList(a, l)) version++ } }) { Icon(Ix.Trash.vec(), stringResource(Res.string.delete_2, (l.title).toString())) } },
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
            if (members.isEmpty()) Text(stringResource(Res.string.no_one_yet), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha())
            members.forEach { (p, ref) ->
                ListItem(
                    modifier = Modifier.clickable { vm.openProfile(p) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { PersonAvatar(p, 36) },
                    headlineContent = { Text(p.name, maxLines = 1) },
                    supportingContent = { Text(p.handle, maxLines = 1) },
                    trailingContent = { IconButton(onClick = { scope.launch { if (vm.removeFromList(a, l, ref)) version++ } }) { Icon(Ix.UserMinus.vec(), stringResource(Res.string.remove_2, (p.name).toString())) } },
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
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.follow_requests), subtitle = a.handle, navigateUp = { vm.pop() }) }) { pad ->
        Loaded(key, pad, { vm.followRequests(a) }) { people, _ ->
            val waiting = people.filterNot { it.id in answered }
            if (waiting.isEmpty()) Box(Modifier.padding(pad)) { EmptyScreen(stringResource(Res.string.no_one_s_waiting)) }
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
                                OutlinedButton(onClick = { scope.launch { if (vm.answerRequest(a, p, false)) answered = answered + p.id } }) { Text(stringResource(Res.string.decline)) }
                                Button(onClick = { scope.launch { if (vm.answerRequest(a, p, true)) answered = answered + p.id } }) { Text(stringResource(Res.string.accept)) }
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
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.edit_profile), subtitle = a.handle, navigateUp = { vm.pop() }) }) { pad ->
        Loaded(key, pad, { vm.person(vm.ownProfile(a)) }) { person, _ ->
            var name by remember { mutableStateOf(person.name) }
            var bio by remember { mutableStateOf(person.bio) }
            var avatar by remember { mutableStateOf<PickedFile?>(null) }
            var banner by remember { mutableStateOf<PickedFile?>(null) }
            var pictureUrl by remember { mutableStateOf(person.avatar.orEmpty()) }
            var bannerUrl by remember { mutableStateOf("") }
            var saving by remember { mutableStateOf(false) }
            val pickAvatar = rememberPicker(PickKind.Images, 1) { avatar = it.firstOrNull() ?: avatar }
            val pickBanner = rememberPicker(PickKind.Images, 1) { banner = it.firstOrNull() ?: banner }
            val upload = AccountTools.canUploadImages(a.network)
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
                // Banner with the picture overlapping it, like the profile itself; tap either to change it.
                Box {
                    Box(
                        Modifier.fillMaxWidth().height(140.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .then(if (upload && AccountTools.hasBanner(a.network)) Modifier.clickable(onClickLabel = stringResource(Res.string.change_banner)) { pickBanner() } else Modifier),
                    ) {
                        AsyncImage(banner?.preview ?: bannerUrl.ifBlank { null }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        if (upload && AccountTools.hasBanner(a.network)) Edit(Modifier.align(Alignment.Center))
                    }
                    Box(
                        Modifier.padding(start = 16.dp, top = 96.dp).size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(3.dp).clip(CircleShape)
                            .then(if (upload) Modifier.clickable(onClickLabel = stringResource(Res.string.change_profile_picture)) { pickAvatar() } else Modifier),
                    ) {
                        PersonPicture(avatar?.preview ?: person.avatar, person.name, person.handle, Modifier.fillMaxSize())
                        if (upload) Edit(Modifier.align(Alignment.Center))
                    }
                }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(Res.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(bio, { bio = it }, label = { Text(stringResource(Res.string.bio)) }, minLines = 4, modifier = Modifier.fillMaxWidth())
                    if (!upload) {
                        Text(stringResource(Res.string.nostr_pictures_are_links_to_images_hoste), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                        OutlinedTextField(pictureUrl, { pictureUrl = it }, label = { Text(stringResource(Res.string.picture_url)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(bannerUrl, { bannerUrl = it }, label = { Text(stringResource(Res.string.banner_url)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    Button(
                        enabled = !saving,
                        onClick = {
                            saving = true
                            scope.launch {
                                val images = runCatching { avatar?.let { prepareImage(it) } to banner?.let { prepareImage(it) } }.getOrNull()
                                val ok = when {
                                    images == null -> { vm.say(Res.string.couldn_t_read_that_image); false }
                                    !upload -> vm.setNostrImages(a, pictureUrl.trim(), bannerUrl.trim())
                                    else -> vm.updateImages(a, images.first, images.second)
                                } && vm.updateProfile(a, name, bio)
                                saving = false
                                if (ok) vm.pop()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (saving) stringResource(Res.string.saving) else stringResource(Res.string.save)) }
                }
            }
        }
    }
}

@Composable
private fun Edit(modifier: Modifier) = Box(modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
    Icon(Ix.Edit.vec(), null, Modifier.size(18.dp), tint = Color.White)
}

// ---------------- followers, following, mutuals ----------------

@Composable
fun ConnectionsScreen(vm: FeedViewModel, ref: ProfileRef, name: String, initial: Connection) {
    var kind by remember { mutableStateOf(initial) }
    Scaffold(topBar = { AppBar(title = name, subtitle = kind.text(), navigateUp = { vm.pop() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Connection.entries.forEach { k -> androidx.compose.material3.FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.text()) }) }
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
        people.isEmpty() -> EmptyScreen(error ?: when (kind) { Connection.Mutuals -> "0 mutuals"; else -> stringResource(Res.string.no_one_here_yet) })
        else -> LazyColumn(Modifier.fillMaxSize(), state) {
            if (kind == Connection.Mutuals) item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("${people.size} ${if (people.size == 1) "mutual" else "mutuals"}", style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(Res.string.people_they_follow_who_follow_them_back), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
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
        }
    }
}

/** New chat by address (Matrix IDs): one ID opens the direct chat; several, or a name, make a room. */
@Composable
private fun NewChatDialog(vm: FeedViewModel, onDismiss: () -> Unit) {
    val accounts = vm.addressAccounts
    var account by remember { mutableStateOf(accounts.first()) }
    var people by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.new_chat)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (accounts.size > 1) accounts.forEach { a ->
                    Row(Modifier.fillMaxWidth().clickable { account = a }, verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(account.key == a.key, { account = a })
                        Text(a.handle)
                    }
                }
                OutlinedTextField(people, { people = it }, label = { Text(stringResource(Res.string.matrix_ids)) }, placeholder = { Text(stringResource(Res.string.name_matrix_org)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(Res.string.room_name)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton({ vm.startChat(account, people.split(',', ' ', '\n').filter { it.isNotBlank() }, name); onDismiss() }, enabled = people.isNotBlank()) { Text(stringResource(Res.string.start)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
