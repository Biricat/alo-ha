package app.marumaru.features

import app.marumaru.i18n.uiText
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.networks.private.NetAudience
import app.marumaru.networks.private.PrivateNet
import app.marumaru.networks.private.networkName

/** Shared by the picker, restored drafts and the final preflight before uploading. */
object PostOptions {
    fun video(a: Account) = a.network == Network.PeerTube || a.network == Network.Loops
    fun poll(a: Account) = a.network == Network.Mastodon || a.network == Network.Misskey

    fun photos(a: Account, replying: Boolean): Int = when {
        video(a) || a.network == Network.Nostr -> 0
        a.network == Network.Hubzilla -> 1
        replying && a.network == Network.Private && PrivateNet.manifest(a.host)?.has("reply-media") != true -> 0
        else -> Limits.photos(a)
    }

    // A restored login can outlive its saved server description. Keep the draft editable,
    // but never infer a default audience or submit without knowing the server's rules.
    private fun description(a: Account) = runCatching { PrivateNet.of(a) }.getOrNull()

    fun audiences(a: Account): List<NetAudience> = when (a.network) {
        Network.Private -> description(a)?.audiences.orEmpty()
        Network.Mastodon -> listOf(
            NetAudience("default", uiText.accountVisibility),
            NetAudience("public", uiText.publicPost),
            NetAudience("unlisted", uiText.unlistedPost),
            NetAudience("private", uiText.followersPost),
        )
        else -> emptyList()
    }

    fun restricted(post: Post) = post.visibility != null && post.visibility != "public"

    /** Preserve a narrower parent. An omitted value leaves the account's server default in effect. */
    internal fun visibility(a: Account, d: Draft): String? {
        val parent = d.replyTo
        if (parent != null) return parent.visibility?.takeIf { it != "public" }
        return d.audiences[a.key]?.takeUnless { it == "default" }
    }

    fun blocker(a: Account, d: Draft): String? {
        if (a.network == Network.Private && description(a) == null) return uiText.restoreNetworkSettings
        val name = networkName(a.network, a.host)
        val parent = d.replyTo
        if (parent != null && restricted(parent)) {
            val safe = when (parent.network) {
                Network.Mastodon, Network.Pixelfed, Network.Friendica -> parent.visibility in setOf("unlisted", "private")
                Network.Misskey -> parent.visibility in setOf("home", "followers")
                else -> false
            }
            if (!safe || a.network != parent.network || a.host != parent.host ||
                (parent.via != null && a.key != parent.via)) return uiText.replyOnOriginalServer
        }
        if (d.editing == null && parent == null) {
            val audience = d.audiences[a.key]
            val options = audiences(a)
            if (audience != null && options.none { it.id == audience }) return uiText.chooseValidAudience
            if (a.network == Network.Private && options.isNotEmpty() && audience == null) return uiText.chooseValidAudience
        }
        if (d.video != null && (!video(a) || parent != null || d.editing != null)) return uiText.removeVideoFor(name)
        if (d.images.isNotEmpty()) {
            if (d.editing != null || video(a)) return uiText.removePhotosFor(name)
            if (d.poll != null && a.network == Network.Mastodon) return uiText.removePollOrPhotos
            val limit = photos(a, parent != null)
            if (d.images.size > limit) return when (limit) {
                0 -> uiText.removePhotosFor(name)
                1 -> uiText.onlyOnePhotoFor(name)
                else -> uiText.photoLimitFor(name, limit)
            }
        }
        if (d.poll != null && (!poll(a) || d.editing != null)) return uiText.pollUnavailable(name)
        return null
    }
}
