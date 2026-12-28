package app.marumaru

import app.marumaru.net.json
import app.marumaru.ui.state.SavedDraft
import app.marumaru.ui.state.DraftProtection
import app.marumaru.ui.state.fileDraftStorage
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftStorageTest {
    private val original = SavedDraft(
        "Draft", savedAt = 77, selected = setOf("reader"), owners = setOf("reader"),
        parts = listOf("Second"), audiences = mapOf("reader" to "private"),
    )
    private val pending = original.copy(pendingSend = true, review = original.owners)
    private var preferences: String? = json.encodeToString(listOf(original))
    private var disk: String? = null
    private var fail = false
    private fun open() = fileDraftStorage(
        readFile = { disk },
        replace = { check(!fail); disk = it },
        legacy = { preferences },
        removeLegacy = { preferences = null },
    )

    @Test fun aRelaunchAfterSubmittingRecoversReviewEvenIfTheOldPreferenceRemains() {
        val old = preferences
        val store = open()
        assertEquals(listOf(original), store.restore())
        store.save(listOf(pending))
        assertNull(preferences)
        preferences = old
        val reopened = open()
        assertEquals(listOf(pending), reopened.restore())
        reopened.save(emptyList(), commit = true)
        preferences = old
        assertTrue(open().restore().isEmpty())
    }

    @Test fun failedMigrationKeepsTheLegacyDraftAndFailedCleanupKeepsTheReview() {
        val store = open()
        store.restore()
        fail = true
        assertTrue(runCatching { store.save(listOf(pending)) }.isFailure)
        assertEquals(listOf(original), open().restore())
        fail = false
        store.save(listOf(pending))
        fail = true
        assertTrue(runCatching { store.save(emptyList()) }.isFailure)
        assertEquals(listOf(pending), open().restore())
    }

    @Test fun damagedStorageNeverFallsBackToAnUnconfirmedCopyOrAcceptsWrites() {
        disk = "{"
        val store = open()
        assertTrue(runCatching { store.restore() }.isFailure)
        assertTrue(runCatching { store.save(listOf(original)) }.isFailure)
        assertEquals("{", disk)
    }

    @Test fun readingLegacyDraftsMigratesOnlyAfterProtectionSucceeds() {
        var available = false
        val copies = mutableListOf<String>()
        val protection = DraftProtection(
            seal = { check(available); copies += it; copies.lastIndex.toString() },
            open = { check(available); copies[it.toInt()] },
        )
        fun protectedStore() = fileDraftStorage(
            readFile = { disk },
            replace = { disk = it },
            legacy = { preferences },
            removeLegacy = { preferences = null },
            protection = protection,
        )
        val old = preferences
        val first = protectedStore()
        assertTrue(runCatching { first.restore() }.isFailure)
        assertEquals(old, preferences)
        assertNull(disk)
        available = true
        assertEquals(listOf(original), first.restore())
        assertNull(preferences)
        assertEquals("drafts-v2:0", disk)
        first.save(listOf(pending))
        assertEquals("drafts-v2:1", disk)
        available = false
        val second = protectedStore()
        assertTrue(runCatching { second.restore() }.isFailure)
        assertTrue(runCatching { second.save(emptyList()) }.isFailure)
        assertEquals("drafts-v2:1", disk)
        available = true
        assertEquals(listOf(pending), second.restore())
    }
}
