package app.marumaru.features

import kotlinx.coroutines.IO
import app.marumaru.net.toRequestBody
import app.marumaru.net.toMediaType
import app.marumaru.net.MultipartBody
import app.marumaru.net.FormBody
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.net.Pixelfed
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.postBytes
import app.marumaru.net.postForm
import app.marumaru.net.postMultipart
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.net.unlessMissing
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.mastodon.mastodonPerson
import app.marumaru.networks.misskey.misskeyPerson
import app.marumaru.networks.nostr.NostrSign
import app.marumaru.networks.nostr.nostrSecret
import app.marumaru.networks.private.PrivateNet
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Editing your own profile and answering follow requests. Blocking; run on Dispatchers.IO. */
object AccountTools {

    fun hasFollowRequests(n: Network) = n in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Misskey)

    fun updateProfile(a: Account, name: String, bio: String, renewed: Renewed): Unit = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> send(
                "$h/api/v1/accounts/update_credentials", "PATCH",
                FormBody.Builder().add("display_name", name).add("note", bio).build(), t,
            )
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
            Network.Lemmy -> send(
                "$h/api/v3/user/save_user_settings", "PUT",
                buildJsonObject { put("display_name", name); put("bio", bio) }.toString().toRequestBody("application/json".toMediaType()), t,
            )
            Network.PeerTube -> send(
                "$h/api/v1/users/me", "PUT",
                buildJsonObject { put("displayName", name); put("description", bio) }.toString().toRequestBody("application/json".toMediaType()), t,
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
        }
        Unit
    }

    /** Networks where a new picture/banner can be uploaded from the phone (Nostr takes image URLs instead). */
    fun canUploadImages(n: Network) = n != Network.Nostr
    fun hasBanner(n: Network) = n != Network.PeerTube && n != Network.Loops

    /** Uploads a new profile picture and/or banner (JPEG bytes). */
    fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?, renewed: Renewed): Unit = Sources.authed(a, renewed) { t ->
        if (avatar == null && banner == null) return@authed
        val h = "https://${a.host}"
        val jpeg = "image/jpeg".toMediaType()
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> send(
                "$h/api/v1/accounts/update_credentials", "PATCH",
                MultipartBody.Builder().setType(MultipartBody.FORM).apply {
                    avatar?.let { addFormDataPart("avatar", "avatar.jpg", it.toRequestBody(jpeg)) }
                    banner?.let { addFormDataPart("header", "header.jpg", it.toRequestBody(jpeg)) }
                }.build(), t,
            )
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
            Network.Lemmy -> {
                fun upload(b: ByteArray) = "$h/pictrs/image/" + postMultipart("$h/pictrs/image", emptyList(), b, "image.jpg", t, fileField = "images[]")["files"][0]["file"].str
                send("$h/api/v3/user/save_user_settings", "PUT", buildJsonObject {
                    avatar?.let { put("avatar", upload(it)) }
                    banner?.let { put("banner", upload(it)) }
                }.toString().toRequestBody("application/json".toMediaType()), t)
            }
            Network.PeerTube -> avatar?.let { postMultipart("$h/api/v1/users/me/avatar/pick", emptyList(), it, "avatar.jpg", t, fileField = "avatarfile") }
            Network.Loops -> avatar?.let { postMultipart("$h/api/v1/account/settings/update-avatar", emptyList(), it, "avatar.jpg", t, fileField = "avatar") }
            Network.Private -> {
                if (banner != null) error("${PrivateNet.of(a).name} doesn't have banners.")
                avatar?.let { PrivateNet.uploadAvatar(a, it) }
            }
            Network.Hubzilla -> error("Change your Hubzilla pictures on ${a.host}.")
            Network.Nostr -> Unit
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
    fun followRequests(a: Account, renewed: Renewed): List<Person> = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> get("$h/api/v1/follow_requests?limit=80", t).list.map { mastodonPerson(a.network, a.host, it, a.key) }
            Network.Misskey -> post("$h/api/following/requests/list", buildJsonObject { put("i", t); put("limit", 100) }).list.mapNotNull { r -> r["follower"]?.let { misskeyPerson(it, a.host, a.key) } }
            else -> emptyList()
        }
    }

    fun answer(a: Account, person: Person, accept: Boolean, renewed: Renewed): Unit = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> postForm("$h/api/v1/follow_requests/${person.id}/${if (accept) "authorize" else "reject"}", token = t)
            Network.Misskey -> post("$h/api/following/requests/${if (accept) "accept" else "reject"}", buildJsonObject { put("i", t); put("userId", person.id) })
            else -> Unit
        }
        Unit
    }
}
