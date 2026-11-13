package app.marumaru

/** The Following and All feeds, and finishing a browser sign-in. */
object Sources {

    /** Following: each signed-in account's home timeline. */
    fun following(accounts: List<Account>): List<Job> = accounts.filter { it.network.client.timeline != null }
        .map { a -> job("${networkName(a.network, a.host)} (${a.handle})") { cursor -> a.network.client.timeline!!.home(a, cursor) } }

    /** All: public posts from every network, from your own server where you have one. */
    fun all(accounts: List<Account>): List<Job> = publicNetworks.map { n ->
        val a = accounts.firstOrNull { it.network == n }
        job(n.label) { cursor -> public(n, a, cursor) }
    }

    /** One page of [n]'s public "popular" feed; Discover's Popular posts page through the same source. */
    suspend fun public(n: Network, a: Account?, cursor: String?): Page = n.client.timeline?.popular(a?.host ?: Browse.host(n), a, cursor) ?: Page(emptyList(), null)

    /** Completes a browser sign-in from the redirect back into the app. */
    suspend fun finishRedirect(redirect: String, p: PendingAuth): Account =
        (p.network.client.signIn ?: error("${p.network.label} doesn't sign in through the browser.")).finish(io.ktor.http.parseQueryString(redirect.substringAfter('?', "").substringBefore('#')), p)

    /** Thrown when the account has two-factor sign-in; ask for the code and call again with it. */
    class NeedsCode : Exception("Enter the 6-digit code from your authenticator app.")

    /** Thrown by a browser sign-in when this server takes a password in the app instead. */
    class NeedsPassword : Exception("This server takes a password.")
}
