package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.IO
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.PreferenceGroupHeader
import kotlinx.coroutines.launch

/** "Start a community" in Discover's Lemmy tab. */
@Composable
fun StartCommunityRow(vm: FeedViewModel) {
    var creating by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable { creating = true },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(Ix.Add.vec(), null) },
        headlineContent = { Text(stringResource(Res.string.start_a_community)) },
        supportingContent = { Text(stringResource(Res.string.on_your_lemmy_server_with_you_as_its_mod)) },
    )
    if (creating) NewCommunityDialog(vm, { creating = false }) { s -> creating = false; vm.push(Route.ShowcaseOf(s)) }
}

@Composable
private fun NewCommunityDialog(vm: FeedViewModel, onDismiss: () -> Unit, onCreated: (Showcase) -> Unit) {
    val lemmy = vm.accounts.filter { it.network == Network.Lemmy }
    var from by remember { mutableStateOf(lemmy.first()) }
    var name by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    var nsfw by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Lemmy names are lowercase letters, digits and underscores.
    val valid = name.isNotBlank() && name.all { it.isLowerCase() || it.isDigit() || it == '_' }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.start_a_community)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (lemmy.size > 1) AccountChoice(lemmy, from) { from = it }
                OutlinedTextField(name, { name = it.lowercase().replace(' ', '_') }, label = { Text(stringResource(Res.string.name)) }, supportingText = { Text("c/${name.ifBlank { "name" }}@${from.host}") }, singleLine = true, isError = name.isNotEmpty() && !valid)
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(Res.string.title)) }, singleLine = true)
                OutlinedTextField(about, { about = it }, label = { Text(stringResource(Res.string.what_it_s_about)) }, minLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.adult_content), Modifier.weight(1f))
                    Switch(nsfw, { nsfw = it })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !busy, onClick = {
                busy = true
                scope.launch { vm.createCommunity(from, name, title, about, nsfw)?.let(onCreated); busy = false }
            }) { Text(stringResource(Res.string.start)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun AccountChoice(accounts: List<Account>, chosen: Account, onChoose: (Account) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(stringResource(Res.string.ui_as, (chosen.handle).toString()), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        DropdownMenu(open, { open = false }) {
            accounts.forEach { a -> DropdownMenuItem(text = { Text(a.handle) }, leadingIcon = { NetworkLogo(a.network, Modifier.size(18.dp)) }, onClick = { open = false; onChoose(a) }) }
        }
    }
}

/**
 * The buttons on a group's page: post in it, run it (when you moderate or own it), and join or leave it from one of
 * your accounts. Joining puts it on Home.
 */
@Composable
fun GroupButtons(vm: FeedViewModel, s: Showcase) {
    val joiners = Groups.joiners(s, vm.accounts)
    var from by remember(s.param) { mutableStateOf(joiners.firstOrNull()) }
    var state by remember(s.param, from) { mutableStateOf<Groups.Joined?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Unknown (the check failed): offered as not joined, so the button still works.
    LaunchedEffect(s.param, from) { from?.let { state = vm.joined(s, it) ?: Groups.Joined.No } }
    IconButton(onClick = { vm.postIn(s) }) { Icon(Ix.Edit.vec(), stringResource(Res.string.post_in, (s.title).toString())) }
    if (vm.runs(s)) IconButton(onClick = { vm.push(Route.GroupAdmin(s)) }) { Icon(Ix.Setting.vec(), stringResource(Res.string.manage_2, (s.title).toString())) }
    val a = from
    val on = state == Groups.Joined.Yes || state == Groups.Joined.Requested
    Box {
        Text(
            when (state) { Groups.Joined.Yes -> stringResource(Res.string.joined); Groups.Joined.Requested -> stringResource(Res.string.requested); else -> if (s.locked) stringResource(Res.string.ask_to_join) else stringResource(Res.string.join) },
            style = MaterialTheme.typography.labelLarge,
            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(end = 12.dp).clip(RoundedCornerShape(10.dp))
                .then(if (on) Modifier.border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)) else Modifier.background(MaterialTheme.colorScheme.primary))
                .clickable(enabled = a == null || state != null) { if (a == null) vm.needAccount = "Join with a ${Groups.joinableFrom(s)} account." else if (on) leaving = true else if (joiners.size > 1) choosing = true else scope.launch { vm.join(s, a, true)?.let { state = it } } }
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
        DropdownMenu(choosing, { choosing = false }) {
            joiners.forEach { j ->
                DropdownMenuItem(
                    text = { Text("${if (s.locked) "Ask to join" else "Join"} as ${j.handle}") },
                    leadingIcon = { NetworkLogo(j.network, Modifier.size(18.dp)) },
                    onClick = { choosing = false; from = j; scope.launch { vm.join(s, j, true)?.let { state = it } } },
                )
            }
        }
    }
    if (leaving) ConfirmDialog(stringResource(Res.string.leave_2, (s.title).toString()), stringResource(Res.string.leaves_the_group_and_its_tab_comes_off_h, (a?.handle).toString()), stringResource(Res.string.leave), { leaving = false }, danger = false) {
        a?.let { scope.launch { vm.join(s, it, false)?.let { r -> state = r } } }
    }
}

/** Running a group: reports, settings, moderators and bans for a Lemmy community; members and requests for a Friendica group. */
@Composable
fun GroupAdminScreen(vm: FeedViewModel, s: Showcase) {
    val m = vm.moderates.firstOrNull { it.name.equals(s.name.ifBlank { s.param }.removePrefix("c/"), ignoreCase = true) }
    val lemmy = m?.let { vm.account(it.account) }
    val own = Groups.ownAccount(s, vm.accounts)
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.manage), subtitle = s.title, navigateUp = { vm.pop() }) }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when {
                m != null && lemmy != null -> LemmyAdmin(vm, lemmy, m)
                own != null && own.network == Network.Hubzilla -> HubzillaAdmin(own)
                own != null -> FriendicaAdmin(vm, own)
                else -> EmptyScreen(stringResource(Res.string.you_don_t_run_this_group_from_any_of_you))
            }
        }
    }
}

@Composable
private fun LemmyAdmin(vm: FeedViewModel, a: Account, m: Groups.Moderated) {
    val titles = listOf(stringResource(Res.string.reports), stringResource(Res.string.settings), stringResource(Res.string.moderators), stringResource(Res.string.banned_2))
    val pager = rememberPagerState { titles.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = pager.currentPage, containerColor = MaterialTheme.colorScheme.background) {
            titles.forEachIndexed { i, t -> Tab(pager.currentPage == i, { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(t) }) }
        }
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            when (page) {
                0 -> Reports(vm, a, m)
                1 -> CommunitySettings(vm, a, m)
                2 -> People(vm, a, m, banned = false)
                else -> People(vm, a, m, banned = true)
            }
        }
    }
}

/** What [loaded] gives: the value (null while loading or after a failure), how to load again, and why it failed. */
private data class Loaded<T>(val value: T?, val reload: () -> Unit, val error: String?)

/** Loads [load] (off the main thread) when shown and again after reload; a failure is kept to be shown, not spun on. */
@Composable
private fun <T> loaded(key: Any, load: suspend () -> T): Loaded<T> {
    var attempt by remember { mutableIntStateOf(0) }
    var value by remember(key) { mutableStateOf<T?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, attempt) {
        error = null
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { load() } }
            .onSuccess { value = it }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; error = it.friendly }
    }
    return Loaded(value, { attempt++ }, error)
}

@Composable
private fun Reports(vm: FeedViewModel, a: Account, m: Groups.Moderated) {
    val (reports, reload, failed) = loaded(m) { LemmyCommunities.reports(a, m.id) }
    val scope = rememberCoroutineScope()
    var done by remember { mutableStateOf(setOf<Int>()) }
    val open = reports?.filterNot { it.id in done }
    when {
        open == null -> if (failed != null) NothingHere(vm, "", listOf(failed), reload) else Loading()
        open.isEmpty() -> EmptyScreen(stringResource(Res.string.no_open_reports))
        else -> LazyColumn(Modifier.fillMaxSize()) {
            items(open, key = { "${it.isComment}:${it.id}" }) { r ->
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${r.by}: ${r.reason.ifBlank { "no reason given" }}", style = MaterialTheme.typography.labelLarge)
                    Text(
                        (if (r.isComment) r.comment else listOfNotNull(r.post.title, r.post.text).joinToString("\n")).orEmpty(),
                        maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.push(Route.ThreadOf(r.post)) }.padding(4.dp),
                    )
                    Text(stringResource(Res.string.by, (r.post.handle).toString()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fun act(block: suspend () -> Unit) = scope.launch { if (vm.io { block(); LemmyCommunities.resolve(a, r) } != null) done = done + r.id }
                        Button(onClick = { act { LemmyCommunities.remove(a, r.post, true, r.reason) } }) { Text(stringResource(Res.string.remove)) }
                        OutlinedButton(onClick = { act { LemmyCommunities.remove(a, r.post, true, r.reason); LemmyCommunities.ban(a, m.id, r.post.handle, true, reason = r.reason) } }) { Text(stringResource(Res.string.remove_and_ban)) }
                        TextButton(onClick = { act { } }) { Text(stringResource(Res.string.dismiss)) }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp)
            }
            item { TextButton(onClick = reload, modifier = Modifier.padding(8.dp)) { Text(stringResource(Res.string.check_again)) } }
        }
    }
}

@Composable
private fun CommunitySettings(vm: FeedViewModel, a: Account, m: Groups.Moderated) {
    val (community, retry, failed) = loaded(m) { LemmyCommunities.community(a, m.id) }
    val c = community ?: return if (failed != null) NothingHere(vm, "", listOf(failed), retry) else Loading()
    var title by remember(c) { mutableStateOf(c.settings.title) }
    var about by remember(c) { mutableStateOf(c.settings.description) }
    var nsfw by remember(c) { mutableStateOf(c.settings.nsfw) }
    var modsOnly by remember(c) { mutableStateOf(c.settings.modsOnly) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(Res.string.title)) }, singleLine = true)
        OutlinedTextField(about, { about = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(Res.string.description)) }, minLines = 4)
        Row(verticalAlignment = Alignment.CenterVertically) { Text(stringResource(Res.string.adult_content), Modifier.weight(1f)); Switch(nsfw, { nsfw = it }) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.only_moderators_post))
                Text(stringResource(Res.string.members_can_still_comment), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(modsOnly, { modsOnly = it })
        }
        Button(onClick = { scope.launch { if (vm.io { LemmyCommunities.save(a, m.id, Groups.Settings(title, about, nsfw, modsOnly)) } != null) vm.say(Res.string.saved) } }) { Text(stringResource(Res.string.save)) }
    }
}

/** Moderators, or banned people, with a field to add one. */
@Composable
private fun People(vm: FeedViewModel, a: Account, m: Groups.Moderated, banned: Boolean) {
    val (community, reload, failed) = loaded(m to banned) { LemmyCommunities.community(a, m.id) }
    var adding by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun change(handle: String, on: Boolean) = scope.launch {
        val done = vm.io { if (banned) LemmyCommunities.ban(a, m.id, handle, on) else LemmyCommunities.setModerator(a, m.id, handle, on) }
        if (done != null) { adding = ""; reload() }
    }
    val c = community ?: return if (failed != null) NothingHere(vm, "", listOf(failed), reload) else Loading()
    val list = if (banned) c.banned else c.moderators
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(adding, { adding = it.trim() }, Modifier.weight(1f), placeholder = { Text(stringResource(Res.string.name_server)) }, singleLine = true)
                Button(enabled = '@' in adding, onClick = { change(adding, true) }) { Text(if (banned) stringResource(Res.string.ban) else stringResource(Res.string.add)) }
            }
        }
        if (list.isEmpty()) item { Text(if (banned) stringResource(Res.string.no_one_is_banned) else stringResource(Res.string.no_moderators), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it }) { h ->
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("@$h", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = { TextButton(onClick = { change(h, false) }) { Text(if (banned) stringResource(Res.string.unban) else stringResource(Res.string.remove)) } },
            )
        }
    }
}

@Composable
private fun FriendicaAdmin(vm: FeedViewModel, group: Account) {
    val (members, reload, failed) = loaded(group.key) { FriendicaGroups.members(group) }
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ListItem(
                modifier = Modifier.clickable { vm.push(Route.FollowRequests(group.key)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(Ix.UserAdd.vec(), null) },
                headlineContent = { Text(stringResource(Res.string.join_requests)) },
                supportingContent = { Text(stringResource(Res.string.people_waiting_to_join)) },
            )
            Text(
                stringResource(Res.string.to_take_a_post_out_of_the_group_open_its),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PreferenceGroupHeader(stringResource(Res.string.members))
        }
        val list = members
        if (list == null) item { if (failed != null) NothingHere(vm, "", listOf(failed), reload) else Loading() } else items(list, key = { it.id }) { p ->
            ListItem(
                modifier = Modifier.clickable { vm.openProfile(p) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { PersonPicture(p.avatar, p.name, p.handle, Modifier.size(40.dp)) },
                headlineContent = { Text(p.name, maxLines = 1) },
                supportingContent = { Text(p.handle, maxLines = 1) },
                trailingContent = { TextButton(onClick = { scope.launch { if (vm.banFromGroup(group, p)) reload() } }) { Text(stringResource(Res.string.ban)) } },
            )
        }
    }
}

@Composable
private fun HubzillaAdmin(forum: Account) {
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(Res.string.hubzilla_doesn_t_let_apps_run_forums_the, (forum.host).toString()), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { runCatching { uri.openUri("https://${forum.host}/connections") } }) { Text(stringResource(Res.string.members_and_join_requests)) }
        OutlinedButton(onClick = { runCatching { uri.openUri("https://${forum.host}/settings") } }) { Text(stringResource(Res.string.forum_settings)) }
    }
}
