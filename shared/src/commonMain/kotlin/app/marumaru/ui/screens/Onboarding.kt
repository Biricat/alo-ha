package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/*
 * First run, actions only, on its own black canvas (not the app's screens):
 *   Start → Sign in: pick a network → its form (in place)
 *         → Create: Private network / Bluesky / Fediverse → server picker → sign up
 *         → Just look around
 *   → Hide → Home.
 * Look: pure black, white pill primary, hairline secondary, bold left-aligned headlines, a 4-segment progress bar,
 * full-width network rows with their logos, white-on-black chips (after X/Threads, Substack and Revolut onboarding).
 */

private val Ink = Color(0xFF000000)
private val Raised = Color(0xFF111111)
private val Line = Color(0xFF2A2A2A)
private val Muted = Color(0xFF8A8A8A)

private sealed interface Ob {
    data object Start : Ob
    data object SignInPick : Ob
    data object CreatePick : Ob
    data class SignIn(val network: Network) : Ob
    data object Fediverse : Ob
    data class Join(val host: String) : Ob
    data class Private(val signUp: Boolean) : Ob
    data object NostrKey : Ob
    data object Hide : Ob
}

private fun Ob.progress() = when (this) {
    Ob.Start -> 1
    Ob.SignInPick, Ob.CreatePick -> 2
    Ob.Hide -> 4
    else -> 3
}

@Composable
fun OnboardingScreen(vm: FeedViewModel) {
    var step by remember { mutableStateOf<Ob>(Ob.Start) }
    val history = remember { mutableListOf<Ob>() }
    val go = { s: Ob -> history += step; vm.authMessage = null; step = s }
    val back = { step = history.removeLastOrNull() ?: Ob.Start; vm.authMessage = null }
    // Signed in or up: straight on to what to hide.
    LaunchedEffect(vm.accounts.size) { if (vm.accounts.isNotEmpty() && step != Ob.Hide) { history.clear(); step = Ob.Hide } }
    BackHandler(step != Ob.Start) { back() }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            // Back + progress
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp)) {
                    if (step != Ob.Start) IconButton(onClick = back) { Icon(Ix.ArrowLeft.vec(), stringResource(Res.string.back), tint = Color.White) }
                }
                Row(Modifier.weight(1f).padding(end = 56.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(4) { i ->
                        Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(if (i < step.progress()) Color.White else Line))
                    }
                }
            }
            AnimatedContent(
                step,
                transitionSpec = { (slideInHorizontally { it / 6 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 6 } + fadeOut()) },
                label = "onboarding",
                modifier = Modifier.weight(1f),
            ) { s ->
                when (s) {
                    Ob.Start -> Start(onSignIn = { go(Ob.SignInPick) }, onCreate = { go(Ob.CreatePick) }, onLook = { go(Ob.Hide) })
                    Ob.SignInPick -> SignInPick { n -> go(if (n == null) Ob.Private(signUp = false) else Ob.SignIn(n)) }
                    Ob.CreatePick -> CreatePick(
                        onPrivate = { go(Ob.Private(signUp = true)) },
                        onBluesky = { go(Ob.SignIn(Network.Bluesky)) },
                        onFediverse = { go(Ob.Fediverse) },
                        onNostr = { go(Ob.NostrKey) },
                    )
                    is Ob.SignIn -> SignInForm(vm, s.network)
                    Ob.Fediverse -> ServerPick(vm) { go(Ob.Join(it)) }
                    is Ob.Join -> JoinServer(vm, s.host)
                    is Ob.Private -> PrivateForm(vm, s.signUp)
                    Ob.NostrKey -> NostrCreate(vm)
                    Ob.Hide -> Hide(vm)
                }
            }
        }
    }
}

// ---------- screens ----------

@Composable
private fun Start(onSignIn: () -> Unit, onCreate: () -> Unit, onLook: () -> Unit) = Page(
    actions = {
        Primary(stringResource(Res.string.sign_in), onClick = onSignIn)
        Secondary(stringResource(Res.string.create_account), onClick = onCreate)
        Quiet(stringResource(Res.string.just_look_around), onClick = onLook)
    },
) {
    Spacer(Modifier.height(40.dp))
    // The app icon's mark: a white circle.
    Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White))
    Spacer(Modifier.height(28.dp))
    Text(stringResource(Res.string.marumaru), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
    Spacer(Modifier.height(16.dp))
    // Every network it speaks, as a row of their marks.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        (signInNetworks + Network.Private).forEach { NetworkMark(it, 36) }
    }
}

@Composable
private fun SignInPick(onPick: (Network?) -> Unit) = Page(title = stringResource(Res.string.sign_in)) {
    NetworkRow(Network.Private, stringResource(Res.string.private_network)) { onPick(null) }
    signInNetworks.forEach { n -> NetworkRow(n, n.label) { onPick(n) } }
}

@Composable
private fun CreatePick(onPrivate: () -> Unit, onBluesky: () -> Unit, onFediverse: () -> Unit, onNostr: () -> Unit) = Page(title = stringResource(Res.string.create_account)) {
    NetworkRow(Network.Private, stringResource(Res.string.private_network), stringResource(Res.string.invite_link_or_address), onPrivate)
    NetworkRow(Network.Bluesky, stringResource(Res.string.bluesky), "bsky.app", onBluesky)
    NetworkRow(Network.Mastodon, stringResource(Res.string.fediverse), stringResource(Res.string.pick_a_server), onFediverse)
    NetworkRow(Network.Nostr, stringResource(Res.string.nostr), stringResource(Res.string.a_key_on_this_phone), onNostr)
}

/** One network's sign-in, in place. */
@Composable
private fun SignInForm(vm: FeedViewModel, n: Network) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var host by rememberSaveable { mutableStateOf(Browse.host(n).takeIf { n.client.needsServer }.orEmpty()) }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val browser = n.client.signIn?.browser == true && cleanHost(host) !in vm.passwordHosts
    Page(
        title = n.label,
        actions = {
            when {
                browser -> Primary(stringResource(Res.string.next_step), enabled = host.isNotBlank() && !vm.authBusy, busy = vm.authBusy) {
                    scope.launch { vm.browserSignInUrl(n, host)?.let { runCatching { uri.openUri(it) } } }
                }
                n == Network.Bluesky -> {
                    Primary(stringResource(Res.string.sign_in), enabled = user.isNotBlank() && password.isNotBlank() && !vm.authBusy, busy = vm.authBusy) { vm.signIn(n, "bsky.social", user, password) }
                    Quiet(stringResource(Res.string.no_account_create_one_on_bsky_app)) { runCatching { uri.openUri("https://bsky.app/") } }
                }
                n == Network.Nostr -> Primary(stringResource(Res.string.sign_in), enabled = user.isNotBlank() && !vm.authBusy, busy = vm.authBusy) { vm.signIn(n, "relays", user, "") }
                else -> Primary(stringResource(Res.string.sign_in), enabled = host.isNotBlank() && user.isNotBlank() && password.isNotBlank() && !vm.authBusy, busy = vm.authBusy) {
                    vm.signIn(n, host, user, password, code.takeIf { vm.needsCode && it.isNotBlank() })
                }
            }
        },
    ) {
        if (n.client.needsServer) Field(host, { host = it }, stringResource(Res.string.server), KeyboardType.Uri)
        if (!browser) {
            when (n) {
                Network.Bluesky -> {
                    Field(user, { user = it }, stringResource(Res.string.handle_or_email), KeyboardType.Email)
                    Field(password, { password = it }, stringResource(Res.string.app_password), KeyboardType.Password, secret = true)
                }
                Network.Nostr -> Field(user, { user = it }, "nsec or npub", KeyboardType.Ascii, secret = true)
                else -> {
                    Field(user, { user = it }, stringResource(Res.string.username), KeyboardType.Email)
                    Field(password, { password = it }, stringResource(Res.string.password), KeyboardType.Password, secret = true)
                    if (vm.needsCode) Field(code, { code = it }, stringResource(Res.string.two_factor_code), KeyboardType.Number)
                }
            }
        }
        Status(vm)
    }
}

/** Fediverse servers taking sign-ups, in your language first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerPick(vm: FeedViewModel, onPick: (String) -> Unit) {
    var all by remember { mutableStateOf<List<ServerInfo>?>(null) }
    var lang by rememberSaveable { mutableStateOf<String?>(Lang.device) }
    var failed by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        failed = null
        all = runCatching { vm.serverDirectory(Network.Mastodon) }.onFailure { failed = it.friendly }.getOrNull()?.filter { it.open != false }
    }
    Page(title = stringResource(Res.string.pick_a_server)) {
        val langs = all.orEmpty().flatMap { it.languages }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(8)
        if (langs.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(stringResource(Res.string.any), lang == null) { lang = null }
            langs.forEach { l -> Pill(Lang.name(l), lang == l) { lang = l } }
        }
        val list = all
        failed?.let { why ->
            Text(stringResource(Res.string.couldn_t_load_the_list_of_servers, (why).toString()), color = Muted, fontSize = 14.sp)
            Tile(onClick = { attempt++ }) { Text(stringResource(Res.string.try_again), color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)) }
        } ?: if (list == null) Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp) }
        else list.filter { lang == null || lang in it.languages || it.languages.isEmpty() }.take(30).forEach { s ->
            Tile(onClick = { onPick(s.domain) }) {
                Column(Modifier.weight(1f)) {
                    Text(s.name.ifBlank { s.domain }, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(listOfNotNull(s.domain, s.users?.let { stringResource(Res.string.people, (compact(it)).toString()) }, "approval".takeIf { s.approval }).joinToString(" · "), color = Muted, fontSize = 13.sp, maxLines = 1)
                }
                Icon(Ix.ArrowRight.vec(), null, tint = Muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** A chosen server: sign up there (its own page), then sign in. */
@Composable
private fun JoinServer(vm: FeedViewModel, host: String) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    Page(
        title = host,
        actions = {
            Primary(stringResource(Res.string.sign_up)) { runCatching { uri.openUri(Servers.signUpPage(Network.Mastodon, host)) } }
            Secondary(stringResource(Res.string.i_ve_signed_up_sign_in), enabled = !vm.authBusy) {
                scope.launch { vm.browserSignInUrl(Network.Mastodon, host)?.let { runCatching { uri.openUri(it) } } }
            }
        },
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(Network.Mastodon.tint), contentAlignment = Alignment.Center) {
            NetworkLogo(Network.Mastodon, Modifier.size(30.dp), Color.White)
        }
        Status(vm)
    }
}

/** A private network: address or invite link, then sign in or sign up there. */
@Composable
private fun PrivateForm(vm: FeedViewModel, signUp: Boolean) {
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Pair<String, NetManifest>?>(null) }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    val f = found
    val joining = signUp && f?.second?.signup != "closed"
    Page(
        title = f?.second?.name ?: stringResource(Res.string.private_network),
        actions = {
            if (f == null) Primary(stringResource(Res.string.next_step), enabled = input.isNotBlank() && !vm.authBusy, busy = vm.authBusy) {
                PrivateNet.inviteIn(input)?.let { invite = it }
                scope.launch { found = vm.discoverNetwork(input) }
            } else Primary(
                if (joining) stringResource(Res.string.create_account) else stringResource(Res.string.sign_in),
                enabled = user.isNotBlank() && password.isNotBlank() && (!joining || f.second.signup != "invite" || invite.isNotBlank()) && !vm.authBusy,
                busy = vm.authBusy,
            ) { vm.joinPrivate(f.first, f.second, user, password, joining, invite.takeIf { joining }) }
        },
    ) {
        if (f == null) Field(input, { input = it }, stringResource(Res.string.address_or_invite_link), KeyboardType.Uri)
        else {
            Field(user, { user = it }, stringResource(Res.string.username), KeyboardType.Email)
            Field(password, { password = it }, stringResource(Res.string.password), KeyboardType.Password, secret = true)
            if (joining && f.second.signup == "invite") Field(invite, { invite = it }, stringResource(Res.string.invite_code), KeyboardType.Ascii)
        }
        Status(vm)
    }
}

@Composable
private fun NostrCreate(vm: FeedViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    Page(title = stringResource(Res.string.nostr), actions = { Primary(stringResource(Res.string.create_key), enabled = name.isNotBlank() && !vm.authBusy, busy = vm.authBusy) { vm.createNostr(name, "") } }) {
        Field(name, { name = it }, stringResource(Res.string.name), KeyboardType.Text)
        Status(vm)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hide(vm: FeedViewModel) {
    var hide by rememberSaveable { mutableStateOf(setOf<String>()) }
    Page(title = stringResource(Res.string.hide), actions = { Primary(stringResource(Res.string.done)) { vm.finishOnboarding(hide) } }) {
        val toggle = { id: String -> hide = if (id in hide) hide - id else hide + id }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                // Sensitive and adult content are always hidden at first (Settings can change that), so not offered here.
                "hostile" to stringResource(Res.string.hostile), "politics" to stringResource(Res.string.politics), "crypto" to stringResource(Res.string.crypto), "threads" to stringResource(Res.string.threads_accounts),
            ).forEach { (id, label) -> Pill(label, id in hide, big = true) { toggle(id) } }
        }
        Text(stringResource(Res.string.languages), color = Muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The most common ones on these networks, minus the phone's own.
            listOf("en", "ja", "es", "de", "fr", "pt", "ko", "zh", "ru", "it", "nl", "pl", "tr", "ar", "id", "hi")
                .filter { it != Lang.device }.forEach { code -> Pill(Lang.name(code), "lang:$code" in hide, big = true) { toggle("lang:$code") } }
        }
    }
}

// ---------- parts ----------

/** Headline at the top, content scrolling under it, actions pinned at the bottom. */
@Composable
private fun Page(title: String? = null, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (title != null) {
                Spacer(Modifier.height(16.dp))
                Text(title, color = Color.White, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
                Spacer(Modifier.height(12.dp))
            }
            content()
            Spacer(Modifier.height(12.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
    }
}

@Composable
private fun NetworkRow(n: Network, label: String, detail: String? = null, onClick: () -> Unit) = Tile(onClick) {
    NetworkMark(n, 40)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        detail?.let { Text(it, color = Muted, fontSize = 13.sp) }
    }
    Icon(Ix.ArrowRight.vec(), null, tint = Muted, modifier = Modifier.size(18.dp))
}

@Composable
private fun Tile(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Raised).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

@Composable
private fun Primary(label: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(if (enabled) Color.White else Color(0xFF3A3A3A))
        .clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Ink, strokeWidth = 2.dp)
    else Text(label, color = if (enabled) Ink else Muted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Secondary(label: String, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).border(1.dp, Line, CircleShape).clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }

@Composable
private fun Quiet(label: String, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
) { Text(label, color = Muted, fontSize = 15.sp, fontWeight = FontWeight.Medium) }

@Composable
private fun Pill(label: String, on: Boolean, big: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.clip(CircleShape).background(if (on) Color.White else Color.Transparent).border(1.dp, if (on) Color.White else Line, CircleShape)
        .clickable(onClick = onClick).padding(horizontal = if (big) 18.dp else 14.dp, vertical = if (big) 12.dp else 8.dp),
) { Text(label, color = if (on) Ink else Color.White, fontSize = if (big) 16.sp else 14.sp, fontWeight = FontWeight.Medium) }

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType, secret: Boolean = false) = OutlinedTextField(
    value, onChange, singleLine = true, label = { Text(label) },
    visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    keyboardOptions = KeyboardOptions(keyboardType = type),
    shape = RoundedCornerShape(16.dp),
    colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Color.White, unfocusedBorderColor = Line, focusedLabelColor = Color.White, unfocusedLabelColor = Muted,
        focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White,
        focusedContainerColor = Raised, unfocusedContainerColor = Raised,
    ),
    modifier = Modifier.fillMaxWidth(),
)

@Composable
private fun Status(vm: FeedViewModel) {
    vm.authMessage?.let { Text(it, color = Muted, fontSize = 14.sp) }
}
