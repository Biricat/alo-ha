package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Editing your own profile and answering follow requests. Blocking; run on Dispatchers.IO. */
object AccountTools {

    fun hasFollowRequests(n: Network) = n.client?.capabilities(null)?.followRequests ?: (n == Network.Misskey)

    suspend fun updateProfile(a: Account, name: String, bio: String) {
        a.network.client?.account?.let { return it.updateProfile(a, name, bio) }
        updateProfileLegacy(a, name, bio)
    }

    private fun updateProfileLegacy(a: Account, name: String, bio: String): Unit = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Private -> PrivateNet.updateProfile(a, name, bio)
            else -> Unit
        }
        Unit
    }

    /** Networks where a new picture/banner can be uploaded from the phone (Nostr takes image URLs instead). */
    fun canUploadImages(n: Network) = n.client?.capabilities(null)?.uploadsImages ?: true
    fun hasBanner(n: Network) = n.client?.capabilities(null)?.banner ?: true

    /** Uploads a new profile picture and/or banner (JPEG bytes). */
    suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        a.network.client?.account?.let { return it.updateImages(a, avatar, banner) }
        updateImagesLegacy(a, avatar, banner)
    }

    private fun updateImagesLegacy(a: Account, avatar: ByteArray?, banner: ByteArray?): Unit = Sources.authed(a) { t ->
        if (avatar == null && banner == null) return@authed
        val h = "https://${a.host}"
        when (a.network) {
            Network.Private -> {
                if (banner != null) error("${PrivateNet.of(a).name} doesn't have banners.")
                avatar?.let { PrivateNet.uploadAvatar(a, it) }
            }
            else -> Unit
        }
        Unit
    }


    /** People waiting for you to approve their follow. Person.id is what [answer] needs. */
    suspend fun followRequests(a: Account): List<Person> = a.network.client?.account?.followRequests(a) ?: followRequestsLegacy(a)

    private fun followRequestsLegacy(a: Account): List<Person> = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            else -> emptyList()
        }
    }

    suspend fun answer(a: Account, person: Person, accept: Boolean) {
        a.network.client?.account?.let { return it.answer(a, person, accept) }
        answerLegacy(a, person, accept)
    }

    private fun answerLegacy(a: Account, person: Person, accept: Boolean): Unit = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            else -> Unit
        }
        Unit
    }
}
