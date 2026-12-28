package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.ui.platform.reduceMotion
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import app.marumaru.ui.components.AppSwitch

import app.marumaru.ui.components.AppField

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.ImeAction
import app.marumaru.ui.components.whenDone
import app.marumaru.ui.components.plainKeyboard
import app.marumaru.ui.components.PasswordField
import app.marumaru.ui.theme.readableText
import app.marumaru.model.networks
import app.marumaru.config.Brand
import app.marumaru.ui.platform.BackHandler
import app.marumaru.features.Browse
import app.marumaru.features.Lang
import app.marumaru.features.ServerInfo
import app.marumaru.features.Servers
import app.marumaru.model.Network
import app.marumaru.model.Topics
import app.marumaru.model.publicNetworks
import app.marumaru.net.Page
import app.marumaru.net.Pixelfed
import app.marumaru.net.friendly
import app.marumaru.net.list
import app.marumaru.config.Has
import app.marumaru.networks.private.NetManifest
import app.marumaru.networks.private.PrivateNet
import app.marumaru.text.compact
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.platform.isSlowPhone
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.markHasColors
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.Pill
import app.marumaru.ui.components.padding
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import app.marumaru.ui.components.ActivityIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/*
 * First run, actions only, on its own black canvas (not the app's screens):
 *   Start → Sign in: pick a network → its form (in place)
 *         → Create: Private network / Bluesky / Fediverse → server picker → sign up
 *         → Just look around
 *   → On this phone (what runs on it) → For you → Hide → Feeds → Home.
 * Look: pure black, white pill primary, hairline secondary, bold left-aligned headlines, a progress bar,
 * full-width network rows with their logos, white-on-black chips (after X/Threads, Substack and Revolut onboarding).
 */

private val Ink = Color(0xFF000000)
/** The app's main color ([Brand]), for the mark, progress and switches; white where it has none. Buttons and chosen pills are white. */
private val Main = Brand.primary?.let { Color(it) } ?: Color.White
private val OnMain = if (Brand.primary == null) Ink else Main.readableText()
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
    /** [host]: the app's own network, or empty to ask for an address. */
    data class Private(val signUp: Boolean, val host: String = "") : Ob
    data class Reset(val host: String, val user: String) : Ob
    data object NostrKey : Ob
    data object Phone : Ob
    data object Likes : Ob
    data object Hide : Ob
    data object Feeds : Ob
}

/** What comes after signing in, by what the app has. */
private fun after(vm: FeedViewModel): List<Ob> = listOfNotNull(
    Ob.Phone, Ob.Likes.takeIf { Has.forYou && Brand.TOPICS }, Ob.Hide, Ob.Feeds.takeIf { vm.starterFeeds.isNotEmpty() },
)

private fun Ob.progress(after: List<Ob>) = when (this) {
    Ob.Start -> 1
    Ob.SignInPick, Ob.CreatePick -> 2
    in after -> 4 + after.indexOf(this)
    else -> 3
}

/** Private networks people can sign in to: the app's own, and any by address (empty). */
private val privateHosts = listOf(Brand.PRIVATE_SERVER).filter { it.isNotEmpty() } + listOf("").filter { Brand.PRIVATE_NETWORKS }

/** Those an account can be made on. */
private val privateCreatable = privateHosts.filter { it.isEmpty() || Brand.PRIVATE_SIGN_UP }

/** Networks an account can be made on from setup. */
private val creatable = publicNetworks.filter { it == Network.Bluesky || it == Network.Mastodon || it == Network.Nostr }

/** Where "Sign in" and "Create account" go: a list, or straight to the only one there is. */
private fun signIn(): Ob = when {
    privateHosts.size + publicNetworks.size > 1 -> Ob.SignInPick
    publicNetworks.isEmpty() -> Ob.Private(signUp = false, privateHosts.single())
    else -> Ob.SignIn(publicNetworks.single())
}

private fun create(n: Network): Ob = when (n) { Network.Bluesky -> Ob.SignIn(n); Network.Nostr -> Ob.NostrKey; else -> Ob.Fediverse }

private fun create(): Ob = when {
    privateCreatable.size + creatable.size > 1 -> Ob.CreatePick
    creatable.isEmpty() -> Ob.Private(signUp = true, privateCreatable.single())
    else -> create(creatable.single())
}

@Composable
fun OnboardingScreen(vm: FeedViewModel) {
    var step by remember { mutableStateOf<Ob>(Ob.Start) }
    val history = remember { mutableListOf<Ob>() }
    val after = remember { after(vm) }
    val still = reduceMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var backwards by remember { mutableStateOf(false) }
    val go = { s: Ob -> backwards = false; history += step; vm.authMessage = null; step = s }
    val back = { backwards = true; step = history.removeLastOrNull() ?: Ob.Start; vm.authMessage = null }
    // What you pick in the last three steps, applied together at the end.
    var more by rememberSaveable { mutableStateOf(setOf<String>()) }
    var less by rememberSaveable { mutableStateOf(setOf<String>()) }
    var hide by rememberSaveable { mutableStateOf(setOf<String>()) }
    var feeds by rememberSaveable { mutableStateOf(setOf<String>()) }
    // Signed in or up: straight on to what runs on the phone.
    LaunchedEffect(vm.accounts.size) {
        if (vm.accounts.isNotEmpty() && step.progress(after) < Ob.Phone.progress(after)) { history.clear(); backwards = false; step = Ob.Phone }
    }
    BackHandler(step != Ob.Start) { back() }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            // Back + progress
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp)) {
                    if (step != Ob.Start) IconButton(onClick = back) { Icon(Ix.ArrowLeft, uiText.back, tint = Color.White) }
                }
                Row(Modifier.weight(1f).padding(end = 56.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3 + after.size) { i ->
                        Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(if (i < step.progress(after)) Main else Line))
                    }
                }
            }
            AnimatedContent(
                step,
                transitionSpec = {
                    val sign = if (backwards != rtl) -1 else 1
                    val ease = CubicBezierEasing(.23f, 1f, .32f, 1f)
                    if (still) fadeIn(tween(100)) togetherWith fadeOut(tween(80))
                    else (slideInHorizontally(tween(235, easing = ease)) { sign * it / 6 } + fadeIn(tween(160))) togetherWith
                        (slideOutHorizontally(tween(185, easing = ease)) { -sign * it / 8 } + fadeOut(tween(120)))
                },
                label = "onboarding",
                modifier = Modifier.weight(1f),
            ) { s ->
                // After [s]; the last one finishes setup.
                val next = {
                    // Without topics there is nothing for For you to start from.
                    val n = after.drop(after.indexOf(s) + 1).firstOrNull { it != Ob.Likes || vm.understandPosts }
                    if (n != null) go(n) else vm.finishOnboarding(hide, more, less, vm.starterFeeds.filter { it.id in feeds })
                }
                val action = if (s == after.last()) uiText.done else uiText.next
                when (s) {
                    Ob.Start -> Start(onSignIn = { go(signIn()) }, onCreate = { go(create()) }, onLook = { go(Ob.Phone) })
                    Ob.SignInPick -> SignInPick(onPrivate = { go(Ob.Private(signUp = false, it)) }) { n -> go(Ob.SignIn(n)) }
                    Ob.CreatePick -> CreatePick(onPrivate = { go(Ob.Private(signUp = true, it)) }) { n -> go(create(n)) }
                    is Ob.SignIn -> SignInForm(vm, s.network)
                    Ob.Fediverse -> ServerPick(vm) { go(Ob.Join(it)) }
                    is Ob.Join -> JoinServer(vm, s.host)
                    is Ob.Private -> PrivateForm(vm, s.signUp, s.host) { host, user -> go(Ob.Reset(host, user)) }
                    is Ob.Reset -> ResetForm(vm, s.host, s.user)
                    Ob.NostrKey -> NostrCreate(vm)
                    Ob.Phone -> OnThisPhone(vm, next)
                    Ob.Likes -> Likes(more, less, { more = it }, { less = it }, next)
                    Ob.Hide -> Hide(vm, hide, { hide = it }, action, next)
                    Ob.Feeds -> Feeds(vm, feeds, { feeds = it }, next)
                }
            }
        }
    }
}

// ---------- screens ----------

@Composable
private fun Start(onSignIn: () -> Unit, onCreate: () -> Unit, onLook: () -> Unit) = Page(
    actions = {
        Primary(uiText.signIn, onClick = onSignIn)
        if (Has.client.accountCreation && (privateCreatable.isNotEmpty() || creatable.isNotEmpty())) Secondary(uiText.createAccount, onClick = onCreate)
        // Private networks show nothing until you're in.
        if (Has.publicNetworks) Quiet(uiText.justLookAround, onClick = onLook)
        contactUri()?.let { address ->
            var support by remember { mutableStateOf(false) }
            Quiet(uiText.contactSupport) { support = true }
            if (support) SupportDialog(address) { support = false }
        }
    },
) {
    Spacer(Modifier.height(40.dp))
    Icon(Ix.Mark, null, Modifier.size(88.dp), tint = if (markHasColors) Color.Unspecified else Main)
    Spacer(Modifier.height(28.dp))
    Text(Brand.NAME, color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
    Spacer(Modifier.height(16.dp))
    if (Brand.TAGLINE.isNotEmpty()) {
        Text(Brand.TAGLINE, color = Muted, fontSize = 17.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(16.dp))
    }
    // Every network it speaks, as a row of their marks.
    if (networks.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        networks.forEach { NetworkMark(it, 36) }
    }
}

@Composable
private fun SignInPick(onPrivate: (String) -> Unit, onPick: (Network) -> Unit) = Page(title = uiText.signIn) {
    PrivateRows(privateHosts, null, onPrivate)
    publicNetworks.forEach { n -> NetworkRow(n, n.label) { onPick(n) } }
}

@Composable
private fun CreatePick(onPrivate: (String) -> Unit, onPick: (Network) -> Unit) = Page(title = uiText.createAccount) {
    PrivateRows(privateCreatable, uiText.inviteLinkOrAddress, onPrivate)
    creatable.forEach { n ->
        val (label, detail) = when (n) { Network.Bluesky -> "Bluesky" to "bsky.app"; Network.Nostr -> "Nostr" to uiText.aKeyOnThisPhone; else -> uiText.fediverse to uiText.pickAServer }
        NetworkRow(n, label, detail) { onPick(n) }
    }
}

/** The app's own private network by name, and any other by address. */
@Composable
private fun PrivateRows(hosts: List<String>, detail: String?, onPick: (String) -> Unit) = hosts.forEach { h ->
    if (h.isNotEmpty()) NetworkRow(Network.Private, PrivateNet.ownName) { onPick(h) }
    else NetworkRow(Network.Private, if (hosts.size > 1) uiText.otherPrivateNetwork else uiText.privateNetwork, detail) { onPick(h) }
}

/** One network's sign-in, in place. */
@Composable
private fun SignInForm(vm: FeedViewModel, n: Network) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var host by rememberSaveable { mutableStateOf(Browse.host(n).takeIf { n != Network.Bluesky && n != Network.Nostr }.orEmpty()) }
    var user by remember(n) { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val browser = n in setOf(Network.Mastodon, Network.Misskey, Network.Pixelfed, Network.Friendica)
    Page(
        title = n.label,
        actions = {
            when {
                n == Network.Misskey && vm.awaitingMisskey(host) -> Primary(uiText.finishApproval, enabled = !vm.authBusy, busy = vm.authBusy) {
                    vm.finishMisskey(host)
                }
                browser -> Primary(uiText.continueLabel, enabled = host.isNotBlank() && !vm.authBusy, busy = vm.authBusy) {
                    scope.launch { vm.browserSignInUrl(n, host)?.let { runCatching { uri.openUri(it) } } }
                }
                n == Network.Bluesky -> {
                    Primary(uiText.signIn, enabled = user.isNotBlank() && password.isNotBlank() && !vm.authBusy, busy = vm.authBusy) { vm.signIn(n, "bsky.social", user, password) }
                    if (Has.client.accountCreation) Quiet(uiText.createAccountAt("bsky.app")) { runCatching { uri.openUri("https://bsky.app/") } }
                }
                n == Network.Nostr -> Primary(uiText.signIn, enabled = user.isNotBlank() && !vm.authBusy, busy = vm.authBusy) { vm.signIn(n, "relays", user, "") }
                else -> Primary(uiText.signIn, enabled = host.isNotBlank() && user.isNotBlank() && password.isNotBlank() && !vm.authBusy, busy = vm.authBusy) {
                    vm.signIn(n, host, user, password, code.takeIf { vm.needsCode && it.isNotBlank() })
                }
            }
        },
    ) {
        if (n != Network.Bluesky && n != Network.Nostr) Field(host, { host = it }, uiText.server, KeyboardType.Uri)
        if (!browser) {
            when (n) {
                Network.Bluesky -> {
                    Field(user, { user = it }, uiText.handleOrEmail, KeyboardType.Email)
                    Field(password, { password = it }, uiText.appPassword, KeyboardType.Password, secret = true)
                }
                Network.Nostr -> Field(user, { user = it }, uiText.nsecOrNpub, KeyboardType.Ascii, secret = true)
                else -> {
                    Field(user, { user = it }, uiText.username, KeyboardType.Email)
                    Field(password, { password = it }, uiText.password, KeyboardType.Password, secret = true)
                    if (vm.needsCode) Field(code, { code = it }, uiText.twoFactorCode, KeyboardType.Number)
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
    Page(title = uiText.pickAServer) {
        Brand.servers[Network.Mastodon.name]?.let { own ->
            Tile(onClick = { onPick(own) }) {
                Text(own, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(Ix.ArrowRight, null, tint = Muted, modifier = Modifier.size(18.dp))
            }
        }
        val langs = all.orEmpty().flatMap { it.languages }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(8)
        if (langs.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(uiText.any, lang == null) { lang = null }
            langs.forEach { l -> Pill(Lang.name(l), lang == l) { lang = l } }
        }
        val list = all
        failed?.let { why ->
            Text(uiText.couldntLoadListServersWhy(why), color = Muted, fontSize = 14.sp)
            Tile(onClick = { attempt++ }) { Text(uiText.tryAgain, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)) }
        } ?: if (list == null) Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { ActivityIndicator(Modifier.size(24.dp), color = Color.White) }
        else list.filter { lang == null || lang in it.languages || it.languages.isEmpty() }.take(30).forEach { s ->
            Tile(onClick = { onPick(s.domain) }) {
                Column(Modifier.weight(1f)) {
                    Text(s.name.ifBlank { s.domain }, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(listOfNotNull(s.domain, s.users?.let { uiText.countPeople(it, compact(it)) }, uiText.approval.takeIf { s.approval }).joinToString(" · "), color = Muted, fontSize = 13.sp, maxLines = 1)
                }
                Icon(Ix.ArrowRight, null, tint = Muted, modifier = Modifier.size(18.dp))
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
            Primary(uiText.signUp) { runCatching { uri.openUri(Servers.signUpPage(Network.Mastodon, host)) } }
            Secondary(uiText.iveSignedUpSignIn, enabled = !vm.authBusy) {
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
private fun PrivateForm(vm: FeedViewModel, signUp: Boolean, host: String, onForgot: (host: String, user: String) -> Unit) {
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf(host) }
    var found by remember { mutableStateOf<Pair<String, NetManifest>?>(null) }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    // The app's own network is looked up by itself; "Try again" only when that didn't work.
    LaunchedEffect(host) { if (host.isNotEmpty() && found == null) found = vm.discoverNetwork(host) }
    val f = found
    val joining = Has.client.accountCreation && signUp && f?.second?.signup != "closed"
    val asksInvite = joining && f?.second?.signup == "invite"
    val ready = f != null && user.isNotBlank() && password.isNotBlank() && (!asksInvite || invite.isNotBlank()) && !vm.authBusy
    val go = { if (f != null && ready) vm.joinPrivate(f.first, f.second, user, password, joining, invite.takeIf { joining }); Unit }
    val look = {
        val address = input
        if (PrivateNet.canAdd(address) && !vm.authBusy) {
            invite = PrivateNet.inviteIn(address).orEmpty()
            scope.launch {
                val network = vm.discoverNetwork(address)
                if (address == input) found = network
            }
        }
        Unit
    }
    Page(
        title = f?.second?.name ?: if (host.isEmpty()) uiText.privateNetwork else PrivateNet.ownName,
        actions = {
            if (f == null) Primary(if (host.isEmpty()) uiText.continueLabel else uiText.tryAgain, enabled = PrivateNet.canAdd(input) && !vm.authBusy, busy = vm.authBusy, onClick = look)
            else Primary(if (joining) uiText.createAccount else uiText.signIn, enabled = ready, busy = vm.authBusy, onClick = go)
            if (f != null && !joining && f.second.has("reset-password")) Quiet(uiText.forgotPassword) { onForgot(f.first, user) }
        },
    ) {
        if (f == null) {
            if (host.isEmpty()) Field(input, { input = it }, uiText.addressOrInviteLink, KeyboardType.Uri, onDone = look)
            if (input.isNotBlank()) Text(PrivateNet.hostOf(input).ifEmpty { uiText.invalidServerAddress }, color = Muted, fontSize = 15.sp)
        } else {
            Text(f.first, color = Muted, fontSize = 15.sp)
            if (signUp && !joining) Text(uiText.inviteOnlySignIn(f.second.name), color = Muted, fontSize = 15.sp)
            Field(user, { user = it }, if (joining) uiText.username else f.second.signInWith, KeyboardType.Email)
            Field(password, { password = it }, uiText.password, KeyboardType.Password, secret = true, new = joining, onDone = if (asksInvite) null else go)
            if (asksInvite) Field(invite, { invite = it }, uiText.inviteCode, KeyboardType.Ascii, onDone = go)
        }
        Status(vm)
    }
}

/** A new password: a code by email, then the password, which signs in. */
@Composable
private fun ResetForm(vm: FeedViewModel, host: String, user0: String) {
    val scope = rememberCoroutineScope()
    val m = PrivateNet.manifest(host) ?: return
    var user by rememberSaveable { mutableStateOf(user0) }
    var sent by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val send = { if (user.isNotBlank() && !vm.authBusy) scope.launch { if (vm.sendResetCode(host, m, user)) sent = true }; Unit }
    val save = { if (code.isNotBlank() && password.isNotBlank() && !vm.authBusy) scope.launch { vm.resetPassword(host, m, user, code, password) }; Unit }
    Page(
        title = uiText.resetPassword,
        actions = {
            if (!sent) Primary(uiText.sendCode, enabled = user.isNotBlank() && !vm.authBusy, busy = vm.authBusy, onClick = send)
            else {
                // Signing in moves setup on by itself.
                Primary(uiText.saveAndSignIn, enabled = code.isNotBlank() && password.isNotBlank() && !vm.authBusy, busy = vm.authBusy, onClick = save)
                Quiet(uiText.sendAnotherCode, onClick = send)
            }
        },
    ) {
        if (!sent) {
            Text(uiText.passwordCodeHint(m.name), color = Muted, fontSize = 15.sp)
            Field(user, { user = it }, m.signInWith, KeyboardType.Email, onDone = send)
        } else {
            Field(code, { code = it }, uiText.code, KeyboardType.Number)
            Field(password, { password = it }, uiText.newPassword, KeyboardType.Password, secret = true, new = true, onDone = save)
        }
        Status(vm)
    }
}

@Composable
private fun NostrCreate(vm: FeedViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    Page(title = "Nostr", actions = { Primary(uiText.createKey, enabled = name.isNotBlank() && !vm.authBusy, busy = vm.authBusy) { vm.createNostr(name, "") } }) {
        Text(uiText.nostrAccountHint, color = Muted, fontSize = 15.sp)
        Field(name, { name = it }, uiText.name, KeyboardType.Text)
        Status(vm)
    }
}

/** What the app does on the phone itself, as switches: each costs some speed, so people choose before their first feed. */
@Composable
private fun OnThisPhone(vm: FeedViewModel, next: () -> Unit) = Page(title = uiText.onThisPhone, actions = { Primary(uiText.next, onClick = next) }) {
    Text(
        if (isSlowPhone() && Brand.TOPICS && Brand.PICTURE_CHECKS && Brand.startTopics == null && Brand.startPictureChecks == null) uiText.slowPhoneHint else uiText.feedSpeedHint,
        color = Muted, fontSize = 15.sp,
    )
    if (Brand.PICTURE_CHECKS) Option(uiText.checkPicturesForNudity, uiText.pictureChecksHint, vm.understandImages) { vm.changeUnderstanding(images = it) }
    if (Brand.TOPICS) Option(uiText.sortPostsByTopicAndTone, if (Has.forYou) uiText.recommendedTopics else uiText.forHidingPoliticsOrAngryPosts, vm.understandPosts) { vm.changeUnderstanding(posts = it) }
    if (Brand.TRANSLATION) Option(uiText.translatePosts, uiText.languageDownloadHint, vm.autoTranslate) { vm.changeAutoTranslate(it) }
    Option(uiText.playVideosByThemselves, uiText.mutedAsYouScroll, vm.autoplay != AutoplayMode.Never) { vm.changeAutoplay(if (it) AutoplayMode.Always else AutoplayMode.Never) }
    Text(uiText.localPreferencesHint, color = Muted, fontSize = 13.sp)
}

/** One switch with what it does; the whole row takes the tap. */
@Composable
private fun Option(title: String, detail: String, on: Boolean, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Raised)
        .toggleable(on, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = set).padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(detail, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
    }
    AppSwitch(on, null, colors = SwitchDefaults.colors(
        checkedThumbColor = OnMain, checkedTrackColor = Main, checkedBorderColor = Main,
        uncheckedThumbColor = Muted, uncheckedTrackColor = Ink, uncheckedBorderColor = Muted,
    ))
}

/** What For you starts from: topics you want more or less of. A topic is in one at most. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Likes(more: Set<String>, less: Set<String>, setMore: (Set<String>) -> Unit, setLess: (Set<String>) -> Unit, next: () -> Unit) =
    Page(title = uiText.forYou, actions = { Primary(uiText.next, onClick = next) }) {
        Text(uiText.pickWhatLikeWhatDont, color = Muted, fontSize = 15.sp)
        // Adult content is always hidden at first (Settings can change that), so not offered here.
        val topics = Topics.filterKeys { it != "adult" }
        Text(uiText.moreOf, color = Muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            topics.forEach { (id, label) -> Pill(label, id in more) { if (id in more) setMore(more - id) else { setMore(more + id); setLess(less - id) } } }
        }
        Text(uiText.lessOf, color = Muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            topics.forEach { (id, label) -> Pill(label, id in less) { if (id in less) setLess(less - id) else { setLess(less + id); setMore(more - id) } } }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hide(vm: FeedViewModel, hide: Set<String>, set: (Set<String>) -> Unit, action: String, next: () -> Unit) {
    Page(title = uiText.hide, actions = { Primary(action, onClick = next) }) {
        Text(uiText.tapWhatDontWantSee, color = Muted, fontSize = 15.sp)
        val toggle = { id: String -> set(if (id in hide) hide - id else hide + id) }
        val kinds = listOf(
            // Sensitive and adult content are always hidden at first (Settings can change that), so not offered here.
            "hostile" to uiText.hostile, "politics" to uiText.politics, "crypto" to uiText.crypto, "threads" to uiText.threadsAccounts,
        ).filter { if (it.first == "threads") Has.fediverse else vm.understandPosts }
        if (kinds.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            kinds.forEach { (id, label) -> Pill(label, id in hide, big = true) { toggle(id) } }
        }
        Text(uiText.hideLanguages, color = Muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 16.dp))
        if (vm.autoTranslate) Text(uiText.otherLanguagesGetTranslatedTurnOff, color = Muted, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The most common ones on these networks, minus the phone's own.
            listOf("en", "ja", "es", "de", "fr", "pt", "ko", "zh", "ru", "it", "nl", "pl", "tr", "ar", "id", "hi")
                .filter { it != Lang.device }.forEach { code -> Pill(Lang.name(code), "lang:$code" in hide, big = true) { toggle("lang:$code") } }
        }
    }
}

/** Feeds to start Home with, each a custom feed of its hashtags from every network; none unless picked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Feeds(vm: FeedViewModel, picked: Set<String>, set: (Set<String>) -> Unit, done: () -> Unit) =
    Page(title = uiText.feeds, actions = { Primary(uiText.done, onClick = done) }) {
        Text(uiText.pickFeedsForHome, color = Muted, fontSize = 15.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            vm.starterFeeds.forEach { f -> Pill(f.name, f.id in picked, big = true) { set(if (f.id in picked) picked - f.id else picked + f.id) } }
        }
    }

// ---------- parts ----------

/** Pin the actions only when there is still room to see a field and its label. */
@Composable
private fun Page(title: String? = null, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    FormViewport(Modifier.fillMaxSize(), actions = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
    }) {
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) {
                Spacer(Modifier.height(16.dp))
                Text(title, color = Color.White, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
                Spacer(Modifier.height(12.dp))
            }
            content()
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun NetworkRow(n: Network, label: String, detail: String? = null, onClick: () -> Unit) = Tile(onClick) {
    NetworkMark(n, 40)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        detail?.let { Text(it, color = Muted, fontSize = 13.sp) }
    }
    Icon(Ix.ArrowRight, null, tint = Muted, modifier = Modifier.size(18.dp))
}

@Composable
private fun Tile(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Raised).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

@Composable
private fun Primary(label: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(CircleShape).background(if (enabled) Color.White else Color(0xFF3A3A3A))
        .clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    if (busy) ActivityIndicator(Modifier.size(20.dp), color = Ink)
    else Text(label, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), textAlign = TextAlign.Center, color = if (enabled) Ink else Muted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Secondary(label: String, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(CircleShape).border(1.dp, Line, CircleShape).clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Text(label, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), textAlign = TextAlign.Center, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }

@Composable
private fun Quiet(label: String, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(CircleShape).clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
) { Text(label, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), textAlign = TextAlign.Center, color = Muted, fontSize = 15.sp, fontWeight = FontWeight.Medium) }

@Composable
private fun Pill(label: String, on: Boolean, big: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.clip(CircleShape).background(if (on) Color.White else Color.Transparent).border(1.dp, if (on) Color.White else Line, CircleShape)
        .clickable(onClick = onClick).padding(horizontal = if (big) 18.dp else 14.dp, vertical = if (big) 12.dp else 8.dp),
) { Text(label, color = if (on) Ink else Color.White, fontSize = if (big) 16.sp else 14.sp, fontWeight = FontWeight.Medium) }

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType, secret: Boolean = false, new: Boolean = false, onDone: (() -> Unit)? = null) {
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Color.White, unfocusedBorderColor = Line, focusedLabelColor = Color.White, unfocusedLabelColor = Muted,
        focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White,
        focusedContainerColor = Raised, unfocusedContainerColor = Raised,
        focusedTrailingIconColor = Muted, unfocusedTrailingIconColor = Muted,
    )
    val shape = RoundedCornerShape(16.dp)
    if (secret && type == KeyboardType.Ascii) {
        // Imported keys stay masked. They are not passwords for an autofill provider to remember.
        AppField(
            value, onChange, singleLine = true, label = { Text(label) }, shape = shape, colors = colors,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            keyboardOptions = plainKeyboard(KeyboardType.Password, onDone), modifier = Modifier.fillMaxWidth(),
        )
    } else if (secret) PasswordField(value, onChange, label, new, onDone, shape, colors)
    else AppField(
        value, onChange, singleLine = true, label = { Text(label) }, shape = shape, colors = colors,
        // [type] Text is a name people see, so it keeps the usual capitals.
        keyboardOptions = if (type == KeyboardType.Text) KeyboardOptions(imeAction = if (onDone == null) ImeAction.Next else ImeAction.Go) else plainKeyboard(type, onDone),
        keyboardActions = whenDone(onDone),
        modifier = Modifier.fillMaxWidth().then(if (type == KeyboardType.Email) Modifier.semantics { contentType = ContentType.Username } else Modifier),
    )
}

@Composable
private fun Status(vm: FeedViewModel) {
    vm.authMessage?.let { Text(it, color = if (vm.authFailed) Color(0xFFFF6961) else Muted, fontSize = 14.sp) }
}
