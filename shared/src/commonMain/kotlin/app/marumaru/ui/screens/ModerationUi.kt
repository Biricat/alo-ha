package app.marumaru.ui.screens

import app.marumaru.ui.components.Menu
import app.marumaru.ui.components.MenuArrow
import app.marumaru.ui.components.RadioMenuItem
import app.marumaru.ui.components.AppSwitch
import app.marumaru.i18n.uiText

import app.marumaru.ui.components.AppField

import app.marumaru.config.Has
import app.marumaru.ui.platform.BackHandler
import app.marumaru.config.Brand
import app.marumaru.ui.components.RadioMark
import androidx.compose.ui.graphics.vector.ImageVector
import app.marumaru.features.BlockEntry
import app.marumaru.features.BlockKind
import app.marumaru.features.Lang
import app.marumaru.features.Moderation
import app.marumaru.features.ReportReason
import app.marumaru.features.ModerationAction
import app.marumaru.features.moderationAccounts
import app.marumaru.features.Target
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.networks.private.networkName
import app.marumaru.net.Pixelfed
import app.marumaru.net.defaultRelays
import app.marumaru.net.isSecureRelay
import app.marumaru.net.friendly
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.time
import app.marumaru.ui.theme.switchColors
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.components.SwitchPreferenceWidget
import app.marumaru.ui.components.padding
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.HeadingItem
import app.marumaru.ui.components.PreferenceGroupHeader
import app.marumaru.ui.components.TextPreferenceWidget
import app.marumaru.ui.components.secondaryItemAlpha
import kotlinx.coroutines.launch

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(uiText.cancel) } },
)

/**
 * What Back does on a screen with changes to save: leaves when there are none, else asks first. The phone's own way back
 * (the button, or a swipe from the edge) asks too.
 */
@Composable
fun rememberLeave(changed: Boolean, leave: () -> Unit): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    BackHandler(enabled = changed && !LocalCovered.current) { asking = true }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text("Discard your changes?") },
        confirmButton = { TextButton(onClick = { asking = false; leave() }) { Text("Discard", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text("Keep editing") } },
    )
    return { if (changed) asking = true else leave() }
}

@Composable
private fun Destination(label: String, selected: Boolean, enabled: Boolean, select: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = select)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioMark(selected)
        Text(label, Modifier.padding(start = 12.dp))
    }
}

@Composable
fun PersonActionDialog(vm: FeedViewModel, target: Target, mute: Boolean, onDismiss: () -> Unit) {
    val action = if (mute) ModerationAction.Mute else ModerationAction.Block
    val choices = moderationAccounts(vm.accounts, target, action)
    val scope = rememberCoroutineScope()
    var key by remember(target, mute) { mutableStateOf(choices.firstOrNull()?.key) }
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val selected = choices.firstOrNull { it.key == key }
    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        title = { Text(if (mute) uiText.muteHandle(target.handle) else uiText.blockHandle(target.handle)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                choices.forEach { a ->
                    Destination("${a.handle} · ${a.host}", a.key == key, !sending) { key = a.key; failed = false }
                }
                Destination(uiText.onThisDeviceOnly, key == null, !sending) { key = null; failed = false }
                Text(when {
                    choices.isEmpty() -> if (mute) uiText.noRemoteMute else uiText.noRemoteBlock
                    selected == null -> uiText.localHideEffect
                    selected.network == Network.Nostr -> uiText.nostrMuteEffect
                    mute -> uiText.serverMuteEffect
                    else -> uiText.serverBlockEffect
                }, style = MaterialTheme.typography.bodySmall)
                if (failed) Text(uiText.moderationUnconfirmed, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !sending && (key == null || selected != null), onClick = {
                if (selected == null) {
                    vm.hideHere(target)
                    onDismiss()
                } else {
                    sending = true
                    scope.launch {
                        failed = !vm.moderate(selected.key, target, mute)
                        sending = false
                        if (!failed) onDismiss()
                    }
                }
            }) {
                Text(when {
                    sending -> uiText.sending
                    selected == null -> uiText.hide
                    mute -> uiText.mute
                    else -> uiText.block
                })
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !sending) { Text(uiText.cancel) } },
    )
}

/** Report a post or person to their server's moderators, through your account on that network. */
@Composable
fun ReportDialog(vm: FeedViewModel, x: Target, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf<ReportReason?>(null) }
    var comment by remember { mutableStateOf("") }
    var forward by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val choices = moderationAccounts(vm.accounts, x, ModerationAction.Report)
    var chosen by remember(x) { mutableStateOf(choices.firstOrNull()?.key) }
    val account = choices.firstOrNull { it.key == chosen }
    var failed by remember { mutableStateOf(false) }
    val contact = manualReportUri(x)
    var manual by remember(x) { mutableStateOf(false) }
    val title = if (x.post != null) uiText.reportPost else uiText.reportHandle(x.handle)
    if (contact != null && (account == null || manual)) {
        SupportDialog(
            uri = contact,
            title = title,
            hint = if (x.network == Network.Private) uiText.reportToOwnTeam else uiText.reportToSupport(Brand.NAME),
            onDismiss = { if (manual) manual = false else onDismiss() },
        )
        return
    }
    val remote = account != null && x.domain != account.host && x.network in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica)
    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        icon = { Icon(Ix.Flag, null) },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    !Moderation.reachable(x.network) -> Text("${networkName(x.network, x.host)} doesn't take reports from apps. Tell the people who run it, or block ${x.handle} to stop seeing them.")
                    x.post == null && !Moderation.canReport(x.network, false) -> Text("Lemmy takes reports on posts and comments. Open one of their posts to report it.")
                    account == null -> Text("Reports go to ${x.network.label} moderators through your account there. Add a ${x.network.label} account to report, or block ${x.handle} to stop seeing them.")
                    else -> {
                        if (choices.size > 1) choices.forEach { a ->
                            Destination("${a.handle} · ${a.host}", chosen == a.key, !sending) {
                                chosen = a.key
                                failed = false
                                forward = false
                            }
                        }
                        Text(if (account.network == Network.Nostr) uiText.publicNostrReport(account.handle)
                            else uiText.reportDestination(account.handle, account.host), style = MaterialTheme.typography.bodySmall)
                        if (failed) {
                            Text(uiText.moderationUnconfirmed, color = MaterialTheme.colorScheme.error)
                            if (contact != null) TextButton(enabled = !sending, onClick = { manual = true }) { Text(uiText.contactSupport) }
                        }
                        ReportReason.entries.forEach { r ->
                            Row(
                                Modifier.fillMaxWidth().selectable(reason == r, role = Role.RadioButton) { reason = r }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioMark(reason == r)
                                Text(r.label, Modifier.padding(start = 12.dp))
                            }
                        }
                        AppField(comment, { comment = it }, label = { Text("Anything moderators should know (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        if (remote) {
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Also send to ${x.domain}", Modifier.weight(1f))
                                AppSwitch(forward, { forward = it }, colors = switchColors())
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
                            failed = !vm.report(account.key, x, reason!!, comment, remote && forward)
                            if (!failed) onDismiss()
                            sending = false
                        }
                    },
                ) { Text(uiText.report, color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !sending) { Text(uiText.cancel) } },
    )
}

@Composable
internal fun FilterScope(accounts: List<Account>, key: String?, select: (String?) -> Unit) {
    if (accounts.isNotEmpty()) {
        var open by remember { mutableStateOf(false) }
        fun label(a: Account?) = if (a == null) uiText.allAccountsHere else "${a.handle} · ${a.host}"
        Box(Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = { open = true }) {
                Text(label(accounts.firstOrNull { it.key == key }), Modifier.weight(1f, fill = false))
                MenuArrow()
            }
            Menu(open, { open = false }) {
                (listOf(null) + accounts).forEach { a ->
                    RadioMenuItem({ Text(label(a)) }, a?.key == key) { open = false; select(a?.key) }
                }
            }
        }
    }
    Text(if (key == null) uiText.filtersOnDevice else uiText.extraAccountRules,
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).secondaryItemAlpha())
}

@Composable
private fun ServerWordDialog(vm: FeedViewModel, account: Account, dismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var word by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun send(on: Boolean) {
        if (sending || word.isBlank()) return
        sending = true
        scope.launch {
            failed = !vm.changeServerWord(account.key, word.trim(), on)
            sending = false
            if (!failed) dismiss()
        }
    }
    AlertDialog(
        onDismissRequest = { if (!sending) dismiss() },
        title = { Text(uiText.serverWordFilters) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${account.handle} · ${account.host}")
                Text(if (account.network == Network.Nostr) uiText.publicNostrWord else uiText.serverWordEffect)
                AppField(word, { if (!sending) { word = it; failed = false } }, singleLine = true,
                    placeholder = { Text(uiText.wordOrPhrase) })
                if (failed) Text(uiText.moderationUnconfirmed, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !sending && word.isNotBlank(), onClick = { send(false) }) { Text(uiText.unmuteWord) }
            TextButton(enabled = !sending && word.isNotBlank(), onClick = { send(true) }) { Text(uiText.mute) }
        },
        dismissButton = { TextButton(enabled = !sending, onClick = dismiss) { Text(uiText.cancel) } },
    )
}

/** Everything hidden, muted or blocked: on this device, and on each of your accounts' servers. */
@Composable
fun ModerationScreen(vm: FeedViewModel) {
    var domain by remember { mutableStateOf("") }
    var key by remember(vm.accounts.map { it.key }) { mutableStateOf<String?>(null) }
    val rules = vm.filter.rules(key)
    var word by remember(key) { mutableStateOf("") }
    Scaffold(topBar = { AppBar(title = uiText.mutedAndBlocked, navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { PreferenceGroupHeader(uiText.mutedWords) }
            item { FilterScope(vm.accounts, key) { key = it } }
            item {
                val add = {
                    val w = word.trim()
                    if (w.isNotEmpty() && w !in rules.muted) {
                        vm.updateFilter(vm.filter.withRules(key, rules.copy(muted = rules.muted + w)))
                    }
                    word = ""
                }
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppField(
                        word, { word = it }, singleLine = true, placeholder = { Text(uiText.wordOrPhrase) }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }),
                    )
                    TextButton(enabled = word.isNotBlank(), onClick = add) { Text(uiText.mute) }
                }
            }
            items(rules.muted, key = { "w:$it" }) { w ->
                Entry(w, uiText.onThisDeviceOnly, Ix.VolumeSlash) {
                    vm.updateFilter(vm.filter.withRules(key, rules.copy(muted = rules.muted - w)))
                }
            }

            if (Has.publicNetworks) item { PreferenceGroupHeader("Block a server") }
            if (Has.publicNetworks) item {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppField(
                        domain, { domain = it }, singleLine = true, placeholder = { Text("example.social") }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    )
                    TextButton(enabled = '.' in domain, onClick = { vm.blockServer(domain); domain = "" }) { Text("Block") }
                }
                Text(
                    "Hides everyone on that server in every feed, and blocks it on each of your accounts that can (Mastodon, Pixelfed, Misskey, Lemmy, PeerTube).",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).secondaryItemAlpha(),
                )
            }
            if (vm.filter.blockedDomains.isNotEmpty() || vm.filter.hiddenPeople.isNotEmpty() || vm.filter.blockedCommunities.isNotEmpty()) item { PreferenceGroupHeader("On this device") }
            items(vm.filter.blockedCommunities.sorted(), key = { "c:$it" }) { c ->
                Entry(c, "Community, hidden everywhere", Ix.People) { vm.unblockCommunityLocally(c) }
            }
            items(vm.filter.blockedDomains.sorted(), key = { "d:$it" }) { d ->
                Entry(d, "Server, hidden everywhere", Ix.Global) { vm.unblockServerLocally(d) }
            }
            items(vm.filter.hiddenPeople.sorted(), key = { "p:$it" }) { key ->
                val (net, handle) = key.split(':', limit = 2)
                Entry("@$handle", (if (net == Network.Private.name) "Person" else "${Network.valueOf(net).label} person") + ", hidden everywhere", Ix.User) { vm.unhide(key) }
            }
            // What each account has muted or blocked on its own server, where an app can see that.
            vm.accounts.filter { Moderation.reachable(it.network) }.forEach { a -> item(key = "a:${a.key}") { ServerBlocks(vm, a) } }
        }
    }
}

@Composable
private fun Entry(title: String, subtitle: String, icon: ImageVector, onUndo: () -> Unit) = TextPreferenceWidget(
    title = title, subtitle = subtitle, icon = icon,
    widget = { TextButton(onClick = onUndo) { Text("Undo") } },
)

@Composable
private fun ServerBlocks(vm: FeedViewModel, a: Account) {
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(a.key) { mutableStateOf<Result<List<BlockEntry>>?>(null) }
    LaunchedEffect(a.key, attempt) { result = runCatching { vm.blocks(a) } }
    PreferenceGroupHeader("${networkName(a.network, a.host)} · ${a.handle}")
    if (Moderation.canMuteWords(a.network) && (a.network != Network.Nostr || a.secret != null)) {
        var editing by remember(a.key) { mutableStateOf(false) }
        TextButton(onClick = { editing = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(uiText.serverWordFilters) }
        if (editing) ServerWordDialog(vm, a) { editing = false }
    }
    val r = result
    when {
        r == null -> Loading()
        r.isFailure -> Text("Couldn't load: ${r.exceptionOrNull()?.friendly}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha())
        r.getOrThrow().isEmpty() -> Text("Nothing muted or blocked.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).secondaryItemAlpha())
        else -> r.getOrThrow().groupBy { it.kind }.forEach { (kind, list) ->
            Text(kind.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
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
    Scaffold(topBar = { AppBar(title = "Languages", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Text(
                    "Posts in languages you switch off are hidden everywhere. When a network doesn't say a post's language, ${Brand.NAME} detects it on your device; nothing is sent anywhere.\n\nTo read a post in another language, choose Translate from its ⋯ menu. Translation also runs on your device into ${Lang.name(Lang.device)}; the first time for each language it downloads a model of about 40 MB.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                )
            }
            if (seen.isNotEmpty()) item { PreferenceGroupHeader("In your feeds") }
            items(seen, key = { "s:$it" }) { LanguageRow(vm, it) }
            item { PreferenceGroupHeader("All languages") }
            items(rest, key = { "a:$it" }) { LanguageRow(vm, it) }
        }
    }
}

@Composable
private fun LanguageRow(vm: FeedViewModel, code: String) {
    val shown = code !in vm.filter.hiddenLanguages
    TextPreferenceWidget(
        title = Lang.name(code),
        subtitle = if (shown) null else "Hidden",
        switchState = shown,
        widget = { AppSwitch(checked = shown, onCheckedChange = null, colors = switchColors()) },
        onPreferenceClick = { vm.setLanguageHidden(code, shown) },
    )
}

/** The Nostr relays Alo-ha reads from and publishes to. */
@Composable
fun RelaysScreen(vm: FeedViewModel) {
    var adding by remember { mutableStateOf("") }
    val address = adding.trim().let { if ("://" in it) it else "wss://$it" }
    Scaffold(topBar = { AppBar(title = "Nostr relays", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Text(uiText.nostrRelaysHint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha())
            }
            items(vm.relays, key = { it }) { r ->
                TextPreferenceWidget(
                    title = r.removePrefix("wss://"),
                    icon = Ix.Server,
                    widget = {
                        IconButton(onClick = { vm.updateRelays(vm.relays - r) }, enabled = vm.relays.size > 1) { Icon(Ix.Trash, "Remove $r") }
                    },
                )
            }
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppField(
                        adding, { adding = it }, singleLine = true, placeholder = { Text("wss://relay.example.com") }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    TextButton(
                        enabled = isSecureRelay(address) && address !in vm.relays,
                        onClick = {
                            vm.updateRelays(vm.relays + address)
                            adding = ""
                        },
                    ) { Text("Add") }
                }
            }
            item { TextButton(onClick = { vm.updateRelays(defaultRelays) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Reset to defaults") } }
        }
    }
}


/** Where translations go, whether they happen automatically, and which languages to leave as they are. */
@Composable
fun TranslationScreen(vm: FeedViewModel) {
    var picking by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    Scaffold(topBar = { AppBar(title = "Translation", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                TextPreferenceWidget(title = "Translate into", subtitle = Lang.name(vm.translateTo), icon = Ix.Language, onPreferenceClick = { picking = true })
            }
            item {
                app.marumaru.ui.components.SwitchPreferenceWidget(
                    title = "Auto-translate",
                    subtitle = "Translate posts in other languages as they appear",
                    icon = Ix.Translate,
                    checked = vm.autoTranslate,
                    onCheckedChanged = vm::changeAutoTranslate,
                )
            }
            item { PreferenceGroupHeader("Never auto-translate") }
            item {
                Text(
                    "Posts in these languages stay as written. You can still translate one from its ⋯ menu.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).secondaryItemAlpha(),
                )
            }
            items(vm.noAutoTranslate.sortedBy { Lang.name(it) }, key = { "n:$it" }) { code ->
                Entry(Lang.name(code), "Left as written", Ix.Language) { vm.setAutoTranslateLanguage(code, true) }
            }
            item { TextButton(onClick = { adding = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Add language") } }
            item {
                Text(
                    "Translation runs on your phone. The first time for each language it downloads a model of about 40 MB from Mozilla.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).secondaryItemAlpha(),
                )
            }
        }
    }
    if (picking || adding) LanguagePicker(
        title = if (picking) "Translate into" else "Never auto-translate",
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
                AppField(query, { query = it }, singleLine = true, placeholder = { Text("Search") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(max = 360.dp)) {
                    items(all.filter { it !in exclude && (query.isBlank() || Lang.name(it).contains(query, true)) }, key = { it }) { code ->
                        Text(Lang.name(code), Modifier.fillMaxWidth().selectable(false, role = Role.Button) { onPick(code) }.padding(vertical = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
