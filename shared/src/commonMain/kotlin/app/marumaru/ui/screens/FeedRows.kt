package app.marumaru.ui.screens

import app.marumaru.config.Has
import app.marumaru.model.Layout
import app.marumaru.model.Post
import app.marumaru.ui.state.InteractionKey
import app.marumaru.ui.state.interactionKey
import app.marumaru.ui.state.withInteractions

/** Lazy list keys must be unique even if a pinned post also appears in its own timeline. */
internal fun feedRows(all: List<Post>, layout: Layout, deleted: Set<String>, overrides: Map<InteractionKey, Post>): List<Post> {
    val ids = HashSet<String>()
    return buildList {
        for (post in all) {
            // Some lists (for example, bookmarks) arrive without the Home feed's filters.
            if (post.id in deleted || Has.client.hides(post)) continue
            val show = when (layout) {
                Layout.Video -> post.media.any { it.video }
                Layout.Shorts -> post.shortVideo() != null
                Layout.Gallery, Layout.Grid -> post.media.isNotEmpty()
                else -> true
            }
            if (show && ids.add(post.id)) add(if (overrides.isEmpty()) post else post.withInteractions(overrides[post.interactionKey]))
        }
    }
}

/** Check the last two visible posts, then up to ten more. A stale index can outlive a filter change. */
internal fun translationWindow(last: Int, size: Int): IntRange {
    val first = (last - 1).coerceIn(0, size)
    return first until minOf(first + 12, size)
}

/** Exclude headers, footers and stale layout positions while a new page is being measured. */
internal fun List<Post>.visiblePost(index: Int, key: Any, headerRows: Int = 0): Post? =
    getOrNull(index - headerRows)?.takeIf { it.id == key }

/** Track only visible rows. Reading time follows the post ID across pagination and reaction updates. */
internal class VisiblePosts {
    private val entered = mutableMapOf<String, Pair<Post, Long>>()
    private var pausedAt: Long? = null
    private var hiddenTime = 0L

    /** Keep the same impression when the reader returns to a row after opening a thread. */
    fun pause(now: Long) {
        if (pausedAt == null) pausedAt = now
    }

    fun update(rows: List<Post>, now: Long, seen: ((Post) -> Unit)?, dwell: ((Post, Long) -> Unit)?) {
        pausedAt?.let {
            hiddenTime += now - it
            pausedAt = null
        }
        val readingTime = now - hiddenTime
        val iterator = entered.iterator()
        while (iterator.hasNext()) {
            val (id, entry) = iterator.next()
            if (rows.none { it.id == id }) {
                iterator.remove()
                dwell?.invoke(entry.first, readingTime - entry.second)
            }
        }
        for (row in rows) {
            val current = entered[row.id]
            if (current == null) {
                entered[row.id] = row to readingTime
                seen?.invoke(row)
            } else if (row !== current.first) {
                entered[row.id] = row to current.second
            }
        }
    }
}
