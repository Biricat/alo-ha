package app.marumaru.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.marumaru.features.Draft
import app.marumaru.features.Groups
import app.marumaru.features.PhotoUploads
import app.marumaru.features.PostOptions
import app.marumaru.features.Social
import app.marumaru.i18n.uiText
import app.marumaru.model.Account
import app.marumaru.net.friendly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The outbox owns one finite background task while confirmed posts are in flight. */
internal expect fun beginBackgroundSend(expire: () -> Unit): () -> Unit

internal class SendingPost(val original: SavedDraft, val uploads: PhotoUploads) {
    lateinit var job: Job
    var preparing by mutableStateOf(false)
    var destination by mutableStateOf<String?>(null)
}

/** Check the whole batch before the first destination. A native video stream can have unknown length. */
private fun SavedDraft.hasPreparedMedia(draft: Draft): Boolean {
    if (draft.images.size != photos.size || draft.images.any { it.bytes.isEmpty() }) return false
    val movie = draft.video ?: return video == null
    if (video == null || movie.size == 0L) return false
    return movie.body.bytes?.isNotEmpty() ?: (movie.body.native != null)
}

/** Main-thread state for confirmed sends. A single worker bounds the memory needed to prepare photos.
 * Only draft references and remaining destinations survive a restart. Nothing resumes automatically.
 */
internal class Outbox(
    private val scope: CoroutineScope,
    private val account: (String) -> Account?,
    private val save: (SavedDraft) -> Unit,
    private val flush: suspend () -> Unit,
    private val delete: (SavedDraft) -> Unit,
    private val publish: suspend (Draft, Account, List<String>) -> PublishResult,
    private val posted: (SavedDraft, Set<String>) -> Unit,
    private val report: (String) -> Unit = {},
    private val rememberDestinations: (Set<String>) -> Unit = {},
    private val beginTask: (() -> Unit) -> () -> Unit = ::beginBackgroundSend,
) {
    private class SendTask(var end: (() -> Unit)? = null)
    private var task: SendTask? = null
    private val worker = Mutex()
    val active = mutableStateListOf<SendingPost>()
    private val receipts = mutableMapOf<Long, PhotoUploads>()
    private val failures = mutableStateMapOf<Long, Map<String, String>>()

    fun sending(id: Long) = active.any { it.original.savedAt == id }
    fun errors(id: Long) = failures[id].orEmpty()
    fun uploads(id: Long) = receipts.remove(id) ?: PhotoUploads()
    fun forget(id: Long) {
        receipts.remove(id)
        failures.remove(id)
    }

    fun enqueue(draft: SavedDraft, targets: List<Account>, uploads: PhotoUploads, prepare: suspend () -> Draft): Boolean {
        val keys = targets.map { it.key }.toSet()
        if (!scope.isActive || !draft.hasContent || keys.isEmpty() || keys != draft.selected ||
            keys.size != targets.size || sending(draft.savedAt) || targets.any { account(it.key) != it } ||
            draft.only?.containsAll(keys) == false || !draft.availableTo { account(it) != null }
        ) {
            report(uiText.checkPostAccounts)
            return false
        }
        draft.replyTo?.let { parent ->
            val author = targets.singleOrNull()
            if (author == null || !Social.canActOn(author, parent)) {
                report(uiText.checkPostAccounts)
                return false
            }
            PostOptions.blocker(author, Draft(draft.text, replyTo = parent))?.let {
                report(it)
                return false
            }
        }
        val group = draft.group
        if (group != null && (!Groups.addressedTo(group, draft.text, draft.community) || Groups.posters(group, targets).size != targets.size)) {
            report(uiText.checkPostGroup)
            return false
        }
        val pending = draft.copy(owners = keys, pendingSend = true)
        val post = SendingPost(pending, uploads)
        if (!attempt(uiText.couldntSaveDraft) { checkpoint(pending) }) return false
        forget(draft.savedAt)
        active += post
        post.job = scope.launch(start = CoroutineStart.LAZY) {
            worker.withLock { deliver(post, keys, prepare) }
        }
        // Cancellation can precede dispatch, in which case the coroutine body's finally never runs.
        post.job.invokeOnCompletion { finished(post) }
        if (active.isNotEmpty() && task == null) {
            val current = SendTask()
            task = current
            val end = beginTask {
                // A late callback from an earlier batch must never stop a later post.
                if (task === current) close()
            }
            if (task === current) current.end = end else end()
        }
        if (!post.job.start()) return false
        // The next composer can open immediately, before this or any earlier send finishes.
        if (draft.replyTo == null && draft.quote == null && draft.only == null && group == null && draft.community.isBlank()) {
            attempt(uiText.couldntSavePostAccounts) { rememberDestinations(keys) }
        }
        return true
    }

    private inline fun attempt(message: String, action: () -> Unit): Boolean = try {
        action()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        report(message)
        false
    }

    private fun checkpoint(pending: SavedDraft) {
        // The active send names only the chosen accounts. Recovery also belongs to accounts
        // with a lost response, even when this retry deliberately left them unselected.
        val owners = pending.owners + pending.review
        if (owners.isEmpty()) delete(pending) else save(pending.copy(owners = owners))
    }

    private suspend fun deliver(post: SendingPost, keys: Set<String>, prepare: suspend () -> Draft) {
        val id = post.original.savedAt
        var pending = post.original
        post.preparing = true
        val prepared = try {
            // Preparation supplies files. The accepted snapshot owns the destination and visibility.
            val files = prepare()
            if (!pending.hasPreparedMedia(files)) {
                failures[id] = keys.associateWith { uiText.attachmentUnavailable }
                return
            }
            files.copy(
                text = pending.text, community = pending.community, quote = pending.quote,
                replyTo = pending.replyTo, editing = null,
                audiences = pending.audiences.filterKeys { it in keys }, uploads = post.uploads,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            failures[id] = keys.associateWith { uiText.couldntReadThatFileReason(e.friendly) }
            return
        }
        post.preparing = false
        val successes = mutableSetOf<String>()
        try {
            for (key in keys) {
                currentCoroutineContext().ensureActive()
                post.destination = key
                val previousReview = pending.review
                val attempting = pending.copy(review = previousReview + key)
                checkpoint(attempting)
                flush()
                currentCoroutineContext().ensureActive()
                val destination = checkNotNull(account(key))
                // From this point a thrown publish may still have reached the server.
                pending = attempting
                val result = publish(prepared, destination, pending.parts)
                currentCoroutineContext().ensureActive()
                val remaining = if (key in result.failed) {
                    failures[id] = errors(id) + result.failed
                    pending.owners
                } else {
                    successes += key
                    pending.owners - key
                }
                val review = result.reviewAfter(previousReview, setOf(key))
                pending = pending.copy(
                    owners = remaining, selected = remaining, audiences = pending.audiences.draftAudiences(remaining, review),
                    only = pending.only?.intersect(remaining + review), review = review,
                )
                checkpoint(pending)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A failed flush never began publishing. A lost response needs review. A failed
            // save after success must never put the acknowledged destination back in the draft.
            currentCoroutineContext().ensureActive()
            attempt(uiText.couldntSaveDraft) { checkpoint(pending) }
        }
        if (pending.owners.isNotEmpty() || pending.review.isNotEmpty()) receipts[id] = post.uploads
        attempt(uiText.couldntSaveDraft) { flush() }
        currentCoroutineContext().ensureActive()
        if (successes.isNotEmpty()) attempt(uiText.postedRefreshFailed) { posted(post.original, successes) }
    }

    fun cancel(post: SendingPost) {
        if (post !in active) return
        // Once a server may be accepting a post only a photo upload can still safely be stopped.
        if (post.destination != null) post.uploads.cancel() else {
            failures[post.original.savedAt] = post.original.owners.associateWith { uiText.uploadStopped }
            stop(post)
        }
    }

    private fun finished(post: SendingPost) {
        if (!active.remove(post) || active.isNotEmpty()) return
        val last = task
        task = null
        last?.end?.invoke()
    }

    private fun stop(post: SendingPost) {
        post.uploads.abandon()
        post.job.cancel()
        // Release the OS task immediately even if an in-flight HTTP call is still unwinding.
        finished(post)
    }

    fun disconnect(key: String, drafts: List<SavedDraft>) {
        active.filter { it.original.involves(key) }.forEach(::stop)
        drafts.filter { it.involves(key) }.forEach { forget(it.savedAt) }
    }

    // Stop waiting jobs before releasing the worker. Recovery uses the saved checkpoints.
    fun close() = active.toList().asReversed().forEach(::stop)
}
