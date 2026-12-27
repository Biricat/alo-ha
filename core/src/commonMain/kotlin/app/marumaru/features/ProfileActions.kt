package app.marumaru.features

import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.authorAddress
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.str
import kotlinx.serialization.json.JsonElement

/** Local account IDs are meaningful only at the server that issued them. */
fun Account.ownsProfile(p: Person): Boolean = network == p.network && when (network) {
    Network.Bluesky -> p.id.isNotBlank() && extra == p.id
    Network.Nostr -> p.id.isNotBlank() && token == p.id
    Network.Private -> host == p.host && handle.removePrefix("@").equals(p.handle.removePrefix("@"), true)
    else -> authorAddress(network, handle, host) == authorAddress(network, p.handle, p.host)
}

/** A profile opened from a linked bio starts with no account. Never inherit the linking profile's login. */
fun Person.followAccount(accounts: List<Account>): Account? {
    val candidates = accounts.filter { it.network == network && (network != Network.Private || it.host == host) }
    if (via != null) return candidates.firstOrNull { it.key == via }
    val local = candidates.filter { it.host == host }
    val eligible = local.ifEmpty { candidates }
    return eligible.firstOrNull { it.preferred } ?: eligible.firstOrNull()
}

/** Search also returns partial matches. A follow needs the exact user and home server. */
internal fun mastodonFollowId(person: Person, server: String, result: JsonElement): String? {
    val address = authorAddress(person.network, person.handle, person.host)
    return result["accounts"].list.singleOrNull { account ->
        val handle = account["acct"].str ?: return@singleOrNull false
        authorAddress(person.network, handle, server) == address
    }?.get("id").str?.takeIf { it.isNotBlank() }
}
