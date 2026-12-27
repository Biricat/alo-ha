package app.marumaru.networks.lemmy

import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.net.get
import app.marumaru.net.str
import kotlinx.serialization.json.JsonElement

/**
 * A Lemmy page may begin in the middle of a branch. Re-emit only the known ancestors
 * needed to place this page's replies. The thread merger keeps the current copy of each.
 */
internal fun lemmyReplies(
    focus: Post, page: List<JsonElement>, previous: List<Pair<Post, Int>> = emptyList(),
): List<Pair<Post, Int>> {
    val focusedComment = focus.id.startsWith("lemmy-c:")
    val postId = if (focusedComment) focus.threadId else focus.nativeId
    class Entry(val post: Post, val parent: String?)
    val known = mutableMapOf<String, Entry>()
    val branch = ArrayDeque<String>()
    for ((post, depth) in previous) {
        while (branch.isNotEmpty() && branch.size >= depth) branch.removeLast()
        if (depth != branch.size + 1 || post.network != Network.Lemmy || post.host != focus.host ||
            post.via != focus.via || postId != null && post.threadId != null && post.threadId != postId) continue
        known[post.nativeId] = Entry(post, branch.lastOrNull())
        branch.addLast(post.nativeId)
    }

    // Paths are 0.<top comment>.<child>... . Post IDs and comment IDs are separate namespaces.
    val paths = page.mapNotNull { row ->
        val comment = row["comment"]
        val path = comment["path"].str?.split('.') ?: return@mapNotNull null
        if (path.first() != "0" || path.last() != comment["id"].str) return@mapNotNull null
        if (postId != null && comment["post_id"].str?.let { it != postId } == true) return@mapNotNull null
        val start = if (focusedComment) path.indexOf(focus.nativeId) + 1 else 1
        if (start == 0 || start >= path.size) return@mapNotNull null
        val ids = path.subList(start, path.size)
        known.getOrPut(ids.last()) { Entry(lemmyComment(row, focus.host, focus.via), ids.getOrNull(ids.lastIndex - 1)) }
        ids
    }

    // Validate the entire chain before inserting it. A missing or conflicting parent
    // must never promote its children out of a muted branch.
    val children = mutableMapOf<String?, MutableSet<String>>()
    for (path in paths) {
        if (path.indices.any { i -> path[i] !in known || known.getValue(path[i]).parent != path.getOrNull(i - 1) }) continue
        path.forEachIndexed { i, id -> children.getOrPut(path.getOrNull(i - 1)) { linkedSetOf() }.add(id) }
    }
    val pending = ArrayDeque<Pair<Post, Int>>()
    fun push(parent: String?, depth: Int) {
        children[parent]?.toList()?.asReversed()?.forEach { pending.addLast(known.getValue(it).post to depth) }
    }
    return buildList {
        push(null, 1)
        while (pending.isNotEmpty()) {
            val row = pending.removeLast()
            add(row)
            push(row.first.nativeId, row.second + 1)
        }
    }
}
