package app.marumaru.ui.state

import app.marumaru.model.Network

internal data class PollingPlan(val inbox: Boolean, val guard: Boolean) {
    val guardOnly get() = guard && !inbox
}

/** Only Bluesky and PeerTube have comment removal jobs. Other networks filter on the device. */
internal fun pollingPlan(networks: List<Network>, notifications: Boolean, removeComments: Boolean) = PollingPlan(
    inbox = notifications && networks.isNotEmpty(),
    guard = removeComments && networks.any { it == Network.Bluesky || it == Network.PeerTube },
)
