package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.secondaryItemAlpha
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
    val look = { scope.launch { found = vm.discoverNetwork(input) } }
    LaunchedEffect(Unit) { if (input0.isNotBlank()) look() }

    Scaffold(topBar = { AppBar(title = found?.second?.name ?: stringResource(Res.string.private_network), navigateUp = { vm.pop() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val f = found
            if (f == null) {
                Text(
                    stringResource(Res.string.a_private_network_is_a_social_network_so),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.secondaryItemAlpha(),
                )
                OutlinedTextField(
                    input, { input = it; PrivateNet.inviteIn(it)?.let { c -> invite = c; signUp = true } }, singleLine = true,
                    label = { Text(stringResource(Res.string.address_or_invite_link)) }, placeholder = { Text(stringResource(Res.string.friends_example)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
                )
                Button(enabled = input.isNotBlank() && !vm.authBusy, onClick = { look() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.next_step)) }
            } else {
                val (host, m) = f
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    m.icon?.let { AsyncImage(if (it.startsWith("/")) "https://$host$it" else it, null, Modifier.size(48.dp).clip(CircleShape)) } ?: NetworkMark(Network.Private, 48)
                    Column {
                        Text(m.name, style = MaterialTheme.typography.titleMedium)
                        Text(host, style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                    }
                }
                val canSignUp = m.signup != "closed"
                if (canSignUp) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(false to stringResource(Res.string.sign_in), true to stringResource(Res.string.sign_up)).forEachIndexed { i, (v, label) ->
                            SegmentedButton(signUp == v, { signUp = v }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                        }
                    }
                }
                val joining = signUp && canSignUp
                OutlinedTextField(user, { user = it }, singleLine = true, label = { Text(stringResource(Res.string.username)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    password, { password = it }, singleLine = true, label = { Text(stringResource(Res.string.password)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                )
                if (joining && m.signup == "invite") OutlinedTextField(invite, { invite = it }, singleLine = true, label = { Text(stringResource(Res.string.invite_code)) }, modifier = Modifier.fillMaxWidth())
                Button(
                    enabled = user.isNotBlank() && password.isNotBlank() && (!joining || m.signup != "invite" || invite.isNotBlank()) && !vm.authBusy,
                    onClick = { vm.joinPrivate(host, m, user, password, joining, invite.takeIf { joining }) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (joining) stringResource(Res.string.create_account) else stringResource(Res.string.sign_in)) }
                if (!canSignUp) Text(stringResource(Res.string.new_accounts_on_are_made_by_whoever_runs, (m.name).toString()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                Text(
                    stringResource(Res.string.posts_from_stay_private_hiroba_never_sha, (m.name).toString()),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha(),
                )
            }
            vm.authMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
