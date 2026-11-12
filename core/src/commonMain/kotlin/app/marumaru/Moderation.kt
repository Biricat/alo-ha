package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Someone (and optionally one of their posts) to report, block or mute. */
data class Target(val network: Network, val host: String, val authorId: String, val handle: String, val name: String, val post: Post? = null) {
    /** user@host, with the server filled in for local handles like "@alice". */
    val fullHandle get() = handle.removePrefix("@").let { if ('@' in it || network == Network.Bluesky || network == Network.Nostr) it else "$it@$host" }
    val domain get() = fullHandle.substringAfterLast('@').lowercase()
}

fun Post.target() = Target(network, host, authorId, handle, author, this)
fun Person.target() = Target(network, host, id, handle, name)

enum class ReportReason(val label: String, val mastodon: String, val bluesky: String, val peertube: String, val nostr: String) {
    Spam("Spam", "spam", "reasonSpam", "spamOrMisleading", "spam"),
    Harassment("Harassment or hate", "violation", "reasonRude", "hatefulOrAbusive", "profanity"),
    Sexual("Unwanted sexual content", "violation", "reasonSexual", "violentOrRepulsive", "nudity"),
    Violence("Violence or gore", "violation", "reasonViolation", "violentOrRepulsive", "other"),
    Illegal("Illegal content", "legal", "reasonViolation", "serverRules", "illegal"),
    Misleading("Misleading or impersonation", "other", "reasonMisleading", "spamOrMisleading", "impersonation"),
    Other("Something else", "other", "reasonOther", "serverRules", "other"),
}

enum class BlockKind(val label: String) { Blocked("Blocked"), Muted("Muted"), Server("Blocked servers"), Community("Blocked communities") }

/** One block or mute stored on a server, with how to undo it. */
class BlockEntry(val kind: BlockKind, val label: String, val detail: String, val undo: suspend () -> Unit)

/** Reporting, blocking and muting through each network's own moderation. */
object Moderation {

    fun canReport(n: Network, post: Boolean) = n.client.moderation?.canReport(post) ?: false
    fun canMute(n: Network) = n.client.moderation?.canMute ?: false
    fun canBlockServer(n: Network) = n.client.moderation?.canBlockServer ?: false

    /** Whether [n] keeps muted words that MaruMaru can set. */
    fun canMuteWords(n: Network) = n.client.moderation?.canMuteWords ?: false

    private fun of(a: Account, doing: String) = a.network.client.moderation ?: error("$doing on ${a.host}.")

    suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) = of(a, "Report it").report(a, x, reason, comment, forward)
    suspend fun block(a: Account, x: Target, on: Boolean) = of(a, "Block people").block(a, x, on)
    suspend fun mute(a: Account, x: Target, on: Boolean) = of(a, "Mute people").mute(a, x, on)

    /** Mutes (or unmutes) [word] on [a]'s server, so that network's own apps and timelines hide it too. */
    suspend fun muteWord(a: Account, word: String, on: Boolean) = of(a, "Mute words").muteWord(a, word, on)
    suspend fun blockServer(a: Account, domain: String, on: Boolean) = of(a, "Block servers").blockServer(a, domain, on)

    /** Lemmy only. [name] is community@host. */
    suspend fun blockCommunity(a: Account, name: String, on: Boolean) = LemmyModeration.blockCommunity(a, name, on)

    suspend fun blocks(a: Account): List<BlockEntry> = a.network.client.moderation?.blocks(a).orEmpty()
}
