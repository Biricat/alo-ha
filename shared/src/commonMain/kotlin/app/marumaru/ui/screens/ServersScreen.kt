package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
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
import org.jetbrains.compose.resources.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction
import app.marumaru.mihon.PreferenceGroupHeader
import app.marumaru.mihon.secondaryItemAlpha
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
    Scaffold(topBar = { AppBar(title = if (signUp) stringResource(Res.string.pick_a_server_to_join) else stringResource(Res.string.servers, (label).toString()), subtitle = label, navigateUp = { vm.pop() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                OutlinedTextField(
                    query, { query = it }, singleLine = true,
                    placeholder = { Text(stringResource(Res.string.search_or_type_any_server_address)) },
                    leadingIcon = { Icon(Ix.Search.vec(), null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
                Text(
                    if (signUp) stringResource(Res.string.each_server_has_its_own_rules_and_modera)
                    else stringResource(Res.string.your_server_is_where_your_account_lives, (label).toString()) +
                        if (n == Network.Misskey) " Includes servers running Misskey forks like Sharkey, Iceshrimp and CherryPick." else "",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).secondaryItemAlpha(),
                )
            }
            val typed = cleanHost(query)
            if ('.' in typed) item {
                ServerRow(ServerInfo(n, typed, typed, stringResource(Res.string.go_to_this_server))) { vm.push(Route.ServerOf(n, typed)) }
            }
            val r = result
            when {
                r == null -> item { Loading() }
                r.isFailure -> item { EmptyItem(stringResource(Res.string.couldn_t_load_the_directory, (r.exceptionOrNull()?.friendly).toString()), stringResource(Res.string.retry)) { attempt++ } }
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
                    item { PreferenceGroupHeader((if (signUp) stringResource(Res.string.open_for_sign_ups) else stringResource(Res.string.directory)) + " · ${list.size}") }
                    items(list, key = { it.domain }) { s -> ServerRow(s) { vm.push(Route.ServerOf(n, s.domain)) } }
                }
            }
        }
    }
}

@Composable
private fun ServerRow(s: ServerInfo, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(Res.string.open, (s.domain).toString()), onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(s.image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(s.network.tint.copy(alpha = 0.25f)))
        Column(Modifier.weight(1f)) {
            Text(s.domain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(
                s.software?.takeIf { it != "Misskey" },
                s.users?.let { stringResource(Res.string.people, (compact(it)).toString()) },
                when { s.open == false -> stringResource(Res.string.closed); s.approval -> stringResource(Res.string.approval_needed); s.open == true -> stringResource(Res.string.open_2); else -> null },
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
                EmptyScreen(stringResource(Res.string.couldn_t_reach, (host).toString(), (r.exceptionOrNull()?.friendly).toString()), actions = listOf(EmptyScreenAction(stringResource(Res.string.retry), Ix.Refresh.vec()) { attempt++ }))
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
                                when { d.info.open == false -> stringResource(Res.string.sign_ups_closed); d.info.approval -> stringResource(Res.string.sign_ups_need_approval); d.info.open == true -> stringResource(Res.string.open_for_sign_ups); else -> null },
                                d.version?.let { "v$it" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { showSignIn = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.sign_in)) }
                        if (d.info.open != false) {
                            OutlinedButton(
                                onClick = { if (Servers.nativeSignUp(n)) vm.push(Route.SignUp(n, host)) else runCatching { uri.openUri(Servers.signUpPage(n, host)) } },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (Servers.nativeSignUp(n)) stringResource(Res.string.create_account) else stringResource(Res.string.create_account_on, (host).toString())) }
                            if (!Servers.nativeSignUp(n)) {
                                Text(stringResource(Res.string.sign_up_opens_in_your_browser_because_ch, (host).toString()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                            }
                        }
                        if (n != Network.Bluesky) OutlinedButton(onClick = { vm.setBrowseHost(n, host); vm.pop() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.browse_from_here, (n.label).toString())) }

                        if (d.about.isNotBlank()) Section(stringResource(Res.string.about)) { RichBlock(d.about, d.aboutFormat, style = MaterialTheme.typography.bodyMedium) }
                        if (d.rules.isNotEmpty()) Section(stringResource(Res.string.rules)) {
                            d.rules.forEachIndexed { i, rule -> Text("${i + 1}. $rule", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp)) }
                        }
                        if (d.admin != null || d.contact != null) Section(stringResource(Res.string.run_by)) {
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

    Scaffold(topBar = { AppBar(title = stringResource(Res.string.create_account), subtitle = if (n == Network.Nostr) stringResource(Res.string.nostr) else host, navigateUp = { vm.pop() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (n == Network.Nostr) {
                Text(stringResource(Res.string.your_key_is_made_and_kept_on_this_device), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(user, { user = it }, label = { Text(stringResource(Res.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(answer, { answer = it }, label = { Text(stringResource(Res.string.about_you_optional)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Button(enabled = user.isNotBlank() && !vm.authBusy, onClick = { done = "nostr"; vm.createNostr(user, answer) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.create_key)) }
            } else {
                OutlinedTextField(user, { user = it }, label = { Text(stringResource(Res.string.username)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(email, { email = it }, label = { Text(if (details?.emailRequired == true || n == Network.PeerTube) stringResource(Res.string.email) else stringResource(Res.string.email_optional)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(password, { password = it }, label = { Text(stringResource(Res.string.password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                details?.question?.let { q ->
                    Text(q, style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(answer, { answer = it }, label = { Text(stringResource(Res.string.your_answer)) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
                if (n == Network.PeerTube && details?.info?.approval == true) {
                    OutlinedTextField(answer, { answer = it }, label = { Text(stringResource(Res.string.why_do_you_want_to_join)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
                captcha?.let { c ->
                    val bmp = remember(c) { runCatching { c.png.decodeToImageBitmap() }.getOrNull() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        bmp?.let { Image(it, stringResource(Res.string.captcha_image), Modifier.height(56.dp).clip(RoundedCornerShape(8.dp))) }
                        IconButton(onClick = { scope.launch { captcha = runCatching { vm.lemmyCaptcha(host) }.getOrNull() } }) { Icon(Ix.Refresh.vec(), stringResource(Res.string.new_captcha)) }
                    }
                    OutlinedTextField(captchaAnswer, { captchaAnswer = it }, label = { Text(stringResource(Res.string.letters_in_the_image)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (details?.rules?.isNotEmpty() == true) Text(stringResource(Res.string.by_joining_you_agree_to_s_rules, (host).toString()), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
                Button(
                    enabled = user.isNotBlank() && password.length >= 8 && !vm.authBusy && (n != Network.PeerTube || email.isNotBlank()),
                    onClick = {
                        scope.launch {
                            done = vm.signUp {
                                if (n == Network.Lemmy) LemmyDirectory.signUp(host, user, password, email, answer, captcha, captchaAnswer)
                                else PeerTubeDirectory.signUp(host, user, password, email, answer)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(Res.string.create_account)) }
                Text(stringResource(Res.string.passwords_need_at_least_8_characters), style = MaterialTheme.typography.bodySmall, modifier = Modifier.secondaryItemAlpha())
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
            label = { Text(picked?.let { Lang.name(it) } ?: stringResource(Res.string.any_language)) },
            leadingIcon = { Icon(Ix.Language.vec(), null, Modifier.size(18.dp)) },
        )
        androidx.compose.material3.DropdownMenu(open, { open = false }, Modifier.height(400.dp)) {
            androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(Res.string.any_language)) }, onClick = { onPick(null); open = false })
            languages.forEach { code ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(Lang.name(code)) }, onClick = { onPick(code); open = false })
            }
        }
    }
}
