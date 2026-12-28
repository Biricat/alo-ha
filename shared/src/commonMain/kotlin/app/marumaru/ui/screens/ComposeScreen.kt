package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.ui.text.isolateHandle
import app.marumaru.platform.localizedInteger
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.components.AdaptiveSheet
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.marumaru.ui.components.AppSwitch
import app.marumaru.ui.components.AppField
import app.marumaru.ui.components.MenuArrow
import app.marumaru.ui.components.rememberTyped
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.selection.selectable
import app.marumaru.ui.components.LocalRouteEntering
import app.marumaru.ui.platform.BackHandler
import app.marumaru.ui.components.RadioMark
import app.marumaru.model.publicNetworks
import app.marumaru.networks.private.NetAudience
import app.marumaru.features.PostOptions
import androidx.compose.runtime.collectAsState
import app.marumaru.features.Limits
import app.marumaru.ui.components.Portrait
import app.marumaru.ui.theme.mainText
import kotlinx.coroutines.IO
import app.marumaru.ui.platform.fileName
import app.marumaru.ui.platform.videoAttachment
import app.marumaru.ui.platform.prepareImage
import app.marumaru.ui.platform.pickedSize
import app.marumaru.features.MediaFit
import app.marumaru.ui.platform.rememberPicker
import app.marumaru.ui.platform.PickKind
import app.marumaru.ui.platform.PickedFile
import app.marumaru.ui.platform.withinLimit
import androidx.compose.ui.graphics.vector.ImageVector
import app.marumaru.features.Draft
import app.marumaru.features.DraftPoll
import app.marumaru.platform.nowMillis
import app.marumaru.ui.platform.canReadAttachment
import app.marumaru.ui.state.DraftPhoto
import app.marumaru.ui.state.SavedDraft
import app.marumaru.ui.state.draftAudiences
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
import app.marumaru.net.send
import app.marumaru.net.time
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.ui.theme.switchColors
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.tint
import app.marumaru.ui.components.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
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
import app.marumaru.ui.components.ActionDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import app.marumaru.ui.components.ActivityIndicator
import app.marumaru.ui.components.Menu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.marumaru.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.MutableState
import app.marumaru.net.json
import kotlinx.serialization.encodeToString
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import app.marumaru.ui.components.menuTrigger
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.hintText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class PickedImage(val file: PickedFile) {
    var alt by mutableStateOf("")
}

internal fun photoSlots(
    targets: List<Account>, replying: Boolean, attached: Int,
    limit: (Account, Boolean) -> Int = PostOptions::photos,
): Int {
    val capacity = targets.minOfOrNull { limit(it, replying) } ?: 4
    return (capacity - attached).coerceAtLeast(0)
}

// Keep the group and its editable mention together when Android recreates the screen.
private val GroupSaver = Saver<MutableState<Showcase?>, String>(
    save = { json.encodeToString(it.value) },
    restore = { mutableStateOf(json.decodeFromString<Showcase?>(it)) },
)

private class PollDraft {
    val options = mutableStateListOf("", "")
    var hours by mutableStateOf(24)
    var multiple by mutableStateOf(false)
    fun snapshot() = DraftPoll(options.toList(), hours, multiple)
}

/** Pause or disposal can run after a picker callback but before the next composition. */
internal fun draftAutosave(
    startText: String,
    current: () -> SavedDraft?,
    save: (SavedDraft) -> Unit,
    delete: (SavedDraft) -> Unit,
): () -> Unit = {
    current()?.let { draft ->
        val written = draft.text.isNotBlank() && draft.text.trim() != startText.trim()
        if (written || draft.title.isNotBlank() || draft.cw.isNotBlank() || draft.hasMedia || draft.parts.any { it.isNotBlank() }) save(draft)
        else delete(draft)
    }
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
    onClose: () -> Unit,
    onAddAccount: () -> Unit,
    /** After an edit was confirmed. */
    onPosted: (() -> Unit)? = null,
    /** A post in a group starts with its mention or community, from only the accounts that can reach it. */
    startText: String = "",
    startCommunity: String = "",
    startGroup: Showcase? = null,
    only: Set<String>? = null,
    /** Opened to add a photo: the picker comes up right away. */
    photos: Boolean = false,
    draftId: Long? = null,
) {
    val restored = remember {
        if (draftId != null) vm.drafts.firstOrNull { it.savedAt == draftId } else replyTo?.let(vm::replyDraft)
    }
    val savedAt = rememberSaveable { restored?.savedAt ?: draftId ?: nowMillis() }
    val otherDrafts = vm.drafts.filterNot { it.savedAt == savedAt }
    val scope = rememberCoroutineScope()
    var group by rememberSaveable(saver = GroupSaver) { mutableStateOf(restored?.group ?: startGroup) }
    val accounts = when {
        editing != null -> listOfNotNull(vm.owner(editing))
        // Any account that can reach the post: its own network's, or another fediverse account through federation.
        replyTo != null -> vm.repliers(replyTo)
        quote != null -> Social.quoters(quote, vm.accounts)
        only != null -> vm.accounts.filter { it.key in only }
        else -> vm.accounts
    }

    val choices = group?.let { Groups.posters(it, accounts) } ?: accounts
    var text by rememberSaveable { mutableStateOf(editing?.text ?: restored?.text ?: startText) }
    var cwOn by rememberSaveable { mutableStateOf(editing?.cw != null || !restored?.cw.isNullOrEmpty()) }
    var cw by rememberSaveable { mutableStateOf((editing?.cw ?: restored?.cw).orEmpty()) }
    var title by rememberSaveable { mutableStateOf((editing?.title ?: restored?.title).orEmpty()) }
    var community by rememberSaveable { mutableStateOf(restored?.community ?: startCommunity) }
    // A new post starts with the accounts the last one went to; before that, with one on every server you can post to
    // (two accounts on the same one would post it twice).
    val everywhere = remember(choices) {
        vm.postTo.filter { k -> choices.any { it.key == k } }.toSet().ifEmpty {
            choices.filter { !PostOptions.video(it) && (it.network != Network.Nostr || it.secret != null) }.groupBy { it.network to it.host }.values
                .map { same -> (same.firstOrNull { it.preferred } ?: same.first()).key }.toSet()
        }.ifEmpty { choices.take(1).map { it.key }.toSet() }
    }
    // A reply goes out from one account; a quote starts with one (the best match).
    val first = {
        if (replyTo != null) setOfNotNull(vm.replier(replyTo)?.key)
        else if (quote != null || editing != null || only != null || group != null) choices.take(1).map { it.key }.toSet() else everywhere
    }
    var selected by rememberSaveable {
        val saved = restored?.selected
        mutableStateOf(if (saved != null && group != null) saved.intersect(choices.map { it.key }.toSet()) else saved ?: first())
    }
    // Opened without an account, then added one from here.
    LaunchedEffect(choices.isEmpty()) { if (selected.isEmpty() && restored == null) selected = first() }
    var pickingGroup by remember { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val canChooseGroup = replyTo == null && editing == null && quote == null && vm.postableGroupNetworks.any { it in publicNetworks }
    val destination = group?.let { it.title.ifBlank { it.name.ifBlank { it.param } } } ?: community.ifBlank { null }
    val invalidGroup = group?.let { !Groups.addressedTo(it, text, community) } == true
    val chooseGroup = {
        // Keep the current editor and selection underneath the search dialog.
        pickingGroup = true
    }
    val leaveGroup = {
        group?.let { g ->
            if (g.kind == "group" && Groups.addressedTo(g, text, community)) text = text.removePrefix(Groups.mention(g).trimEnd()).removePrefix(" ")
        }
        group = null; community = ""
    }
    val enterGroup: (Showcase) -> Unit = { s ->
        val lemmy = s.network == Network.Lemmy
        val from = Groups.posters(s, accounts)
        if (!lemmy && Groups.mention(s).isBlank()) vm.message = uiText.checkPostGroup
        else if (from.isEmpty()) vm.needAccount = uiText.postWithANetworkAccount(if (lemmy) "Lemmy" else Groups.joinableFrom(s))
        else {
            leaveGroup()
            group = s
            if (lemmy) community = s.name.ifBlank { s.param } else text = Groups.mention(s) + text
            selected = from.map { it.key }.filter { it in selected }.ifEmpty { listOf(from.first().key) }.toSet()
        }
        pickingGroup = false
    }
    val images = remember {
        mutableStateListOf<PickedImage>().apply {
            restored?.photos?.forEach { photo -> add(PickedImage(PickedFile(photo.ref)).apply { alt = photo.alt }) }
        }
    }
    // More posts after this one, each replying to the last: a thread.
    val thread = remember(savedAt) { ThreadParts(restored?.parts.orEmpty()) }
    val parts = thread.texts
    var video by remember { mutableStateOf(restored?.video?.let { PickedFile(it) }) }
    var poll by remember {
        mutableStateOf(restored?.poll?.let { old ->
            PollDraft().apply {
                options.clear()
                options.addAll(old.options)
                hours = old.hours
                multiple = old.multiple
            }
        })
    }
    var lang by rememberSaveable { mutableStateOf(restored?.language) } // null = detect
    var detected by remember { mutableStateOf<String?>(null) }
    val uploads = remember(savedAt) { vm.outbox.uploads(savedAt) }
    val uploading by uploads.progress.collectAsState()
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var failures by remember(savedAt) { mutableStateOf(vm.outbox.errors(savedAt)) }
    var showDrafts by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val canFocus by rememberUpdatedState(!LocalRouteEntering.current && !LocalCovered.current)

    // Detect the language as you type, so posts are tagged correctly without asking.
    LaunchedEffect(text) {
        delay(600)
        detected = runCatching { Lang.detect(text) }.getOrNull()
    }

    val targets = choices.filter { it.key in selected }
    fun slots() = photoSlots(targets, replyTo != null, images.size, vm::photoLimit)
    val available = slots()
    val canVideo = targets.isNotEmpty() && targets.all(PostOptions::video) && replyTo == null && editing == null
    val canPoll = targets.isNotEmpty() && targets.all(PostOptions::poll) && editing == null
    val photosOk = available > 0 && editing == null && video == null && (poll == null || targets.none { it.network == Network.Mastodon })
    // A selection limit of zero means unlimited on iOS. Keep the launcher registered but disabled.
    var cancelImport by remember { mutableStateOf<(() -> Unit)?>(null) }
    val importing = cancelImport != null
    LaunchedEffect(selected) { vm.loadLimits(targets) }
    // Selections belong to accounts. Never copy visibility from another destination.
    val audiences = remember {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply { putAll(restored?.audiences.orEmpty()) }
    }
    var pickingAudience by remember { mutableStateOf<String?>(null) }
    val audienceTargets = if (replyTo != null || editing != null) emptyList() else targets.filter { PostOptions.audiences(it).isNotEmpty() }
    LaunchedEffect(audienceTargets.map { it.key }) {
        audienceTargets.filter { it.key !in audiences }.forEach { a ->
            val default = if (a.network == Network.Mastodon) "default" else vm.defaultAudience(a)
            // A selection or restored draft wins over a late server response.
            if (default != null && a.key !in audiences) audiences[a.key] = default
        }
    }
    val needsTitle = replyTo == null && editing == null && targets.any { it.network == Network.Lemmy || it.network == Network.PeerTube } ||
        (editing?.network == Network.Lemmy && editing.title != null)
    val draft = Draft(
        text = text, cw = cw.takeIf { cwOn }, images = images.map { ImageAttachment(ByteArray(0), it.alt) }, title = title, community = community,
        replyTo = replyTo, quote = quote, editing = editing, lang = lang ?: detected,
        poll = poll?.snapshot(),
        video = video?.let { VideoAttachment(app.marumaru.net.RequestBody.EMPTY, "") },
        audiences = audiences.toMap(),
    )
    val mixedVideo = replyTo == null && editing == null && !canVideo && targets.any(PostOptions::video)
    val blockers = targets.mapNotNull { a ->
        when {
            mixedVideo && PostOptions.video(a) -> a to uiText.separateVideoPost
            else -> Social.blocker(a, draft)?.let { a to it }
        }
    }
    val canThread = editing == null && targets.isNotEmpty() && targets.all { it.network in Social.threadable }
    val partIssues = targets.filter { parts.isNotEmpty() && it.network !in Social.threadable }.map {
        uiText.threadNotSupported(networkName(it.network, it.host))
    } + parts.mapIndexedNotNull { i, t ->
        when {
            t.isBlank() -> uiText.partNumberIsEmpty(i + 2)
            targets.any { a -> vm.limit(a)?.let { Limits.length(t, a.network) > it } == true } -> uiText.partNumberIsTooLong(i + 2)
            else -> null
        }
    }
    val locked = sending || sent
    // A cross-post uses one prepared copy that fits every selected destination.
    val imageLimit = MediaFit.imageLimit(targets.map { vm.imageLimit(it) })
    var confirmResize by remember { mutableStateOf(false) }
    var videoName by remember(video) { mutableStateOf<String?>(null) }
    LaunchedEffect(video) {
        val file = video ?: return@LaunchedEffect
        videoName = withContext(Dispatchers.IO) { fileName(file) }
    }
    val videoRef = video?.ref
    val attachmentRefs = images.map { it.file.ref } + listOfNotNull(videoRef)
    var unreadable by remember(attachmentRefs) { mutableStateOf<Set<String>?>(if (attachmentRefs.isEmpty()) emptySet() else null) }
    var largestPhoto by remember(attachmentRefs) { mutableStateOf(0L) }
    LaunchedEffect(attachmentRefs, videoRef) {
        val photoFiles = images.map { it.file }
        largestPhoto = withContext(Dispatchers.IO) { photoFiles.mapNotNull(::pickedSize).maxOrNull() ?: 0L }
        unreadable = withContext(Dispatchers.IO) {
            attachmentRefs.filterNot { canReadAttachment(PickedFile(it), video = it == videoRef) }.toSet()
        }
    }
    val invalidAudience = audienceTargets.any { a ->
        val id = audiences[a.key]
        id == null || PostOptions.audiences(a).none { it.id == id }
    }
    val ready = !locked && !importing && targets.isNotEmpty() && blockers.isEmpty() && partIssues.isEmpty() &&
        unreadable?.isEmpty() == true && !invalidAudience && !invalidGroup
    val hasContent = (text.isNotBlank() && text.trim() != startText.trim()) || title.isNotBlank() || cwOn && cw.isNotBlank()
    val review = restored?.review.orEmpty()
    var confirmRetry by remember { mutableStateOf(false) }
    fun currentDraft() = SavedDraft(
        text, cw.takeIf { cwOn }.orEmpty(), title, community, savedAt, thread.texts,
        audiences.draftAudiences(selected, review), selected, only, replyTo, quote, group,
        images.map { DraftPhoto(it.file.ref, it.alt) }, video?.ref, poll?.snapshot(), lang,
        review = review,
        owners = selected.ifEmpty { restored?.owners?.takeIf { it.isNotEmpty() } ?: choices.map { it.key }.toSet() },
    )
    val snapshot = currentDraft()
    val keep by rememberUpdatedState(draftAutosave(
        startText,
        current = { if (!sent && !sending && editing == null) currentDraft() else null },
        save = { vm.saveDraft(it) },
        delete = { vm.deleteDraft(it) },
    ))
    val importState: ((() -> Unit)?) -> Unit = { cancelImport = it }
    val pickFailed: () -> Unit = { vm.message = uiText.attachmentUnavailable }
    val pickImages = rememberPicker(PickKind.Images, available.coerceAtLeast(1), importState, pickFailed) { uris ->
        // Limits may have arrived since launch. Some system pickers also ignore the maximum.
        val room = slots()
        if (uris.size > room) vm.message = if (room == 0) uiText.noPhotoSlots else uiText.photosThatFit(room)
        val accepted = uris.withinLimit(room)
        accepted.forEach {
            vm.pickedAttachment(it.ref)
            images += PickedImage(it)
        }
        // The picker may finish after ON_PAUSE. Persist before the next frame or typing delay.
        if (accepted.isNotEmpty()) keep()
    }
    val pickVideo = rememberPicker(PickKind.Video, importing = importState, onFailure = pickFailed) { files ->
        files.withinLimit(1).firstOrNull()?.let { file ->
            vm.pickedAttachment(file.ref)
            video = file
            keep()
        }
    }
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (photos && !opened) {
            opened = true
            if (canVideo) pickVideo() else if (photosOk) pickImages()
        }
    }

    // A lifecycle callback alone misses process death. Coalesce keystrokes and flush on close.
    LaunchedEffect(snapshot, sent, sending) {
        if (!sent && !sending && editing == null) {
            delay(250)
            keep()
        }
    }
    // Home, screen lock or a system sheet can suspend the typing delay.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { keep() }
    DisposableEffect(Unit) { onDispose { if (!sent) uploads.cancel(); keep() } }
    val discard = {
        sent = true
        vm.deleteDraft(snapshot)
        onClose()
    }

    // Closing asks first when that would lose something, or fill Drafts without you knowing.
    val media = images.isNotEmpty() || video != null || poll != null
    val unsaved = when {
        editing != null -> text != editing.text || title != editing.title.orEmpty() || (if (cwOn) cw else "") != editing.cw.orEmpty()
        replyTo != null -> media
        else -> hasContent || media || parts.any { it.isNotBlank() }
    }
    var leaving by remember { mutableStateOf(false) }
    // Not while it's being sent: you'd never know whether it went out.
    val close: () -> Unit = {
        if (!sending && !sent && cancelImport == null) {
            if (unsaved) {
                focusManager.clearFocus()
                leaving = true
            } else onClose()
        }
    }
    BackHandler(enabled = (unsaved || sending || importing) && !LocalCovered.current) { close() }

    val send: () -> Unit = publish@{
        if (!ready || sending || sent) return@publish
        uploads.restart()
        focusManager.clearFocus(force = true)
        val photos = images.map { it.file to it.alt }
        val movie = video
        val prepare: suspend () -> Draft = {
            withContext(Dispatchers.IO) {
                draft.copy(
                    uploads = uploads,
                    images = photos.map { (file, alt) -> ImageAttachment(prepareImage(file, imageLimit), alt) },
                    video = movie?.let { videoAttachment(it) },
                )
            }
        }
        if (editing == null) {
            // Hand off this exact snapshot. The outgoing screen must never cancel or overwrite it.
            if (vm.outbox.enqueue(snapshot, targets, uploads, prepare)) {
                sent = true
                thread.forgetRemoved()
                onClose()
            }
            return@publish
        }
        sending = true
        failures = emptyMap()
        scope.launch {
            val prepared = try {
                prepare()
            } catch (e: Exception) {
                vm.message = uiText.couldntReadThatFileReason(e.friendly)
                sending = false
                return@launch
            }
            // Only edits stay on this screen until the server responds.
            val result = vm.publish(prepared, targets, parts)
            failures = result.failed
            sending = false
            if (result.failed.isEmpty()) {
                sent = true
                vm.message = uiText.saved
                onClose()
                onPosted?.invoke()
            }
        }
    }

    val checkSize: () -> Unit = {
        if (largestPhoto > imageLimit) confirmResize = true else send()
    }
    val requestSend: () -> Unit = {
        if (targets.any { it.key in review }) confirmRetry = true else checkSize()
    }
    if (confirmResize) ActionDialog(
        onDismissRequest = { confirmResize = false },
        title = { Text(uiText.smallerCopyTitle) },
        text = { Text(uiText.smallerCopyExplanation) },
        confirmButton = { TextButton(onClick = { confirmResize = false; send() }) { Text(uiText.useSmallerCopy) } },
        dismissButton = { TextButton(onClick = { confirmResize = false }) { Text(uiText.cancel) } },
    )
    uploading?.takeUnless { sent }?.let { file ->
        ActionDialog(
            onDismissRequest = {},
            title = { Text(if (file.stopping) uiText.stoppingUpload else uiText.uploadingPhoto(file.index, file.total, file.handle)) },
            text = {
                if (file.total > 1) androidx.compose.material3.LinearProgressIndicator(progress = { (file.index - 1f) / file.total })
                else ActivityIndicator(Modifier.size(20.dp), label = uiText.sending)
            },
            confirmButton = { TextButton(onClick = uploads::cancel, enabled = !file.stopping) { Text(uiText.cancel) } },
        )
    }
    if (confirmRetry) ActionDialog(
        onDismissRequest = { confirmRetry = false },
        title = { Text(uiText.checkBeforeSending) },
        text = { Text(uiText.postMayAlreadyExist(targets.filter { it.key in review }.joinToString { it.handle })) },
        confirmButton = { TextButton(onClick = { confirmRetry = false; checkSize() }) { Text(uiText.sendAgain) } },
        dismissButton = { TextButton(onClick = { confirmRetry = false }) { Text(uiText.cancel) } },
    )

    val largeType = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    val submitLabel = if (failures.isNotEmpty()) uiText.retry else if (editing != null) uiText.save else if (replyTo != null) uiText.reply else uiText.post
    val submitButton: @Composable () -> Unit = {
        Button(
            onClick = requestSend, enabled = ready,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface,
                disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (sending) 1f else .12f),
            ),
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.padding(horizontal = 4.dp).widthIn(min = 72.dp).heightIn(min = 40.dp),
        ) {
            if (importing) ActivityIndicator(Modifier.size(16.dp))
            else if (sending) ActivityIndicator(Modifier.size(16.dp), label = uiText.sending, color = MaterialTheme.colorScheme.surface)
            else if (largeType) Icon(if (editing != null) Ix.Tick else Ix.Send, submitLabel)
            else Text(
                submitLabel,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val draftsButton: @Composable () -> Unit = {
        if (replyTo == null && editing == null && otherDrafts.isNotEmpty()) {
            TextButton(enabled = !importing, onClick = { focusManager.clearFocus(); showDrafts = true }) {
                if (largeType) Icon(Ix.Edit, uiText.draftsCount(otherDrafts.size))
                else Text(uiText.draftsCount(otherDrafts.size), color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }

    // Freeze the entire draft, including tools and pickers, while its snapshot is in flight.
    val sendingGuard = if (!locked) Modifier else Modifier
        .clearAndSetSemantics { contentDescription = if (sent) uiText.done else uiText.sending }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    val screenReader = app.marumaru.ui.platform.rememberScreenReaderCheck()
    val readerSheet = pickingAudience != null && remember(pickingAudience) { screenReader() }
    val behindPicker = if (pickingAudience != null && !readerSheet) Modifier.clearAndSetSemantics {} else Modifier
    val header: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).heightIn(min = 56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(if (largeType) 80.dp else 96.dp)) {
                val action = cancelImport ?: close
                val label = if (importing) uiText.cancel else uiText.close
                if (iosNavigation && !largeType) TextButton(onClick = action, enabled = !locked, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(label, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                else IconButton(onClick = action, enabled = !locked) { Icon(Ix.Close, label) }
            }
            Text(
                when {
                    editing != null -> uiText.editPost
                    replyTo != null -> uiText.reply
                    quote != null -> uiText.quote
                    parts.isNotEmpty() && canThread -> uiText.newThread
                    else -> uiText.newPost
                },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Box(Modifier.width(if (largeType) 80.dp else 96.dp), contentAlignment = Alignment.CenterEnd) {
                if (iosNavigation) {
                    if (choices.isNotEmpty()) submitButton()
                } else draftsButton()
            }
        }
        HorizontalDivider(thickness = 0.5.dp)
    }
    val editor: @Composable () -> Unit = {
        if (choices.isEmpty()) {
            EmptyScreen(
                when {
                    replyTo != null -> uiText.addNetworkAccountReply(replyTo.sourceName)
                    quote != null -> uiText.addAnAccountToQuoteThis
                    else -> uiText.addAnAccountToStartPosting
                },
                actions = listOf(EmptyScreenAction(uiText.addAccount, Ix.UserAdd, onAddAccount)),
            )
        } else Column(Modifier.fillMaxWidth()) {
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
                            // A reply comes from one account, so tapping another switches to it.
                            val tap = if (replyTo != null) uiText.replyAsHandle(isolateHandle(a.handle)) else if (on) uiText.dontPostToHandle(a.handle) else uiText.alsoPostToHandle(a.handle)
                            Row(
                                Modifier.clip(CircleShape)
                                    .border(if (on) 1.dp else 0.5.dp, if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)
                                    .semantics { this.selected = on }
                                    .clickable(enabled = choices.size > 1 || !on, onClickLabel = tap) {
                                        if (replyTo != null) { selected = setOf(a.key); vm.replyFrom(replyTo, a) }
                                        else selected = if (on) selected - a.key else selected + a.key
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                NetworkLogo(a.network, Modifier.size(14.dp), if (on) a.network.tint else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(isolateHandle(a.handle), style = MaterialTheme.typography.labelMedium, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }

                    // Keep an empty composer clear. Only show a destination once one is chosen.
                    if (destination != null && canChooseGroup) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.weight(1f, fill = false).heightIn(min = 44.dp)
                                    .clickable(onClickLabel = uiText.changeGroup, onClick = chooseGroup),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Ix.People, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.mainText)
                                Text(
                                    uiText.toDestination(destination), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                                )
                            }
                            IconButton(onClick = { leaveGroup() }) {
                                Icon(Ix.Close, uiText.removeGroupFromPost, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (needsTitle) {
                        Plain(locked, title, { title = it }, uiText.title, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    if (cwOn) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Ix.Danger, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Plain(locked, cw, { cw = it }, uiText.contentWarning, MaterialTheme.typography.bodyMedium)
                        }
                    }
                    LaunchedEffect(Unit) {
                        if (!photos) {
                            androidx.compose.runtime.snapshotFlow { canFocus }.first { it }
                            runCatching { focus.requestFocus() }
                        }
                    }
                    var typed by rememberTyped(text)
                    BasicTextField(
                        readOnly = locked,
                        value = typed,
                        onValueChange = { typed = it; text = it.text },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = 22.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.mainText),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).editorLabel(uiText.postText, text.isEmpty()),
                        decorationBox = { inner ->
                            Box {
                                if (text.isEmpty()) Text(
                                    when { replyTo != null -> uiText.replyToAuthor(replyTo.author); quote != null -> uiText.addAComment; else -> uiText.composerPlaceholder },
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
                                    AsyncImage(img.file.ref, img.alt.ifBlank { null }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                                    IconButton(onClick = { images.remove(img) }, modifier = Modifier.align(Alignment.TopEnd)) {
                                        Icon(Ix.Close, uiText.removePhoto, tint = Color.White, modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape))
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
                                AsyncImage(img.file.ref, null, contentScale = ContentScale.Crop, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)))
                                BasicTextField(
                                    readOnly = locked,
                                    value = img.alt,
                                    onValueChange = { img.alt = it },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.mainText),
                                    modifier = Modifier.weight(1f).padding(top = 8.dp).editorLabel(uiText.descriptionOfPhotoNumber(i + 1), img.alt.isEmpty()),
                                    decorationBox = { inner ->
                                        Box {
                                            if (img.alt.isEmpty()) Text(
                                                if (images.size == 1) uiText.describeThisPhoto else uiText.describePhotoNumber(i + 1),
                                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            inner()
                                        }
                                    },
                                )
                            }
                        }
                    }
                    if (video != null) {
                        Row(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Ix.Video, null, Modifier.size(18.dp))
                            Text(videoName ?: uiText.video, Modifier.padding(horizontal = 8.dp).weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { video = null }) { Icon(Ix.Close, uiText.removeVideo) }
                        }
                    }
                    poll?.let { PollEditor(it, locked) { poll = null } }
                    quote?.let { q ->
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))) {
                            CompositionLocalProvider(LocalPostEnv provides rememberPostEnv(vm, vm.view.display.copy(layout = Layout.Compact), CwMode.Show)) { CompactPost(q) }
                        }
                    }
                }
            }

            if (canThread || thread.rows.isNotEmpty()) {
                var number = 1
                thread.rows.forEachIndexed { index, part ->
                    val position = if (part.removed) 0 else ++number
                    key(part) {
                        Row(
                            Modifier.threadLine(threadLine, up = true, down = true).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AccountStack(vm, targets)
                            val content = part.value.text
                            if (part.removed) {
                                Text(
                                    uiText.threadPartRemoved, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically).semantics { liveRegion = LiveRegionMode.Polite },
                                )
                                // Include removed slots so two identical previews have distinct Undo actions.
                                val undoLabel = uiText.undoThreadRemoval(localizedInteger(index + 2), part.undoPreview)
                                TextButton(enabled = !locked, onClick = { thread.undo(part) }) {
                                    Text(uiText.undo, Modifier.clearAndSetSemantics {
                                        contentDescription = undoLabel
                                    })
                                }
                            } else {
                                Column(Modifier.weight(1f)) {
                                    BasicTextField(
                                        readOnly = locked,
                                        value = part.value,
                                        onValueChange = { part.value = it },
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = 22.sp),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.mainText),
                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(part.focus)
                                            .onFocusChanged { part.focused = it.isFocused }
                                            .editorLabel(uiText.threadPostNumber(position), content.isEmpty()),
                                        decorationBox = { inner ->
                                            Box {
                                                if (content.isEmpty()) Text(uiText.sayMore, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                inner()
                                            }
                                        },
                                    )
                                    if (content.isNotEmpty()) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        LengthCounts(vm, content, null, targets)
                                    }
                                }
                                val removeLabel = uiText.removePostNumber(position)
                                IconButton(
                                    modifier = Modifier.onFocusChanged { part.removeFocused = it.isFocused }
                                        .semantics { contentDescription = removeLabel },
                                    enabled = !locked,
                                    onClick = {
                                        val moveFocus = part.focused || part.removeFocused
                                        val nearby = thread.remove(part)
                                        if (moveFocus) (nearby?.focus ?: focus).requestFocus()
                                    },
                                ) { Icon(Ix.Close, null, Modifier.size(18.dp)) }
                            }
                        }
                    }
                }
                LaunchedEffect(thread.focusNext) { thread.focusNext?.focus?.requestFocus() }
                if (canThread) Row(
                    Modifier.fillMaxWidth().threadLine(threadLine, up = true).clickable(onClickLabel = uiText.addAnotherPostToThisThread) { thread.append() }
                        .padding(start = 25.dp, top = 4.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(21.dp),
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
                    Text(uiText.addToThread, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Requirements only show once you've started, so an empty composer isn't covered in red.
            (listOfNotNull(
                uiText.chooseAnAccountToPostFrom.takeIf { targets.isEmpty() },
                uiText.checkPostGroup.takeIf { invalidGroup },
                uiText.attachmentUnavailable.takeIf { !unreadable.isNullOrEmpty() },
                uiText.chooseValidAudience.takeIf { invalidAudience && (hasContent || restored != null) },
            ) + blockers.filter { hasContent || media || canVideo || mixedVideo }.map { (a, why) -> "${a.handle}: $why" } + partIssues + failures.map { (k, why) -> "${choices.firstOrNull { it.key == k }?.handle ?: k}: $why" }).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 64.dp, end = 16.dp, bottom = 2.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    val actions: @Composable () -> Unit = {
        // Audience, limits and tools stay above the keyboard while a field still fits.
        HorizontalDivider(thickness = 0.5.dp)
        val footer = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 6.dp).heightIn(min = 32.dp)
        val audiencesRow: @Composable (Modifier) -> Unit = { modifier ->
            Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                audienceTargets.forEach { a ->
                    AudienceButton(
                        PostOptions.audiences(a),
                        if (audienceTargets.count { it.network == a.network } > 1) a.handle else networkName(a.network, a.host),
                        audiences[a.key], named = targets.size > 1,
                    ) { pickingAudience = a.key }
                }
            }
        }
        val countsRow: @Composable (Modifier) -> Unit = { modifier ->
            Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                LengthCounts(vm, text, cw.takeIf { cwOn }, targets)
            }
        }
        if (largeType && audienceTargets.isNotEmpty() && targets.size > 1) {
            // With several destinations, the audience names and counts each need the full width.
            Column(footer) {
                audiencesRow(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()))
                countsRow(Modifier.fillMaxWidth())
            }
        } else {
            Row(footer, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (audienceTargets.isNotEmpty()) {
                    // Give a single audience all the width left by the actual count. Its text can wrap.
                    audiencesRow(if (audienceTargets.size == 1) Modifier.weight(1f) else Modifier.weight(1f).horizontalScroll(rememberScrollState()))
                }
                countsRow(if (audienceTargets.isEmpty()) Modifier.fillMaxWidth() else Modifier.widthIn(max = if (largeType) 140.dp else 160.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                if (available > 0 || images.isNotEmpty()) Tool(Ix.GalleryAdd, uiText.addPhotos, photosOk && !importing) { pickImages() }
                if (canVideo) Tool(Ix.Video, uiText.addVideo, !importing && editing == null && images.isEmpty()) {
                    pickVideo()
                }
                if (poll != null || (canPoll && (images.isEmpty() || targets.none { it.network == Network.Mastodon }))) {
                    Tool(Ix.Chart, if (poll == null) uiText.addPoll else uiText.removePoll, true, active = poll != null) { poll = if (poll == null) PollDraft() else null }
                }
                if (canChooseGroup) Tool(Ix.People, if (destination == null) uiText.chooseGroup else uiText.changeGroup, true, active = destination != null, onClick = chooseGroup)
                Tool(Ix.Danger, if (cwOn) uiText.removeContentWarning else uiText.addContentWarning, true, active = cwOn) { cwOn = !cwOn }
                LanguageTool(lang, detected) { lang = it }
            }
            if (iosNavigation) draftsButton() else submitButton()
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(sendingGuard).then(behindPicker)) {
        header()
        val viewport = Modifier.weight(1f).imePadding().windowInsetsPadding(WindowInsets.navigationBars)
        if (choices.isEmpty()) editor() else FormViewport(viewport, actions, editor)
    }

    audienceTargets.firstOrNull { it.key == pickingAudience }?.let { a ->
        val dismiss = { pickingAudience = null }
        val options: @Composable () -> Unit = {
            AudienceOptions(PostOptions.audiences(a), audiences[a.key]) {
                audiences[a.key] = it
                dismiss()
            }
        }
        if (readerSheet) {
            // A separate accessibility window leaves the trigger in the original tree
            // so the reader can return to it. Never move input focus to the button.
            AdaptiveSheet(onDismissRequest = dismiss, content = options)
        } else {
            // Keep the editor window and keyboard steady during ordinary touch interaction.
            val insets = if (iosNavigation) Modifier.imePadding() else Modifier
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = .32f)).then(insets)) {
                AdaptiveSheet(
                    isTabletUi = app.marumaru.ui.platform.smallestScreenWidthDp() >= 720,
                    enableImplicitDismiss = true, onDismissRequest = dismiss, content = options,
                )
            }
        }
    }

    if (pickingGroup) GroupPicker(
        vm,
        onPick = { enterGroup(it); runCatching { focus.requestFocus() } },
        onDismiss = { pickingGroup = false },
    )

    if (leaving && !importing) {
        var saving by remember { mutableStateOf(false) }
        val draftable = editing == null && snapshot.hasContent
        ActionDialog(
            onDismissRequest = { if (!saving) leaving = false },
            title = { Text(if (editing != null) uiText.discardYourChanges else if (draftable) uiText.saveAsADraft else uiText.discardThisPost) },
            text = if (draftable && attachmentRefs.isNotEmpty()) ({ Text(uiText.attachmentReferences) }) else null,
            confirmButton = {
                if (draftable) TextButton(enabled = !saving, onClick = {
                    saving = true
                    scope.launch {
                        val saved = vm.confirmDraft(snapshot)
                        leaving = false
                        if (saved) {
                            vm.message = uiText.savedInDrafts
                            onClose()
                        } else vm.message = uiText.couldntSaveDraft
                    }
                }) { Text(uiText.saveDraft) }
                else TextButton(onClick = { leaving = false; discard() }) { Text(uiText.discard, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                if (draftable) TextButton(enabled = !saving, onClick = { leaving = false; discard() }) { Text(uiText.discard, color = MaterialTheme.colorScheme.error) }
                TextButton(enabled = !saving, onClick = { leaving = false }) { Text(uiText.keepWriting) }
            },
        )
    }

    if (showDrafts) {
        ActionDialog(
            onDismissRequest = { showDrafts = false },
            title = { Text(uiText.drafts) },
            scrollableContent = true,
            text = {
                LazyColumn {
                    items(otherDrafts, key = { it.savedAt }) { d ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                keep()
                                vm.openDraft(d)
                                showDrafts = false
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                d.replyTo?.let { Text(uiText.replyToHandle(it.handle), style = MaterialTheme.typography.labelMedium) }
                                if (d.title.isNotBlank()) Text(d.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(d.text.ifBlank { uiText.noText }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(timeLabel(kotlin.time.Instant.fromEpochMilliseconds(d.savedAt), TimeStyle.Relative), uiText.draftThread(d.parts.size + 1).takeIf { d.parts.isNotEmpty() }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { vm.deleteDraft(d, undoable = true); if (otherDrafts.size == 1) showDrafts = false }) { Icon(Ix.Trash, uiText.deleteDraft) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDrafts = false }) { Text(uiText.close) } },
        )
    }
}

/** Where a new post goes: your groups first; typing searches every Lemmy, Friendica and Hubzilla group. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun GroupPicker(vm: FeedViewModel, onPick: (Showcase) -> Unit, onDismiss: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    val networks = vm.postableGroupNetworks.filter { it in publicNetworks }
    val mine = networks.flatMap { vm.myGroups(it) }.filterNot(vm.filter::hidesShowcase).distinctBy(::groupKey)
    val search = remember(q, networks, vm.feedGeneration) { GroupSearch(q, networks) }
    search.pending.forEach { network ->
        key(network) {
            LaunchedEffect(search) {
                delay(400)
                search.load(network, vm::searchGroups)
            }
        }
    }
    AdaptiveSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(uiText.postToAGroup, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onDismiss) { Text(uiText.cancel) }
            }
            AppField(
                q, { q = it }, singleLine = true, placeholder = { Text(uiText.searchGroups) },
                leadingIcon = { Icon(Ix.Search, null, Modifier.size(20.dp)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val list = if (search.term.isBlank()) mine else search.results(vm.filter)
            // Hold the sheet still as results arrive so a tap always reaches the intended row.
            key(search) {
                LazyColumn(Modifier.fillMaxWidth().height(320.dp)) {
                    items(list, key = ::groupKey) { group -> ShowcaseRow(group) { onPick(group) } }
                    search.failed.forEach { network ->
                        item(key = "failed:$network") {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(uiText.groupSearchFailed(network.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { search.retry(network) }) {
                                    Text(uiText.retry, Modifier.clearAndSetSemantics { contentDescription = uiText.retryGroupSearch(network.label) })
                                }
                            }
                        }
                    }
                    if (search.pending.isNotEmpty()) item { Loading(Modifier.fillMaxWidth().padding(24.dp)) }
                    else if (list.isEmpty() && search.failed.isEmpty()) item {
                        Text(
                            if (search.term.isBlank()) uiText.enterAGroupNameOrAddress else uiText.noGroupsFound,
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}

// On Android, a content description replaces the editable text for character navigation
// and hides the selection. Keep the label alongside the text once there's something to edit.
internal fun Modifier.editorLabel(label: String, empty: Boolean) = semantics {
    if (iosNavigation || empty) contentDescription = label else hintText = label
}

@Composable
private fun Plain(locked: Boolean, value: String, onChange: (String) -> Unit, hint: String, style: TextStyle) = BasicTextField(
    value = value, onValueChange = onChange, singleLine = true, readOnly = locked,
    textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
    cursorBrush = SolidColor(MaterialTheme.colorScheme.mainText),
    modifier = Modifier.fillMaxWidth().editorLabel(hint, value.isEmpty()),
    decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, modifier = Modifier.clearAndSetSemantics {}, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() } },
)

@Composable
private fun Tool(icon: ImageVector, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) =
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, label, Modifier.size(22.dp), tint = when {
            !enabled -> MaterialTheme.colorScheme.outline
            active -> MaterialTheme.colorScheme.mainText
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
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = uiText.postLanguage(shown?.let(Lang::name) ?: uiText.automatic) },
            ) {
                Icon(Ix.Language, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                shown?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Menu(open, { open = false }, Modifier.height(360.dp)) {
            DropdownMenuItem(text = { Text(uiText.detectAutomatically + (detected?.let { " (${Lang.name(it)})" } ?: "")) }, onClick = { onPick(null); open = false })
            Lang.all.forEach { code -> DropdownMenuItem(text = { Text(Lang.name(code)) }, onClick = { onPick(code); open = false }) }
        }
    }
}

/** "120 / 500" for each server a post goes to: how long it is there, and how long it can be. Only the count where there's no limit. */
@Composable
internal fun LengthCounts(vm: FeedViewModel, text: String, cw: String?, to: List<Account>) {
    val each = to.distinctBy { it.network to it.host }
    each.forEach { a ->
        val n = remember(text, cw, a.network) { Limits.length(text, a.network, cw) }
        val most = vm.limit(a)
        val over = most != null && n > most
        Row(
            Modifier.semantics(mergeDescendants = true) {
                contentDescription = networkName(a.network, a.host) + ": " + (if (most == null) uiText.countCharacters(n) else if (over) uiText.countCharactersTooMany(n - most) else uiText.countOfLimitCharacters(localizedInteger(n), localizedInteger(most)))
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (over) Icon(Ix.Danger, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
            if (each.size > 1) NetworkLogo(a.network, Modifier.size(12.dp))
            Text(
                localizedInteger(n) + (most?.let { " / " + localizedInteger(it) } ?: ""),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1, fontWeight = if (over) FontWeight.Bold else null,
                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Who can see a post on a private network: says who, and opens the choice as a sheet. */
@Composable
private fun AudienceButton(options: List<NetAudience>, name: String, chosen: String?, named: Boolean, onOpen: () -> Unit) {
    val label = options.firstOrNull { it.id == chosen }?.label ?: "…"
    Row(
        Modifier.heightIn(min = if (iosNavigation) 44.dp else 48.dp)
            .menuTrigger(uiText.chooseAudience(name), onOpen).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(audienceIcon(chosen), null, Modifier.size(16.dp))
        Text((if (named) name + ": " else "") + label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AudienceOptions(options: List<NetAudience>, chosen: String?, onPick: (String) -> Unit) {
    val title = uiText.whoCanSeeThis
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }.selectableGroup()
        .verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }.padding(horizontal = 24.dp, vertical = 8.dp))
        options.forEach { o ->
            val source = remember(o.id) { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            Row(
                Modifier.fillMaxWidth()
                    .background(if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = .10f) else Color.Transparent)
                    .selectable(o.id == chosen, source, indication = null, role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(o.id) }
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(audienceIcon(o.id), null, Modifier.size(22.dp))
                Text(o.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                if (!iosNavigation) RadioMark(o.id == chosen)
                else if (o.id == chosen) Icon(Ix.Tick, null, Modifier.size(22.dp))
                else Spacer(Modifier.size(22.dp))
            }
        }
    }
}

/** The usual audiences have a sign of their own; a network can name others. */
private fun audienceIcon(id: String?) = when (id) { "public" -> Ix.Global; "private" -> Ix.Lock; else -> Ix.People }

@Composable
private fun PollEditor(poll: PollDraft, locked: Boolean, onRemove: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        poll.options.forEachIndexed { i, o ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)) {
                    Plain(locked, o, { poll.options[i] = it }, uiText.choiceNumber(i + 1), MaterialTheme.typography.bodyMedium)
                }
                if (poll.options.size > 2) IconButton(onClick = { poll.options.removeAt(i) }) { Icon(Ix.Close, uiText.removeChoiceNumber(i + 1), Modifier.size(18.dp)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (poll.options.size < 4) TextButton(onClick = { poll.options += "" }) { Text(uiText.addChoice) }
            Spacer(Modifier.weight(1f))
            var open by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { open = true }) { Text(if (poll.hours < 24) uiText.pollHoursShort(poll.hours) else uiText.pollDaysShort(poll.hours / 24)); MenuArrow() }
                Menu(open, { open = false }) {
                    listOf(1, 6, 24, 72, 168).forEach { h -> DropdownMenuItem(text = { Text(if (h < 24) uiText.countHours(h) else uiText.countDays(h / 24)) }, onClick = { poll.hours = h; open = false }) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(uiText.allowSeveralChoices, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            AppSwitch(poll.multiple, { poll.multiple = it }, colors = switchColors())
        }
        TextButton(onClick = onRemove) { Text(uiText.removePoll, color = MaterialTheme.colorScheme.error) }
    }
}

/** The accounts you're posting as: their profile pictures overlapping, each with its network badge. */
@Composable
private fun AccountStack(vm: FeedViewModel, accounts: List<Account>) {
    val shown = accounts.take(4)
    Box(Modifier.size(width = (36 + 16 * (shown.size - 1)).dp, height = 36.dp).semantics(mergeDescendants = true) {
        contentDescription = uiText.postingAs(accounts.joinToString { it.handle })
    }) {
        shown.forEachIndexed { i, a ->
            Box(Modifier.padding(start = (16 * i).dp).size(36.dp)) {
                Portrait(a, Modifier.fillMaxSize().clip(CircleShape).border(2.dp, MaterialTheme.colorScheme.background, CircleShape))
                NetworkBadge(a.network, Modifier.align(Alignment.BottomEnd))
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
