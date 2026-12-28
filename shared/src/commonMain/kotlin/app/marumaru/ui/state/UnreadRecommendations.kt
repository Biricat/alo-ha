package app.marumaru.ui.state

import app.marumaru.features.PostOptions
import app.marumaru.features.ProfileLinks
import app.marumaru.features.PublicCopies
import app.marumaru.features.publicCopies
import app.marumaru.model.FilterSpec
import app.marumaru.model.Layout
import app.marumaru.model.filtered
import app.marumaru.ui.screens.feedRows
import app.marumaru.model.Network
import app.marumaru.model.Post

/** A recommendation also displays the post it quotes or replies to. Check every embedded audience. */
internal fun Post.publicRecommendation(): Boolean =
    network != Network.Private && !PostOptions.restricted(this) &&
        quoted?.publicRecommendation() != false && parent?.publicRecommendation() != false

private fun Post.readyRecommendation() = publicRecommendation() && !picturesPending && !unchecked && !covered

/** Apply the latest moderation and layout before spending a slot on an update. */
internal fun visiblePool(
    posts: List<Post>, filter: FilterSpec, layout: Layout, deleted: Set<String>, overrides: Map<InteractionKey, Post>,
): List<Post> {
    val checked = posts.filterNot { it.picturesPending }
    return feedRows(checked.filtered(filter, keepOrder = true), layout, deleted, overrides)
}

internal fun PublicCopies.unreadCount(shown: Set<String>, seen: Set<String>): Int {
    fun read(p: Post) = p.id in shown || p.id in seen
    return rows.count { it.readyRecommendation() && !read(it) && sources[it.id].orEmpty().none(::read) }
}

/** Existing rows and earlier candidates win over another copy arriving from a different host. */
internal fun distinctUpdates(
    current: List<Post>, candidates: List<Post>, profiles: ProfileLinks, ranked: Boolean, shown: Set<String>,
): List<Post> {
    val ids = current.mapTo(hashSetOf()) { it.id }
    val fresh = candidates.filter { (!ranked || it.readyRecommendation()) && ids.add(it.id) }
    if (fresh.isEmpty()) return emptyList()
    val candidateIds = fresh.mapTo(hashSetOf()) { it.id }
    val grouped = publicCopies(current + fresh, profiles)
    return grouped.rows.filter { row ->
        row.id in candidateIds && (!ranked || row.id !in shown && grouped.sources[row.id].orEmpty().none { it.id in shown })
    }
}

/**
 * On a manual pull with no staged posts, advance only if the first visible recommendation was
 * read and a different, ready one can take its place. Filter these IDs out of the original feed
 * so its ranking, filtered rows and pending picture checks survive. Empty means no local advance.
 */
internal fun recommendationSkips(displayed: PublicCopies, shown: Set<String>, seen: Set<String>): Set<String> {
    fun read(post: Post) = post.id in shown || post.id in seen

    val skip = mutableSetOf<String>()
    var hasUnread = false
    for (row in displayed.rows) {
        if (!row.readyRecommendation()) {
            // Removing earlier rows would put this protected row first.
            if (!hasUnread) return emptySet()
            continue
        }
        val copies = displayed.sources[row.id].orEmpty()
        if (read(row) || copies.any(::read)) {
            skip += row.id
            copies.mapTo(skip) { it.id }
        } else {
            if (skip.isEmpty()) return emptySet()
            hasUnread = true
        }
    }
    return if (hasUnread) skip else emptySet()
}
