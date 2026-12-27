package app.marumaru

import app.marumaru.features.Moderation
import app.marumaru.features.ModerationAction.*
import app.marumaru.features.hideOnAccount
import app.marumaru.features.submitModeration
import app.marumaru.features.target
import app.marumaru.model.*
import app.marumaru.net.json
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ModerationResponseTest {
    private val mastodon = Account(Network.Mastodon, "home.example", "@mira", "")
    private val lemmy = Account(Network.Lemmy, "forum.example", "@kai", "")
    private val users = listOf(mastodon, lemmy)
    private fun target(a: Account) = Post("17", a.network, "Lan", "@lan", null, Epoch, "Hello", host = a.host, via = a.key).target()

    @Test fun onlyConfirmedActionsHideThePersonOnTheChosenAccount() = runBlocking {
        for (a in users) {
            val action = if (a == mastodon) Mute else Block
            val field = if (a == mastodon) "muting" else "blocked"
            val x = target(a)
            for (confirmed in listOf(false, true)) {
                var rules = FilterSpec()
                val sent = mutableListOf<Account>()
                val ok = submitModeration({ users }, a.key, x, action) { chosen ->
                    sent.add(chosen)
                    val reply = json.parseToJsonElement("""{"$field":$confirmed}""")
                    runCatching { Moderation.confirmState(reply, field, true) }.isSuccess
                }
                if (ok) rules = rules.hideOnAccount(a.key, x)
                assertEquals(listOf(a), sent)
                assertEquals(confirmed, ok)
                assertEquals(if (confirmed) setOf(a.key) else emptySet<String>(), rules.fromAccounts.keys)
                assertEquals(confirmed, rules.hidesAuthor(x.network, x.handle, x.host))
            }
        }
    }

    @Test fun unsupportedRequestsAndStaleAccountsNeverFallBack() = runBlocking {
        assertFalse(submitModeration({ users }, lemmy.key, target(lemmy), Mute) { error("Unexpected send") })
        assertFalse(submitModeration({ listOf(lemmy) }, mastodon.key, target(mastodon), Block) { error("Unexpected send") })
        for (a in users) {
            var current = users
            assertFalse(submitModeration({ current }, a.key, target(a), Report) { false })
            assertTrue(submitModeration({ current }, a.key, target(a), Report) { it == a })
            assertFalse(submitModeration({ current }, a.key, target(a), Block) { current = users - a; true })
        }
    }
}
