package app.marumaru

import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.net.json
import app.marumaru.ui.state.DraftMedia
import app.marumaru.ui.state.DraftPhoto
import app.marumaru.ui.state.SavedDraft
import app.marumaru.ui.state.fileDraftStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftMediaTest {
    private val directory = "/container/support/draft-media"
    private val photo = "e4a5e39a-7dc3-4c48-bd48-e8917a2756f9.heic"
    private val video = "df8bc714-0b21-4d79-b249-749883ed244d.mp4"
    private val author = Account(Network.Private, "island.invalid", "@kai", "private-token")
    private val draft = SavedDraft(
        "Hello", savedAt = 1, photos = listOf(DraftPhoto("$directory/$photo", "A wave")),
        owners = setOf(author.key), selected = setOf(author.key),
    )
    private var disk: String? = null
    private var failWrite = false
    private val removed = mutableListOf<String>()

    private fun open(dir: String = directory, files: List<String> = emptyList()) = fileDraftStorage(
        readFile = { disk },
        replace = { check(!failWrite); disk = it },
        legacy = { null },
        removeLegacy = {},
        media = DraftMedia(dir, { files }, { removed += it }),
    )

    @Test fun pendingMediaFollowsTheContainerAndStaysPrivateAfterRelaunch() {
        val movie = draft.copy(savedAt = 2, photos = emptyList(), video = "$directory/$video",
            pendingSend = true, review = draft.owners)
        val store = open()
        store.restore()
        store.save(listOf(draft, movie))
        val encoded = checkNotNull(disk)
        assertFalse(encoded.contains(author.token))
        assertFalse(encoded.contains("/container"))
        val saved = json.decodeFromString<List<SavedDraft>>(encoded)
        assertEquals("draft-media/$photo", saved.first().photos.single().ref)
        assertEquals("draft-media/$video", saved.last().video)

        val moved = "/next/support/draft-media"
        val restored = open(moved, listOf(photo, video)).restore()
        assertEquals(draft.copy(photos = listOf(DraftPhoto("$moved/$photo", "A wave"))), restored.first())
        assertEquals(movie.copy(video = "$moved/$video"), restored.last())
        val other = author.copy(handle = "@lee", token = "other-token")
        assertTrue(restored.none { it.availableTo(listOf(other)) })
        assertTrue(restored.all { it.availableTo(listOf(author)) })
        assertTrue(removed.isEmpty())
    }

    @Test fun neverClaimsTemporaryFilesOrPathsOutsideTheManagedNamespace() {
        val paths = listOf(
            "/tmp/$photo", "/unrelated/draft-media/$photo", "$directory-other/$photo",
            "$directory/../$photo", "$directory/subdir/$photo", "$directory/notes.txt",
        )
        val legacy = draft.copy(photos = paths.map { DraftPhoto(it) }, video = "/tmp/$video")
        val store = open()
        store.restore()
        store.save(listOf(legacy))
        val reopened = open()
        assertEquals(listOf(legacy), reopened.restore())
        reopened.save(emptyList())
        assertTrue(removed.isEmpty())
    }

    @Test fun onlySuccessfulRestoreCanSweepAbandonedPickerCopies() {
        val files = listOf(photo, video, "notes.txt", "../$photo", "/tmp/$video", "$photo.bak")
        val store = open()
        store.restore()
        store.save(listOf(draft))
        val good = disk
        disk = "{"
        assertTrue(runCatching { open(files = files).restore() }.isFailure)
        assertTrue(removed.isEmpty())
        disk = good
        assertEquals(listOf(draft), open(files = files).restore())
        assertEquals(listOf("$directory/$video"), removed)
    }

    @Test fun failedReplacementPreservesTheLastCommittedAttachmentUntilRetry() {
        val store = open()
        store.restore()
        store.save(listOf(draft))
        failWrite = true
        assertTrue(runCatching { store.save(emptyList(), commit = true) }.isFailure)
        assertTrue(removed.isEmpty())
        assertEquals(listOf(draft), open(files = listOf(photo)).restore())
        failWrite = false
        store.save(emptyList(), commit = true)
        assertEquals(listOf("$directory/$photo"), removed)
    }

    @Test fun aPartialSendAndAnotherDraftKeepTheSamePhotoUntilItsLastReferenceIsGone() {
        val both = setOf("first", "second")
        val pending = draft.copy(savedAt = 2, owners = both, selected = both, pendingSend = true)
        val remaining = setOf("second")
        val store = open()
        store.restore()
        store.save(listOf(draft, pending))
        store.save(listOf(draft, pending.copy(owners = remaining, selected = remaining, review = remaining)))
        store.save(listOf(draft))
        assertTrue(removed.isEmpty())
        store.save(emptyList())
        assertEquals(listOf("$directory/$photo"), removed)
    }

    @Test fun anotherDeletionCannotReleaseAPhotoFromAFailedUndo() {
        val second = draft.copy(savedAt = 2, photos = emptyList(), video = "$directory/$video")
        val store = open()
        store.restore()
        store.save(listOf(draft, second))
        store.preserveUndo(draft)
        store.save(listOf(second))
        failWrite = true
        assertTrue(runCatching { store.save(listOf(draft, second)) }.isFailure)
        store.preserveUndo(second)
        assertTrue(removed.isEmpty())
        failWrite = false
        store.save(listOf(draft))
        store.preserveUndo(null)
        assertEquals(listOf("$directory/$video"), removed)
        assertEquals(listOf(draft), open().restore())
    }

    @Test fun undoKeepsTheAttachmentUntilRestoredOrDismissed() {
        val store = open()
        store.restore()
        store.save(listOf(draft))
        store.preserveUndo(draft)
        store.save(emptyList())
        assertTrue(removed.isEmpty())
        store.save(listOf(draft))
        store.preserveUndo(null)
        assertTrue(removed.isEmpty())
        store.preserveUndo(draft)
        store.save(emptyList())
        assertTrue(removed.isEmpty())
        store.preserveUndo(null)
        assertEquals(listOf("$directory/$photo"), removed)
    }
}
