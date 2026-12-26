package app.marumaru.config

import app.marumaru.features.Messages
import app.marumaru.model.Network
import app.marumaru.model.publicNetworks

/** What this app has, from its settings ([Brand]): a feature that needs public networks goes when there are none. */
object Has {
    val publicNetworks = app.marumaru.model.publicNetworks.isNotEmpty()

    /** Networks whose people and posts reach each other's servers over ActivityPub. */
    val fediverse = publicNetworks { it != Network.Bluesky && it != Network.Nostr }
    val discover = Brand.DISCOVER && publicNetworks
    val forYou = Brand.FOR_YOU && publicNetworks
    val customFeeds = Brand.CUSTOM_FEEDS && publicNetworks
    val deviceFollows = Brand.DEVICE_FOLLOWS && publicNetworks
    val messages = publicNetworks { Messages.supported(it) }

    private fun publicNetworks(which: (Network) -> Boolean) = app.marumaru.model.publicNetworks.any(which)
}
