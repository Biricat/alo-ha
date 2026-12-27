package app.marumaru.ui.state

import app.marumaru.model.Network
import app.marumaru.model.Notice

/** The cursor of each account follows the raw response, even when none of it is visible.
 * A missing key has never had an item. A null cursor means the server ran out. */
internal data class InboxPages(
    val next: Map<String, Notice?> = emptyMap(),
    val failures: Map<String, String> = emptyMap(),
    val skipped: Int = 0,
) {
    val hasOlder get() = next.values.any { it != null }
    val automatic get() = hasOlder && skipped < 2 && failures.isEmpty()

    fun first(key: String, page: List<Notice>): InboxPages {
        if (key in next || page.isEmpty()) return this
        return copy(next = next + (key to page.asReversed().minByOrNull { it.at }))
    }

    fun remove(key: String) = copy(next = next - key, failures = failures - key)

    fun requests(retry: Boolean) = next.mapNotNull { (key, cursor) ->
        if (cursor != null && (key in failures) == retry) key to cursor else null
    }.toMap()

    fun advanced(key: String, page: List<Notice>, known: Set<String>): InboxPages {
        val cursor = next[key] ?: return this
        val last = page.asReversed().minByOrNull { it.at }
        val older = last?.takeIf {
            // Time-based endpoints repeat a cursor when IDs differ but timestamps match.
            it.id != cursor.id && it.id !in known && (it.at < cursor.at ||
                it.at == cursor.at && it.network != Network.Bluesky && it.network != Network.Private && it.network != Network.Nostr)
        }
        return copy(next = next + (key to older), failures = failures - key)
    }

    /** Cap consecutive automatic pages that added no visible rows. One tap gets one more round. */
    fun finish(found: Boolean, manual: Boolean) = copy(skipped = when {
        found -> 0
        manual -> 2
        else -> skipped + 1
    })
}
