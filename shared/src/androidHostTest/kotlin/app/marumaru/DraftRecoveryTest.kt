package app.marumaru

import app.marumaru.features.DraftPoll
import app.marumaru.model.Account
import app.marumaru.model.Epoch
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.net.json
import app.marumaru.ui.state.DraftPhoto
import app.marumaru.ui.state.Route
import app.marumaru.ui.state.SavedDraft
import app.marumaru.ui.state.draftAudiences
import app.marumaru.ui.state.updated
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class DraftRecoveryTest {
    private val author = Account(Network.Private, "island.invalid", "@kai", "private-token")
    private val target = Post("reply", Network.Private, "Lee", "@lee", null, Epoch, "Topic", host = author.host)
    private val draft = SavedDraft(
        "Hello", savedAt = 5, selected = setOf(author.key), audiences = mapOf(author.key to "members"),
        replyTo = target, photos = listOf(DraftPhoto("content://local/1", "Beach")), parts = listOf("Part two"),
        poll = DraftPoll(listOf("Yes", "No")), language = "en",
    )

    @Test fun offlineRestoreRetainsContextWithoutCredentials() {
        val encoded = json.encodeToString(draft)
        assertFalse(encoded.contains(author.token))
        val decoded = json.decodeFromString<SavedDraft>(encoded)
        assertEquals(draft, decoded)
        assertTrue(decoded.answers(target))
        assertFalse(decoded.answers(target.copy(host = "another.invalid")))
        assertTrue(decoded.availableTo(listOf(author)))
        assertFalse(decoded.availableTo(listOf(author.copy(handle = "@lee"))))
        assertFalse(decoded.copy(selected = emptySet(), audiences = emptyMap(), owners = setOf(author.key)).availableTo(emptyList()))
    }

    @Test fun newPostRouteRetainsTheExactAutosaveAndNeverFallsBackToAnotherDraft() {
        val route = Route.Compose(null)
        val current = draft.copy(savedAt = checkNotNull(route.draftId), replyTo = null)
        val older = current.copy(savedAt = 42, parts = listOf("Not this thread"))
        val saved = listOf(older).updated(current)
        assertEquals(current, saved.firstOrNull { it.savedAt == route.draftId })
        assertNull(saved.filterNot { it == current }.firstOrNull { it.savedAt == route.draftId })
        assertNull(Route.Compose(target).draftId)
        assertNull(Route.Compose(null, editing = target).draftId)
        assertEquals(42L, Route.Compose(null, draftId = 42).draftId)
    }

    @Test fun temporarilyDeselectedReviewAccountKeepsItsOwnAudienceOnTheSameHost() {
        val other = author.copy(handle = "@mo")
        val selected = setOf(other.key)
        val review = setOf(author.key)
        val audiences = mapOf(author.key to "circle", other.key to "members", "unrelated" to "public")
        val saved = draft.copy(selected = selected, review = review, audiences = audiences.draftAudiences(selected, review))
        val restored = json.decodeFromString<SavedDraft>(json.encodeToString(saved))
        assertEquals(mapOf(author.key to "circle", other.key to "members"), restored.audiences)
        assertFalse(restored.availableTo(listOf(other)))
        assertEquals(mapOf(other.key to "members"), restored.audiences.draftAudiences(selected, emptySet()))
    }

    @Test fun discardDoesNotReviveOrMergeIdenticalText() {
        val other = draft.copy(savedAt = 6, audiences = mapOf(author.key to "friends"))
        val drafts = listOf(draft).updated(other)
        assertEquals(2, drafts.size)
        val remaining = drafts.updated(SavedDraft("", savedAt = draft.savedAt))
        assertEquals(listOf(other), json.decodeFromString<List<SavedDraft>>(json.encodeToString(remaining)))
        assertEquals(1, remaining.updated(other.copy(text = "edited")).size)
    }

    @Test fun mediaOnlyAndOlderDraftsSurvive() {
        assertTrue(SavedDraft("", photos = draft.photos).hasContent)
        val old = json.decodeFromString<SavedDraft>("""{"text":"Old","savedAt":10,"title":"One"}""")
        assertEquals("Old", old.text)
        assertNull(old.selected)
    }

    @Test fun signingOutScopesKeptAndDeletedDraftsIncludingReplyContext() {
        val other = author.copy(handle = "@mo")
        val shared = draft.copy(selected = setOf(author.key, other.key))
        val separate = SavedDraft("Separate", owners = setOf(other.key))
        val reply = separate.copy(replyTo = target.copy(via = author.key))
        val saved = listOf(shared, separate, reply)
        assertEquals(listOf(separate), saved.filter { it.availableTo(listOf(other)) })
        assertEquals(saved, saved.filter { it.availableTo(listOf(author, other)) })
        assertEquals(listOf(separate), saved.filterNot { it.involves(author.key) })
        assertTrue(separate.copy(review = setOf(author.key)).involves(author.key))
    }
}
