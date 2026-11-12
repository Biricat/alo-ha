package app.marumaru

/** The feeds an account can pin beyond its home timeline, its own profile, and playable streams. */
object Feeds {

    /** A private network's own Home tab: everything posted there, newest first. */
    fun privateNetworkTab(a: Account) = FeedSource(a.key, a.network, "network", "", PrivateNet.of(a).name, "Everything on ${PrivateNet.of(a).name}, newest first")

    /** Every extra feed [a] can pin: built-in timelines first, then the account's own lists, feeds, antennas, communities, channels. */
    suspend fun available(a: Account): List<FeedSource> = a.network.client.timeline?.feeds(a).orEmpty()

    suspend fun fetch(f: FeedSource, a: Account, cursor: String?): Page = a.network.client.timeline?.feed(f, a, cursor) ?: Page(emptyList(), null)

    /** Where [a]'s own profile lives. */
    suspend fun ownProfile(a: Account): ProfileRef {
        val tl = a.network.client.timeline ?: error("${a.network.label} has no profiles.")
        return ProfileRef(a.network, tl.profileHost(a), tl.ownId(a), a.key)
    }

    /** A playable stream for [m] (some networks' media point at a watch page). */
    suspend fun playableUrl(p: Post, m: Media): String = p.network.client.timeline?.playable(p, m) ?: m.url
}
