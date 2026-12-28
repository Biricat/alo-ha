package app.marumaru.ui.state

import app.marumaru.model.Account
import app.marumaru.model.Post
import app.marumaru.net.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** The same tab can serve different people, including several members of one private server. */
@Serializable
internal data class FeedOwner(
    val keys: List<String>, val preferred: List<String>, val generation: Long,
    val servers: Map<String, String> = emptyMap(), val customRevision: String? = null,
) {
    constructor(accounts: List<Account>, generation: Long) : this(
        accounts.map { it.key }, accounts.filter { it.preferred }.map { it.key }, generation,
    )
}

@Serializable
internal data class FeedSnapshot(
    val owner: FeedOwner,
    val tab: String,
    val updatedAt: Long,
    val posts: List<Post>,
    /** Older snapshots and feeds saved with picture checks off need checks when enabled. */
    val pictureChecks: Boolean = false,
) {
    /** A missing flag means the writer cannot vouch for the pictures, not that the text is unusable. */
    fun restorePosts(checkPictures: Boolean, prepare: (List<Post>) -> List<Post>): List<Post> =
        if (checkPictures && !pictureChecks) prepare(posts) else posts

    companion object {
        private const val LIMIT = 60

        // A public post may quote or reply to a restricted post. Check the entire displayed tree.
        private fun cacheable(p: Post) = !p.picturesPending && p.publicRecommendation()

        fun encode(owner: FeedOwner, tab: String, time: Long, posts: List<Post>, pictureChecks: Boolean = false): String {
            val rows = posts.asSequence().filter(::cacheable).take(LIMIT).toList()
            return json.encodeToString(FeedSnapshot(owner, tab, time, rows, pictureChecks))
        }

        // The filename is just an index. Check the full identity, even on a filename collision.
        // Old bare post lists have no owner and cannot safely be restored.
        fun decode(owner: FeedOwner, tab: String, text: String): FeedSnapshot? =
            runCatching { json.decodeFromString<FeedSnapshot>(text) }.getOrNull()?.takeIf {
                it.tab == tab && it.owner == owner && it.updatedAt > 0 && it.posts.size in 1..LIMIT &&
                    it.posts.all(::cacheable)
            }
    }
}

/** Prune obsolete feed snapshots and discard the legacy translation cache. */
internal expect fun pruneFeedFiles(keep: Set<String>)

/** A saved local feed remains valid only for the same set of on-device follows. */
internal fun feedFileName(key: String, generation: Long, profile: String, followRevision: Long): String {
    val scope = if (key == ForYouTab.key) "-$profile" else ""
    val follows = if (followRevision != 0L && deviceFollowTabs.any { it.key == key }) "-f$followRevision" else ""
    // A distinct namespace lets the startup sweep delete snapshots saved before audience checks.
    return "public-$generation-${key.hashCode().toUInt()}$scope$follows.json"
}
