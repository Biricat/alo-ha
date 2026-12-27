package app.marumaru.features

import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.authorAddress
import app.marumaru.model.fediverseNetworks

data class PublicCopies(val rows: List<Post>, val sources: Map<String, List<Post>> = emptyMap())

// An ordinary mention of another post, even with identical text, is not a cross-post.
private val attribution = Regex("""(?i)^(?:cross-?posted from|originally posted (?:at|on))[: ]+\s*(https://[^\s<>]+)$""")

private fun Post.canonical(): String? {
    if (network == Network.Private || quoted != null || repostBy != null || isReply || url?.startsWith("https://") != true) return null
    if (visibility != null && visibility != "public") return null
    if (handle.removePrefix("@").isBlank() || sensitive || cw != null || picturesPending || covered || unchecked) return null
    val uri = publicUri?.takeIf { it.startsWith("https://") || (network == Network.Bluesky && it.startsWith("at://")) } ?: return null
    val address = authorAddress(network, handle, host)
    if (address.isBlank()) return null
    val actor = if (network in fediverseNetworks) address else "$network:$address"
    return "$actor\n$uri"
}

/**
 * Remember only the public references needed to recognise a recent read on another server.
 * The original may already have left the feed when a slow host supplies its copy. Keep no
 * post bodies, attachments or account credentials. This history stays in memory.
 */
class ReadPublicCopies {
    private val recent = linkedMapOf<String, Post>()

    fun clear() = recent.clear()

    fun remember(post: Post) {
        if (post.canonical() == null) return
        val lastLine = post.text.substringAfterLast('\n').trim()
        val credit = lastLine.takeIf { attribution.matches(it) }.orEmpty()
        recent.remove(post.id)
        recent[post.id] = Post(
            post.id, post.network, "", post.handle, null, post.createdAt, credit,
            url = post.url, publicUri = post.publicUri, host = post.host, authorId = post.authorId,
        )
        if (recent.size > 96) recent.remove(recent.keys.first())
    }

    /** Apply the same author and attribution rules as the visible feed. Never group by text. */
    fun readIds(posts: List<Post>, profiles: ProfileLinks): Set<String> {
        if (posts.isEmpty() || recent.isEmpty()) return emptySet()
        val groups = publicCopies(recent.values + posts, profiles)
        val ids = mutableSetOf<String>()
        for (post in posts) if (post.id in recent) ids += post.id
        for ((id, copies) in groups.sources) {
            if (id in recent) for (copy in copies) if (copy.id !in recent) ids += copy.id
        }
        return ids
    }
}

/** Only run on visible home rows, after filters, deletes and content warnings have been applied. */
fun publicCopies(posts: List<Post>, profiles: ProfileLinks): PublicCopies {
    val keys = posts.map { it.canonical() }
    val originals = mutableMapOf<String, MutableList<Int>>()
    posts.forEachIndexed { index, post ->
        if (keys[index] != null) post.url?.let { originals.getOrPut(it) { mutableListOf() }.add(index) }
    }
    val first = mutableMapOf<String, Post>()
    val groups = mutableMapOf<String, MutableList<Post>>()
    val rows = posts.filterIndexed { index, post ->
        val key = keys[index] ?: return@filterIndexed true
        val link = attribution.matchEntire(post.text.substringAfterLast('\n').trim())?.groupValues?.get(1)
        // The same URL can arrive via multiple networks. A later relay must not erase
        // the original author's evidence for an explicitly attributed cross-post.
        val identity = link?.let { originals[it] }?.firstOrNull { profiles.sameAuthor(post, posts[it]) }?.let { keys[it] } ?: key
        val previous = first[identity]
        if (previous == null) {
            first[identity] = post
            true
        } else {
            groups.getOrPut(previous.id) { mutableListOf(previous) }.add(post)
            false
        }
    }
    return PublicCopies(rows, groups)
}
