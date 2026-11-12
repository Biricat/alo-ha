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
            Network.Misskey -> post("$h/api/i/update", buildJsonObject { put("i", t); put("name", name); put("description", bio) })
            Network.Bluesky -> {
                // Keep the avatar and banner: rewrite the profile record with only the text changed.
                val old = unlessMissing {
                    get("$h/xrpc/com.atproto.repo.getRecord?${query("repo" to a.extra.orEmpty(), "collection" to "app.bsky.actor.profile", "rkey" to "self")}", t)["value"] as? JsonObject
                } ?: JsonObject(emptyMap())
                val record = JsonObject(old + mapOf("\$type" to JsonPrimitive("app.bsky.actor.profile"), "displayName" to JsonPrimitive(name), "description" to JsonPrimitive(bio)))
                post("$h/xrpc/com.atproto.repo.putRecord", buildJsonObject {
                    put("repo", a.extra); put("collection", "app.bsky.actor.profile"); put("rkey", "self"); put("record", record)
                }, t)
            }
            Network.PeerTube -> send(
                "$h/api/v1/users/me", "PUT",
                buildJsonObject { put("displayName", name); put("description", bio) }.toString().toBody(JSON_TYPE), t,
            )
            Network.Loops -> post("$h/api/v1/account/settings/profile-bio", buildJsonObject { put("name", name); put("bio", bio) }, t)
            Network.Hubzilla -> error("Edit your Hubzilla profile on ${a.host}.")
            Network.Private -> PrivateNet.updateProfile(a, name, bio)
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val key = a.nostrSecret()
                val old = NostrSign.latest(a.token, 0)?.let { e -> runCatching { json.parseToJsonElement(e["content"].str.orEmpty()) as JsonObject }.getOrNull() ?: error("Couldn't read your current Nostr profile, so it was left as it is.") } ?: JsonObject(emptyMap())
                val content = JsonObject(old + mapOf("name" to JsonPrimitive(name), "display_name" to JsonPrimitive(name), "about" to JsonPrimitive(bio)))
                NostrSign.publish(NostrSign.event(key, 0, content.toString()))
            }
            else -> Unit
        }
        Unit
    }

    /** Networks where a new picture/banner can be uploaded from the phone (Nostr takes image URLs instead). */
    fun canUploadImages(n: Network) = n != Network.Nostr
    fun hasBanner(n: Network) = n != Network.PeerTube && n != Network.Loops

    /** Uploads a new profile picture and/or banner (JPEG bytes). */
    suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {
        a.network.client?.account?.let { return it.updateImages(a, avatar, banner) }
        updateImagesLegacy(a, avatar, banner)
    }

    private fun updateImagesLegacy(a: Account, avatar: ByteArray?, banner: ByteArray?): Unit = Sources.authed(a) { t ->
        if (avatar == null && banner == null) return@authed
        val h = "https://${a.host}"
        when (a.network) {
            Network.Misskey -> {
                fun upload(b: ByteArray) = postMultipart("$h/api/drive/files/create", listOf("i" to t), b, "image.jpg", null)["id"].str
                post("$h/api/i/update", buildJsonObject {
                    put("i", t)
                    avatar?.let { put("avatarId", upload(it)) }
                    banner?.let { put("bannerId", upload(it)) }
                })
            }
            Network.Bluesky -> {
                fun blob(b: ByteArray) = postBytes("$h/xrpc/com.atproto.repo.uploadBlob", b, "image/jpeg", t)["blob"]!!
                val old = unlessMissing {
                    get("$h/xrpc/com.atproto.repo.getRecord?${query("repo" to a.extra.orEmpty(), "collection" to "app.bsky.actor.profile", "rkey" to "self")}", t)["value"] as? JsonObject
                } ?: JsonObject(mapOf("\$type" to JsonPrimitive("app.bsky.actor.profile")))
                val record = JsonObject(old + listOfNotNull(avatar?.let { "avatar" to blob(it) }, banner?.let { "banner" to blob(it) }))
                post("$h/xrpc/com.atproto.repo.putRecord", buildJsonObject { put("repo", a.extra); put("collection", "app.bsky.actor.profile"); put("rkey", "self"); put("record", record) }, t)
            }
            Network.PeerTube -> avatar?.let { postMultipart("$h/api/v1/users/me/avatar/pick", emptyList(), it, "avatar.jpg", t, fileField = "avatarfile") }
            Network.Loops -> avatar?.let { postMultipart("$h/api/v1/account/settings/update-avatar", emptyList(), it, "avatar.jpg", t, fileField = "avatar") }
            Network.Private -> {
                if (banner != null) error("${PrivateNet.of(a).name} doesn't have banners.")
                avatar?.let { PrivateNet.uploadAvatar(a, it) }
            }
            Network.Hubzilla -> error("Change your Hubzilla pictures on ${a.host}.")
            else -> Unit
        }
        Unit
    }

    /** Nostr profile pictures are links; this sets them in the profile event. */
    fun setNostrImages(a: Account, picture: String, banner: String) = kotlinx.coroutines.runBlocking {
        val key = a.nostrSecret()
        val old = NostrSign.latest(a.token, 0)?.let { e -> runCatching { json.parseToJsonElement(e["content"].str.orEmpty()) as JsonObject }.getOrNull() ?: error("Couldn't read your current Nostr profile, so it was left as it is.") } ?: JsonObject(emptyMap())
        val content = JsonObject(old + mapOf("picture" to JsonPrimitive(picture), "banner" to JsonPrimitive(banner)))
        NostrSign.publish(NostrSign.event(key, 0, content.toString()))
    }

    /** People waiting for you to approve their follow. Person.id is what [answer] needs. */
    suspend fun followRequests(a: Account): List<Person> = a.network.client?.account?.followRequests(a) ?: followRequestsLegacy(a)

    private fun followRequestsLegacy(a: Account): List<Person> = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Misskey -> post("$h/api/following/requests/list", buildJsonObject { put("i", t); put("limit", 100) }).list.mapNotNull { r -> r["follower"]?.let { misskeyPerson(it, a.host, a.key) } }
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
            Network.Misskey -> post("$h/api/following/requests/${if (accept) "accept" else "reject"}", buildJsonObject { put("i", t); put("userId", person.id) })
            else -> Unit
        }
        Unit
    }
}
