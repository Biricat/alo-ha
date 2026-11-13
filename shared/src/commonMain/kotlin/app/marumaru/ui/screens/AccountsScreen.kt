package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.HeadingItem
import app.marumaru.mihon.secondaryItemAlpha
import kotlinx.coroutines.launch

private fun howToSignIn(n: Network) = when {
    n == Network.Misskey -> "Misskey, Sharkey, Iceshrimp, CherryPick and other forks"
    n.client.signIn?.browser == true -> "Pick your server, then sign in on its page"
    n == Network.Bluesky -> "Handle and app password"
    n == Network.Nostr -> "Private key to post, or npub to read"
    n == Network.Hubzilla -> "Pick your hub, then your channel name and password"
    else -> "Pick your server, then username and password"
}

@Composable
fun NetworkMark(n: Network, size: Int = 40) {
    Box(Modifier.size(size.dp).background(n.tint, CircleShape), contentAlignment = Alignment.Center) {
        NetworkLogo(n, Modifier.size((size * 0.55f).dp), Color.White)
    }
}

@Composable
fun AccountsScreen(vm: FeedViewModel) {
    var adding by rememberSaveable { mutableStateOf<Network?>(null) }
    var keyFor by remember { mutableStateOf<Account?>(null) }
    var backup by remember { mutableStateOf<Account?>(null) }
    val count = vm.accounts.size
    LaunchedEffect(count) { adding = null } // close the dialog once an account lands

    Scaffold(topBar = { AppBar(title = stringResource(Res.string.accounts), navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { HeadingItem(stringResource(Res.string.your_accounts)) }
            if (vm.accounts.isEmpty()) {
                item {
                    Text(
                        stringResource(Res.string.no_accounts_yet_so_home_shows_public_pos),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).secondaryItemAlpha(),
                    )
                }
            }
            items(vm.accounts, key = { it.key }) { a ->
                val several = vm.accounts.count { it.network == a.network } > 1
                ListItem(
                    headlineContent = { Text(a.handle) },
                    supportingContent = {
                        Text(listOfNotNull(
                            a.network.label,
                            if (!a.network.client.capabilities(a).canWrite) "read-only" else null,
                            if (several && a.preferred) "acts for Discover and All" else null,
                        ).joinToString(" · "))
                    },
                    leadingContent = { NetworkMark(a.network) },
                    trailingContent = { AccountMenu(vm, a, several, onAddKey = { keyFor = a }, onBackup = { backup = a }) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            item { HeadingItem(stringResource(Res.string.sign_in)) }
            items(signInNetworks) { n ->
                ListItem(
                    headlineContent = { Text(n.label) },
                    supportingContent = { Text(howToSignIn(n)) },
                    leadingContent = { NetworkMark(n) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = stringResource(Res.string.sign_in_to, (n.label).toString())) {
                        vm.authMessage = null
                        if (!n.client.needsServer) adding = n else vm.push(Route.Servers(n, signUp = false))
                    }.padding(horizontal = 8.dp),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.private_network)) },
                    supportingContent = { Text(stringResource(Res.string.add_one_by_its_address_or_an_invite_link)) },
                    leadingContent = { NetworkMark(Network.Private) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = stringResource(Res.string.add_a_private_network)) { vm.authMessage = null; vm.push(Route.AddNetwork()) }.padding(horizontal = 8.dp),
                )
            }
            item { HeadingItem(stringResource(Res.string.join_a_network)) }
            items(publicNetworks) { n ->
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.new_account, (n.label).toString())) },
                    supportingContent = { Text(if (n == Network.Nostr) stringResource(Res.string.make_a_key_on_this_phone) else if (n == Network.Bluesky) stringResource(Res.string.sign_up_at_bsky_app) else stringResource(Res.string.choose_a_server_to_join)) },
                    leadingContent = { Icon(Ix.UserAdd.vec(), null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable {
                        when (n) {
                            Network.Nostr -> vm.push(Route.SignUp(n, "relays"))
                            Network.Bluesky -> vm.push(Route.ServerOf(n, "bsky.social"))
                            else -> vm.push(Route.Servers(n, signUp = true))
                        }
                    }.padding(horizontal = 8.dp),
                )
            }
            vm.authMessage?.takeIf { adding == null }?.let { msg ->
                item { Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(24.dp).secondaryItemAlpha()) }
            }
        }
    }

    adding?.let { AddAccountDialog(vm, it, if (it == Network.Bluesky) "bsky.social" else "relays", onDismiss = { adding = null }) }
    keyFor?.let { a ->
        var nsec by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { keyFor = null },
            icon = { Icon(Ix.Key.vec(), null) },
            title = { Text(stringResource(Res.string.add_your_private_key)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(Res.string.your_nsec_lets_marumaru_post_as_and_stay, (a.handle).toString()))
                    OutlinedTextField(nsec, { nsec = it }, label = { Text(stringResource(Res.string.nsec1)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(enabled = nsec.isNotBlank(), onClick = { if (vm.addNostrKey(a, nsec)) keyFor = null }) { Text(stringResource(Res.string.add_key)) } },
            dismissButton = { TextButton(onClick = { keyFor = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    backup?.let { a ->
        var reveal by remember { mutableStateOf(false) }
        val nsec = remember(a) { a.secret?.let { bech32("nsec", it) } }
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { backup = null },
            icon = { Icon(Ix.Lock.vec(), null) },
            title = { Text(stringResource(Res.string.back_up_your_key)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(Res.string.anyone_with_this_key_can_post_as_you_for))
                    Text(if (reveal) nsec.orEmpty() else "nsec1••••••••••••••••", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(Res.string.public_key) + bech32("npub", a.token), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                }
            },
            confirmButton = {
                if (!reveal) TextButton(onClick = { reveal = true }) { Text(stringResource(Res.string.show)) }
                else TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(nsec.orEmpty())); vm.say(Res.string.copied_paste_it_somewhere_safe) }) { Text(stringResource(Res.string.copy)) }
            },
            dismissButton = { TextButton(onClick = { backup = null }) { Text(stringResource(Res.string.done)) } },
        )
    }
}

@Composable
private fun AccountMenu(vm: FeedViewModel, a: Account, several: Boolean, onAddKey: () -> Unit, onBackup: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Ix.More.vec(), stringResource(Res.string.options_for, (a.handle).toString())) }
        DropdownMenu(open, { open = false }) {
            if (several && !a.preferred) DropdownMenuItem(text = { Text(stringResource(Res.string.use_for_discover_and_all)) }, onClick = { open = false; vm.setPreferred(a) })
            if (!a.network.client.capabilities(a).canWrite) DropdownMenuItem(text = { Text(stringResource(Res.string.add_private_key_to_post)) }, onClick = { open = false; onAddKey() })
            if (a.network == Network.Nostr && a.secret != null) DropdownMenuItem(text = { Text(stringResource(Res.string.back_up_key)) }, onClick = { open = false; onBackup() })
            DropdownMenuItem(text = { Text(stringResource(Res.string.edit_profile)) }, onClick = { open = false; vm.push(Route.EditProfile(a.key)) })
            if (Lists.supported(a.network)) DropdownMenuItem(text = { Text(stringResource(Res.string.lists)) }, onClick = { open = false; vm.push(Route.ListsOf(a.key)) })
            if (AccountTools.hasFollowRequests(a.network)) DropdownMenuItem(text = { Text(stringResource(Res.string.follow_requests)) }, onClick = { open = false; vm.push(Route.FollowRequests(a.key)) })
            DropdownMenuItem(text = { Text(stringResource(Res.string.sign_out), color = MaterialTheme.colorScheme.error) }, onClick = { open = false; confirm = true })
        }
    }
    if (confirm) ConfirmDialog(
        stringResource(Res.string.sign_out_of, (a.handle).toString()),
        if (a.network == Network.Nostr && a.secret != null) stringResource(Res.string.your_private_key_is_removed_from_this_ph) else stringResource(Res.string.you_can_sign_in_again_any_time),
        stringResource(Res.string.sign_out), { confirm = false },
    ) { vm.remove(a) }
}

/** Sign in to [n] on [host]: in the browser for OAuth networks, otherwise with the fields each network needs. */
@Composable
fun AddAccountDialog(vm: FeedViewModel, n: Network, host: String, onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // deliberately not saved to instance state
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.needsCode = false }
    // Closes once an account is added. Counting from when it opened, so a second account on the same network or
    // server can be added (it used to close at once whenever one was already signed in).
    val before = remember { vm.accounts.size }
    val count = vm.accounts.size
    LaunchedEffect(count) { if (count > before) onDismiss() }

    val browser = n.client.signIn?.browser == true && cleanHost(host) !in vm.passwordHosts
    val ready = when {
        browser -> true
        n == Network.Nostr -> user.isNotBlank()
        else -> user.isNotBlank() && password.isNotBlank() && (!vm.needsCode || code.isNotBlank())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { NetworkMark(n, 32) },
        title = { Text(if (n == Network.Bluesky || n == Network.Nostr) stringResource(Res.string.sign_in_to, (n.label).toString()) else stringResource(Res.string.sign_in_to, (host).toString())) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    browser -> Hint(stringResource(Res.string.you_ll_sign_in_on_s_own_page_hiroba_neve, (host).toString()))
                    n == Network.Nostr -> {
                        OutlinedTextField(user, { user = it }, label = { Text(stringResource(Res.string.nsec_npub_or_public_key)) }, singleLine = true, visualTransformation = if (user.startsWith("nsec")) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                        Hint(stringResource(Res.string.an_nsec_lets_you_post_react_and_message))
                    }
                    else -> {
                        OutlinedTextField(user, { user = it }, label = { Text(if (n == Network.Bluesky) stringResource(Res.string.handle_or_email) else stringResource(Res.string.username_or_email)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            password, { password = it },
                            label = { Text(if (n == Network.Bluesky) stringResource(Res.string.app_password) else stringResource(Res.string.password)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (vm.needsCode) {
                            OutlinedTextField(code, { code = it }, label = { Text(stringResource(Res.string.t_6_digit_code)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                        }
                        if (n == Network.Bluesky) Hint(stringResource(Res.string.make_one_in_bluesky_settings_privacy_and))
                    }
                }
                vm.authMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = ready && !vm.authBusy,
                onClick = {
                    if (browser) scope.launch { vm.browserSignInUrl(n, host)?.let { runCatching { uri.openUri(it) } } }
                    else vm.signIn(n, host, user, password, code.ifBlank { null })
                },
            ) {
                if (browser) {
                    Icon(Ix.Open.vec(), null, Modifier.size(18.dp).padding(end = 4.dp))
                    Text(stringResource(Res.string.sign_in_on_web))
                } else {
                    Text(if (n == Network.Nostr) stringResource(Res.string.add) else stringResource(Res.string.sign_in))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
