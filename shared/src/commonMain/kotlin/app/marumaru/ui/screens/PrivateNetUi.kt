package app.marumaru.ui.screens

import app.marumaru.ui.components.whenDone
import app.marumaru.ui.components.plainKeyboard
import app.marumaru.ui.components.PasswordField
import app.marumaru.ui.components.NameField
import app.marumaru.config.Brand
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
import androidx.compose.material3.OutlinedTextField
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
fun AddNetworkScreen(vm: FeedViewModel, input0: String) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf(input0) }
    var found by remember { mutableStateOf<Pair<String, NetManifest>?>(null) }
    var signUp by remember { mutableStateOf(PrivateNet.inviteIn(input0) != null) }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf(PrivateNet.inviteIn(input0).orEmpty()) }
    /** The app's own network, which needs no address typed. */
    val own = Brand.PRIVATE_SERVER.isNotEmpty() && PrivateNet.hostOf(input0) == Brand.PRIVATE_SERVER
    val look = { if (input.isNotBlank() && !vm.authBusy) scope.launch { found = vm.discoverNetwork(input) }; Unit }
    LaunchedEffect(Unit) { if (input0.isNotBlank()) look() }

    Scaffold(topBar = { AppBar(title = found?.second?.name ?: if (own) PrivateNet.ownName else "Private network", navigateUp = { vm.pop() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val f = found
            if (f == null && own) {
                if (!vm.authBusy) Button(onClick = { look() }, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
            } else if (f == null) {
                Text(
                    "A private network is a social network someone runs for their own group. Ask them for its address or an invite link.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.secondaryItemAlpha(),
                )
                OutlinedTextField(
                    input, { input = it; PrivateNet.inviteIn(it)?.let { c -> invite = c; signUp = true } }, singleLine = true,
                    label = { Text("Address or invite link") }, placeholder = { Text("friends.example") },
                    keyboardOptions = plainKeyboard(KeyboardType.Uri) { look() }, keyboardActions = whenDone { look() }, modifier = Modifier.fillMaxWidth(),
                )
                Button(enabled = input.isNotBlank() && !vm.authBusy, onClick = { look() }, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
            } else {
                val (host, m) = f
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    m.icon?.let { AsyncImage(if (it.startsWith("/")) "https://$host$it" else it, null, Modifier.size(48.dp).clip(CircleShape)) } ?: NetworkMark(Network.Private, 48)
                    Column {
                        Text(m.name, style = MaterialTheme.typography.titleMedium)
                        Text(host, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                    }
                }
                val canSignUp = m.signup != "closed" && (Brand.PRIVATE_SIGN_UP || !own)
                if (canSignUp) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(false to "Sign in", true to "Sign up").forEachIndexed { i, (v, label) ->
                            SegmentedButton(signUp == v, { signUp = v }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                        }
                    }
                }
                val joining = signUp && canSignUp
                val asksInvite = joining && m.signup == "invite"
                val ready = user.isNotBlank() && password.isNotBlank() && (!asksInvite || invite.isNotBlank()) && !vm.authBusy
                val go = { if (ready) vm.joinPrivate(host, m, user, password, joining, invite.takeIf { joining }); Unit }
                NameField(user, { user = it }, if (joining) "Username" else m.signInWith)
                PasswordField(password, { password = it }, new = joining, onDone = if (asksInvite) null else go)
                if (asksInvite) OutlinedTextField(
                    invite, { invite = it }, singleLine = true, label = { Text("Invite code") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = plainKeyboard(KeyboardType.Ascii, go), keyboardActions = whenDone(go),
                )
                Button(
                    enabled = ready,
                    onClick = go,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (joining) "Create account" else "Sign in") }
                if (!joining && m.has("reset-password")) TextButton(onClick = { vm.authMessage = null; vm.push(Route.ResetPassword(host, user)) }) { Text("Forgot password?") }
                if (!canSignUp) Text("New accounts on ${m.name} are made by whoever runs it.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                Text(
                    "Posts from ${m.name} stay private: ${Brand.NAME} never shares them to other networks, lists them anywhere or sends them to AI.",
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
    Scaffold(topBar = { AppBar(title = "Reset password", navigateUp = { vm.pop() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!sent) Text("${m.name} emails you a code to set a new password with.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.secondaryItemAlpha())
            NameField(user, { user = it }, m.signInWith, enabled = !sent, onDone = { if (user.isNotBlank() && !vm.authBusy) send() })
            if (!sent) Button(enabled = user.isNotBlank() && !vm.authBusy, onClick = { send() }, modifier = Modifier.fillMaxWidth()) { Text("Send code") }
            else {
                val go = {
                    // Off this screen and the sign-in one under it.
                    if (code.isNotBlank() && password.isNotBlank() && !vm.authBusy) scope.launch { if (vm.resetPassword(host, m, user, code, password)) { vm.pop(); vm.pop() } }
                    Unit
                }
                OutlinedTextField(code, { code = it }, singleLine = true, label = { Text("Code") }, keyboardOptions = plainKeyboard(KeyboardType.Number, null), modifier = Modifier.fillMaxWidth())
                PasswordField(password, { password = it }, "New password", new = true, onDone = go)
                Button(
                    enabled = code.isNotBlank() && password.isNotBlank() && !vm.authBusy,
                    onClick = go,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save and sign in") }
                TextButton(enabled = !vm.authBusy, onClick = { send() }) { Text("Send another code") }
            }
            vm.authMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (vm.authFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
