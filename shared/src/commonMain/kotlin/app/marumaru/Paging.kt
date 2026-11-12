package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One page of a feed and the cursor for the next, or null when the source has nothing older. */
data class Page(val posts: List<Post>, val next: String?)

/** A labelled source that loads a page given the previous page's cursor (null for the first page). */
typealias Job = Pair<String, suspend (String?) -> Page>

fun job(label: String, load: suspend (String?) -> Page): Job = label to load

/** A cursor starting with this pages a server's whole-fediverse timeline after its trending posts ran out. */
const val TIMELINE = "tl:"

/** A timeline page whose cursor keeps the [TIMELINE] prefix; a server that won't share its timeline just ends the feed. */
suspend fun continuing(first: Boolean = false, load: suspend () -> Page): Page =
    // After trends it just ends the list; as the first page, the reason (sign-in needed, say) is passed on.
    runCatching { load() }.getOrElse { if (it is kotlinx.coroutines.CancellationException || first) throw it else Page(emptyList(), null) }
        .let { p -> p.copy(next = p.next?.let { TIMELINE + it }) }

/** Each network pages differently; these hide that behind a string cursor. Blocking; run on Dispatchers.IO. */
object Paged {
    fun join(url: String, param: String?) = if (param == null) url else url + (if ('?' in url) "&" else "?") + param

}
