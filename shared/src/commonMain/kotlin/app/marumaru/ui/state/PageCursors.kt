package app.marumaru.ui.state

import app.marumaru.features.Profile
import app.marumaru.net.Page
import app.marumaru.model.Post

/** Once any account fails, automatic paging stops. A retry addresses only the failed cursors. */
internal fun <K> Map<K, String>.pagesToRead(failures: Map<K, String>, retry: Boolean): Map<K, String> = when {
    retry -> filterKeys { it in failures }
    failures.isNotEmpty() -> emptyMap()
    else -> this
}

/** Empty pages may still advance after filtering. Never ask for the same cursor in a loop. */
internal fun <K> Map<K, String>.afterPage(key: K, cursor: String, next: String?, consumed: Set<String> = emptySet()): Map<K, String> = when {
    get(key) != cursor -> this
    next.isNullOrBlank() || next == cursor || next in consumed -> this - key
    else -> this + (key to next)
}

/** Discover's All and network tabs share one cursor history per network. Loops starts with "". */
internal data class DiscoverCursor(val next: String?, val consumed: Set<String> = emptySet()) {
    fun after(page: Page): DiscoverCursor {
        val used = consumed + (next ?: return this)
        return DiscoverCursor(page.next?.takeIf { page.posts.isNotEmpty() && it.isNotBlank() && it !in used }, used)
    }
}

/** Keep current picture labels and the reading position when pages overlap. */
internal fun Profile.appendPage(cursor: String, page: Page, consumed: Set<String> = emptySet()): Profile {
    if (next != cursor) return this
    val known = posts.mapTo(HashSet()) { it.id }
    return copy(posts = posts + page.posts.filter { known.add(it.id) },
        next = page.next?.takeUnless { it.isBlank() || it == cursor || it in consumed })
}

/** A late page owns one cursor only. Current rows win over stale copies from the server. */
internal fun FeedState.appendPage(source: String, cursor: String, rows: List<Post>, more: String?): FeedState {
    if (next[source] != cursor) return this
    val used = consumedCursors[source].orEmpty()
    return copy(
        posts = (posts + rows).distinctBy { it.id },
        next = next.afterPage(source, cursor, more, used),
        consumedCursors = consumedCursors + (source to (used + cursor)),
        pageFailures = pageFailures - source,
    )
}
