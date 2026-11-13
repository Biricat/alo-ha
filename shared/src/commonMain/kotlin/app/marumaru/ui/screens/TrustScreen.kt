package app.marumaru

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.secondaryItemAlpha
import app.marumaru.res.*
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** Verifying this device on a Matrix account: another session's emoji, or the recovery key. Shown once after sign-in. */
@Composable
fun TrustScreen(vm: FeedViewModel, accountKey: String) {
    val a = vm.account(accountKey) ?: return
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    val trust by produceState<MatrixTrust?>(null, accountKey, attempt) { value = runCatching { a.network.client.trust(a, scope) }.getOrNull() }
    Scaffold(topBar = { AppBar(title = stringResource(Res.string.verify), subtitle = a.handle, navigateUp = { vm.pop() }) }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val t = trust
                if (t == null) { Loading(); return@Column }
                val state by t.state.collectAsState()
                when (val s = state) {
                    MatrixTrust.State.Checking -> Loading()
                    MatrixTrust.State.Waiting -> Note(stringResource(Res.string.trust_waiting))
                    MatrixTrust.State.Trusted -> {
                        Note(stringResource(Res.string.trust_done))
                        Button({ vm.pop() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.done)) }
                    }
                    is MatrixTrust.State.Choose -> {
                        Note(stringResource(Res.string.trust_intro))
                        if (s.device) Button({ t.useDevice() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.trust_other_device)) }
                        if (s.key) RecoveryKey { t.useKey(it) }
                        TextButton({ vm.pop() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.skip)) }
                    }
                    MatrixTrust.State.SetUp -> {
                        Note(stringResource(Res.string.trust_set_up_intro))
                        Button({ t.setUp() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.set_up)) }
                        TextButton({ vm.pop() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.skip)) }
                    }
                    is MatrixTrust.State.NewKey -> {
                        Note(stringResource(Res.string.trust_save_key))
                        SelectionContainer { Text(s.key, fontFamily = FontFamily.Monospace, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
                        OutlinedButton({ shareText(s.key) }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.share)) }
                        Button({ vm.pop() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.done)) }
                    }
                    MatrixTrust.State.NeedsPassword -> {
                        var password by remember { mutableStateOf("") }
                        Note(stringResource(Res.string.trust_password))
                        OutlinedTextField(password, { password = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text(stringResource(Res.string.password)) }, modifier = Modifier.fillMaxWidth())
                        Button({ t.password(password) }, Modifier.fillMaxWidth(), enabled = password.isNotBlank()) { Text(stringResource(Res.string.next_step)) }
                    }
                    is MatrixTrust.State.NeedsBrowser -> {
                        val uri = LocalUriHandler.current
                        Note(stringResource(Res.string.trust_approve))
                        OutlinedButton({ runCatching { uri.openUri(s.url) } }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.open)) }
                        Button({ t.browserDone() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.done)) }
                    }
                    is MatrixTrust.State.Compare -> {
                        val names = stringArrayResource(Res.array.sas_emoji)
                        Note(stringResource(Res.string.trust_compare))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            s.emoji.forEach { n ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(MatrixTrust.EMOJI.getOrElse(n) { "?" }, fontSize = 32.sp)
                                    Text(names.getOrElse(n) { "" }, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                                }
                            }
                        }
                        Button({ t.match() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.trust_match)) }
                        OutlinedButton({ t.noMatch() }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.trust_no_match)) }
                    }
                    is MatrixTrust.State.Failed -> {
                        Note(s.reason ?: stringResource(Res.string.trust_failed))
                        Button({ attempt++ }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.retry)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())

@Composable
private fun RecoveryKey(onKey: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    OutlinedTextField(key, { key = it }, label = { Text(stringResource(Res.string.recovery_key)) }, modifier = Modifier.fillMaxWidth())
    OutlinedButton({ onKey(key) }, Modifier.fillMaxWidth(), enabled = key.isNotBlank()) { Text(stringResource(Res.string.trust_use_key)) }
}
