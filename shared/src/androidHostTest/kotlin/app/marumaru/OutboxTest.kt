package app.marumaru

import app.marumaru.features.Draft
import app.marumaru.features.Groups
import app.marumaru.features.ImageAttachment
import app.marumaru.features.PhotoUploads
import app.marumaru.features.UploadStopped
import app.marumaru.features.VideoAttachment
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.Epoch
import app.marumaru.model.Showcase
import app.marumaru.net.HttpError
import app.marumaru.net.RequestBody
import app.marumaru.net.json
import app.marumaru.ui.state.DraftPhoto
import app.marumaru.ui.state.Outbox
import app.marumaru.ui.state.SavedDraft
import app.marumaru.ui.state.PublishResult
import app.marumaru.ui.state.publishDestinations
import app.marumaru.ui.state.updated
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class OutboxTest {
    private val lee = Account(Network.Mastodon, "one.invalid", "@lee", "token-a")
    private val mia = Account(Network.Bluesky, "two.invalid", "@mia", "token-b")
    private val videoAccount = Account(Network.Loops, "video.invalid", "@lee", "token-v")
    private val saved = SavedDraft(
        "Hello", savedAt = 1, selected = setOf(lee.key), owners = setOf(lee.key),
        audiences = mapOf(lee.key to "private"),
    )
    private val withPhoto = saved.copy(photos = listOf(DraftPhoto("local", "A wave")))
    private var drafts = emptyList<SavedDraft>()
    private var flushed = emptyList<SavedDraft>()
    private val posted = mutableListOf<Set<String>>()

    private val reports = mutableListOf<String>()
    private var defaults = emptySet<String>()

    private fun CoroutineScope.outbox(
        save: (SavedDraft) -> Unit = { drafts = drafts.updated(it) },
        flush: suspend () -> Unit = { flushed = drafts },
        delete: (SavedDraft) -> Unit = { done -> drafts = drafts.filterNot { it.savedAt == done.savedAt } },
        posted: (SavedDraft, Set<String>) -> Unit = { _, success -> this@OutboxTest.posted += success },
        publish: (suspend (Draft, Account, List<String>) -> PublishResult)? = null,
        beginTask: (() -> Unit) -> () -> Unit = { {} },
        send: suspend (Account, Draft) -> Post?,
    ) = Outbox(
        this, account = { key -> listOf(lee, mia, videoAccount).find { it.key == key } },
        save = save, flush = flush, delete = delete, posted = posted,
        publish = { draft, author, more -> publish?.invoke(draft, author, more)
            ?: publishDestinations(draft, listOf(author), more) { a, part, _ -> send(a, part) } },
        report = { reports += it },
        rememberDestinations = { defaults = it },
        beginTask = beginTask,
    )

    @Test fun aBurstSharesOneBackgroundTaskAndOldExpiryCannotStopAnotherPost() = runBlocking {
        val expiry = mutableListOf<() -> Unit>()
        var ended = 0
        val queue = outbox(beginTask = { expire ->
            expiry.add(expire)
            return@outbox { ended++ }
        }) { _, _ -> null }
        repeat(2) { i ->
            assertTrue(queue.enqueue(saved.copy(savedAt = i.toLong() + 1), listOf(lee), PhotoUploads()) { Draft("Hello") })
        }
        assertEquals(1, expiry.size)
        queue.active.toList().forEach { it.job.join() }
        assertEquals(1, ended)
        assertTrue(queue.enqueue(saved, listOf(lee), PhotoUploads()) { Draft("Hello") })
        expiry.first().invoke()
        queue.active.single().job.join()
        assertEquals(2, ended)
        assertEquals(3, posted.size)
        assertTrue(drafts.isEmpty())
    }

    @Test fun expiryStopsQueuedPostsAndKeepsOnlyUnconfirmedDestinationsForReview() = runBlocking {
        val started = CompletableDeferred<Unit>()
        lateinit var expire: () -> Unit
        var ended = 0
        val sent = mutableListOf<String>()
        val queue = outbox(beginTask = { callback ->
            expire = callback
            return@outbox { ended++ }
        }) { author, _ ->
            sent += author.key
            if (author == mia) {
                started.complete(Unit)
                awaitCancellation()
            }
            null
        }
        val both = saved.copy(selected = setOf(lee.key, mia.key))
        assertTrue(queue.enqueue(both, listOf(lee, mia), PhotoUploads()) { Draft("Hello") })
        assertTrue(queue.enqueue(saved.copy(savedAt = 2), listOf(lee), PhotoUploads()) { error("queued") })
        started.await()
        val jobs = queue.active.map { it.job }
        expire()
        assertEquals(1, ended)
        assertTrue(queue.active.isEmpty())
        expire()
        jobs.forEach { it.join() }
        assertEquals(1, ended)
        assertEquals(listOf(lee.key, mia.key), sent)
        val interrupted = drafts.single { it.savedAt == 1L }
        assertEquals(setOf(mia.key), interrupted.owners)
        assertEquals(interrupted.owners, interrupted.review)
        assertTrue(drafts.single { it.savedAt == 2L }.review.isEmpty())
        assertTrue(drafts.all { it.pendingSend })
        assertTrue(posted.isEmpty())
    }

    @Test fun immediateExpiryEndsOnceWithoutStartingPreparation() = runBlocking {
        var ended = 0
        val queue = outbox(beginTask = { expire ->
            expire()
            return@outbox { ended++ }
        }) { _, _ -> error("expired") }
        assertFalse(queue.enqueue(saved, listOf(lee), PhotoUploads()) { error("expired") })
        assertEquals(1, ended)
        assertTrue(queue.active.isEmpty())
        assertTrue(drafts.single().review.isEmpty())
    }

    @Test fun sendContinuesOutsideTheComposerAndPreservesTheConfirmedSelection() = runBlocking {
        val start = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val queue = outbox { author, draft ->
            assertEquals(lee, author)
            assertEquals("A wave", draft.images.single().alt)
            assertEquals("private", draft.audiences[author.key])
            assertEquals(setOf(lee.key), flushed.first { it.savedAt == 1L }.review)
            start.complete(Unit)
            release.await()
            null
        }
        assertTrue(queue.enqueue(withPhoto, listOf(lee), PhotoUploads()) {
            Draft(saved.text, images = listOf(ImageAttachment(byteArrayOf(1), "A wave")), audiences = saved.audiences)
        })
        start.await()
        val first = queue.active.single()
        assertFalse(queue.enqueue(saved, listOf(lee), PhotoUploads()) { error("duplicate") })
        drafts = drafts.updated(SavedDraft("Still writing", savedAt = 2))
        assertTrue(queue.sending(1))
        assertTrue(posted.isEmpty())
        release.complete(Unit)
        first.job.join()
        assertEquals("Still writing", drafts.single().text)
        assertEquals(listOf(setOf(lee.key)), posted)
        assertTrue(queue.active.isEmpty())
    }

    @Test fun confirmedReplyKeepsParentAndAudienceWhileTheNextDraftIsEdited() = runBlocking {
        val parent = Post("parent", Network.Mastodon, "Sam", "@sam", null, Epoch, "Private",
            visibility = "private", host = lee.host, via = lee.key)
        val reply = withPhoto.copy(replyTo = parent)
        val start = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val queue = outbox { author, draft ->
            assertEquals(lee, author)
            assertEquals(parent, draft.replyTo)
            assertNull(draft.editing)
            assertEquals("private", draft.audiences[author.key])
            assertEquals("A wave", draft.images.single().alt)
            assertEquals(parent, flushed.single().replyTo)
            assertEquals(setOf(lee.key), flushed.single().review)
            start.complete(Unit)
            release.await()
            null
        }
        assertTrue(queue.enqueue(reply, listOf(lee), PhotoUploads()) {
            Draft("stale", replyTo = parent.copy(id = "other"), editing = parent,
                images = listOf(ImageAttachment(byteArrayOf(1), "A wave")))
        })
        start.await()
        val first = queue.active.single()
        assertTrue(posted.isEmpty())
        assertTrue(defaults.isEmpty())
        val next = reply.copy(savedAt = 2, text = "Another reply", photos = emptyList())
        drafts = drafts.updated(next)
        release.complete(Unit)
        first.job.join()
        assertEquals(listOf(next), drafts)
        assertEquals(listOf(setOf(lee.key)), posted)
        assertTrue(defaults.isEmpty())
    }

    @Test fun replyCannotFanOutOrSwitchAuthorsOnARestrictedParent() = runBlocking {
        val parent = Post("parent", Network.Mastodon, "Sam", "@sam", null, Epoch, "Private",
            visibility = "private", host = lee.host, via = lee.key)
        val queue = outbox { _, _ -> error("Unexpected send") }
        val multi = saved.copy(replyTo = parent, selected = setOf(lee.key, mia.key))
        assertFalse(queue.enqueue(multi, listOf(lee, mia), PhotoUploads()) { error("Prepared") })
        val wrongAuthor = saved.copy(replyTo = parent.copy(via = mia.key))
        assertFalse(queue.enqueue(wrongAuthor, listOf(lee), PhotoUploads()) { error("Prepared") })
        assertTrue(queue.active.isEmpty())
        assertTrue(drafts.isEmpty())
    }

    @Test fun partialSuccessAndLostAcknowledgementRecoverOnlyTheAmbiguousDestination() = runBlocking {
        val calls = mutableListOf<String>()
        val queue = outbox { author, _ ->
            calls += author.key
            val checkpoint = flushed.single()
            assertEquals(setOf(author.key), checkpoint.review)
            if (author == mia) {
                assertEquals(setOf(mia.key), checkpoint.selected)
                throw SocketTimeoutException()
            }
            null
        }
        val both = saved.copy(selected = setOf(lee.key, mia.key))
        val uploads = PhotoUploads()
        assertTrue(queue.enqueue(both, listOf(lee, mia), uploads) { Draft("Hello") })
        queue.active.single().job.join()
        val encoded = json.encodeToString(drafts.single())
        assertFalse(encoded.contains(lee.token) || encoded.contains(mia.token))
        val retry = json.decodeFromString<SavedDraft>(encoded)
        assertEquals(setOf(mia.key), retry.review)
        assertEquals(retry.review, retry.selected)
        assertEquals(retry.review, retry.owners)
        assertTrue(retry.pendingSend && retry.audiences.isEmpty())
        assertSame(uploads, queue.uploads(retry.savedAt))
        assertEquals(listOf(setOf(lee.key)), posted)
        val restarted = outbox { _, _ -> error("cannot automatically resend") }
        assertTrue(restarted.active.isEmpty())
        assertEquals(listOf(lee.key, mia.key), calls)
    }

    @Test fun retryingAnotherDestinationDoesNotEraseOrSendTheUnconfirmedAudience() = runBlocking {
        val retry = saved.copy(selected = setOf(mia.key), owners = setOf(mia.key), review = setOf(lee.key))
        val queue = outbox { account, payload ->
            assertEquals(mia, account)
            assertTrue(payload.audiences.isEmpty())
            throw HttpError(422, "", "Rejected")
        }
        assertTrue(queue.enqueue(retry, listOf(mia), PhotoUploads()) { Draft(retry.text) })
        queue.active.single().job.join()
        val reopened = json.decodeFromString<SavedDraft>(json.encodeToString(drafts.single()))
        assertEquals(retry.audiences, reopened.audiences)
        assertEquals(retry.review, reopened.review)
        assertEquals(retry.selected, reopened.selected)
    }

    @Test fun successfulRetryKeepsAnUnselectedUnknownOutcomeForReview() = runBlocking {
        val calls = mutableListOf<Account>()
        val retry = withPhoto.copy(
            owners = setOf(mia.key), selected = setOf(mia.key), review = setOf(lee.key),
            only = setOf(lee.key, mia.key),
        )
        val queue = outbox { author, payload ->
            calls += author
            assertEquals(mia, author)
            assertTrue(payload.audiences.isEmpty())
            null
        }
        val uploads = PhotoUploads()
        assertTrue(queue.enqueue(retry, listOf(mia), uploads) {
            Draft(retry.text, images = listOf(ImageAttachment(byteArrayOf(1), "A wave")))
        })
        assertEquals(setOf(mia.key), queue.active.single().original.owners)
        queue.active.single().job.join()
        assertEquals(listOf(mia), calls)
        assertEquals(listOf(setOf(mia.key)), posted)
        val restored = json.decodeFromString<List<SavedDraft>>(json.encodeToString(flushed)).single()
        assertTrue(restored.pendingSend)
        assertEquals(setOf(lee.key), restored.review)
        assertEquals(restored.review, restored.owners)
        assertEquals(restored.review, restored.only)
        assertEquals(emptySet<String>(), restored.selected)
        assertEquals(withPhoto.photos, restored.photos)
        assertEquals(saved.audiences, restored.audiences)
        assertTrue(restored.availableTo(listOf(lee)))
        assertFalse(restored.availableTo(listOf(mia)))
        assertSame(uploads, queue.uploads(restored.savedAt))
    }

    @Test fun cancelledOrRejectedRetriesKeepEarlierLostResponsesUntilSuccess() = runBlocking {
        var attempts = 0
        val queue = outbox { _, _ ->
            when (++attempts) {
                1 -> throw SocketTimeoutException()
                2 -> throw UploadStopped()
                3 -> throw HttpError(422, "", "Rejected")
                else -> null
            }
        }
        var retry = withPhoto
        repeat(4) { index ->
            assertTrue(queue.enqueue(retry, listOf(lee), PhotoUploads()) {
                Draft(saved.text, images = listOf(ImageAttachment(byteArrayOf(1), "A wave")))
            })
            queue.active.single().job.join()
            assertEquals(index + 1, attempts)
            if (index < 3) {
                retry = json.decodeFromString<SavedDraft>(json.encodeToString(drafts.single()))
                assertEquals(setOf(lee.key), retry.review)
                assertEquals(withPhoto.photos, retry.photos)
                assertEquals(saved.audiences, retry.audiences)
            }
        }
        assertTrue(drafts.isEmpty())
        assertEquals(listOf(setOf(lee.key)), posted)
    }

    @Test fun cancellingTheFirstUploadDoesNotCreateAnUnknownOutcome() = runBlocking {
        val queue = outbox { _, _ -> throw UploadStopped() }
        assertTrue(queue.enqueue(withPhoto, listOf(lee), PhotoUploads()) {
            Draft(saved.text, images = listOf(ImageAttachment(byteArrayOf(1), "A wave")))
        })
        queue.active.single().job.join()
        assertTrue(drafts.single().review.isEmpty())
        assertEquals(saved.selected, drafts.single().selected)
        assertTrue(posted.isEmpty())
    }

    @Test fun cancelQueuedAndPreparingWorkAndKeepFailedFilesEditable() = runBlocking {
        val queue = outbox { _, _ -> error("no file ready") }
        val preparing = CompletableDeferred<Unit>()
        queue.enqueue(withPhoto, listOf(lee), PhotoUploads()) { preparing.complete(Unit); awaitCancellation() }
        preparing.await()
        queue.enqueue(withPhoto.copy(savedAt = 2), listOf(lee), PhotoUploads()) { error("must stay queued") }
        val (first, second) = queue.active
        assertTrue(first.preparing && !second.preparing)
        queue.cancel(second)
        queue.cancel(first)
        queue.enqueue(withPhoto.copy(savedAt = 3), listOf(lee), PhotoUploads()) { error("unreadable") }
        queue.active.single().job.join()
        assertEquals(3, drafts.size)
        assertTrue(drafts.all { it.pendingSend && it.review.isEmpty() && it.photos == withPhoto.photos })
        assertTrue(queue.errors(3).isNotEmpty())
        assertTrue(posted.isEmpty())
    }

    @Test fun missingOrEmptyMediaNeverReachesAnyDestination() = runBlocking {
        var calls = 0
        val queue = outbox { _, _ -> calls++; null }
        val both = setOf(lee.key, mia.key)
        val photos = withPhoto.copy(photos = withPhoto.photos + DraftPhoto("second", "Foam"),
            owners = both, selected = both, review = setOf(mia.key))
        val videoKeys = setOf(videoAccount.key)
        val movie = SavedDraft("Clip", savedAt = 2, video = "local.mp4", owners = videoKeys, selected = videoKeys)
        suspend fun rejected(original: SavedDraft, targets: List<Account>, prepare: suspend () -> Draft) {
            assertTrue(queue.enqueue(original, targets, PhotoUploads(), prepare))
            queue.active.single().job.join()
            assertEquals(0, calls)
            assertEquals(original.copy(pendingSend = true), drafts.single { it.savedAt == original.savedAt })
            assertEquals(original.owners, queue.errors(original.savedAt).keys)
            assertTrue(posted.isEmpty())
        }
        val valid = ImageAttachment(byteArrayOf(1), "A wave")
        rejected(photos, listOf(lee, mia)) { Draft("Hello", images = listOf(valid)) }
        rejected(photos, listOf(lee, mia)) { Draft("Hello", images = listOf(valid, ImageAttachment(byteArrayOf(), "Foam"))) }
        rejected(movie, listOf(videoAccount)) { error("File removed while queued") }
        rejected(movie, listOf(videoAccount)) { Draft("Clip") }
        rejected(movie, listOf(videoAccount)) { Draft("Clip", video = VideoAttachment(RequestBody.EMPTY, "clip.mp4")) }
        rejected(movie, listOf(videoAccount)) { Draft("Clip", video = VideoAttachment(RequestBody("video/mp4"), "clip.mp4")) }
        assertTrue(flushed.isEmpty())
        // Both a replacement iOS file and a readable Android stream of unknown length may be sent.
        for (body in listOf(RequestBody("video/mp4", byteArrayOf(1)), RequestBody("video/mp4", native = Any()))) {
            assertTrue(queue.enqueue(movie, listOf(videoAccount), PhotoUploads()) {
                Draft("Clip", video = VideoAttachment(body, "clip.mp4"))
            })
            queue.active.single().job.join()
        }
        assertEquals(2, calls)
        assertEquals(photos.copy(pendingSend = true), drafts.single())
    }

    @Test fun signOutStopsLaterAccountsAndPreservesTheInterruptedCheckpoint() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val queue = outbox { account, _ ->
            assertEquals(lee, account)
            started.complete(Unit)
            awaitCancellation()
        }
        val both = saved.copy(selected = setOf(lee.key, mia.key))
        assertFalse(queue.enqueue(saved, listOf(mia), PhotoUploads()) { error("wrong account") })
        assertTrue(queue.enqueue(both, listOf(lee, mia), PhotoUploads()) { Draft("Hello") })
        started.await()
        val job = queue.active.single().job
        queue.disconnect(lee.key, drafts)
        job.join()
        assertTrue(queue.active.isEmpty() && posted.isEmpty())
        assertFalse(drafts.single().availableTo(listOf(mia)))
        assertEquals(setOf(lee.key), drafts.single().review)
        repeat(40) { drafts = drafts.updated(SavedDraft("Another", savedAt = 10L + it)) }
        assertEquals(31, drafts.size)
        assertTrue(drafts.any { it.savedAt == 1L && it.pendingSend })
    }

    @Test fun failedHandoffOrMissingDraftOwnerDoesNotStartASend() = runBlocking {
        var writes = 0
        val queue = outbox(save = { writes++; error("storage unavailable") }) { _, _ -> error("unexpected send") }
        for (draft in listOf(saved.copy(owners = setOf("gone")), saved.copy(review = setOf("gone")), saved.copy(only = setOf(mia.key)))) {
            assertFalse(queue.enqueue(draft, listOf(lee), PhotoUploads()) { error("unexpected preparation") })
        }
        assertEquals(0, writes)
        assertFalse(queue.enqueue(saved, listOf(lee), PhotoUploads()) { error("unexpected preparation") })
        assertEquals(1, writes)
        assertTrue(reports.last().isNotBlank())
        assertTrue(queue.active.isEmpty() && drafts.isEmpty())
    }

    @Test fun failedFlushDoesNotSendOrMarkUnattemptedAccounts() = runBlocking {
        val sent = mutableListOf<Account>()
        val queue = outbox(flush = { error("storage unavailable") }) { account, _ -> sent += account; null }
        val both = saved.copy(selected = setOf(lee.key, mia.key), review = setOf(mia.key))
        assertTrue(queue.enqueue(both, listOf(lee, mia), PhotoUploads()) { Draft("Hello") })
        queue.active.single().job.join()
        assertTrue(sent.isEmpty() && queue.active.isEmpty())
        assertEquals(setOf(mia.key), drafts.single().review)
        assertEquals(both.selected, drafts.single().selected)
        assertTrue(reports.isNotEmpty())
    }

    @Test fun unexpectedPublishFailureOrCancellationLeavesOnlyUnconfirmedTargets() = runBlocking {
        for (failure in listOf(IllegalStateException("lost response"), CancellationException("interrupted"))) {
            val sent = mutableListOf<Account>()
            val queue = outbox(publish = { _, author, _ ->
                sent += author
                if (author == mia) throw failure
                PublishResult(emptyMap(), emptySet())
            }) { _, _ -> error("unexpected send") }
            val both = saved.copy(selected = setOf(lee.key, mia.key))
            assertTrue(queue.enqueue(both, listOf(lee, mia), PhotoUploads()) { Draft("Hello") })
            queue.active.single().job.join()
            assertEquals(listOf(lee, mia), sent)
            assertEquals(setOf(mia.key), drafts.single().review)
            assertEquals(setOf(mia.key), drafts.single().selected)
            assertTrue(queue.active.isEmpty())
        }
    }

    @Test fun acknowledgedPostsAreNeverResentAfterCleanupOrRefreshFailures() = runBlocking {
        var calls = 0
        var flushes = 0
        var deletes = 0
        val queue = outbox(
            delete = {
                deletes++
                if (deletes == 1) error("interrupted cleanup")
                drafts = emptyList()
            },
            flush = { if (++flushes > 1) error("storage unavailable") },
            posted = { _, _ -> error("refresh failed") },
        ) { _, _ -> calls++; null }
        assertTrue(queue.enqueue(saved, listOf(lee), PhotoUploads()) { Draft("Hello") })
        queue.active.single().job.join()
        assertEquals(1, calls)
        assertEquals(2, deletes)
        assertTrue(reports.isNotEmpty())
        assertTrue(queue.active.isEmpty() && drafts.isEmpty())
    }

    @Test fun cancelledScopeNeverHidesDraftEvenBeforeFirstDispatch() = runBlocking {
        val job = Job()
        val scope = CoroutineScope(coroutineContext + job)
        val queue = scope.outbox { _, _ -> error("unexpected send") }
        assertTrue(queue.enqueue(saved, listOf(lee), PhotoUploads()) { error("unexpected preparation") })
        job.cancel()
        job.join()
        assertTrue(queue.active.isEmpty())
        assertTrue(drafts.single().pendingSend && drafts.single().review.isEmpty())
        assertFalse(queue.enqueue(saved.copy(savedAt = 2), listOf(lee), PhotoUploads()) { error("unexpected preparation") })
        assertEquals(1, drafts.size)
    }

    @Test fun latestAcceptedAccountsWinBeforeEarlierSendFinishes() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val queue = outbox { _, _ -> release.await(); null }
        assertTrue(queue.enqueue(saved, listOf(lee), PhotoUploads()) { Draft("First") })
        assertEquals(setOf(lee.key), defaults)
        val second = SavedDraft("Second", savedAt = 2, selected = setOf(mia.key))
        assertTrue(queue.enqueue(second, listOf(mia), PhotoUploads()) { Draft("Second") })
        assertEquals(setOf(mia.key), defaults)
        val jobs = queue.active.map { it.job }
        release.complete(Unit)
        jobs.forEach { it.join() }
        assertEquals(setOf(mia.key), defaults)
        val original = Post("id", Network.Mastodon, "Lee", "@lee", null, Epoch, "Post", host = lee.host)
        assertTrue(queue.enqueue(saved.copy(quote = original), listOf(lee), PhotoUploads()) { Draft("Quote", quote = original) })
        queue.active.single().job.join()
        assertEquals(setOf(mia.key), defaults)
    }

    @Test fun pinnedAndRestoredGroupsRequireTheirOwnAddressAndAnEligibleAccount() = runBlocking {
        val group = Showcase(Network.Friendica, "group", "https://forum.invalid/group", "forum.invalid", "Forum", "", null, "forum@forum.invalid")
        val pinned = Groups.showcase(Groups.source(group), listOf(lee))
        assertEquals(group.name, pinned.name)
        val original = saved.copy(group = pinned, text = Groups.mention(pinned) + "Hello")
        val restored = json.decodeFromString<SavedDraft>(json.encodeToString(original))
        val queue = outbox { _, payload ->
            assertEquals(restored.text, payload.text)
            assertEquals(restored.audiences, payload.audiences)
            null
        }
        for (wrong in listOf("Hello", "@forum@forum.invalid.other Hello")) {
            assertFalse(queue.enqueue(restored.copy(text = wrong), listOf(lee), PhotoUploads()) { error("missing group") })
        }
        assertFalse(queue.enqueue(restored.copy(selected = setOf(mia.key)), listOf(mia), PhotoUploads()) { error("ineligible") })
        assertTrue(queue.enqueue(restored, listOf(lee), PhotoUploads()) { Draft("Stale preparation") })
        queue.active.single().job.join()
        assertTrue(defaults.isEmpty())
        val lemmy = group.copy(network = Network.Lemmy, kind = "community", name = "wave@forum.invalid")
        val account = lee.copy(network = Network.Lemmy)
        assertEquals(listOf(account), Groups.posters(lemmy, listOf(lee, account)))
        assertTrue(Groups.addressedTo(lemmy, "", lemmy.name))
        assertFalse(Groups.addressedTo(lemmy, "", "other@forum.invalid"))
    }
}
