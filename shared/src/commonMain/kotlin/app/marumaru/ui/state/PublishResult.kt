package app.marumaru.ui.state

import app.marumaru.features.Draft
import app.marumaru.features.Renewed
import app.marumaru.features.UploadStopped
import app.marumaru.i18n.uiText
import app.marumaru.model.Account
import app.marumaru.model.Post
import app.marumaru.net.HttpError
import app.marumaru.net.friendly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class PublishResult(val failed: Map<String, String>, val review: Set<String>) {
    /** A cancelled upload or rejected retry says nothing about an earlier lost response. */
    fun reviewAfter(previous: Set<String>, attempted: Set<String>): Set<String> {
        val acknowledged = attempted - failed.keys
        return (previous - acknowledged) + review
    }
}

/** Ignore late renewals after sign-out or replacement. Preserve unrelated profile changes. */
internal fun Account?.renewedForPost(previous: Account, next: Account): Account? {
    if (this == null || key != previous.key || key != next.key ||
        extra != previous.extra || extra != next.extra ||
        token != previous.token || refresh != previous.refresh) return null
    return copy(token = next.token, refresh = next.refresh)
}

/** A thread may have a published prefix even if its last request was explicitly rejected. */
internal suspend fun publishDestinations(
    draft: Draft, targets: List<Account>, more: List<String>,
    onRenewed: (Account, Account) -> Unit = { _, _ -> },
    publish: suspend (Account, Draft, Renewed) -> Post?,
): PublishResult {
    val failed = mutableMapOf<String, String>()
    val review = mutableSetOf<String>()
    val context = currentCoroutineContext()
    for (account in targets) {
        // The next part can start before a renewal reaches the main thread. Keep each
        // destination's rotated pair locally and never switch to another sign-in.
        var session = account
        suspend fun send(part: Draft): Post? {
            context.ensureActive()
            part.uploads?.checkActive()
            return publish(session, part) { next ->
                context.ensureActive()
                part.uploads?.checkActive()
                val previous = session
                session = checkNotNull(previous.renewedForPost(previous, next)) { uiText.checkPostAccounts }
                onRenewed(previous, session)
            }
        }
        var posted = 0
        try {
            var last = send(draft)
            draft.uploads?.forget(account)
            posted++
            for (text in more) {
                val parent = last ?: error(uiText.postedPartNumberButCouldntContinue(posted))
                last = send(Draft(text, cw = draft.cw, replyTo = parent, lang = draft.lang, uploads = draft.uploads))
                posted++
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val file = draft.uploads?.progress?.value
            if (posted == 0 && (file != null || e is UploadStopped)) {
                failed[account.key] = if (file == null || file.stopping || e is UploadStopped) uiText.uploadStopped
                    else uiText.photoFailed(file.index, e.friendly)
                continue
            }
            failed[account.key] = e.friendly
            val rejected = e is app.marumaru.features.MediaTooLarge || e is HttpError && e.code in 400..499 && e.code !in setOf(408, 409)
            if (posted > 0 || (!rejected && !failedToConnect(e))) review += account.key
        } finally {
            draft.uploads?.finish()
        }
    }
    return PublishResult(failed, review)
}

internal expect fun failedToConnect(error: Exception): Boolean
