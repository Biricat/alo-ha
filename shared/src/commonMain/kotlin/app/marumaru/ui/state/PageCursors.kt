package app.marumaru.ui.state

import app.marumaru.features.Profile
import app.marumaru.net.Page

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

/** Keep current picture labels and the reading position when pages overlap. */
internal fun Profile.appendPage(cursor: String, page: Page, consumed: Set<String> = emptySet()): Profile {
    if (next != cursor) return this
    val known = posts.mapTo(HashSet()) { it.id }
    return copy(posts = posts + page.posts.filter { known.add(it.id) },
        next = page.next?.takeUnless { it.isBlank() || it == cursor || it in consumed })
}
