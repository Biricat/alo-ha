package app.marumaru.features

import app.marumaru.model.Account
import app.marumaru.model.AccountBlocks
import app.marumaru.model.FilterSpec
import app.marumaru.model.authorAddress
import app.marumaru.model.Network
import app.marumaru.model.fediverseNetworks

enum class ModerationAction { Mute, Block, Report }

/** A private hostname entered manually in Settings must not be sent to public services either. */
fun serverBlockAccounts(accounts: List<Account>, domain: String, privateServer: String): List<Account> {
    val host = domain.trimEnd('.')
    if (host.isBlank() || host.equals(privateServer.trimEnd('.'), true) ||
        accounts.any { it.network == Network.Private && host.equals(it.host.trimEnd('.'), true) }) return emptyList()
    return accounts.filter { Moderation.canBlockServer(it.network) && !it.host.equals(host, true) }
}

/** Resolve once for display, then check the chosen key against the current accounts before sending.
 * Never substitute another account after sign-out, or turn an unsupported mute into a block. */
fun moderationAccounts(accounts: List<Account>, target: Target, action: ModerationAction): List<Account> {
    if (target.network == Network.Private) return emptyList()
    return accounts.filter { a ->
        if (!Moderation.reachable(a.network) || (a.network == Network.Nostr && a.secret == null)) return@filter false
        val sameHost = a.host == target.host
        val sameNetwork = a.network == target.network
        if (a.network in setOf(Network.PeerTube, Network.Loops) && !sameHost) return@filter false
        if (action == ModerationAction.Report) return@filter sameNetwork && Moderation.canReport(a.network, target.post != null)
        if (action == ModerationAction.Mute && !Moderation.canMute(a.network)) return@filter false
        if (action == ModerationAction.Block && a.network == Network.Nostr) return@filter false
        sameNetwork || (target.network in fediverseNetworks && a.network in setOf(
            Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Misskey, Network.Lemmy,
        ))
    }.sortedBy { a ->
        when {
            a.key == target.via -> 0
            a.network == target.network && a.host == target.host -> 1
            a.network == target.network && a.preferred -> 2
            a.network == target.network -> 3
            else -> 4
        }
    }
}

/** Revalidate at send time and again after the asynchronous response. Only confirmed actions
 * can change a filter. A report by itself never hides the subject. */
suspend fun submitModeration(
    accounts: () -> List<Account>,
    key: String,
    target: Target,
    action: ModerationAction,
    send: suspend (Account) -> Boolean,
): Boolean {
    val a = moderationAccounts(accounts(), target, action).firstOrNull { it.key == key } ?: return false
    return send(a) && accounts().any { it.key == key }
}

fun FilterSpec.hideOnAccount(key: String, target: Target): FilterSpec {
    val old = fromAccounts[key] ?: AccountBlocks()
    val address = authorAddress(target.network, target.handle, target.host)
    return copy(fromAccounts = fromAccounts + (key to old.copy(people = old.people + address)))
}
