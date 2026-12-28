package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.ui.components.AppField
import app.marumaru.ui.components.CheckboxItem
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.ui.draw.clip
import app.marumaru.ui.components.PasswordField
import app.marumaru.ui.components.NameField
import app.marumaru.ui.components.Portrait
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
import app.marumaru.ui.components.ActionDialog
import app.marumaru.ui.components.Menu
import app.marumaru.ui.components.MenuAction
import app.marumaru.ui.components.menuTrigger
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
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
    Network.Misskey -> uiText.misskeySharkeyIceshrimpCherryPickOtherForks
    in browserSignIn -> uiText.pickServerThenSignItsPage
    Network.Bluesky -> uiText.handleAndAppPassword
    Network.Nostr -> uiText.privateKeyPostNpubRead
    Network.Hubzilla -> uiText.pickHubThenChannelNamePassword
    else -> uiText.pickServerThenUsernamePassword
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

    Scaffold(topBar = { AppBar(title = uiText.accounts, navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { HeadingItem(uiText.yourAccounts) }
            if (vm.accounts.isEmpty()) {
                item {
                    Text(
                        when {
                            !Has.publicNetworks -> uiText.noAccountsYetSignSeeWhat
                            !Has.client.accountCreation -> uiText.signInExistingAccounts
                            else -> uiText.emptyAccounts
                        },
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
                            if (a.network == Network.Nostr && a.secret == null) uiText.readOnly else null,
                            if (several && a.preferred) uiText.actsForDiscoverAndAll else null,
                        ).joinToString(" · "))
                    },
                    leadingContent = {
                        Box {
                            Portrait(a, Modifier.size(40.dp).clip(CircleShape))
                            NetworkBadge(a.network, Modifier.align(Alignment.BottomEnd))
                        }
                    },
                    trailingContent = { AccountMenu(vm, a, several, menu, { menu = it }, onAddKey = { keyFor = a }, onBackup = { backup = a }) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = uiText.optionsForHandle(a.handle)) { menu = true }.padding(horizontal = 8.dp),
                )
            }
            item { HeadingItem(uiText.signIn) }
            if (Brand.PRIVATE_SERVER.isNotEmpty()) item {
                ListItem(
                    headlineContent = { Text(PrivateNet.ownName) },
                    supportingContent = { Text(if (Has.client.accountCreation && Brand.PRIVATE_SIGN_UP) uiText.signInOrCreateAnAccount else Brand.PRIVATE_SERVER) },
                    leadingContent = { NetworkMark(Network.Private) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = uiText.signInTo(PrivateNet.ownName)) { vm.authMessage = null; vm.push(Route.AddNetwork(Brand.PRIVATE_SERVER)) }.padding(horizontal = 8.dp),
                )
            }
            items(publicNetworks) { n ->
                ListItem(
                    headlineContent = { Text(n.label) },
                    supportingContent = { Text(howToSignIn(n)) },
                    leadingContent = { NetworkMark(n) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = uiText.signInTo(n.label)) {
                        vm.authMessage = null
                        if (n == Network.Bluesky || n == Network.Nostr) adding = n else vm.push(Route.Servers(n, signUp = false))
                    }.padding(horizontal = 8.dp),
                )
            }
            if (Brand.PRIVATE_NETWORKS) item {
                ListItem(
                    headlineContent = { Text(uiText.privateNetwork) },
                    supportingContent = { Text(uiText.addOneByItsAddressAn) },
                    leadingContent = { NetworkMark(Network.Private) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClickLabel = uiText.addAPrivateNetwork) { vm.authMessage = null; vm.push(Route.AddNetwork()) }.padding(horizontal = 8.dp),
                )
            }
            if (Has.client.accountCreation && Has.publicNetworks) item { HeadingItem(uiText.joinANetwork) }
            if (Has.client.accountCreation) items(publicNetworks) { n ->
                ListItem(
                    headlineContent = { Text(uiText.newAccountOn(n.label)) },
                    supportingContent = { Text(if (n == Network.Nostr) uiText.makeAKeyOnThisPhone else if (n == Network.Bluesky) uiText.signUpAtBskyApp else uiText.chooseAServerToJoin) },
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
        ActionDialog(
            onDismissRequest = { keyFor = null },
            secure = true,
            form = true,
            icon = { Icon(Ix.Key, null) },
            title = { Text(uiText.addYourPrivateKey) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(uiText.importNostrKeyHint(Brand.NAME, a.handle))
                    AppField(nsec, { nsec = it }, label = { Text("nsec1…") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(enabled = nsec.isNotBlank(), onClick = { if (vm.addNostrKey(a, nsec)) keyFor = null }) { Text(uiText.addKey) } },
            dismissButton = { TextButton(onClick = { keyFor = null }) { Text(uiText.cancel) } },
        )
    }
    backup?.let { a -> BackupKeyDialog(vm, a) { backup = null } }
}

@Composable
internal fun BackupKeyDialog(vm: FeedViewModel, account: Account, dismiss: () -> Unit) {
    val secret = account.secret ?: return
    val allowed = app.marumaru.ui.platform.canShowPrivateKey()
    var reveal by remember(account, allowed) { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { reveal = false }
    ActionDialog(
        onDismissRequest = dismiss,
        secure = true,
        icon = { Icon(Ix.Lock, null) },
        title = { Text(uiText.backUpYourKey) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(uiText.privateKeyWarning)
                Text(if (reveal) bech32("nsec", secret) else "nsec1••••••••••••••••", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                if (!allowed) Text(uiText.stopRecordingToReveal, style = MaterialTheme.typography.bodySmall)
                Text(uiText.publicKey(bech32("npub", account.token)), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
            }
        },
        confirmButton = {
            if (!reveal) TextButton(enabled = allowed, onClick = { reveal = true }) { Text(uiText.show) }
            else TextButton(onClick = {
                app.marumaru.ui.platform.copyPrivateKey(bech32("nsec", secret))
                reveal = false
                vm.message = uiText.copiedPasteItSomewhereSafe
            }) { Text(uiText.copy) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(uiText.done) } },
    )
}

@Composable
private fun AccountMenu(vm: FeedViewModel, a: Account, several: Boolean, open: Boolean, onOpen: (Boolean) -> Unit, onAddKey: () -> Unit, onBackup: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.size(48.dp).menuTrigger(uiText.optionsForHandle(a.handle)) { onOpen(true) }, contentAlignment = Alignment.Center) {
            Icon(Ix.More, uiText.optionsForHandle(a.handle))
        }
        Menu(open, { onOpen(false) }) {
            if (several && !a.preferred) MenuAction(uiText.useForDiscoverAndAll, Ix.Star) { onOpen(false); vm.setPreferred(a) }
            if (a.network == Network.Nostr && a.secret == null) MenuAction(uiText.addPrivateKeyToPost, Ix.Key) { onOpen(false); onAddKey() }
            if (a.network == Network.Nostr && a.secret != null) MenuAction(uiText.backUpKey, Ix.Shield) { onOpen(false); onBackup() }
            MenuAction(uiText.editProfile, Ix.Edit) { onOpen(false); vm.push(Route.EditProfile(a.key)) }
            if (Lists.supported(a.network)) MenuAction(uiText.lists, Ix.Feeds) { onOpen(false); vm.push(Route.ListsOf(a.key)) }
            if (AccountTools.hasFollowRequests(a.network)) MenuAction(uiText.followRequests, Ix.UserAdd) { onOpen(false); vm.push(Route.FollowRequests(a.key)) }
            MenuAction(uiText.signOut, Ix.Logout, danger = true) { onOpen(false); confirm = true }
        }
    }
    if (confirm) {
        val hasDrafts = vm.hasDraftsFor(a)
        var deleteDrafts by remember(a.key) { mutableStateOf(false) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(uiText.signOutOfHandle(a.handle)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(a.host, style = MaterialTheme.typography.labelLarge)
                    if (a.network == Network.Nostr && a.secret != null) Text(uiText.removeNostrKeyWarning)
                    Text(uiText.signOutLocalData)
                    if (hasDrafts) {
                        CheckboxItem(uiText.deleteAccountDrafts, deleteDrafts) { deleteDrafts = !deleteDrafts }
                        Text(if (deleteDrafts) uiText.deleteSharedDraftWarning else uiText.draftsKeptOnDevice,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { confirm = false; vm.remove(a, hasDrafts && deleteDrafts) }) {
                    Text(uiText.signOut, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(uiText.cancel) } },
        )
    }
}

/** Sign in to [n] on [host]: in the browser for OAuth networks, otherwise with the fields each network needs. */
@Composable
fun AddAccountDialog(vm: FeedViewModel, n: Network, host: String, onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var user by remember(n) { mutableStateOf("") }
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

    val awaitingApproval = n == Network.Misskey && vm.awaitingMisskey(host)
    val go = {
        if (!ready || vm.authBusy) Unit
        else if (awaitingApproval) vm.finishMisskey(host)
        else if (browser) { scope.launch { vm.browserSignInUrl(n, host)?.let { runCatching { uri.openUri(it) } } }; Unit }
        else { vm.signIn(n, host, user, password, code.ifBlank { null }); Unit }
    }

    ActionDialog(
        secure = n == Network.Nostr,
        onDismissRequest = onDismiss,
        form = !browser,
        icon = { NetworkMark(n, 32) },
        title = { Text(if (n == Network.Bluesky || n == Network.Nostr) uiText.signInTo(n.label) else uiText.signInTo(host)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    browser -> Hint(uiText.browserSignInHint(host, Brand.NAME))
                    n == Network.Nostr -> {
                        AppField(user, { user = it }, label = { Text(uiText.nsecNpubOrPublicKey) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                        Hint(uiText.nostrKeyHint)
                    }
                    else -> {
                        NameField(user, { user = it }, if (n == Network.Bluesky) uiText.handleOrEmail else uiText.usernameOrEmail)
                        PasswordField(password, { password = it }, if (n == Network.Bluesky) uiText.appPassword else uiText.password, onDone = if (vm.needsCode) null else go)
                        if (vm.needsCode) {
                            AppField(code, { code = it }, label = { Text(uiText.sixDigitCode) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                        }
                        if (n == Network.Bluesky) Hint(uiText.blueskyPasswordHint)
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
                if (awaitingApproval) Text(uiText.finishApproval) else if (browser) {
                    Icon(Ix.Open, null, Modifier.size(18.dp).padding(end = 4.dp))
                    Text(uiText.continueInBrowser)
                } else {
                    Text(if (n == Network.Nostr) uiText.add else uiText.signIn)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(uiText.cancel) } },
    )
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
