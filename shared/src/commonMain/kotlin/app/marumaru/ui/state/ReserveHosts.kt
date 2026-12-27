package app.marumaru.ui.state

import app.marumaru.model.Network

internal const val RESERVE_HOST_BYTES: Long = 512L * 1024

/** One three-request budget for the entire For you pass. Interleave providers before the
 * stable timing sort, so a large directory cannot take every slot on a cold start. */
internal fun reserveHosts(
    providers: List<Pair<Network, List<String>>>, timings: HostTimings,
): List<Pair<Network, String>> {
    val queues = providers.filterNot { it.first == Network.Private }.map { (network, hosts) ->
        network to hosts.iterator()
    }
    val routes = linkedMapOf<String, Pair<Network, String>>()
    while (queues.any { it.second.hasNext() }) {
        for ((network, hosts) in queues) {
            while (hosts.hasNext()) {
                val host = hosts.next()
                val authority = timings.server(host)
                if (authority in routes || !timings.eligible(authority)) continue
                routes[authority] = network to host
                break
            }
        }
    }
    // A single ordering preserves the rotating third slot. Route using the original address.
    return timings.order(routes.keys.toList(), operation = "trends").take(3).map { routes.getValue(it) }
}
