package app.marumaru.ui.screens

import app.marumaru.ai.AiConfig
import app.marumaru.features.Draft
import app.marumaru.features.DraftPoll
import app.marumaru.features.Groups
import app.marumaru.features.ImageAttachment
import app.marumaru.features.Lang
import app.marumaru.model.Showcase
import app.marumaru.features.Social
import app.marumaru.features.Thread
import app.marumaru.features.VideoAttachment
import app.marumaru.model.Account
import app.marumaru.model.CwMode
import app.marumaru.model.Layout
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.TimeStyle
import app.marumaru.networks.private.networkName
import app.marumaru.networks.private.sourceName
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.time
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.private.PrivateNet
import app.marumaru.switchColors
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.theme.vec
import app.marumaru.ui.components.DropdownMenu
import app.marumaru.ui.components.padding
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import coil3.compose.AsyncImage
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source

private class PickedImage(val uri: Uri) {
    var alt by mutableStateOf("")
    var describing by mutableStateOf(false)
}

private class PollDraft {
    val options = mutableStateListOf("", "")
    var hours by mutableStateOf(24)
    var multiple by mutableStateOf(false)
}

/**
 * Write once, publish to any of your accounts. Threads-style: the text is the screen, everything else
 * (photos, video, poll, content warning, language, drafts) sits in a toolbar above the keyboard.
 * Also the reply, quote and edit screen.
 */
@Composable
fun ComposeScreen(
    vm: FeedViewModel,
    replyTo: Post?,
    quote: Post? = null,
    editing: Post? = null,
    bottom: PaddingValues = PaddingValues(),
    onClose: (() -> Unit)?,
    onAddAccount: () -> Unit,
    /** After a successful post from the Post tab: go to the feed to see it. */
    onPosted: (() -> Unit)? = null,
    /** A post in a group starts with its mention or community, from only the accounts that can reach it. */
    startText: String = "",
    startCommunity: String = "",
    only: Set<String>? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val choices = when {
        editing != null -> listOfNotNull(vm.owner(editing))
        // Any account that can reach the post: its own network's, or another fediverse account through federation.
        replyTo != null -> (listOfNotNull(Social.accountFor(replyTo, vm.accounts)) + Social.actors(replyTo, vm.accounts)).distinctBy { it.key }
        quote != null -> Social.quoters(quote, vm.accounts)
        only != null -> vm.accounts.filter { it.key in only }
        else -> vm.accounts
    }

    var text by rememberSaveable { mutableStateOf(editing?.text ?: startText) }
    var cwOn by rememberSaveable { mutableStateOf(editing?.cw != null) }
    var cw by rememberSaveable { mutableStateOf(editing?.cw.orEmpty()) }
    var title by rememberSaveable { mutableStateOf(editing?.title.orEmpty()) }
    var community by rememberSaveable { mutableStateOf(startCommunity) }
    // A new post goes out from all your accounts that can post.
    val everywhere = choices.filter { it.network != Network.PeerTube && (it.network != Network.Nostr || it.secret != null) }.map { it.key }.toSet().ifEmpty { choices.take(1).map { it.key }.toSet() }
    var selected by rememberSaveable {
        // A reply or quote goes out from one account (the best match).
        mutableStateOf(if (replyTo != null || quote != null || only != null) choices.take(1).map { it.key }.toSet() else everywhere)
    }
    // The group it's posted in, picked here: a Lemmy community, or a Friendica group or Hubzilla forum it mentions.
    var group by remember { mutableStateOf<Showcase?>(null) }
    var pickingGroup by remember { mutableStateOf(false) }
    val leaveGroup = {
        group?.let { g -> text = text.removePrefix(Groups.mention(g)) }
        if (group != null || community.isNotBlank()) selected = everywhere
        group = null; community = ""
    }
    val enterGroup: (Showcase) -> Unit = { s ->
        val lemmy = s.network == Network.Lemmy
        val from = Groups.joiners(s, choices).filter { !lemmy || it.network == Network.Lemmy }
        if (from.isEmpty()) vm.needAccount = "Post with a ${if (lemmy) "Lemmy" else Groups.joinableFrom(s)} account."
        else {
            leaveGroup()
            group = s
            if (lemmy) community = s.name.ifBlank { s.param } else text = Groups.mention(s) + text
            selected = from.map { it.key }.toSet()
        }
        pickingGroup = false
    }
    val images = remember { mutableStateListOf<PickedImage>() }
    // More posts after this one, each replying to the last: a thread.
    val parts = remember { mutableStateListOf<String>() }
    val partFocus = remember { FocusRequester() }
    var video by remember { mutableStateOf<Uri?>(null) }
    var poll by remember { mutableStateOf<PollDraft?>(null) }
    var lang by rememberSaveable { mutableStateOf<String?>(null) } // null = detect
    var detected by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var failures by remember { mutableStateOf(mapOf<String, String>()) }
    var showDrafts by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // Detect the language as you type, so posts are tagged correctly without asking.
    LaunchedEffect(text) {
        delay(600)
        detected = runCatching { Lang.detect(text) }.getOrNull()
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        uris.take(4 - images.size).forEach { images += PickedImage(it) }
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { video = it ?: video }

    val targets = choices.filter { it.key in selected }
    // Private networks with audiences: start on your own default there; changeable per post.
    val audiences = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val audienceTargets = if (replyTo != null || editing != null) emptyList() else targets.filter { it.network == Network.Private && PrivateNet.of(it).audiences.isNotEmpty() }
    LaunchedEffect(audienceTargets.map { it.key }) {
        audienceTargets.filter { it.key !in audiences }.forEach { a -> vm.defaultAudience(a)?.let { audiences[a.key] = it } }
    }
    val needsTitle = replyTo == null && editing == null && targets.any { it.network == Network.Lemmy || it.network == Network.PeerTube } ||
        (editing?.network == Network.Lemmy && editing.title != null)
    val draft = Draft(
        text = text, cw = cw.takeIf { cwOn }, images = images.map { ImageAttachment(ByteArray(0), it.alt) }, title = title, community = community,
        replyTo = replyTo, quote = quote, editing = editing, lang = lang ?: detected,
        poll = poll?.let { DraftPoll(it.options.toList(), it.hours, it.multiple) },
        video = video?.let { VideoAttachment(app.marumaru.net.RequestBody.EMPTY, "") },
        audiences = audiences.toMap(),
    )
    val blockers = targets.mapNotNull { a -> Social.blocker(a, draft)?.let { a to it } }
    val canThread = editing == null && targets.isNotEmpty() && targets.all { it.network in Social.threadable }
    val threadParts = if (canThread) parts.toList() else emptyList()
    val partIssues = threadParts.mapIndexedNotNull { i, t ->
        val limit = targets.minOfOrNull { Social.charLimit(it.network) } ?: Int.MAX_VALUE
        when {
            t.isBlank() -> "Part ${i + 2} is empty"
            Social.length(t) > limit -> "Part ${i + 2} is too long"
            else -> null
        }
    }
    val ready = targets.isNotEmpty() && blockers.isEmpty() && partIssues.isEmpty() && !sending
    val hasContent = text.isNotBlank() || title.isNotBlank()

    // Leaving with something written keeps it as a draft (new posts only).
    val keep by rememberUpdatedState { if (!sent && hasContent && replyTo == null && editing == null) vm.saveDraft(FeedViewModel.SavedDraft(text, cw, title, community)) }
    DisposableEffect(Unit) { onDispose { keep() } }

    val send: () -> Unit = {
        sending = true
        failures = emptyMap()
        scope.launch {
            val prepared = try {
                withContext(Dispatchers.IO) {
                    draft.copy(
                        images = images.map { ImageAttachment(prepareImage(ctx, it.uri), it.alt) },
                        video = video?.let { videoBody(ctx, it) },
                    )
                }
            } catch (e: Exception) {
                vm.message = "Couldn't read that file: ${e.friendly}"
                sending = false
                return@launch
            }
            val failed = vm.publish(prepared, targets, threadParts)
            failures = failed
            sending = false
            if (failed.isEmpty()) {
                sent = true
                vm.message = when {
                    editing != null -> "Saved."
                    targets.size == 1 -> "Posted to ${networkName(targets[0].network, targets[0].host)}."
                    else -> "Posted to ${targets.size} accounts."
                }
                text = ""; cw = ""; cwOn = false; title = ""; community = ""; images.clear(); video = null; poll = null; parts.clear()
                onClose?.invoke()
                onPosted?.invoke()
            }
        }
    }

    // consumeWindowInsets: the nav bar padding counts toward the keyboard's, so the toolbar sits right on the keyboard.
    Column(Modifier.fillMaxSize().padding(bottom).consumeWindowInsets(bottom).background(MaterialTheme.colorScheme.background)) {
        // Top bar: Cancel · title · Drafts
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(96.dp)) { if (onClose != null) TextButton(onClick = onClose) { Text("Cancel", color = MaterialTheme.colorScheme.onSurface) } }
            Text(
                when {
                    editing != null -> "Edit post"
                    replyTo != null -> "Reply"
                    quote != null -> "Quote"
                    parts.isNotEmpty() && canThread -> "New thread"
                    else -> "New post"
                },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Box(Modifier.width(96.dp), contentAlignment = Alignment.CenterEnd) {
                if (replyTo == null && editing == null && vm.drafts.isNotEmpty()) {
                    TextButton(onClick = { showDrafts = true }) { Text("Drafts ${vm.drafts.size}", color = MaterialTheme.colorScheme.onSurface) }
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp)

        if (choices.isEmpty()) {
            EmptyScreen(
                when {
                    replyTo != null -> "Add a ${replyTo.sourceName} account to reply to this."
                    quote != null -> "Add an account to quote this."
                    else -> "Add an account to start posting."
                },
                actions = listOf(EmptyScreenAction("Add account", Ix.UserAdd.vec(), onAddAccount)),
            )
            return@Column
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            replyTo?.let { p ->
                CompositionLocalProvider(LocalPostEnv provides rememberPostEnv(vm, vm.view.display.copy(layout = Layout.Compact), CwMode.Show)) { CompactPost(p) }
                HorizontalDivider(thickness = 0.5.dp)
            }

            val threadLine = MaterialTheme.colorScheme.outlineVariant
            Row(
                Modifier.threadLine(threadLine, down = canThread).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccountStack(vm, targets.ifEmpty { choices.take(1) })
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Where it goes: tap an account to include or leave it out.
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        choices.forEach { a ->
                            val on = a.key in selected
                            Row(
                                Modifier.clip(CircleShape)
                                    .border(0.5.dp, if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable(enabled = choices.size > 1, onClickLabel = if (on) "Don't post to ${a.handle}" else "Also post to ${a.handle}") {
                                        selected = if (on) selected - a.key else selected + a.key
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                NetworkLogo(a.network, Modifier.size(14.dp), if (on) a.network.tint else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(a.handle, style = MaterialTheme.typography.labelMedium, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }

                    audienceTargets.forEach { a ->
                        val options = PrivateNet.of(a).audiences
                        var open by remember { mutableStateOf(false) }
                        Box {
                            Row(
                                Modifier.clip(CircleShape).border(0.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable(onClickLabel = "Choose who sees this on ${PrivateNet.of(a).name}") { open = true }.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Ix.People.vec(), null, Modifier.size(14.dp))
                                Text(
                                    (if (audienceTargets.size > 1) PrivateNet.of(a).name + ": " else "") + (options.firstOrNull { it.id == audiences[a.key] }?.label ?: "…"),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Icon(Ix.ChevronDown.vec(), null, Modifier.size(14.dp))
                            }
                            androidx.compose.material3.DropdownMenu(open, { open = false }) {
                                options.forEach { o -> androidx.compose.material3.DropdownMenuItem(text = { Text(o.label) }, onClick = { audiences[a.key] = o.id; open = false }) }
                            }
                        }
                    }
                    if (needsTitle) {
                        Plain(title, { title = it }, "Title", MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    if (replyTo == null && editing == null && quote == null) {
                        val chosen = group?.title ?: community.ifBlank { null }
                        Row(
                            Modifier.clip(CircleShape).border(0.5.dp, if (chosen != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable(onClickLabel = "Choose group") { pickingGroup = true }.padding(start = 10.dp, end = if (chosen != null) 4.dp else 10.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Ix.People.vec(), null, Modifier.size(14.dp))
                            Text(chosen ?: "Group", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (chosen != null) Icon(Ix.Close.vec(), "Leave group", Modifier.size(18.dp).clip(CircleShape).clickable { leaveGroup() })
                        }
                    }
                    if (cwOn) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Ix.Danger.vec(), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Plain(cw, { cw = it }, "Content warning", MaterialTheme.typography.bodyMedium)
                        }
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = 22.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Post text" },
                        decorationBox = { inner ->
                            Box {
                                if (text.isEmpty()) Text(
                                    when { replyTo != null -> "Reply to ${replyTo.author}…"; quote != null -> "Add a comment…"; else -> "What's new?" },
                                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                inner()
                            }
                        },
                    )

                    if (images.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            images.forEach { img ->
                                Box(Modifier.size(width = 140.dp, height = 180.dp).clip(RoundedCornerShape(12.dp))) {
                                    AsyncImage(img.uri, img.alt.ifBlank { null }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                                    IconButton(onClick = { images.remove(img) }, modifier = Modifier.align(Alignment.TopEnd)) {
                                        Icon(Ix.Close.vec(), "Remove photo", tint = Color.White, modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape))
                                    }
                                }
                            }
                        }
                        // Descriptions are typed right here, one full-width line per photo, for people using screen readers.
                        images.forEachIndexed { i, img ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)).padding(8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AsyncImage(img.uri, null, contentScale = ContentScale.Crop, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)))
                                val describeWith: (AiConfig) -> Unit = { cfg ->
                                    img.describing = true
                                    scope.launch {
                                        val bytes = runCatching { withContext(Dispatchers.IO) { prepareImage(ctx, img.uri, 1_500_000) } }.getOrNull()
                                        val text = bytes?.let { vm.describeImage(it, cfg) }
                                        if (text != null) img.alt = text
                                        img.describing = false
                                    }
                                }
                                val describe: (() -> Unit)? = if (!vm.ai.ready) null else ({ describeWith(vm.ai) })
                                BasicTextField(
                                    value = img.alt,
                                    onValueChange = { img.alt = it },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                                    modifier = Modifier.weight(1f).padding(top = 8.dp).semantics { contentDescription = "Description of photo ${i + 1}" },
                                    enabled = !img.describing,
                                    decorationBox = { inner ->
                                        Box {
                                            if (img.alt.isEmpty()) Text(
                                                if (img.describing) "Writing a description…" else if (images.size == 1) "Describe this photo" else "Describe photo ${i + 1}",
                                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            inner()
                                        }
                                    },
                                )
                                describe?.let { go ->
                                    if (img.describing) CircularProgressIndicator(Modifier.padding(6.dp).size(20.dp), strokeWidth = 2.dp)
                                    else {
                                        // Tap: the default provider. Long-press: pick another one you've set up.
                                        var pick by remember { mutableStateOf(false) }
                                        Box(
                                            Modifier.size(32.dp).clip(CircleShape).combinedClickable(
                                                onClickLabel = "Describe with ${vm.ai.title}",
                                                onLongClickLabel = "Choose AI provider",
                                                onClick = go,
                                                onLongClick = { if (vm.readyAi.size > 1) pick = true },
                                            ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Ix.Magic.vec(), "Describe with AI", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                                            DropdownMenu(pick, { pick = false }) {
                                                vm.readyAi.forEach { c -> DropdownMenuItem(text = { Text(c.title) }, onClick = { pick = false; describeWith(c) }) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    video?.let { uri ->
                        Row(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Ix.Video.vec(), null, Modifier.size(18.dp))
                            Text(fileName(ctx, uri) ?: "Video", Modifier.padding(horizontal = 8.dp).weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { video = null }) { Icon(Ix.Close.vec(), "Remove video") }
                        }
                    }
                    poll?.let { PollEditor(it) { poll = null } }
                    quote?.let { q ->
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))) {
                            CompositionLocalProvider(LocalPostEnv provides rememberPostEnv(vm, vm.view.display.copy(layout = Layout.Compact), CwMode.Show)) { CompactPost(q) }
                        }
                    }
                }
            }

            if (canThread) {
                parts.forEachIndexed { i, part ->
                    Row(
                        Modifier.threadLine(threadLine, up = true, down = true).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AccountStack(vm, targets)
                        BasicTextField(
                            value = part,
                            onValueChange = { parts[i] = it },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = 22.sp),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                            modifier = Modifier.weight(1f).padding(top = 8.dp).let { if (i == parts.lastIndex) it.focusRequester(partFocus) else it }
                                .semantics { contentDescription = "Thread post ${i + 2}" },
                            decorationBox = { inner ->
                                Box {
                                    if (part.isEmpty()) Text("Say more…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    inner()
                                }
                            },
                        )
                        IconButton(onClick = { parts.removeAt(i) }) { Icon(Ix.Close.vec(), "Remove post ${i + 2}", Modifier.size(18.dp)) }
                    }
                }
                LaunchedEffect(parts.size) { if (parts.isNotEmpty()) runCatching { partFocus.requestFocus() } }
                Row(
                    Modifier.fillMaxWidth().threadLine(threadLine, up = true).clickable(onClickLabel = "Add another post to this thread") { parts.add("") }
                        .padding(start = 25.dp, top = 4.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(21.dp),
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
                    Text("Add to thread", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Requirements only show once you've started, so an empty composer isn't covered in red.
            (blockers.filter { hasContent || images.isNotEmpty() || video != null }.map { (a, why) -> "${a.handle}: $why" } + partIssues + failures.map { (k, why) -> "${choices.firstOrNull { it.key == k }?.handle ?: k}: $why" }).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 64.dp, end = 16.dp, bottom = 2.dp))
            }
            Spacer(Modifier.height(24.dp))
        }

        // The toolbar rides on top of the keyboard.
        HorizontalDivider(thickness = 0.5.dp)
        Row(
            Modifier.fillMaxWidth().imePadding().windowInsetsPadding(if (onClose != null) WindowInsets.navigationBars else WindowInsets(0)).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val photosOk = editing == null && video == null && images.size < 4
            Tool(Ix.GalleryAdd, "Add photos", photosOk) { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            if (targets.any { it.network == Network.PeerTube } && replyTo == null) Tool(Ix.Video, "Add video", editing == null && images.isEmpty()) {
                pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }
            if (targets.any { it.network == Network.Mastodon || it.network == Network.Misskey } && editing == null) {
                Tool(Ix.Chart, if (poll == null) "Add poll" else "Remove poll", true, active = poll != null) { poll = if (poll == null) PollDraft() else null }
            }
            Tool(Ix.Danger, if (cwOn) "Remove content warning" else "Add content warning", true, active = cwOn) { cwOn = !cwOn }
            LanguageTool(lang, detected) { lang = it }
            Spacer(Modifier.weight(1f))
            CharCounter(text, targets)
            Button(
                onClick = send, enabled = ready,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface),
                contentPadding = PaddingValues(horizontal = 18.dp),
                modifier = Modifier.padding(start = 8.dp, end = 8.dp).height(36.dp),
            ) {
                if (sending) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.surface)
                else Text(if (editing != null) "Save" else "Post", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (pickingGroup) GroupPicker(vm, onPick = enterGroup, onDismiss = { pickingGroup = false })

    if (showDrafts) {
        AlertDialog(
            onDismissRequest = { showDrafts = false },
            title = { Text("Drafts") },
            text = {
                LazyColumn {
                    items(vm.drafts, key = { it.savedAt }) { d ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                keep()
                                text = d.text; cw = d.cw; cwOn = d.cw.isNotBlank(); title = d.title; community = d.community
                                vm.deleteDraft(d)
                                showDrafts = false
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                if (d.title.isNotBlank()) Text(d.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(d.text.ifBlank { "(no text)" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(timeLabel(kotlin.time.Instant.fromEpochMilliseconds(d.savedAt), TimeStyle.Relative), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { vm.deleteDraft(d) }) { Icon(Ix.Trash.vec(), "Delete draft") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDrafts = false }) { Text("Close") } },
        )
    }
}

/** Where a new post goes: your groups first; typing searches every Lemmy, Friendica and Hubzilla group. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun GroupPicker(vm: FeedViewModel, onPick: (Showcase) -> Unit, onDismiss: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    val mine = remember { vm.postableGroupNetworks.flatMap { vm.myGroups(it) } }
    var found by remember { mutableStateOf<List<Showcase>?>(null) }
    LaunchedEffect(q) {
        found = null
        if (q.isBlank()) return@LaunchedEffect
        delay(400)
        val term = q.trim().removePrefix("!").removePrefix("c/").removePrefix("@")
        val results = vm.searchGroups(term)
        // A community typed in full (name@server) can be posted to even when search doesn't know it yet.
        val typed = term.takeIf { Regex("""[\w.-]+@[\w.-]+\.\w+""").matches(it) && results.none { r -> r.name.equals(it, true) } }
            ?.let { Showcase(Network.Lemmy, "community", it, it.substringAfter('@'), it, "c/$it", null, it) }
        found = (listOfNotNull(typed) + results).filterNot(vm.filter::hidesShowcase)
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            OutlinedTextField(
                q, { q = it }, singleLine = true, placeholder = { Text("Search") },
                leadingIcon = { Icon(Ix.Search.vec(), null, Modifier.size(20.dp)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val list = if (q.isBlank()) mine else found
            when {
                list == null -> Loading(Modifier.fillMaxWidth().padding(24.dp))
                list.isEmpty() -> Text(
                    if (q.isBlank()) "Search for a group." else "No groups found.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
                else -> androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
                    items(list.size, key = { "${list[it].network}:${list[it].param}" }) { i -> ShowcaseRow(list[i]) { onPick(list[i]) } }
                }
            }
        }
    }
}

@Composable
private fun Plain(value: String, onChange: (String) -> Unit, hint: String, style: TextStyle) = BasicTextField(
    value = value, onValueChange = onChange, singleLine = true,
    textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
    cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
    modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
    decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() } },
)

@Composable
private fun Tool(icon: Int, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) =
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon.vec(), label, Modifier.size(22.dp), tint = when {
            !enabled -> MaterialTheme.colorScheme.outline
            active -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        })
    }

/** Language of the post: detected as you type, or picked. */
@Composable
private fun LanguageTool(picked: String?, detected: String?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shown = picked ?: detected
    Box {
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Post language: " + (shown?.let(Lang::name) ?: "automatic") },
            ) {
                Icon(Ix.Language.vec(), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                shown?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        DropdownMenu(open, { open = false }, Modifier.height(360.dp)) {
            DropdownMenuItem(text = { Text("Detect automatically" + (detected?.let { " (${Lang.name(it)})" } ?: "")) }, onClick = { onPick(null); open = false })
            Lang.all.forEach { code -> DropdownMenuItem(text = { Text(Lang.name(code)) }, onClick = { onPick(code); open = false }) }
        }
    }
}

/** Characters left on the strictest network you're posting to. */
@Composable
private fun CharCounter(text: String, targets: List<Account>) {
    val n = targets.map { it.network }.minByOrNull { Social.charLimit(it) } ?: return
    val left = Social.charLimit(n) - Social.length(text)
    if (left > 100) return
    Text(
        left.toString(),
        style = MaterialTheme.typography.labelLarge,
        color = if (left < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { contentDescription = "$left characters left on ${n.label}" },
    )
}

@Composable
private fun PollEditor(poll: PollDraft, onRemove: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        poll.options.forEachIndexed { i, o ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)) {
                    Plain(o, { poll.options[i] = it }, "Choice ${i + 1}", MaterialTheme.typography.bodyMedium)
                }
                if (poll.options.size > 2) IconButton(onClick = { poll.options.removeAt(i) }) { Icon(Ix.Close.vec(), "Remove choice ${i + 1}", Modifier.size(18.dp)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (poll.options.size < 4) TextButton(onClick = { poll.options += "" }) { Text("Add choice") }
            Spacer(Modifier.weight(1f))
            var open by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { open = true }) { Text(if (poll.hours < 24) "${poll.hours} h" else "${poll.hours / 24} d") }
                DropdownMenu(open, { open = false }) {
                    listOf(1, 6, 24, 72, 168).forEach { h -> DropdownMenuItem(text = { Text(if (h < 24) "$h hours" else "${h / 24} days") }, onClick = { poll.hours = h; open = false }) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Allow several choices", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(poll.multiple, { poll.multiple = it }, colors = switchColors())
        }
        TextButton(onClick = onRemove) { Text("Remove poll", color = MaterialTheme.colorScheme.error) }
    }
}

private fun fileName(ctx: Context, uri: Uri): String? =
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

/** Streams the picked video straight from storage into the upload. */
private fun videoBody(ctx: Context, uri: Uri): VideoAttachment {
    val type = ctx.contentResolver.getType(uri) ?: "video/mp4"
    val size = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L } ?: -1L
    val body = object : RequestBody() {
        override fun contentType() = type.toMediaTypeOrNull()
        override fun contentLength() = size
        override fun writeTo(sink: BufferedSink) {
            ctx.contentResolver.openInputStream(uri)!!.source().use { sink.writeAll(it) }
        }
    }
    return VideoAttachment(app.marumaru.net.RequestBody(type, native = body), fileName(ctx, uri) ?: "video.mp4")
}

/**
 * Re-encodes a picked photo as JPEG under [maxBytes] (Bluesky's blob limit is about 1 MB),
 * scaling the long edge to at most 2048 px. Also strips EXIF, including location.
 */
internal fun prepareImage(ctx: Context, uri: Uri, maxBytes: Int = 950_000): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
    val bitmap = ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?: error("unsupported image")
    var quality = 90
    while (true) {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (out.size() <= maxBytes || quality <= 40) return out.toByteArray()
        quality -= 10
    }
}

/** The accounts you're posting as: their profile pictures overlapping, each with its network badge. */
@Composable
private fun AccountStack(vm: FeedViewModel, accounts: List<Account>) {
    val shown = accounts.take(4)
    Box(Modifier.size(width = (36 + 16 * (shown.size - 1)).dp, height = 36.dp).semantics(mergeDescendants = true) {
        contentDescription = "Posting as " + accounts.joinToString { it.handle }
    }) {
        shown.forEachIndexed { i, a ->
            Box(Modifier.padding(start = (16 * i).dp).size(36.dp)) {
                val url = vm.avatars[a.key]
                if (url != null) {
                    AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape).border(2.dp, MaterialTheme.colorScheme.background, CircleShape).background(a.network.tint))
                } else {
                    Box(Modifier.fillMaxSize().border(2.dp, MaterialTheme.colorScheme.background, CircleShape).clip(CircleShape)) { NetworkMark(a.network, 36) }
                }
                if (url != null) NetworkBadge(a.network, Modifier.align(Alignment.BottomEnd).padding(0.dp))
            }
        }
    }
}

/** The thread line through the avatar column: [up] into this row's avatar, [down] out of it. */
private fun Modifier.threadLine(color: Color, up: Boolean = false, down: Boolean = false) = drawBehind {
    val x = 34.dp.toPx()
    val w = 2.dp.toPx()
    if (up) drawLine(color, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, 2.dp.toPx()), w)
    if (down) drawLine(color, androidx.compose.ui.geometry.Offset(x, 54.dp.toPx()), androidx.compose.ui.geometry.Offset(x, size.height), w)
}
