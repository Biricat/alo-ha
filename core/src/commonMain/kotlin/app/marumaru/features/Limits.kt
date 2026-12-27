package app.marumaru.features

import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.post
import app.marumaru.networks.private.PrivateNet
import app.marumaru.platform.graphemeCount
import app.marumaru.platform.synchronized
import kotlinx.serialization.json.buildJsonObject

/**
 * How long a post can be. Mastodon, Pixelfed, Friendica and Misskey servers each set their own limit, which is read from
 * the server once ([fetch]); until it's known, the one their software starts with.
 */
object Limits {
    private val known = HashMap<String, Int>()
    private val imageBytes = HashMap<String, Int>()
    fun imageBytes(a: Account): Int = synchronized(known) {
        imageBytes[a.host]?.takeIf { a.network in asks } ?: MediaFit.DEFAULT_IMAGE_LIMIT
    }

    private val attachments = HashMap<String, Int>()

    fun photos(a: Account): Int = if (a.network in asks) synchronized(known) { attachments[a.host] ?: 4 } else 4

    private val asks = setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Misskey)

    /** The most characters [a]'s server takes in a post, or null when there's no limit or it doesn't say. */
    fun of(a: Account): Int? = when (a.network) {
        Network.Bluesky -> 300
        Network.Loops -> 200
        Network.Nostr, Network.Hubzilla -> null
        Network.Private -> PrivateNet.manifest(a.host)?.maxLength
        in asks -> synchronized(known) { known[a.host] } ?: when (a.network) { Network.Misskey -> 3000; Network.Friendica -> 200_000; else -> 500 }
        else -> 10_000
    }

    /** Asks [a]'s server for its limit, once; true if that's news. Leaves the usual one when it can't be read. */
    fun fetch(a: Account): Boolean {
        if (a.network !in asks || synchronized(known) { a.host in known }) return false
        var mediaLimit: Int? = null
        var imageLimit: Int? = null
        val n = runCatching {
            if (a.network == Network.Misskey) post("https://${a.host}/api/meta", buildJsonObject { })["maxNoteTextLength"].int
            else get("https://${a.host}/api/v1/instance").let {
                val statuses = it["configuration"]["statuses"]
                imageLimit = it["configuration"]["media_attachments"]["image_size_limit"].int?.takeIf { bytes -> bytes > 0 }
                statuses["max_media_attachments"].int?.takeIf { count -> count >= 0 }?.let { count ->
                    mediaLimit = count.coerceAtMost(4)
                }
                statuses["max_characters"].int ?: it["max_toot_chars"].int
            }
        }.getOrNull()?.takeIf { it > 0 }
        synchronized(known) {
            imageLimit?.let { imageBytes[a.host] = it }
            mediaLimit?.let { attachments[a.host] = it }
            if (n != null) known[a.host] = n
        }
        return n != null || mediaLimit != null || imageLimit != null
    }

    private val link = Regex("""https?://[^\s<>"]*[^\s<>".,!?;:)\]]""")
    private val farMention = Regex("""(?<![\w/])(@[\w.-]+)@[\w-]+(\.[\w-]+)+""")

    /**
     * [text]'s length as [n] counts it: characters as people see them (an emoji is one). Mastodon and Pixelfed count every
     * link as 23, a mention without its server, and the content warning ([cw]) too.
     */
    fun length(text: String, n: Network, cw: String? = null): Int =
        if (n != Network.Mastodon && n != Network.Pixelfed) graphemeCount(text)
        else graphemeCount(text.replace(link, "x".repeat(23)).replace(farMention, "$1")) + (cw?.let(::graphemeCount) ?: 0)

    /** Whether [text] is more than [a]'s server takes. */
    fun over(a: Account, text: String, cw: String? = null) = of(a)?.let { length(text, a.network, cw) > it } == true
}
