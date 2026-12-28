package app.marumaru.config

import app.marumaru.features.Messages
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.publicNetworks
import app.marumaru.platform.isIos

/** What this app has, from its settings ([Brand]): a feature that needs public networks goes when there are none. */
object Has {
    val publicNetworks = app.marumaru.model.publicNetworks.isNotEmpty()
    val client = ClientPolicy(isIos, publicNetworks)

    /** Networks whose people and posts reach each other's servers over ActivityPub. */
    val fediverse = publicNetworks { it != Network.Bluesky && it != Network.Nostr }
    val discover = Brand.DISCOVER && publicNetworks
    val forYou = Brand.FOR_YOU && publicNetworks
    val customFeeds = Brand.CUSTOM_FEEDS && publicNetworks
    val deviceFollows = Brand.DEVICE_FOLLOWS && publicNetworks
    val messages = publicNetworks { Messages.supported(it) }

    private fun publicNetworks(which: (Network) -> Boolean) = app.marumaru.model.publicNetworks.any(which)
}

/** Public iOS clients connect to existing accounts. A private-only app has its own registration settings. */
class ClientPolicy internal constructor(ios: Boolean, publicNetworks: Boolean) {
    val accountCreation = !ios || !publicNetworks
    // There is no website preference for mature content. Saved settings and trusted authors cannot opt in.
    val sensitiveContent = !ios || !publicNetworks

    fun hides(post: Post) = !sensitiveContent && (post.sensitive || "adult" in post.topics)
}
