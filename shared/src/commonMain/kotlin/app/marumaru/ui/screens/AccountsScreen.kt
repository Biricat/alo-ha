package app.marumaru.ui.screens

import androidx.compose.ui.draw.clip
import app.marumaru.ui.components.PasswordField
import app.marumaru.ui.components.NameField
import app.marumaru.ui.components.Portrait
import app.marumaru.model.authorAddress
import app.marumaru.networks.private.networkName
import app.marumaru.networks.private.PrivateNet
import app.marumaru.config.Has
import app.marumaru.config.Brand
import app.marumaru.features.AccountTools
import app.marumaru.features.Discover
import app.marumaru.features.Lists
import app.marumaru.features.Messages
import app.marumaru.features.Servers
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.bech32
import app.marumaru.model.publicNetworks
import app.marumaru.net.Pixelfed
import app.marumaru.net.get
import app.marumaru.net.post
import app.marumaru.net.time
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import app.marumaru.ui.components.Menu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import app.marumaru.ui.components.TextButton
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
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.HeadingItem
import app.marumaru.ui.components.secondaryItemAlpha
import kotlinx.coroutines.launch

private val browserSignIn = setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Misskey, Network.Loops)

private fun howToSignIn(n: Network) = when (n) {
    Network.Misskey -> "Misskey, Sharkey, Iceshrimp, CherryPick and other forks"
    in browserSignIn -> "Pick your server, then sign in on its page"
    Network.Bluesky -> "Handle and app password"
    Network.Nostr -> "Private key to post, or npub to read"
    Network.Hubzilla -> "Pick your hub, then your channel name and password"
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

    Scaffold(topBar = { AppBar(title = "Accounts", navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { HeadingItem("Your accounts") }
            if (vm.accounts.isEmpty()) {
                item {
                    Text(
                        if (Has.publicNetworks) "No accounts yet, so Home shows public posts from each network. Add one to see your own timeline, or join a network below." else "No accounts yet. Sign in to see what people post.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).secondaryItemAlpha(),
                    )
                }
            }
            items(vm.accounts, key = { it.key }) { a ->
                val several = vm.accounts.count { it.network == a.network } > 1
                var menu by remember { mutableStateOf(false) }
                ListItem(
                    headlineContent = { Text(a.handle) },
                    supportingContent = {
                        Text(listOfNotNull(
                            networkName(a.network, a.host),
                            if (a.network == Network.Nostr && a.secret == null) "read-only" else null,
                            if (several && a.preferred) "acts for Discover and All" else null,
                        ).joinToString(" · "))
                    },
                    leadingContent = {
                        Box {
                            Portrait(vm.avatars[a.key], authorAddress(a.network, a.handle, a.host), Modifier.size(40.dp).clip(CircleShape))
                            NetworkBadge(a.network, Modifier.align(Alignment.BottomEnd))
                        }
                    },
                    trailingContent = { AccountMenu(vm, a, several, menu, { menu = it }, onAddKey = { keyFor = a }, onBackup = { backup = a }) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = "Options for ${a.handle}") { menu = true }.padding(horizontal = 8.dp),
                )
            }
            item { HeadingItem("Sign in") }
            if (Brand.PRIVATE_SERVER.isNotEmpty()) item {
                ListItem(
                    headlineContent = { Text(PrivateNet.ownName) },
                    supportingContent = { Text(if (Brand.PRIVATE_SIGN_UP) "Sign in or create an account" else Brand.PRIVATE_SERVER) },
                    leadingContent = { NetworkMark(Network.Private) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = "Sign in to ${PrivateNet.ownName}") { vm.authMessage = null; vm.push(Route.AddNetwork(Brand.PRIVATE_SERVER)) }.padding(horizontal = 8.dp),
                )
            }
            items(publicNetworks) { n ->
                ListItem(
                    headlineContent = { Text(n.label) },
                    supportingContent = { Text(howToSignIn(n)) },
                    leadingContent = { NetworkMark(n) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = "Sign in to ${n.label}") {
                        vm.authMessage = null
                        if (n == Network.Bluesky || n == Network.Nostr) adding = n else vm.push(Route.Servers(n, signUp = false))
                    }.padding(horizontal = 8.dp),
                )
            }
            if (Brand.PRIVATE_NETWORKS) item {
                ListItem(
                    headlineContent = { Text("Private network") },
                    supportingContent = { Text("Add one by its address or an invite link") },
                    leadingContent = { NetworkMark(Network.Private) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = "Add a private network") { vm.authMessage = null; vm.push(Route.AddNetwork()) }.padding(horizontal = 8.dp),
                )
            }
            if (Has.publicNetworks) item { HeadingItem("Join a network") }
            items(publicNetworks) { n ->
                ListItem(
                    headlineContent = { Text("New ${n.label} account") },
                    supportingContent = { Text(if (n == Network.Nostr) "Make a key on this phone" else if (n == Network.Bluesky) "Sign up at bsky.app" else "Choose a server to join") },
                    leadingContent = { Icon(Ix.UserAdd, null) },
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
            icon = { Icon(Ix.Key, null) },
            title = { Text("Add your private key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("With your nsec, ${Brand.NAME} can post, react and message as ${a.handle}. The key is encrypted with your phone's keystore and never leaves the device.")
                    OutlinedTextField(nsec, { nsec = it }, label = { Text("nsec1…") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(enabled = nsec.isNotBlank(), onClick = { if (vm.addNostrKey(a, nsec)) keyFor = null }) { Text("Add key") } },
            dismissButton = { TextButton(onClick = { keyFor = null }) { Text("Cancel") } },
        )
    }
    backup?.let { a ->
        var reveal by remember { mutableStateOf(false) }
        val nsec = remember(a) { a.secret?.let { bech32("nsec", it) } }
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { backup = null },
            icon = { Icon(Ix.Lock, null) },
            title = { Text("Back up your key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Anyone with this key can post as you, forever. Store it in a password manager, never in a message.")
                    Text(if (reveal) nsec.orEmpty() else "nsec1••••••••••••••••", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    Text("Public key: " + bech32("npub", a.token), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                }
            },
            confirmButton = {
                if (!reveal) TextButton(onClick = { reveal = true }) { Text("Show") }
                else TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(nsec.orEmpty())); vm.message = "Copied. Paste it somewhere safe." }) { Text("Copy") }
            },
            dismissButton = { TextButton(onClick = { backup = null }) { Text("Done") } },
        )
    }
}

@Composable
private fun AccountMenu(vm: FeedViewModel, a: Account, several: Boolean, open: Boolean, onOpen: (Boolean) -> Unit, onAddKey: () -> Unit, onBackup: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { onOpen(true) }) { Icon(Ix.More, "Options for ${a.handle}") }
        Menu(open, { onOpen(false) }) {
            if (several && !a.preferred) DropdownMenuItem(text = { Text("Use for Discover and All") }, onClick = { onOpen(false); vm.setPreferred(a) })
            if (a.network == Network.Nostr && a.secret == null) DropdownMenuItem(text = { Text("Add private key to post") }, onClick = { onOpen(false); onAddKey() })
            if (a.network == Network.Nostr && a.secret != null) DropdownMenuItem(text = { Text("Back up key") }, onClick = { onOpen(false); onBackup() })
            DropdownMenuItem(text = { Text("Edit profile") }, onClick = { onOpen(false); vm.push(Route.EditProfile(a.key)) })
            if (Lists.supported(a.network)) DropdownMenuItem(text = { Text("Lists") }, onClick = { onOpen(false); vm.push(Route.ListsOf(a.key)) })
            if (AccountTools.hasFollowRequests(a.network)) DropdownMenuItem(text = { Text("Follow requests") }, onClick = { onOpen(false); vm.push(Route.FollowRequests(a.key)) })
            DropdownMenuItem(text = { Text("Sign out", color = MaterialTheme.colorScheme.error) }, onClick = { onOpen(false); confirm = true })
        }
    }
    if (confirm) ConfirmDialog(
        "Sign out of ${a.handle}?",
        if (a.network == Network.Nostr && a.secret != null) "Your private key is removed from this phone. Make sure you've backed it up, or you'll lose this account." else "You can sign in again any time.",
        "Sign out", { confirm = false },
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

    val browser = n in browserSignIn
    val ready = when {
        browser -> true
        n == Network.Nostr -> user.isNotBlank()
        else -> user.isNotBlank() && password.isNotBlank() && (!vm.needsCode || code.isNotBlank())
    }

    val go = {
        if (!ready || vm.authBusy) Unit
        else if (browser) { scope.launch { vm.browserSignInUrl(n, host)?.let { runCatching { uri.openUri(it) } } }; Unit }
        else { vm.signIn(n, host, user, password, code.ifBlank { null }); Unit }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { NetworkMark(n, 32) },
        title = { Text(if (n == Network.Bluesky || n == Network.Nostr) "Sign in to ${n.label}" else "Sign in to $host") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    browser -> Hint("You'll sign in on $host's own page. ${Brand.NAME} never sees your password.")
                    n == Network.Nostr -> {
                        OutlinedTextField(user, { user = it }, label = { Text("nsec, npub or public key") }, singleLine = true, visualTransformation = if (user.startsWith("nsec")) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                        Hint("An nsec lets you post, react and message; it's encrypted with your phone's keystore. An npub signs in read-only.")
                    }
                    else -> {
                        NameField(user, { user = it }, if (n == Network.Bluesky) "Handle or email" else "Username or email")
                        PasswordField(password, { password = it }, if (n == Network.Bluesky) "App password" else "Password", onDone = if (vm.needsCode) null else go)
                        if (vm.needsCode) {
                            OutlinedTextField(code, { code = it }, label = { Text("6-digit code") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                        }
                        if (n == Network.Bluesky) Hint("Create one in Bluesky under Settings › Privacy and security › App passwords, and turn on direct message access to use Messages. Accounts on other servers (PDSes) work too.")
                    }
                }
                vm.authMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (vm.authFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = ready && !vm.authBusy,
                onClick = go,
            ) {
                if (browser) {
                    Icon(Ix.Open, null, Modifier.size(18.dp).padding(end = 4.dp))
                    Text("Continue in browser")
                } else {
                    Text(if (n == Network.Nostr) "Add" else "Sign in")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
