package app.marumaru.ui.screens

import app.marumaru.features.Browse
import app.marumaru.features.Captcha
import app.marumaru.features.Lang
import app.marumaru.features.ServerDetails
import app.marumaru.features.ServerInfo
import app.marumaru.features.Servers
import app.marumaru.model.Network
import app.marumaru.model.cleanHost
import app.marumaru.net.friendly
import app.marumaru.net.list
import app.marumaru.net.query
import app.marumaru.text.compact
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.text.RichBlock
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.theme.vec
import app.marumaru.ui.components.DropdownMenu
import app.marumaru.ui.components.padding
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import app.marumaru.ui.components.PreferenceGroupHeader
import app.marumaru.ui.components.secondaryItemAlpha
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

/** A network's server directory, searchable, with a field for any server that isn't listed. */
@Composable
fun ServersScreen(vm: FeedViewModel, n: Network, signUp: Boolean) {
    var query by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Result<List<ServerInfo>>?>(null) }
    LaunchedEffect(n, attempt) { result = runCatching { vm.serverDirectory(n) } }
    val label = n.label
    Scaffold(topBar = { AppBar(title = if (signUp) "Pick a server to join" else "$label servers", subtitle = label, navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                OutlinedTextField(
                    query, { query = it }, singleLine = true,
                    placeholder = { Text("Search, or type any server address") },
                    leadingIcon = { Icon(Ix.Search.vec(), null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
                Text(
                    if (signUp) "Each server has its own rules and moderators, but you can follow and talk to people on any of them. Pick one that suits you; you can move later."
                    else "Your server is where your account lives. Pick it to sign in, or to browse $label from there." +
                        if (n == Network.Misskey) " Includes servers running Misskey forks like Sharkey, Iceshrimp and CherryPick." else "",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha(),
                )
            }
            val typed = cleanHost(query)
            if ('.' in typed) item {
                ServerRow(ServerInfo(n, typed, typed, "Go to this server")) { vm.push(Route.ServerOf(n, typed)) }
            }
            val r = result
            when {
                r == null -> item { Loading() }
                r.isFailure -> item { EmptyItem("Couldn't load the directory: ${r.exceptionOrNull()?.friendly}", "Retry") { attempt++ } }
                else -> {
                    val q = query.trim().lowercase()
                    val all = r.getOrThrow()
                    val list = all.filter { s ->
                        (!signUp || s.open != false) &&
                            (language == null || s.languages.any { it.substringBefore('-').equals(language, true) }) &&
                            (q.isEmpty() || q in s.domain.lowercase() || q in s.name.lowercase() || q in s.description.lowercase())
                    }
                    // Languages the directory lists, most common first.
                    val languages = all.flatMap { s -> s.languages.map { it.substringBefore('-').lowercase() }.distinct() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
                    if (languages.isNotEmpty()) item { LanguageFilter(language, languages) { language = it } }
                    item { PreferenceGroupHeader((if (signUp) "Open for sign-ups" else "Directory") + " · ${list.size}") }
                    items(list, key = { it.domain }) { s -> ServerRow(s) { vm.push(Route.ServerOf(n, s.domain)) } }
                }
            }
        }
    }
}

@Composable
private fun ServerRow(s: ServerInfo, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Open ${s.domain}", onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(s.image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(s.network.tint.copy(alpha = 0.25f)))
        Column(Modifier.weight(1f)) {
            Text(s.domain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(
                s.software?.takeIf { it != "Misskey" },
                s.users?.let { "${compact(it)} people" },
                when { s.open == false -> "Closed"; s.approval -> "Approval needed"; s.open == true -> "Open"; else -> null },
                s.languages.take(3).joinToString(", ") { it.uppercase() }.ifBlank { null },
            )
            if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A server's own description, rules and sign-up state, with Sign in / Create account / Browse. */
@Composable
fun ServerScreen(vm: FeedViewModel, n: Network, host: String) {
    val uri = LocalUriHandler.current
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Result<ServerDetails>?>(null) }
    var showSignIn by remember { mutableStateOf(false) }
    LaunchedEffect(host, attempt) { result = runCatching { vm.serverDetails(n, host) } }
    Scaffold(topBar = { AppBar(title = host, subtitle = n.label, navigateUp = { vm.pop() }) }) { pad ->
        val r = result
        when {
            r == null -> Box(Modifier.padding(pad)) { Loading() }
            r.isFailure -> Box(Modifier.padding(pad)) {
                EmptyScreen("Couldn't reach $host: ${r.exceptionOrNull()?.friendly}", actions = listOf(EmptyScreenAction("Retry", Ix.Refresh.vec()) { attempt++ }))
            }
            else -> {
                val d = r.getOrThrow()
                Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
                    d.info.image?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(140.dp)) }
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(d.info.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            listOfNotNull(
                                d.info.users?.let { "${compact(it)} ${if (n == Network.Mastodon) "active people" else "people"}" },
                                when { d.info.open == false -> "Sign-ups closed"; d.info.approval -> "Sign-ups need approval"; d.info.open == true -> "Open for sign-ups"; else -> null },
                                d.version?.let { "v$it" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { showSignIn = true }, modifier = Modifier.fillMaxWidth()) { Text("Sign in") }
                        if (d.info.open != false) {
                            OutlinedButton(
                                onClick = { if (Servers.nativeSignUp(n)) vm.push(Route.SignUp(n, host)) else runCatching { uri.openUri(Servers.signUpPage(n, host)) } },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (Servers.nativeSignUp(n)) "Create account" else "Create account on $host") }
                            if (!Servers.nativeSignUp(n)) {
                                Text("Sign-up opens in your browser because $host checks it there (email, captcha). Come back and sign in once you're done.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                            }
                        }
                        if (n != Network.Bluesky) OutlinedButton(onClick = { vm.setBrowseHost(n, host); vm.pop() }, modifier = Modifier.fillMaxWidth()) { Text("Browse ${n.label} from here") }

                        if (d.about.isNotBlank()) Section("About") { RichBlock(d.about, d.aboutFormat, style = MaterialTheme.typography.bodyMedium) }
                        if (d.rules.isNotEmpty()) Section("Rules") {
                            d.rules.forEachIndexed { i, rule -> Text("${i + 1}. $rule", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp)) }
                        }
                        if (d.admin != null || d.contact != null) Section("Run by") {
                            listOfNotNull(d.admin, d.contact).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
        }
    }
    if (showSignIn) AddAccountDialog(vm, n, host) { showSignIn = false }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

/** Sign-up inside Hiroba: Lemmy and PeerTube through their APIs, Nostr by making a key on the device. */
@Composable
fun SignUpScreen(vm: FeedViewModel, n: Network, host: String) {
    val scope = rememberCoroutineScope()
    var user by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var answer by rememberSaveable { mutableStateOf("") }
    var captchaAnswer by remember { mutableStateOf("") }
    var details by remember { mutableStateOf<ServerDetails?>(null) }
    var captcha by remember { mutableStateOf<Captcha?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(host) {
        if (n != Network.Nostr) details = runCatching { vm.serverDetails(n, host) }.getOrNull()
        if (n == Network.Lemmy && details?.captcha == true) captcha = runCatching { vm.lemmyCaptcha(host) }.getOrNull()
    }
    val count = vm.accounts.size
    LaunchedEffect(count) { if (done != null && vm.accounts.any { it.network == n }) vm.pop() }

    Scaffold(topBar = { AppBar(title = "Create account", subtitle = if (n == Network.Nostr) "Nostr" else host, navigateUp = { vm.pop() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (n == Network.Nostr) {
                Text("A Nostr account is a key pair made right here on your phone. There's no server and no email. Keep a copy of your private key (Accounts › your key › Back up); without it the account can't be recovered.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(user, { user = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(answer, { answer = it }, label = { Text("About you (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Button(enabled = user.isNotBlank() && !vm.authBusy, onClick = { done = "nostr"; vm.createNostr(user, answer) }, modifier = Modifier.fillMaxWidth()) { Text("Create key") }
            } else {
                OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(email, { email = it }, label = { Text(if (details?.emailRequired == true || n == Network.PeerTube) "Email" else "Email (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                details?.question?.let { q ->
                    Text(q, style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(answer, { answer = it }, label = { Text("Your answer") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
                if (n == Network.PeerTube && details?.info?.approval == true) {
                    OutlinedTextField(answer, { answer = it }, label = { Text("Why do you want to join?") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
                captcha?.let { c ->
                    val bmp = remember(c) { BitmapFactory.decodeByteArray(c.png, 0, c.png.size)?.asImageBitmap() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        bmp?.let { Image(it, "Captcha image", Modifier.height(56.dp).clip(RoundedCornerShape(8.dp))) }
                        IconButton(onClick = { scope.launch { captcha = runCatching { vm.lemmyCaptcha(host) }.getOrNull() } }) { Icon(Ix.Refresh.vec(), "New captcha") }
                    }
                    OutlinedTextField(captchaAnswer, { captchaAnswer = it }, label = { Text("Letters in the image") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (details?.rules?.isNotEmpty() == true) Text("By joining you agree to $host's rules.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                Button(
                    enabled = user.isNotBlank() && password.length >= 8 && !vm.authBusy && (n != Network.PeerTube || email.isNotBlank()),
                    onClick = {
                        scope.launch {
                            done = vm.signUp {
                                if (n == Network.Lemmy) Servers.signUpLemmy(host, user, password, email, answer, captcha, captchaAnswer)
                                else Servers.signUpPeerTube(host, user, password, email, answer)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Create account") }
                Text("Passwords need at least 8 characters.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
            }
            vm.authMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** "Any language" or one language; servers list the languages their community speaks. */
@Composable
private fun LanguageFilter(picked: String?, languages: List<String>, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        androidx.compose.material3.FilterChip(
            selected = picked != null,
            onClick = { open = true },
            label = { Text(picked?.let { Lang.name(it) } ?: "Any language") },
            leadingIcon = { Icon(Ix.Language.vec(), null, Modifier.size(18.dp)) },
        )
        androidx.compose.material3.DropdownMenu(open, { open = false }, Modifier.height(400.dp)) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Any language") }, onClick = { onPick(null); open = false })
            languages.forEach { code ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(Lang.name(code)) }, onClick = { onPick(code); open = false })
            }
        }
    }
}
