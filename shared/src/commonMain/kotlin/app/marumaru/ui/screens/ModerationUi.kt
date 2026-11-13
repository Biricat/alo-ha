package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.DrawableResource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.HeadingItem
import app.marumaru.mihon.PreferenceGroupHeader
import app.marumaru.mihon.TextPreferenceWidget
import app.marumaru.mihon.secondaryItemAlpha
import kotlinx.coroutines.launch


/** Report a post or person to their server's moderators, through your account on that network. */
@Composable
fun ReportDialog(vm: FeedViewModel, x: Target, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf<ReportReason?>(null) }
    var comment by remember { mutableStateOf("") }
    var forward by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    val account = x.post?.let { Social.accountFor(it, vm.accounts) } ?: vm.accounts.firstOrNull { it.network == x.network }
    val remote = account != null && x.domain != account.host && x.network in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Ix.Flag.vec(), null) },
        title = { Text(if (x.post != null) stringResource(Res.string.report_post) else stringResource(Res.string.report_2, (x.handle).toString())) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    account == null -> Text(stringResource(Res.string.add_a_account_to_report_or_block_to_stop, (x.network.label).toString(), (x.handle).toString()))
                    x.post == null && !Moderation.canReport(x.network, false) -> Text(stringResource(Res.string.lemmy_takes_reports_on_posts_and_comment))
                    else -> {
                        Text(stringResource(Res.string.your_report_goes_to_the_moderators_of_is, (account.host).toString(), (x.handle).toString()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                        ReportReason.entries.forEach { r ->
                            Row(
                                Modifier.fillMaxWidth().selectable(reason == r, role = Role.RadioButton) { reason = r }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(reason == r, null)
                                Text(r.label, Modifier.padding(start = 12.dp))
                            }
                        }
                        OutlinedTextField(comment, { comment = it }, label = { Text(stringResource(Res.string.note)) }, minLines = 2, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        if (remote) {
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(Res.string.also_send_to, (x.domain).toString()), Modifier.weight(1f))
                                Switch(forward, { forward = it }, colors = switchColors())
                            }
                        }
                        if (sending) Loading()
                    }
                }
            }
        },
        confirmButton = {
            if (account != null && Moderation.canReport(x.network, x.post != null)) {
                TextButton(
                    enabled = reason != null && !sending,
                    onClick = {
                        sending = true
                        scope.launch {
                            if (vm.report(x, reason!!, comment, forward)) onDismiss()
                            sending = false
                        }
                    },
                ) { Text(stringResource(Res.string.report), color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** Everything hidden, muted or blocked: on this device, and on each of your accounts' servers. */
@Composable
fun ModerationScreen(vm: FeedViewModel) {
    var domain by remember { mutableStateOf("") }
    var word by remember { mutableStateOf("") }
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.muted_and_blocked), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { PreferenceGroupHeader(stringResource(Res.string.muted_words)) }
            item {
                val add = {
                    val w = word.trim()
                    vm.muteWord(w)
                    word = ""
                }
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        word, { word = it }, singleLine = true, placeholder = { Text(stringResource(Res.string.word_or_phrase)) }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }),
                    )
                    TextButton(enabled = word.isNotBlank(), onClick = add) { Text(stringResource(Res.string.mute)) }
                }
                Text(
                    stringResource(Res.string.hidden_in_every_feed_and_muted_on_your_a),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha(),
                )
            }
            items(vm.filter.muted, key = { "w:$it" }) { w ->
                Entry(w, stringResource(Res.string.muted_word), Ix.VolumeSlash) { vm.unmuteWord(w) }
            }

            item { PreferenceGroupHeader(stringResource(Res.string.block_a_server)) }
            item {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        domain, { domain = it }, singleLine = true, placeholder = { Text(stringResource(Res.string.example_social)) }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    )
                    TextButton(enabled = '.' in domain, onClick = { vm.blockServer(domain); domain = "" }) { Text(stringResource(Res.string.block)) }
                }
                Text(
                    stringResource(Res.string.hides_everyone_on_that_server_in_every_f),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha(),
                )
            }
            if (vm.filter.blockedDomains.isNotEmpty() || vm.filter.hiddenPeople.isNotEmpty() || vm.filter.blockedCommunities.isNotEmpty()) item { PreferenceGroupHeader(stringResource(Res.string.on_this_device_2)) }
            items(vm.filter.blockedCommunities.sorted(), key = { "c:$it" }) { c ->
                Entry(c, stringResource(Res.string.community_hidden_everywhere), Ix.People) { vm.unblockCommunityLocally(c) }
            }
            items(vm.filter.blockedDomains.sorted(), key = { "d:$it" }) { d ->
                Entry(d, stringResource(Res.string.server_hidden_everywhere), Ix.Global) { vm.unblockServerLocally(d) }
            }
            items(vm.filter.hiddenPeople.sorted(), key = { "p:$it" }) { key ->
                val (net, handle) = key.split(':', limit = 2)
                Entry("@$handle", stringResource(Res.string.person_hidden_everywhere, (Network.valueOf(net).label).toString()), Ix.User) { vm.unhide(key) }
            }
            vm.accounts.forEach { a -> item(key = "a:${a.key}") { ServerBlocks(vm, a) } }
        }
    }
}

@Composable
private fun Entry(title: String, subtitle: String, icon: DrawableResource, onUndo: () -> Unit) = TextPreferenceWidget(
    title = title, subtitle = subtitle, icon = icon.vec(),
    widget = { TextButton(onClick = onUndo) { Text(stringResource(Res.string.undo)) } },
)

@Composable
private fun ServerBlocks(vm: FeedViewModel, a: Account) {
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(a.key) { mutableStateOf<Result<List<BlockEntry>>?>(null) }
    LaunchedEffect(a.key, attempt) { result = runCatching { vm.blocks(a) } }
    PreferenceGroupHeader("${networkName(a.network, a.host)} · ${a.handle}")
    val r = result
    when {
        r == null -> Loading()
        r.isFailure -> Text(stringResource(Res.string.couldn_t_load, (r.exceptionOrNull()?.friendly).toString()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha())
        r.getOrThrow().isEmpty() -> Text(stringResource(Res.string.nothing_muted_or_blocked), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).secondaryItemAlpha())
        else -> r.getOrThrow().groupBy { it.kind }.forEach { (kind, list) ->
            Text(kind.text(), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
            list.forEach { e ->
                Entry(e.label, e.detail, when (kind) { BlockKind.Server -> Ix.Global; BlockKind.Muted -> Ix.VolumeSlash; else -> Ix.Forbidden }) {
                    scope.launch { if (vm.undo(e)) attempt++ }
                }
            }
        }
    }
}

/** Hide posts by language (detected on the device when the network doesn't say) and translation info. */
@Composable
fun LanguagesScreen(vm: FeedViewModel) {
    val seen = remember { vm.seenLanguages }
    val rest = remember { Lang.all.filterNot { it in seen } }
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.languages), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Text(
                    "Posts in languages you switch off are hidden everywhere. When a network doesn't say a post's language, Hiroba detects it on your device; nothing is sent anywhere.\n\nTo read a post in another language, choose Translate from its ⋯ menu. Translation also runs on your device into ${Lang.name(Lang.device)}; the first time for each language it downloads a model of about 40 MB.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                )
            }
            if (seen.isNotEmpty()) item { PreferenceGroupHeader(stringResource(Res.string.ui_in_your_feeds)) }
            items(seen, key = { "s:$it" }) { LanguageRow(vm, it) }
            item { PreferenceGroupHeader(stringResource(Res.string.all_languages)) }
            items(rest, key = { "a:$it" }) { LanguageRow(vm, it) }
        }
    }
}

@Composable
private fun LanguageRow(vm: FeedViewModel, code: String) {
    val shown = code !in vm.filter.hiddenLanguages
    TextPreferenceWidget(
        title = Lang.name(code),
        subtitle = if (shown) null else stringResource(Res.string.hidden),
        widget = { Switch(checked = shown, onCheckedChange = null, colors = switchColors()) },
        onPreferenceClick = { vm.setLanguageHidden(code, shown) },
    )
}

/** The Nostr relays Hiroba reads from and publishes to. */
@Composable
fun RelaysScreen(vm: FeedViewModel) {
    var adding by remember { mutableStateOf("") }
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.nostr_relays), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Text(stringResource(Res.string.notes_are_read_from_the_first_relay_that), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha())
            }
            items(vm.relays, key = { it }) { r ->
                TextPreferenceWidget(
                    title = r.removePrefix("wss://"),
                    icon = Ix.Server.vec(),
                    widget = {
                        IconButton(onClick = { vm.updateRelays(vm.relays - r) }, enabled = vm.relays.size > 1) { Icon(Ix.Trash.vec(), stringResource(Res.string.remove_2, (r).toString())) }
                    },
                )
            }
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        adding, { adding = it }, singleLine = true, placeholder = { Text(stringResource(Res.string.wss_relay_example_com)) }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    TextButton(
                        enabled = adding.startsWith("wss://") || adding.startsWith("ws://") || '.' in adding,
                        onClick = {
                            val r = if ("://" in adding) adding.trim() else "wss://${adding.trim()}"
                            vm.updateRelays(vm.relays + r)
                            adding = ""
                        },
                    ) { Text(stringResource(Res.string.add)) }
                }
            }
            item { TextButton(onClick = { vm.updateRelays(defaultRelays) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(Res.string.reset_to_defaults)) } }
        }
    }
}


/** Where translations go, whether they happen automatically, and which languages to leave as they are. */
@Composable
fun TranslationScreen(vm: FeedViewModel) {
    var picking by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.translation), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                TextPreferenceWidget(title = stringResource(Res.string.translate_into), subtitle = Lang.name(vm.translateTo), icon = Ix.Language.vec(), onPreferenceClick = { picking = true })
            }
            item {
                app.marumaru.mihon.SwitchPreferenceWidget(
                    title = stringResource(Res.string.auto_translate),
                    subtitle = stringResource(Res.string.translate_posts_in_other_languages_as_th),
                    icon = Ix.Translate.vec(),
                    checked = vm.autoTranslate,
                    onCheckedChanged = vm::changeAutoTranslate,
                )
            }
            item { PreferenceGroupHeader(stringResource(Res.string.never_auto_translate)) }
            item {
                Text(
                    stringResource(Res.string.posts_in_these_languages_stay_as_written),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).secondaryItemAlpha(),
                )
            }
            items(vm.noAutoTranslate.sortedBy { Lang.name(it) }, key = { "n:$it" }) { code ->
                Entry(Lang.name(code), stringResource(Res.string.left_as_written), Ix.Language) { vm.setAutoTranslateLanguage(code, true) }
            }
            item { TextButton(onClick = { adding = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(Res.string.add_language)) } }
            item {
                Text(
                    stringResource(Res.string.translation_runs_on_your_phone_the_first),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                )
            }
        }
    }
    if (picking || adding) LanguagePicker(
        title = if (picking) stringResource(Res.string.translate_into) else stringResource(Res.string.never_auto_translate),
        exclude = if (adding) vm.noAutoTranslate + vm.translateTo else emptySet(),
        onDismiss = { picking = false; adding = false },
    ) { code ->
        if (picking) vm.changeTranslateTo(code) else vm.setAutoTranslateLanguage(code, false)
        picking = false; adding = false
    }
}

@Composable
private fun LanguagePicker(title: String, exclude: Set<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = remember { Lang.all }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text(stringResource(Res.string.search)) }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(max = 360.dp)) {
                    items(all.filter { it !in exclude && (query.isBlank() || Lang.name(it).contains(query, true)) }, key = { it }) { code ->
                        Text(Lang.name(code), Modifier.fillMaxWidth().selectable(false, role = Role.Button) { onPick(code) }.padding(vertical = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
