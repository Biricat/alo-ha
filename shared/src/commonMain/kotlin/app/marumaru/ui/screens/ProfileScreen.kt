package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import androidx.compose.foundation.layout.offset
import app.marumaru.config.Brand
import app.marumaru.features.Connection
import app.marumaru.features.Connections
import app.marumaru.features.CustomSource
import app.marumaru.features.HomeSoftware
import app.marumaru.features.Lists
import app.marumaru.features.Message
import app.marumaru.features.Messages
import app.marumaru.features.Profile
import app.marumaru.features.ProfileRef
import app.marumaru.features.UserList
import app.marumaru.features.target
import app.marumaru.model.Layout
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Sort
import app.marumaru.model.bech32
import app.marumaru.model.filtered
import app.marumaru.networks.private.networkName
import app.marumaru.model.personKey
import app.marumaru.net.Pixelfed
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.networks.loops.Loops
import app.marumaru.text.compact
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.text.PostBody
import app.marumaru.ui.text.RichName
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.header
import app.marumaru.ui.components.padding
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
import app.marumaru.ui.components.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import app.marumaru.ui.components.secondaryItemAlpha
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(vm: FeedViewModel, ref: ProfileRef, known: Person? = null) {
    var title by remember { mutableStateOf(known) }
    Scaffold(
        topBar = { AppBar(title = title?.name?.replace(Regex(""":[A-Za-z0-9_+\-]+(@[A-Za-z0-9.\-]+)?:"""), "")?.trim()?.ifBlank { null } ?: "Profile", subtitle = title?.handle ?: networkName(ref.network, ref.host), navigateUp = { vm.pop() }) },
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
            EmptyScreen(r.exceptionOrNull()?.friendly ?: "Couldn't load this profile.", actions = listOf(EmptyScreenAction("Retry", Ix.Refresh) { attempt++ }))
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
                vm, rememberSteady(profile.posts.filtered(vm.filter.copy(networks = Network.entries.toSet(), reposts = true, replies = true, mediaOnly = false, sort = Sort.Latest), keepOrder = true)),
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
            PersonPicture(person, Modifier.size(72.dp))
            Column(Modifier.weight(1f)) {
                RichName(person.name, bioPost, style = MaterialTheme.typography.titleLarge)
                Text(person.handle, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.secondaryItemAlpha())
                HomeSoftware.of(person.network, person.handle, person.host).let { n -> Text(networkName(n, if (n == person.network) person.host else person.handle.substringAfterLast('@')), style = MaterialTheme.typography.labelMedium, color = n.tint) }
            }
        }
        // Mutuals are yours to check: shown only on your own profiles.
        val mine = vm.accounts.any { a -> a.network == person.network && (person.id == a.extra || person.id == a.token || person.handle.removePrefix("@").equals(a.handle.removePrefix("@"), true)) }
        val stats = listOfNotNull(
            person.posts?.let { uiText.countPosts(it, compact(it)) },
            person.followers?.let { uiText.countFollowers(it, compact(it)) },
            person.following?.let { uiText.countFollowing(compact(it)) },
        )
        if (Connections.supported(person.network)) {
            // Followers, following and mutuals open their lists.
            val ref = ProfileRef(person.network, person.host, person.id, person.via)
            androidx.compose.foundation.layout.FlowRow(Modifier.offset(x = (-8).dp), verticalArrangement = Arrangement.Center) {
                person.posts?.let { Text(uiText.countPosts(it, compact(it)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) }
                listOf(Connection.Followers to person.followers, Connection.Following to person.following).plus(if (mine) listOf(Connection.Mutuals to null) else emptyList()).forEach { (kind, n) ->
                    Text(
                        when {
                            n == null -> kind.label.lowercase()
                            kind == Connection.Followers -> uiText.countFollowers(n, compact(n))
                            else -> uiText.countFollowing(compact(n))
                        },
                        style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).clickable(onClickLabel = "Show ${kind.label.lowercase()}") { vm.push(Route.ConnectionsOf(ref, person.name, kind)) }
                            .padding(horizontal = 8.dp, vertical = 12.dp), // tall enough for a thumb
                    )
                }
            }
        } else if (stats.isNotEmpty()) Text(stats.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium)
        if (person.bio.isNotBlank()) PostBody(bioPost, maxLines = 8, style = MaterialTheme.typography.bodyMedium)
        val linked = vm.linkedProfiles(person)
        if (linked.isNotEmpty()) {
            Column {
                Text(uiText.linkedProfiles, style = MaterialTheme.typography.titleSmall)
                Text(uiText.publicBioEvidence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                linked.forEach { link ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.push(Route.ProfileOf(link.ref)) }.padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(link.address, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(link.ref.network.label, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
                        androidx.compose.material3.Icon(Ix.ArrowRight, null, Modifier.size(16.dp))
                    }
                }
            }
        }
        val key = listOf(personKey(person.network, person.handle, person.host), personKey(person.network, person.handle)).firstOrNull { it in vm.filter.hiddenPeople }
        if (key != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Hidden everywhere in ${Brand.NAME}.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.unhide(key) }) { Text("Unhide") }
            }
        }
        val own = vm.accounts.firstOrNull { a -> a.network == person.network && (person.id == a.extra || person.id == a.token || person.handle.removePrefix("@").equals(a.handle.removePrefix("@"), true)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (own != null) {
                OutlinedButton(onClick = { vm.push(Route.EditProfile(own.key)) }, modifier = Modifier.weight(1f)) { Text("Edit profile") }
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
                    if (following) OutlinedButton(onClick = toggle, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Following") }
                    else Button(onClick = toggle, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Follow") }
                }
                if (Messages.supported(person.network)) {
                    OutlinedButton(onClick = { vm.messagePerson(person) }, modifier = Modifier.weight(1f)) { Text("Message") }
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
        androidx.compose.material3.IconButton(onClick = { open = true }) { androidx.compose.material3.Icon(Ix.More, "More options for ${person.handle}") }
        app.marumaru.ui.components.Menu(open, { open = false }) {
            if (Lists.supported(person.network)) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("Add to list") }, onClick = { open = false; scope.launch { lists = vm.listsFor(person) } })
            }
            androidx.compose.material3.DropdownMenuItem(text = { Text("Add to custom feed") }, onClick = { open = false; dialog = "custom" })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Mute") }, onClick = { open = false; vm.block(person.target(), mute = true) })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Block", color = MaterialTheme.colorScheme.error) }, onClick = { open = false; dialog = "block" })
            if ('.' in domain && person.network != Network.Bluesky && person.network != Network.Nostr) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("Block $domain", color = MaterialTheme.colorScheme.error) }, onClick = { open = false; dialog = "server" })
            }
            androidx.compose.material3.DropdownMenuItem(text = { Text("Report", color = MaterialTheme.colorScheme.error) }, onClick = { open = false; dialog = "report" })
        }
    }
    when (dialog) {
        "report" -> ReportDialog(vm, person.target()) { dialog = null }
        "custom" -> AddToCustomFeedDialog(
            vm,
            CustomSource(CustomSource.Kind.Person, when (person.network) { Network.Nostr -> bech32("npub", person.id); else -> person.target().fullHandle }),
        ) { dialog = null }
        "block" -> ConfirmDialog("Block ${person.handle}?", "You won't see them anywhere in ${Brand.NAME}" + if (vm.accounts.any { vm.canModerate(it, person.target()) }) ", and they're blocked on your account too." else ".", "Block", { dialog = null }) { vm.block(person.target(), mute = false) }
        "server" -> ConfirmDialog("Block $domain?", "Hides everyone on $domain across your feeds and blocks the server on each of your accounts that supports it.", "Block server", { dialog = null }) { vm.blockServer(domain) }
    }
    lists?.let { ls ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { lists = null },
            title = { Text("Add to list") },
            text = {
                Column {
                    if (ls.isEmpty()) Text("You have no lists yet. Create one from You › ⋯ › Lists.")
                    ls.forEach { l ->
                        Text(l.title, Modifier.fillMaxWidth().clickable { scope.launch { vm.addToList(person, l); lists = null } }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { lists = null }) { Text("Close") } },
        )
    }
}
