package app.marumaru.ui.state

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.authorAddress
import app.marumaru.platform.synchronized

/**
 * Everyone's profile picture, yours too, in one place. Whatever comes from a server tells it what someone's picture is now
 * ([heard]), and every picture on screen is read from here ([of], through `Portrait`), so a new or removed one changes
 * everywhere at once. Kept per server: two servers can hold copies of the same person's picture at different addresses.
 */
object Pictures {
    // A missing entry means we can still use a cached post. An explicit null picture overrides that post.
    private data class Picture(val url: String?)
    private val latest = HashMap<String, MutableState<Picture?>>()

    private fun at(n: Network, handle: String, host: String): MutableState<Picture?> {
        val key = "$n|${host.lowercase()}|${authorAddress(n, handle, host)}"
        return synchronized(latest) { latest.getOrPut(key) { mutableStateOf(null) } }
    }

    fun of(n: Network, handle: String, host: String, url: String?): String? {
        val known = at(n, handle, host).value ?: return url?.ifBlank { null }
        return known.url
    }

    fun of(a: Account) = of(a.network, a.handle, a.host, null)

    /** Only known answers are saved. An empty string records removal across an offline restart. */
    fun saved(accounts: List<Account>) = buildMap {
        for (a in accounts) {
            val known = at(a.network, a.handle, a.host).value ?: continue
            put(a.key, known.url.orEmpty())
        }
    }

    fun heard(n: Network, handle: String, host: String, url: String?) {
        at(n, handle, host).value = Picture(url?.ifBlank { null })
    }

    fun heard(p: Person) = heard(p.network, p.handle, p.host, p.avatar)
    fun heardPeople(people: List<Person>) = people.forEach(::heard)

    fun heard(posts: List<Post>) {
        // A quoted post can contain an old copy of its author. Prefer the newest direct post in this page.
        val authors = HashMap<MutableState<Picture?>, Post>()
        fun record(p: Post) {
            // These networks can send posts without looking up a picture. A profile can still explicitly remove it.
            if (p.avatar.isNullOrBlank() && (p.network == Network.Nostr || p.network == Network.Hubzilla)) return
            val slot = at(p.network, p.handle, p.host)
            val previous = authors[slot]
            if (previous == null || previous.createdAt < p.createdAt) authors[slot] = p
        }
        posts.forEach(::record)
        authors.forEach { (slot, post) -> slot.value = Picture(post.avatar?.ifBlank { null }) }
        fun fillMissing(p: Post) {
            if (p.avatar.isNullOrBlank()) return
            val slot = at(p.network, p.handle, p.host)
            if (slot.value == null) slot.value = Picture(p.avatar)
        }
        for (post in posts) {
            post.parent?.let(::fillMissing)
            post.quoted?.let(::fillMissing)
        }
    }
}
