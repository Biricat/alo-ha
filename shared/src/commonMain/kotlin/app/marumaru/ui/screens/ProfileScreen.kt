package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction
import app.marumaru.mihon.secondaryItemAlpha
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(vm: FeedViewModel, ref: ProfileRef, known: Person? = null) {
    var title by remember { mutableStateOf(known) }
    Scaffold(
        topBar = { AppBar(title = title?.name?.replace(emojiShortcode, "")?.trim()?.ifBlank { null } ?: stringResource(Res.string.profile), subtitle = title?.handle ?: networkName(ref.network, ref.host), navigateUp = { vm.pop() }) },
    ) { pad -> ProfileContent(vm, ref, pad, known) { title = it } }
}

/** A profile header and that person's posts. Used for other people and for each of your own accounts. */
@Composable
fun ProfileContent(vm: FeedViewModel, ref: ProfileRef, pad: PaddingValues = PaddingValues(), known: Person? = null, onLoaded: (Person) -> Unit = {}) {
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Result<Profile>?>(null) }
    LaunchedEffect(ref, attempt) { result = runCatching { vm.profile(ref) }.onSuccess { onLoaded(it.person) } }
    // Pictures are checked once the posts are on screen (their media covered until then).
    LaunchedEffect(result) {
        val p = result?.getOrNull() ?: return@LaunchedEffect
        if (p.posts.any { it.picturesPending }) result = Result.success(p.copy(posts = vm.picturesChecked(p.posts)))
    }
    val r = result
    when {
        // Who they are shows at once when it's known; their posts load underneath.
        r == null && known != null -> PostFeed(vm, emptyList(), vm.view.display, vm.filter.cw, contentPadding = pad, loadingMore = true, header = { ProfileHeader(vm, known) })
        r == null -> Box(Modifier.padding(pad)) { Loading() }
        r.isFailure -> Box(Modifier.padding(pad)) {
            EmptyScreen(r.exceptionOrNull()?.friendly ?: stringResource(Res.string.couldn_t_load_this_profile), actions = listOf(EmptyScreenAction(stringResource(Res.string.retry), Ix.Refresh.vec()) { attempt++ }))
        }
        else -> {
            val profile = r.getOrThrow()
            // Profiles take their network's own shape: a Pixelfed profile is a photo grid.
            // A Loops profile is its videos in the Shorts swiper, under who it is (so Follow stays at hand).
            val shorts = ref.network == Network.Loops
            val display = vm.view.display.copy(layout = when (ref.network) { Network.Pixelfed -> Layout.Grid; Network.Loops -> Layout.Shorts; else -> Layout.Adaptive })
            // Older posts load as you near the end, page after page.
            var loadingMore by remember(ref) { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            androidx.compose.foundation.layout.Column(if (shorts) Modifier.padding(pad) else Modifier) {
            if (shorts) ProfileHeader(vm, profile.person)
            PostFeed(
                vm, rememberSteady(rememberFiltered(profile.posts, vm.filter.copy(networks = Network.entries.toSet(), reposts = true, replies = true, mediaOnly = false, sort = Sort.Latest))),
                display, vm.filter.cw, Modifier.weight(1f), contentPadding = if (shorts) PaddingValues() else pad, header = { ProfileHeader(vm, profile.person) },
                loadingMore = loadingMore,
                onLoadMore = {
                    if (!loadingMore && profile.next != null) {
                        loadingMore = true
                        scope.launch {
                            val page = runCatching { vm.profileMore(ref, profile) }
                            // Merge into what's on screen now: pictures checked while the page loaded must stay checked.
                            val now = result?.getOrNull() ?: profile
                            result = Result.success(page.fold({ pg ->
                                val known = now.posts.mapTo(HashSet()) { it.id }
                                now.copy(posts = now.posts + pg.posts.filter { it.id !in known }, next = pg.next?.takeIf { it != profile.next })
                            }, { now.copy(next = null) }))
                            loadingMore = false
                        }
                    }
                },
            )
            }
        }
    }
}

@Composable
private fun ProfileHeader(vm: FeedViewModel, initial: Person) {
    var person by remember(initial) { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Anyone can be followed: through your account there, or on this device when you have none.
    val canFollow = vm.canFollow(person)

    val bioPost = remember(person) { person.asPost() }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(72.dp).clip(CircleShape)) {
                LetterAvatar(person.name, person.handle, Modifier.fillMaxSize())
                if (person.avatar != null) AsyncImage(model = person.avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f)) {
                RichName(person.name, bioPost, style = MaterialTheme.typography.titleLarge)
                Text(person.handle, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.secondaryItemAlpha())
                HomeSoftware.of(person.network, person.handle, person.host).let { n -> Text(networkName(n, if (n == person.network) person.host else person.handle.substringAfterLast('@')), style = MaterialTheme.typography.labelMedium, color = n.tint) }
            }
        }
        // Mutuals are yours to check: shown only on your own profiles.
        val mine = vm.accounts.any { a -> a.network == person.network && (person.id == a.extra || person.id == a.token || person.handle.removePrefix("@").equals(a.handle.removePrefix("@"), true)) }
        val stats = listOfNotNull(
            person.posts?.let { stringResource(Res.string.posts, (compact(it)).toString()) },
            person.followers?.let { stringResource(Res.string.followers, (compact(it)).toString()) },
            person.following?.let { stringResource(Res.string.following_2, (compact(it)).toString()) },
        )
        if (Connections.supported(person.network)) {
            // Followers, following and mutuals open their lists.
            val ref = ProfileRef(person.network, person.host, person.id, person.via)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                person.posts?.let { Text(stringResource(Res.string.posts, (compact(it)).toString()), style = MaterialTheme.typography.bodyMedium) }
                listOf(Connection.Followers to person.followers, Connection.Following to person.following).plus(if (mine) listOf(Connection.Mutuals to null) else emptyList()).forEach { (kind, n) ->
                    Text(
                        (n?.let { "${compact(it)} " } ?: "") + kind.text().lowercase(),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClickLabel = stringResource(Res.string.show_2, (kind.text().lowercase()).toString())) { vm.push(Route.ConnectionsOf(ref, person.name, kind)) },
                    )
                }
            }
        } else if (stats.isNotEmpty()) Text(stats.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium)
        if (person.bio.isNotBlank()) PostBody(bioPost, maxLines = 8, style = MaterialTheme.typography.bodyMedium)
        val key = listOf(personKey(person.network, person.handle, person.host), personKey(person.network, person.handle)).firstOrNull { it in vm.filter.hiddenPeople }
        if (key != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.hidden_everywhere_in_marumaru), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.unhide(key) }) { Text(stringResource(Res.string.unhide)) }
            }
        }
        val own = vm.accounts.firstOrNull { a -> a.network == person.network && (person.id == a.extra || person.id == a.token || person.handle.removePrefix("@").equals(a.handle.removePrefix("@"), true)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (own != null) {
                OutlinedButton(onClick = { vm.push(Route.EditProfile(own.key)) }, modifier = Modifier.weight(1f)) { Text(stringResource(Res.string.edit_profile)) }
            } else {
                if (canFollow) {
                    val following = vm.isFollowing(person)
                    val toggle: () -> Unit = {
                        busy = true
                        scope.launch {
                            vm.follow(person, !following)?.let { person = it }
                            busy = false
                        }
                    }
                    if (following) OutlinedButton(onClick = toggle, enabled = !busy, modifier = Modifier.weight(1f)) { Text(stringResource(Res.string.following)) }
                    else Button(onClick = toggle, enabled = !busy, modifier = Modifier.weight(1f)) { Text(stringResource(Res.string.follow)) }
                }
                if (Messages.supported(person.network)) {
                    OutlinedButton(onClick = { vm.messagePerson(person) }, modifier = Modifier.weight(1f)) { Text(stringResource(Res.string.message)) }
                }
                ProfileMenu(vm, person)
            }
        }
    }
}

@Composable
private fun ProfileMenu(vm: FeedViewModel, person: Person) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var lists by remember { mutableStateOf<List<UserList>?>(null) }
    val domain = person.target().domain
    androidx.compose.foundation.layout.Box {
        androidx.compose.material3.IconButton(onClick = { open = true }) { androidx.compose.material3.Icon(Ix.More.vec(), stringResource(Res.string.more_options_for, (person.handle).toString())) }
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            if (Lists.supported(person.network)) {
                androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(Res.string.add_to_list)) }, onClick = { open = false; scope.launch { lists = vm.listsFor(person) } })
            }
            androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(Res.string.add_to_custom_feed)) }, onClick = { open = false; dialog = "custom" })
            androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(Res.string.mute)) }, onClick = { open = false; vm.block(person.target(), mute = true) })
            androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(Res.string.block), color = MaterialTheme.colorScheme.error) }, onClick = { open = false; dialog = "block" })
            if ('.' in domain && person.network != Network.Bluesky && person.network != Network.Nostr) {
                androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(Res.string.block_2, (domain).toString()), color = MaterialTheme.colorScheme.error) }, onClick = { open = false; dialog = "server" })
            }
            androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(Res.string.report), color = MaterialTheme.colorScheme.error) }, onClick = { open = false; dialog = "report" })
        }
    }
    when (dialog) {
        "report" -> ReportDialog(vm, person.target()) { dialog = null }
        "custom" -> AddToCustomFeedDialog(
            vm,
            CustomSource(CustomSource.Kind.Person, when (person.network) { Network.Nostr -> bech32("npub", person.id); else -> person.target().fullHandle }),
        ) { dialog = null }
        "block" -> ConfirmDialog(stringResource(Res.string.block_3, (person.handle).toString()), stringResource(Res.string.you_won_t_see_them_anywhere_in_hiroba_an, (networkName(person.network, person.host)).toString()), stringResource(Res.string.block), { dialog = null }) { vm.block(person.target(), mute = false) }
        "server" -> ConfirmDialog(stringResource(Res.string.block_3, (domain).toString()), stringResource(Res.string.hides_everyone_on_across_your_feeds_and, (domain).toString()), stringResource(Res.string.block_server), { dialog = null }) { vm.blockServer(domain) }
    }
    lists?.let { ls ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { lists = null },
            title = { Text(stringResource(Res.string.add_to_list)) },
            text = {
                Column {
                    if (ls.isEmpty()) Text(stringResource(Res.string.no_lists_yet_make_one_in_you_lists))
                    ls.forEach { l ->
                        Text(l.title, Modifier.fillMaxWidth().clickable { scope.launch { vm.addToList(person, l); lists = null } }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { lists = null }) { Text(stringResource(Res.string.close)) } },
        )
    }
}

// Compiled once, not on every call.
private val emojiShortcode = Regex(""":[A-Za-z0-9_+\-]+(@[A-Za-z0-9.\-]+)?:""")
