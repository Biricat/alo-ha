package app.marumaru

import app.marumaru.mihon.BottomSheet

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.IO
import org.jetbrains.compose.resources.DrawableResource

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class PickedImage(val file: PickedFile) {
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
/** Networks whose posts can go into a group or community. */
private val groupNetworks = setOf(Network.Lemmy, Network.Friendica, Network.Hubzilla, Network.Mastodon, Network.Misskey)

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
    var video by remember { mutableStateOf<PickedFile?>(null) }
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

    val pickImages = rememberPicker(PickKind.Images, 4) { files -> files.take(4 - images.size).forEach { images += PickedImage(it) } }
    val pickVideo = rememberPicker(PickKind.Video, 1) { files -> video = files.firstOrNull() ?: video }

    val targets = choices.filter { it.key in selected }
    // Private networks with audiences: posts go to your own default there (no picker).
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
        video = video?.let { VideoAttachment(Upload("video/mp4", ByteArray(0)), "") },
        audiences = audiences.toMap(),
    )
    val blockers = targets.mapNotNull { a -> Social.blocker(a, draft)?.let { a to it } }
    val canThread = editing == null && targets.isNotEmpty() && targets.all { Social.threadable(it.network) }
    val threadParts = if (canThread) parts.toList() else emptyList()
    val partIssues = threadParts.mapIndexedNotNull { i, t ->
        val limit = targets.minOfOrNull { Social.charLimit(it.network) } ?: Int.MAX_VALUE
        when {
            t.isBlank() -> stringResource(Res.string.part_is_empty, (i + 2).toString())
            Social.length(t) > limit -> stringResource(Res.string.part_is_too_long, (i + 2).toString())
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
                        images = images.map { ImageAttachment(prepareImage(it.file), it.alt) },
                        video = video?.let { VideoAttachment(Upload(it.type, it.size, it.open), it.name ?: "video.mp4") },
                    )
                }
            } catch (e: Exception) {
                vm.say(Res.string.couldn_t_read_that_file, (e.friendly).toString())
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
    // Pictures and videos dropped onto the composer (computers) are attached like picked ones.
    val dropped = Modifier.dropFiles { files ->
        files.filter { it.type.startsWith("image/") }.take(4 - images.size).forEach { images += PickedImage(it) }
        files.firstOrNull { it.type.startsWith("video/") }?.let { video = it }
    }
    Column(Modifier.fillMaxSize().then(dropped).padding(bottom).consumeWindowInsets(bottom).background(MaterialTheme.colorScheme.background)) {
        // Top bar: Cancel · title · Drafts
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(96.dp)) { if (onClose != null) TextButton(onClick = onClose) { Text(stringResource(Res.string.cancel), color = MaterialTheme.colorScheme.onSurface) } }
            Text(
                when {
                    editing != null -> stringResource(Res.string.edit_post)
                    replyTo != null -> stringResource(Res.string.reply)
                    quote != null -> stringResource(Res.string.quote)
                    parts.isNotEmpty() && canThread -> stringResource(Res.string.new_thread)
                    else -> stringResource(Res.string.new_post)
                },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Box(Modifier.width(96.dp), contentAlignment = Alignment.CenterEnd) {
                if (replyTo == null && editing == null && vm.drafts.isNotEmpty()) {
                    TextButton(onClick = { showDrafts = true }) { Text(stringResource(Res.string.drafts_2, (vm.drafts.size).toString()), color = MaterialTheme.colorScheme.onSurface) }
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp)

        if (choices.isEmpty()) {
            EmptyScreen(
                when {
                    replyTo != null -> stringResource(Res.string.add_a_account_to_reply_to_this, (replyTo.sourceName).toString())
                    quote != null -> stringResource(Res.string.add_an_account_to_quote_this)
                    else -> stringResource(Res.string.add_an_account_to_start_posting)
                },
                actions = listOf(EmptyScreenAction(stringResource(Res.string.add_account), Ix.UserAdd.vec(), onAddAccount)),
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
                                    .clickable(enabled = choices.size > 1, onClickLabel = if (on) stringResource(Res.string.don_t_post_to, (a.handle).toString()) else stringResource(Res.string.also_post_to, (a.handle).toString())) {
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

                    if (needsTitle) {
                        Plain(title, { title = it }, stringResource(Res.string.title), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    // Only networks that have groups: posting in one reaches it as a community or a mention.
                    if (replyTo == null && editing == null && quote == null && (community.isNotBlank() || targets.any { it.network in groupNetworks })) {
                        val chosen = group?.title ?: community.ifBlank { null }
                        Row(
                            Modifier.clip(CircleShape).border(0.5.dp, if (chosen != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable(onClickLabel = stringResource(Res.string.choose_group)) { pickingGroup = true }.padding(start = 10.dp, end = if (chosen != null) 4.dp else 10.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Ix.People.vec(), null, Modifier.size(14.dp))
                            Text(chosen ?: stringResource(Res.string.group), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (chosen != null) Icon(Ix.Close.vec(), stringResource(Res.string.leave_group), Modifier.size(18.dp).clip(CircleShape).clickable { leaveGroup() })
                        }
                    }
                    if (cwOn) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Ix.Danger.vec(), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Plain(cw, { cw = it }, stringResource(Res.string.content_warning), MaterialTheme.typography.bodyMedium)
                        }
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = 22.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).describedAs(stringResource(Res.string.post_text)),
                        decorationBox = { inner ->
                            Box {
                                if (text.isEmpty()) Text(
                                    when { replyTo != null -> stringResource(Res.string.reply_to_2, (replyTo.author).toString()); quote != null -> stringResource(Res.string.add_a_comment); else -> stringResource(Res.string.what_s_new) },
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
                                    AsyncImage(img.file.preview, img.alt.ifBlank { null }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                                    IconButton(onClick = { images.remove(img) }, modifier = Modifier.align(Alignment.TopEnd)) {
                                        Icon(Ix.Close.vec(), stringResource(Res.string.remove_photo), tint = Color.White, modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape))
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
                                AsyncImage(img.file.preview, null, contentScale = ContentScale.Crop, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)))
                                val describeWith: (AiConfig) -> Unit = { cfg ->
                                    img.describing = true
                                    scope.launch {
                                        val bytes = runCatching { prepareImage(img.file, 1_500_000) }.getOrNull()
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
                                    modifier = Modifier.weight(1f).padding(top = 8.dp).describedAs(stringResource(Res.string.description_of_photo, (i + 1).toString())),
                                    enabled = !img.describing,
                                    decorationBox = { inner ->
                                        Box {
                                            if (img.alt.isEmpty()) Text(
                                                if (images.size == 1) stringResource(Res.string.describe_this_photo) else stringResource(Res.string.describe_photo, (i + 1).toString()),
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
                                                onClickLabel = stringResource(Res.string.describe_with, (vm.ai.title).toString()),
                                                onLongClickLabel = stringResource(Res.string.choose_ai_provider),
                                                onClick = go,
                                                onLongClick = { if (vm.readyAi.size > 1) pick = true },
                                            ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Ix.Magic.vec(), stringResource(Res.string.describe_with_ai), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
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
                            Text(uri.name ?: stringResource(Res.string.video), Modifier.padding(horizontal = 8.dp).weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { video = null }) { Icon(Ix.Close.vec(), stringResource(Res.string.remove_video)) }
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
                                .describedAs(stringResource(Res.string.thread_post, (i + 2).toString())),
                            decorationBox = { inner ->
                                Box {
                                    if (part.isEmpty()) Text(stringResource(Res.string.say_more), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    inner()
                                }
                            },
                        )
                        IconButton(onClick = { parts.removeAt(i) }) { Icon(Ix.Close.vec(), stringResource(Res.string.remove_post, (i + 2).toString()), Modifier.size(18.dp)) }
                    }
                }
                LaunchedEffect(parts.size) { if (parts.isNotEmpty()) runCatching { partFocus.requestFocus() } }
                Row(
                    Modifier.fillMaxWidth().threadLine(threadLine, up = true).clickable(onClickLabel = stringResource(Res.string.add_another_post_to_this_thread)) { parts.add("") }
                        .padding(start = 25.dp, top = 4.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(21.dp),
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
                    Text(stringResource(Res.string.add_to_thread), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            Tool(Ix.GalleryAdd, stringResource(Res.string.add_photos), photosOk) { pickImages() }
            if (targets.any { it.network == Network.PeerTube } && replyTo == null) Tool(Ix.Video, stringResource(Res.string.add_video), editing == null && images.isEmpty()) {
                pickVideo()
            }
            if (targets.any { it.network == Network.Mastodon || it.network == Network.Misskey } && editing == null) {
                Tool(Ix.Chart, if (poll == null) stringResource(Res.string.add_poll) else stringResource(Res.string.remove_poll), true, active = poll != null) { poll = if (poll == null) PollDraft() else null }
            }
            Tool(Ix.Danger, if (cwOn) stringResource(Res.string.remove_content_warning) else stringResource(Res.string.add_content_warning), true, active = cwOn) { cwOn = !cwOn }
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
                else Text(if (editing != null) stringResource(Res.string.save) else stringResource(Res.string.post), fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (pickingGroup) GroupPicker(vm, onPick = enterGroup, onDismiss = { pickingGroup = false })

    if (showDrafts) {
        AlertDialog(
            onDismissRequest = { showDrafts = false },
            title = { Text(stringResource(Res.string.drafts)) },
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
                            IconButton(onClick = { vm.deleteDraft(d) }) { Icon(Ix.Trash.vec(), stringResource(Res.string.delete_draft)) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDrafts = false }) { Text(stringResource(Res.string.close)) } },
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
        val typed = term.takeIf { fullAddress.matches(it) && results.none { r -> r.name.equals(it, true) } }
            ?.let { Showcase(Network.Lemmy, "community", it, it.substringAfter('@'), it, "c/$it", null, it) }
        found = (listOfNotNull(typed) + results).filterNot(vm.filter::hidesShowcase)
    }
    BottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            OutlinedTextField(
                q, { q = it }, singleLine = true, placeholder = { Text(stringResource(Res.string.search)) },
                leadingIcon = { Icon(Ix.Search.vec(), null, Modifier.size(20.dp)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val list = if (q.isBlank()) mine else found
            when {
                list == null -> Loading(Modifier.fillMaxWidth().padding(24.dp))
                list.isEmpty() -> Text(
                    if (q.isBlank()) stringResource(Res.string.search_for_a_group) else stringResource(Res.string.no_groups_found),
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
private fun Tool(icon: DrawableResource, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) =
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
                modifier = Modifier.describedAs(stringResource(Res.string.post_language) + (shown?.let(Lang::name) ?: "automatic"), merge = true),
            ) {
                Icon(Ix.Language.vec(), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                shown?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        DropdownMenu(open, { open = false }, Modifier.height(360.dp)) {
            DropdownMenuItem(text = { Text(stringResource(Res.string.detect_automatically) + (detected?.let { " (${Lang.name(it)})" } ?: "")) }, onClick = { onPick(null); open = false })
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
        modifier = Modifier.describedAs(stringResource(Res.string.characters_left_on, (left).toString(), (n.label).toString())),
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
                    Plain(o, { poll.options[i] = it }, stringResource(Res.string.choice, (i + 1).toString()), MaterialTheme.typography.bodyMedium)
                }
                if (poll.options.size > 2) IconButton(onClick = { poll.options.removeAt(i) }) { Icon(Ix.Close.vec(), stringResource(Res.string.remove_choice, (i + 1).toString()), Modifier.size(18.dp)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (poll.options.size < 4) TextButton(onClick = { poll.options += "" }) { Text(stringResource(Res.string.add_choice)) }
            Spacer(Modifier.weight(1f))
            var open by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { open = true }) { Text(if (poll.hours < 24) "${poll.hours} h" else "${poll.hours / 24} d") }
                DropdownMenu(open, { open = false }) {
                    listOf(1, 6, 24, 72, 168).forEach { h -> DropdownMenuItem(text = { Text(if (h < 24) stringResource(Res.string.hours, (h).toString()) else stringResource(Res.string.days, (h / 24).toString())) }, onClick = { poll.hours = h; open = false }) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.allow_several_choices), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(poll.multiple, { poll.multiple = it }, colors = switchColors())
        }
        TextButton(onClick = onRemove) { Text(stringResource(Res.string.remove_poll), color = MaterialTheme.colorScheme.error) }
    }
}

/** The accounts you're posting as: their profile pictures overlapping, each with its network badge. */
@Composable
private fun AccountStack(vm: FeedViewModel, accounts: List<Account>) {
    val shown = accounts.take(4)
    Box(Modifier.size(width = (36 + 16 * (shown.size - 1)).dp, height = 36.dp).describedAs(stringResource(Res.string.posting_as) + accounts.joinToString { it.handle }, merge = true)) {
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

// Compiled once, not on every call.
private val fullAddress = Regex("""[\w.-]+@[\w.-]+\.\w+""")
