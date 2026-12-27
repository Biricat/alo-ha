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

/** Only run on visible home rows, after filters, deletes and content warnings have been applied. */
fun publicCopies(posts: List<Post>, profiles: ProfileLinks): PublicCopies {
    val keys = posts.map { it.canonical() }
    val originals = mutableMapOf<String, Int>()
    posts.forEachIndexed { index, post ->
        if (keys[index] != null) post.url?.let { originals[it] = index }
    }
    val first = mutableMapOf<String, Post>()
    val groups = mutableMapOf<String, MutableList<Post>>()
    val rows = posts.filterIndexed { index, post ->
        val key = keys[index] ?: return@filterIndexed true
        val link = attribution.matchEntire(post.text.substringAfterLast('\n').trim())?.groupValues?.get(1)
        val identity = link?.let { originals[it] }?.takeIf { profiles.sameAuthor(post, posts[it]) }?.let { keys[it] } ?: key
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
