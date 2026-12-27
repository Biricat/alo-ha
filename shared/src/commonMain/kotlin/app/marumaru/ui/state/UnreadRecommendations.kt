package app.marumaru.ui.state

import app.marumaru.features.PostOptions
import app.marumaru.features.PublicCopies
import app.marumaru.model.Network
import app.marumaru.model.Post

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
        if (row.network == Network.Private || PostOptions.restricted(row) ||
            row.picturesPending || row.unchecked || row.covered
        ) {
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
