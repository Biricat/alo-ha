package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.ui.components.AppField

import app.marumaru.ui.components.whenDone
import app.marumaru.ui.components.plainKeyboard
import app.marumaru.ui.components.PasswordField
import app.marumaru.ui.components.NameField
import app.marumaru.config.Brand
import app.marumaru.config.Has
import app.marumaru.model.Network
import app.marumaru.ui.state.Route
import app.marumaru.networks.private.NetManifest
import app.marumaru.networks.private.PrivateNet
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.components.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.TextButton
import app.marumaru.ui.components.secondaryItemAlpha
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

/** Adding a private network: its address (or an invite link), then sign in or sign up. */
@Composable
fun AddNetworkScreen(vm: FeedViewModel, route: Route.AddNetwork) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf(route.input) }
    var found by remember { mutableStateOf<Pair<String, NetManifest>?>(null) }
    var signUp by remember { mutableStateOf(!route.code.isNullOrBlank()) }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf(route.code.orEmpty()) }
    /** The app's own network, which needs no address typed. */
    val own = Brand.PRIVATE_SERVER.isNotEmpty() && PrivateNet.hostOf(input) == Brand.PRIVATE_SERVER
    val lookupOwn = !route.fromInvite && route.input.isNotBlank() && route.input == Brand.PRIVATE_SERVER
    val look = {
        val address = input
        if (address.isNotBlank() && !vm.authBusy) scope.launch {
            val network = vm.discoverNetwork(address)
            if (address == input) found = network
        }
        Unit
    }
    LaunchedEffect(route) { if (lookupOwn) look() }

    Scaffold(topBar = { AppBar(title = found?.second?.name ?: if (own) PrivateNet.ownName else uiText.privateNetwork, navigateUp = { vm.pop() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val f = found
            if (f == null && route.fromInvite) {
                Text(route.input, style = MaterialTheme.typography.titleMedium)
                Text(uiText.checkInviteServer, style = MaterialTheme.typography.bodyMedium)
                Button(enabled = !vm.authBusy, onClick = look, modifier = Modifier.fillMaxWidth()) { Text(uiText.continueLabel) }
            } else if (f == null && lookupOwn) {
                if (!vm.authBusy) Button(onClick = { look() }, modifier = Modifier.fillMaxWidth()) { Text(uiText.tryAgain) }
            } else if (f == null) {
                Text(
                    uiText.privateNetworkHint,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.secondaryItemAlpha(),
                )
                AppField(
                    input, { input = it; invite = PrivateNet.inviteIn(it).orEmpty(); signUp = invite.isNotBlank() }, singleLine = true,
                    label = { Text(uiText.addressOrInviteLink) }, placeholder = { Text("friends.example") },
                    keyboardOptions = plainKeyboard(KeyboardType.Uri) { look() }, keyboardActions = whenDone { look() }, modifier = Modifier.fillMaxWidth(),
                )
                if (input.isNotBlank()) Text(PrivateNet.hostOf(input).ifEmpty { uiText.invalidServerAddress })
                Button(enabled = PrivateNet.canAdd(input) && !vm.authBusy, onClick = look, modifier = Modifier.fillMaxWidth()) { Text(uiText.continueLabel) }
            } else {
                val (host, m) = f
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    m.icon?.let { AsyncImage(if (it.startsWith("/")) "https://$host$it" else it, null, Modifier.size(48.dp).clip(CircleShape)) } ?: NetworkMark(Network.Private, 48)
                    Column {
                        Text(m.name, style = MaterialTheme.typography.titleMedium)
                        Text(host, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                    }
                }
                val canSignUp = Has.client.accountCreation && m.signup != "closed" && (Brand.PRIVATE_SIGN_UP || !own)
                if (canSignUp) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(false to uiText.signIn, true to uiText.signUp).forEachIndexed { i, (v, label) ->
                            SegmentedButton(signUp == v, { signUp = v }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                        }
                    }
                }
                val joining = signUp && canSignUp
                val asksInvite = joining && m.signup == "invite"
                val ready = user.isNotBlank() && password.isNotBlank() && (!asksInvite || invite.isNotBlank()) && !vm.authBusy
                val go = { if (ready) vm.joinPrivate(host, m, user, password, joining, invite.takeIf { joining }); Unit }
                NameField(user, { user = it }, if (joining) uiText.username else m.signInWith)
                PasswordField(password, { password = it }, new = joining, onDone = if (asksInvite) null else go)
                if (asksInvite) AppField(
                    invite, { invite = it }, singleLine = true, label = { Text(uiText.inviteCode) }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = plainKeyboard(KeyboardType.Ascii, go), keyboardActions = whenDone(go),
                )
                Button(
                    enabled = ready,
                    onClick = go,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (joining) uiText.createAccount else uiText.signIn) }
                if (!joining && m.has("reset-password")) TextButton(onClick = { vm.authMessage = null; vm.push(Route.ResetPassword(host, user)) }) { Text(uiText.forgotPassword) }
                if (!canSignUp) Text(if (Has.client.accountCreation) uiText.inviteOnlyHint(m.name) else uiText.existingAccountHint(m.name),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                Text(
                    uiText.privatePostsHint(m.name, Brand.NAME),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha(),
                )
            }
            vm.authMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (vm.authFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** A new password for an account on the private network at [host]: a code by email, then the password. Signs in with it. */
@Composable
fun ResetPasswordScreen(vm: FeedViewModel, host: String, user0: String) {
    val scope = rememberCoroutineScope()
    val m = PrivateNet.manifest(host) ?: return
    var user by remember { mutableStateOf(user0) }
    var sent by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val send = { scope.launch { if (vm.sendResetCode(host, m, user)) sent = true }; Unit }
    Scaffold(topBar = { AppBar(title = uiText.resetPassword, navigateUp = { vm.pop() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!sent) Text(uiText.passwordCodeHint(m.name), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.secondaryItemAlpha())
            NameField(user, { user = it }, m.signInWith, enabled = !sent, onDone = { if (user.isNotBlank() && !vm.authBusy) send() })
            if (!sent) Button(enabled = user.isNotBlank() && !vm.authBusy, onClick = { send() }, modifier = Modifier.fillMaxWidth()) { Text(uiText.sendCode) }
            else {
                val go = {
                    // Off this screen and the sign-in one under it.
                    if (code.isNotBlank() && password.isNotBlank() && !vm.authBusy) scope.launch { if (vm.resetPassword(host, m, user, code, password)) { vm.pop(); vm.pop() } }
                    Unit
                }
                AppField(code, { code = it }, singleLine = true, label = { Text(uiText.code) }, keyboardOptions = plainKeyboard(KeyboardType.Number, null), modifier = Modifier.fillMaxWidth())
                PasswordField(password, { password = it }, uiText.newPassword, new = true, onDone = go)
                Button(
                    enabled = code.isNotBlank() && password.isNotBlank() && !vm.authBusy,
                    onClick = go,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(uiText.saveAndSignIn) }
                TextButton(enabled = !vm.authBusy, onClick = { send() }) { Text(uiText.sendAnotherCode) }
            }
            vm.authMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (vm.authFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
