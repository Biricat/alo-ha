package app.marumaru

/** Editing your own profile and answering follow requests. */
object AccountTools {

    fun hasFollowRequests(n: Network) = n.client.capabilities(null).followRequests

    private fun of(a: Account) = a.network.client.account ?: error("Edit your ${networkName(a.network, a.host)} profile on ${a.host}.")

    suspend fun updateProfile(a: Account, name: String, bio: String) = of(a).updateProfile(a, name, bio)

    /** Networks where a new picture/banner can be uploaded from the phone (Nostr takes image URLs instead). */
    fun canUploadImages(n: Network) = n.client.capabilities(null).uploadsImages
    fun hasBanner(n: Network) = n.client.capabilities(null).banner

    /** Uploads a new profile picture and/or banner (JPEG bytes). */
    suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) = of(a).updateImages(a, avatar, banner)

    /** People waiting for you to approve their follow. Person.id is what [answer] needs. */
    suspend fun followRequests(a: Account): List<Person> = a.network.client.account?.followRequests(a).orEmpty()

    suspend fun answer(a: Account, person: Person, accept: Boolean) = of(a).answer(a, person, accept)
}
