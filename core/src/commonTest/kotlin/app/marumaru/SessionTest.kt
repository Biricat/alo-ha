package app.marumaru

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

class SessionTest {
    private class MemoryVault : AccountVault {
        var saved: String? = null
        override fun readAccounts() = saved
        override fun writeAccounts(json: String) { saved = json }
        override var pending: String? = null
        val secrets = HashMap<String, String>()
        override fun readSecret(name: String) = secrets[name]
        override fun writeSecret(name: String, value: String?) { if (value == null) secrets.remove(name) else secrets[name] = value }
    }

    private val old = Account(Network.Bluesky, "bsky.social", "@me", token = "old", refresh = "r1")

    @AfterTest fun reset() { Session.store = null }

    @Test fun parallelRequestsRenewOnceAndSave() = runBlocking {
        val store = AccountStore(MemoryVault()).also { it.save(listOf(old)); Session.store = it }
        var renewals = 0
        val renew = { a: Account -> renewals++; a.copy(token = "new", refresh = "r2") }
        val results = (1..5).map {
            async {
                Session.withToken(old, renew) { t ->
                    delay(10)
                    if (t == "old") throw HttpError(401, "", "expired")
                    t
                }
            }
        }.awaitAll()
        assertEquals(List(5) { "new" }, results)
        assertEquals(1, renewals)
        assertEquals("new", store.current(old.key)?.token)
        assertEquals("r2", store.current(old.key)?.refresh)
    }

    @Test fun otherErrorsAreNotRenewed() = runBlocking {
        var renewals = 0
        val r = runCatching { Session.withToken(old, { a: Account -> renewals++; a }) { throw HttpError(500, "", "down") } }
        assertEquals(500, (r.exceptionOrNull() as HttpError).code)
        assertEquals(0, renewals)
    }

    @Test fun storeSurvivesReload() {
        val vault = MemoryVault()
        AccountStore(vault).save(listOf(old))
        assertEquals(listOf(old), AccountStore(vault).accounts.value)
    }
}
