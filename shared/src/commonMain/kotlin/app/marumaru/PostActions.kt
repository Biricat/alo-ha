package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Things you do to a post beyond like/repost: delete your own, bookmark, vote in a poll. */
object PostActions {

    /** Your account that wrote [p], if any. */
    fun owner(p: Post, accounts: List<Account>): Account? = accounts.firstOrNull { a ->
        a.network == p.network && p.handle.removePrefix("@").lowercase().let { h ->
            (if ('@' in h) h else "$h@${p.host}") == a.handle.removePrefix("@").lowercase()
        }
    }

    private fun tl(a: Account) = a.network.client.timeline ?: error("${networkName(a.network, a.host)} has no posts.")

    suspend fun delete(a: Account, p: Post) = tl(a).delete(a, p)

    /**
     * Takes [reply] off your post [root] for everyone, where the network lets the author do that: Bluesky hides it
     * (threadgate `hiddenReplies`), PeerTube deletes comments on your own video. Elsewhere returns false.
     */
    suspend fun removeReply(a: Account, root: Post, reply: Post): Boolean = a.network.client.timeline?.removeReply(a, root, reply) ?: false

    fun canBookmark(n: Network) = n.client.capabilities(null).bookmarks

    suspend fun setBookmarked(a: Account, p: Post, on: Boolean): Post = tl(a).bookmark(a, p, on)

    /** Your saved posts on [a]. */
    suspend fun bookmarks(a: Account): List<Post> = a.network.client.timeline?.bookmarks(a).orEmpty()

    suspend fun vote(a: Account, p: Post, choices: Set<Int>): Post = tl(a).votePoll(a, p, choices)
}
