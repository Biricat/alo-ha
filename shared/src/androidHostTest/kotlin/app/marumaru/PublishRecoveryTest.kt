package app.marumaru

import app.marumaru.features.Draft
import app.marumaru.features.ImageAttachment
import app.marumaru.features.PhotoUploads
import app.marumaru.features.UploadStopped
import app.marumaru.model.Account
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.net.HttpError
import app.marumaru.net.json
import app.marumaru.ui.state.SavedDraft
import app.marumaru.ui.state.publishDestinations
import app.marumaru.ui.state.renewedForPost
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class PublishRecoveryTest {
    private val author = Account(Network.Private, "example.invalid", "@mira", "")
    private val draft = Draft(
        "Hello", images = listOf(ImageAttachment(byteArrayOf(1, 2), "Wave")),
        audiences = mapOf(author.key to "circle"),
    )

    @Test fun knownConnectionFailureRetainsTheOriginalDraftForRetry() = runBlocking {
        val failed = publishDestinations(draft, listOf(author), emptyList()) { _, _, _ -> throw UnknownHostException() }
        assertEquals(setOf(author.key), failed.failed.keys)
        assertTrue(failed.review.isEmpty())
        val retry = publishDestinations(draft, listOf(author), emptyList()) { account, post, _ ->
            assertEquals("circle", post.audiences[account.key])
            assertEquals("Hello", post.text)
            assertArrayEquals(byteArrayOf(1, 2), post.images.single().bytes)
            null
        }
        assertTrue(retry.failed.isEmpty())
    }

    @Test fun lostResponseIsNotRetriedAndRequiresReviewAfterRelaunch() = runBlocking {
        val second = author.copy(handle = "@kai")
        val attempts = mutableListOf<String>()
        val result = publishDestinations(draft, listOf(author, second), emptyList()) { a, _, _ ->
            attempts += a.key
            if (a == second) throw SocketTimeoutException()
            null
        }
        assertEquals(listOf(author.key, second.key), attempts)
        assertEquals(setOf(second.key), result.failed.keys)
        val pending = SavedDraft(draft.text, selected = result.failed.keys, review = result.review)
        assertEquals(setOf(second.key), json.decodeFromString<SavedDraft>(json.encodeToString(pending)).review)
    }

    @Test fun onlyAcknowledgedAccountsLosePriorReviewOnInlineRetry() = runBlocking {
        val second = author.copy(handle = "@kai")
        val deselected = author.copy(handle = "@lee")
        val attempted = setOf(author.key, second.key)
        for (failure in listOf(UploadStopped(), HttpError(422, "", "Rejected"))) {
            val result = publishDestinations(draft, listOf(author, second), emptyList()) { account, _, _ ->
                if (account == second) throw failure
                null
            }
            assertTrue(result.reviewAfter(emptySet(), attempted).isEmpty())
            val previous = attempted + deselected.key
            assertEquals(setOf(second.key, deselected.key), result.reviewAfter(previous, attempted))
        }
    }

    @Test fun threadUsesTheRotatedSessionBeforeTheMainThreadPersistsIt() = runBlocking {
        val first = Account(Network.Bluesky, "one.invalid", "@mira", "old", "refresh", "did:plc:one")
        val rotated = first.copy(token = "new", refresh = "rotated")
        val second = first.copy(host = "two.invalid", token = "other")
        val changes = mutableListOf<Pair<Account, Account>>()
        val calls = mutableListOf<Account>()
        val result = publishDestinations(Draft("First"), listOf(first, second), listOf("Second"),
            onRenewed = { old, new -> changes += old to new },
        ) { account, part, renew ->
            calls += account
            if (account == first && part.replyTo == null) renew(rotated)
            if (part.replyTo != null) assertEquals("parent", part.replyTo?.id)
            Post("parent", Network.Bluesky, "Mira", "@mira", null, Epoch, part.text)
        }
        assertTrue(result.failed.isEmpty())
        assertEquals(listOf(first, rotated, second, second), calls)
        assertEquals(listOf(first to rotated), changes)
        val preferred = first.copy(preferred = true)
        assertEquals(rotated.copy(preferred = true), preferred.renewedForPost(first, rotated))
        val signedOut: Account? = null
        assertNull(signedOut.renewedForPost(first, rotated))
        assertNull(first.copy(token = "replacement").renewedForPost(first, rotated))
        assertNull(first.copy(refresh = "replacement").renewedForPost(first, rotated))
        assertNull(first.copy(extra = "did:plc:new").renewedForPost(first, rotated))
        assertNull(first.renewedForPost(first, rotated.copy(extra = "did:plc:new")))
        assertNull(first.renewedForPost(first, second))
    }

    @Test fun signOutDuringRenewalDoesNotSaveCredentialsOrContinueTheThread() = runBlocking {
        val uploads = PhotoUploads()
        var attempts = 0
        val result = publishDestinations(Draft("First", uploads = uploads), listOf(author), listOf("Second"),
            onRenewed = { _, _ -> fail("Renewed after sign-out") },
        ) { account, _, renew ->
            attempts++
            uploads.abandon()
            renew(account.copy(token = "late"))
            fail("Retried after sign-out")
            null
        }
        assertEquals(1, attempts)
        assertEquals(setOf(author.key), result.failed.keys)
        assertTrue(result.review.isEmpty())
    }

    @Test fun aRejectedLaterPartDoesNotMakeTheWholeThreadSafeToRepeat() = runBlocking {
        val result = publishDestinations(draft, listOf(author), listOf("Part two")) { _, d, _ ->
            if (d.replyTo != null) throw HttpError(422, "", "Rejected")
            Post("1", Network.Private, "Mira", "@mira", null, Epoch, "Hello")
        }
        assertEquals(setOf(author.key), result.review)
    }

    @Test fun signOutDuringAThreadLookupStopsTheNextPost() = runBlocking {
        val batch = PhotoUploads()
        val sent = mutableListOf<String>()
        val result = publishDestinations(draft.copy(uploads = batch), listOf(author), listOf("Part two")) { _, part, _ ->
            if (part.replyTo != null) batch.abandon()
            part.uploads?.checkActive()
            sent += part.text
            Post("1", Network.Private, "Mira", "@mira", null, Epoch, part.text)
        }
        assertEquals(listOf(draft.text), sent)
        assertEquals(setOf(author.key), result.failed.keys)
        assertEquals(setOf(author.key), result.review)
    }

    @Test fun cancellationStopsBeforeTryingAnotherAccount() {
        var calls = 0
        assertThrows(CancellationException::class.java) {
            runBlocking {
                publishDestinations(draft, listOf(author, author.copy(handle = "@kai")), emptyList()) { _, _, _ ->
                    calls++
                    throw CancellationException()
                }
            }
        }
        assertEquals(1, calls)
    }
}
