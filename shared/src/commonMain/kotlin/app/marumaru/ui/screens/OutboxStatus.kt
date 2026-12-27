package app.marumaru.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.marumaru.i18n.uiText
import app.marumaru.networks.private.networkName
import app.marumaru.ui.components.ActionDialog
import app.marumaru.ui.components.ActivityIndicator
import app.marumaru.ui.components.TextButton
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.state.SavedDraft
import app.marumaru.ui.state.SendingPost
import app.marumaru.ui.text.isolateHandle
import app.marumaru.ui.theme.Ix

/** Keep the feed interactive. Only the user opens progress or recovery, and no action here retries a post. */
@Composable
internal fun OutboxStatus(vm: FeedViewModel, modifier: Modifier, snackbarVisible: Boolean) {
    val active = vm.outbox.active.filter { it.original.availableTo(vm.accounts) }
    val pending = vm.drafts.filter { it.pendingSend }
    if (active.isEmpty() && pending.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    fun account(key: String) = vm.account(key)?.let { "${isolateHandle(it.handle)} · ${networkName(it.network, it.host)}" }.orEmpty()
    if (!snackbarVisible) {
        Surface(modifier.padding(horizontal = 12.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface) {
            Row(
                Modifier.clickable(role = Role.Button, onClickLabel = uiText.showOutbox) { open = true }
                    .semantics { liveRegion = LiveRegionMode.Polite }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (active.isNotEmpty()) ActivityIndicator(Modifier.size(16.dp).clearAndSetSemantics {}, MaterialTheme.colorScheme.surface)
                else Icon(Ix.Danger, null, Modifier.size(18.dp))
                val summary = active.firstOrNull()?.let { progress(it, ::account) } ?: uiText.postsNeedAttention(pending.size)
                Text(summary, Modifier.widthIn(max = 234.dp), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Icon(Ix.ArrowRight, null, Modifier.size(16.dp))
            }
        }
    }
    if (open) ActionDialog(
        onDismissRequest = { open = false },
        title = { Text(uiText.outbox) },
        confirmButton = { TextButton(onClick = { open = false }) { Text(uiText.done) } },
        scrollableContent = true,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                active.forEach { post ->
                    key(post) {
                        val upload by post.uploads.progress.collectAsState()
                        Column {
                            Text(uiText.postingAs(post.original.owners.joinToString(transform = ::account)), style = MaterialTheme.typography.labelMedium)
                            DraftPreview(post.original)
                            Text(progress(post, ::account), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            if (post.destination == null || upload != null) {
                                TextButton(enabled = upload?.stopping != true, onClick = { vm.outbox.cancel(post) }) { Text(uiText.cancel) }
                            }
                        }
                    }
                }
                pending.forEach { draft ->
                    key(draft.savedAt) {
                        val reasons = vm.outbox.errors(draft.savedAt)
                        Column {
                            Text(draft.owners.joinToString(transform = ::account), style = MaterialTheme.typography.labelMedium)
                            DraftPreview(draft)
                            // The user may already be watching the send in this dialog when it fails.
                            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                                if (draft.review.isNotEmpty()) Text(uiText.postMayAlreadyExist(draft.review.joinToString(transform = ::account)))
                                else if (reasons.isEmpty()) Text(uiText.postInterrupted)
                                reasons.forEach { (id, reason) -> Text("${account(id)}: $reason") }
                            }
                            TextButton(onClick = {
                                open = false
                                if (draft.availableTo(vm.accounts)) vm.push(Route.Compose(draft.replyTo, quote = draft.quote, only = draft.only, draftId = draft.savedAt))
                            }) { Text(uiText.reviewDraft) }
                            TextButton(onClick = { vm.saveDraft(draft.copy(pendingSend = false)) }) { Text(uiText.keepInDrafts) }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun DraftPreview(draft: SavedDraft) {
    val preview = draft.cw.ifBlank { draft.title.ifBlank { draft.text } }
    if (preview.isNotBlank()) Text(preview, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun progress(post: SendingPost, account: (String) -> String): String {
    val file by post.uploads.progress.collectAsState()
    return file?.let {
        if (it.stopping) uiText.stoppingUpload else uiText.uploadingPhoto(it.index, it.total, isolateHandle(it.handle))
    } ?: post.destination?.let { uiText.postingToAccount(account(it)) }
        ?: if (post.preparing) uiText.postPreparing else uiText.postQueued
}
