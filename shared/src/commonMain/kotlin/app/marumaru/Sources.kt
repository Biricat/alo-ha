package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put


/** Feeds and sign-in. Everything here blocks; callers run it on Dispatchers.IO. */
object Sources {

    /** Following: each signed-in account's home timeline. */
    fun following(accounts: List<Account>): List<Job> =
        accounts.map { a -> job("${networkName(a.network, a.host)} (${a.handle})") { cursor -> home(a, cursor) } }

    /** All: public posts from every network, from your own server where you have one. */
    fun all(accounts: List<Account>): List<Job> = publicNetworks.map { n ->
        val a = accounts.firstOrNull { it.network == n }
        job(n.label) { cursor -> public(n, a, cursor) }
    }

    /** One page of [n]'s public "popular" feed; Discover's Popular posts page through the same source. */
    suspend fun public(n: Network, a: Account?, cursor: String?): Page = n.client?.timeline?.popular(a?.host ?: Browse.host(n), a, cursor) ?: when (n) {
        Network.Private -> Page(emptyList(), null)
        else -> Page(emptyList(), null)
    }

    private suspend fun home(a: Account, cursor: String?): Page = a.network.client?.timeline?.home(a, cursor) ?: when (a.network) {
        Network.Private -> PrivateNet.feed(a, cursor)
        else -> Page(emptyList(), null)
    }

    /** How [n] renews an expired token, if its tokens expire. */
    fun renewer(n: Network): ((Account) -> Account)? = when (n) {
        else -> null
    }

    fun <T> authed(a: Account, block: (String) -> T): T = Session.authed(a, block)

    // ================= sign-in =================

    /** Completes a browser sign-in from the redirect back into the app. */
    suspend fun finishRedirect(redirect: String, p: PendingAuth): Account {
        val params = io.ktor.http.Url(redirect).parameters
        p.network.client?.signIn?.let { return it.finish(params, p) }
        return finishRedirect(params, p)
    }

    private fun finishRedirect(uri: io.ktor.http.Parameters, p: PendingAuth): Account = when (p.network) {
        else -> error("${p.network.label} doesn't sign in through the browser.")
    }

    /** Thrown when the account has two-factor sign-in; ask for the code and call again with it. */
    class NeedsCode : Exception("Enter the 6-digit code from your authenticator app.")

}
