package app.marumaru

import android.content.SharedPreferences
import app.marumaru.model.Account
import app.marumaru.model.AccountStorageUnavailable
import app.marumaru.model.AccountStore
import app.marumaru.model.Network
import app.marumaru.platform.Prefs
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class AccountStorageTest {
    private val saved = Account(Network.Nostr, "relays", "@one", "existing")
    private val other = Account(Network.Mastodon, "social.invalid", "@two", "new")

    @Test fun unreadableStorageBlocksEveryWriteAndCanRecoverWithoutReinstalling() {
        var locked = true
        var disk = listOf(saved)
        var writes = 0
        val store = AccountStore({ check(!locked) { "private data" }; disk }) { list, _ ->
            writes++
            disk = list
        }
        assertNull(store.loadOrNull())
        for (operation in listOf<() -> Unit>(
            { store.load() }, { store.save(emptyList()) }, { store.signIn(other) },
            { store.prefer(saved) }, { store.remove(saved.key) },
            { store.replace(saved, saved.copy(preferred = true)) },
            { store.renew(saved, saved.copy(token = "changed")) },
        )) {
            val error = runCatching(operation).exceptionOrNull()
            assertTrue(error is AccountStorageUnavailable)
            assertFalse(error.toString().contains("private data"))
        }
        assertEquals(0, writes)
        locked = false
        assertEquals(listOf(saved), store.load())
        assertEquals(listOf(saved, other), store.signIn(other))
        assertEquals(listOf(saved, other), disk)
        assertEquals(1, writes)
    }

    @Test fun emptyStorageStillAcceptsTheFirstAccount() {
        var disk = emptyList<Account>()
        val store = AccountStore({ disk }) { list, _ -> disk = list }
        assertEquals(emptyList<Account>(), store.loadOrNull())
        store.signIn(other)
        assertEquals(listOf(other), disk)
    }

    @Test fun failureWhileSealingDoesNotReportSuccessfulSignIn() {
        val store = AccountStore({ listOf(saved) }) { _, _ -> error("key unavailable") }
        assertTrue(runCatching { store.signIn(other) }.exceptionOrNull() is AccountStorageUnavailable)
        assertEquals(listOf(saved), store.load())
    }

    @Test fun everyAccountChangeWaitsForPersistence() {
        var disk = emptyList<Account>()
        val store = AccountStore({ disk }) { list, commit ->
            assertTrue(commit)
            disk = list
        }
        store.signIn(saved)
        store.replace(saved, saved.copy(secret = "imported"))
        assertEquals("imported", disk.single().secret)
        store.prefer(saved)
        assertTrue(disk.single().preferred)
        store.remove(saved.key)
        assertTrue(disk.isEmpty())
    }

    @Test fun failedCommitRestoresTheOriginalRecordBeforeRetry() {
        val disk = mutableMapOf("sealed" to "original")
        val visible = disk.toMutableMap()
        var full = true
        // Like Android, make edits visible even when the synchronous disk write fails.
        fun editor(): SharedPreferences.Editor {
            val updates = mutableMapOf<String, String?>()
            return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { proxy, method, args ->
                when (method.name) {
                    "remove" -> { updates[args!![0] as String] = null; proxy }
                    "putString" -> {
                        val values = requireNotNull(args)
                        updates[values[0] as String] = values[1] as String?
                        proxy
                    }
                    "commit" -> {
                        for ((key, value) in updates) {
                            if (value == null) visible.remove(key) else visible[key] = value
                        }
                        if (!full) {
                            disk.clear()
                            disk.putAll(visible)
                        }
                        !full
                    }
                    else -> error(method.name)
                }
            } as SharedPreferences.Editor
        }
        val shared = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, _ ->
            when (method.name) {
                "getAll" -> visible.toMap()
                "edit" -> editor()
                else -> error(method.name)
            }
        } as SharedPreferences
        val prefs = Prefs(shared)
        fun migrate() = prefs.edit(commit = true) { putString("sealedV2", "updated"); remove("sealed") }
        assertTrue(runCatching { migrate() }.isFailure)
        assertEquals(mapOf("sealed" to "original"), visible)
        assertEquals(disk, visible)
        full = false
        migrate()
        assertEquals(mapOf("sealedV2" to "updated"), disk)
        assertEquals(disk, visible)
    }
}
