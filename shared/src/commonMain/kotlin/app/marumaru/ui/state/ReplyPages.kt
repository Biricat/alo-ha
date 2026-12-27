package app.marumaru.ui.state

import app.marumaru.features.Thread
import app.marumaru.model.Post

internal data class ReplyPage(
    val focus: Post, val cursor: String, val rows: List<Pair<Post, Int>>, val next: String?,
)

private fun Post.sameThread(other: Post) =
    id == other.id && network == other.network && host == other.host && via == other.via

/** Merge into the latest copy of the thread, including any checks completed during the read. */
internal fun Thread.appendReplyPage(
    page: ReplyPage, consumed: Set<String> = emptySet(), deleted: Set<String> = emptySet(),
): Thread {
    if (!focus.sameThread(page.focus) || next != page.cursor || page.cursor in consumed) return this
    val merged = mergeReplies(page.rows, deleted)
    // Some servers filter a whole page (deleted or held comments) but advance the raw cursor.
    // A nonempty page that only repeats existing replies is not progress, even with a new offset.
    val advanced = merged.added || page.rows.all { it.first.id in deleted }
    val cursor = page.next?.takeIf { advanced && it.isNotBlank() && it != page.cursor && it !in consumed }
    return copy(replies = merged.rows, next = cursor)
}

/** Only the rows beyond the first page can be carried over. A terminal response replaces everything. */
internal fun Thread.retainReplyTail(
    previous: Thread?, previousFirst: Set<String>, deleted: Set<String> = emptySet(),
): Thread {
    val tail = previous?.takeIf { next != null && focus.sameThread(it.focus) }
    if (tail == null && deleted.isEmpty()) return this
    // A missing parent also suppresses its old children, even when they came on a later page.
    val missing = if (tail == null) emptySet() else previousFirst - replies.map { it.first.id }.toSet()
    val merged = mergeReplies(tail?.replies.orEmpty(), deleted + missing)
    return copy(replies = merged.rows, next = if (tail == null) next else tail.next)
}

private class MergedReplies(val rows: List<Pair<Post, Int>>, val added: Boolean)

/**
 * Pages are depth-first. An overlapping parent is an insertion point, not another row.
 * Rebuild each page's path independently so a missing/deleted parent never attaches a child
 * to the last sibling of the preceding page. Walk iteratively even for very deep replies.
 */
private fun Thread.mergeReplies(more: List<Pair<Post, Int>>, deleted: Set<String>): MergedReplies {
    class Node(val row: Pair<Post, Int>, val parent: Node?) {
        val children = mutableListOf<Node>()
    }
    val excluded = ancestors.mapTo(hashSetOf(focus.id)) { it.id }
    val roots = mutableListOf<Node>()
    val nodes = mutableMapOf<String, Node>()
    val path = ArrayDeque<Node>()
    fun insert(rows: List<Pair<Post, Int>>) {
        path.clear()
        // A page can start part way down a known branch. Only an exact overlap
        // can supply the missing path; never infer it from the previous page's last row.
        val first = rows.firstOrNull()
        if (first != null && first.second > 1) {
            val anchor = nodes[first.first.id]
            if (anchor != null && anchor.row.second == first.second) {
                generateSequence(anchor.parent) { it.parent }.forEach(path::addFirst)
            }
        }
        for (row in rows) {
            val (post, depth) = row
            while (path.isNotEmpty() && path.size >= depth) path.removeLast()
            if (depth != path.size + 1 || post.id in deleted || post.id in excluded) continue
            val parent = path.lastOrNull()
            val node = nodes.getOrPut(post.id) { Node(row, parent).also { (parent?.children ?: roots).add(it) } }
            if (node.parent === parent) path.addLast(node)
        }
    }
    insert(replies)
    val initialSize = nodes.size
    insert(more)
    path.clear()
    fun push(children: List<Node>) {
        for (i in children.indices.reversed()) path.addLast(children[i])
    }
    val result = ArrayList<Pair<Post, Int>>(nodes.size)
    push(roots)
    while (path.isNotEmpty()) {
        val node = path.removeLast()
        result += node.row
        push(node.children)
    }
    return MergedReplies(result, nodes.size > initialSize)
}
