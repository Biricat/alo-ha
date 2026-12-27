package app.marumaru.features

import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.authorAddress
import app.marumaru.model.TextFormat

/** Public evidence collected only when someone opens a profile. Never crawl a bio's URLs.
 * Keep references and explicit links in memory, without account keys, photos, bios or posts. */
class ProfileLinks private constructor(private val entries: List<Evidence>) {
    constructor() : this(emptyList())

    data class Connection(val ref: ProfileRef, val address: String)
    private data class Evidence(val profile: Connection, val urls: Set<String>, val links: Set<String>)

    fun observed(person: Person): ProfileLinks {
        if (person.network !in supported) return this
        val current = evidence(person)
        val kept = entries.filterNot {
            val ref = it.profile.ref
            (ref.network == person.network && ref.host == person.host && ref.id == person.id) ||
                (current != null && it.urls.any(current.urls::contains))
        }
        return ProfileLinks((kept + listOfNotNull(current)).takeLast(80))
    }

    fun connections(person: Person): List<Connection> {
        val source = entries.firstOrNull {
            val ref = it.profile.ref
            ref.network == person.network && ref.host == person.host && ref.id == person.id && ref.handle == person.handle
        } ?: return emptyList()
        return entries.filter { other ->
            other !== source && other.urls.any(source.links::contains) && source.urls.any(other.links::contains)
        }.map { it.profile }
    }

    internal fun sameAuthor(a: Post, b: Post): Boolean {
        val left = authorAddress(a.network, a.handle, a.host)
        val right = authorAddress(b.network, b.handle, b.host)
        if (a.network == b.network && left == right) {
            // A recycled handle cannot link two authors with different IDs on the same server.
            return a.host != b.host || a.authorId.isBlank() || b.authorId.isBlank() || a.authorId == b.authorId
        }
        fun find(post: Post, address: String) = entries.firstOrNull {
            val ref = it.profile.ref
            ref.network == post.network && it.profile.address == "@$address" &&
                (ref.host != post.host || post.authorId.isBlank() || ref.id == post.authorId)
        }
        val source = find(a, left) ?: return false
        val other = find(b, right) ?: return false
        return other.urls.any(source.links::contains) && source.urls.any(other.links::contains)
    }

    private fun evidence(p: Person): Evidence? {
        if (p.id.isBlank() || p.id.startsWith("http")) return null
        val name = p.handle.removePrefix("@").lowercase()
        val host = p.host.lowercase()
        val urls = mutableSetOf<String>()
        val address = when (p.network) {
            Network.Bluesky -> {
                if (host != "bsky.app" || !domain.matches(name) || !p.id.startsWith("did:")) return null
                urls += "https://bsky.app/profile/$name"
                urls += "https://bsky.app/profile/${p.id}"
                "@$name"
            }
            else -> {
                // A relay can show a remote person's profile, but cannot vouch for its home server.
                val local = name.removeSuffix("@$host")
                if (host == "bsky.app" || !domain.matches(host) || !username.matches(local)) return null
                urls += "https://$host/@$local"
                "@$local@$host"
            }
        }
        val links = if (p.bioFormat == TextFormat.Html) {
            anchors.findAll(p.bioBody).mapNotNull { tag ->
                val attrs = attributes.findAll(tag.value).associate { it.groupValues[1].lowercase() to it.groupValues[3] }
                if (attrs["class"]?.split(" ")?.contains("mention") == true) null else attrs["href"]
            }
        } else {
            plain.findAll(p.bio).map { it.groupValues[1].trimEnd('.', ',', ')', ']') }
        }
        val ref = ProfileRef(p.network, p.host, p.id, null, p.handle)
        return Evidence(Connection(ref, address), urls, links.take(32).map { it.removeSuffix("/") }.toSet())
    }

    private companion object {
        val supported = setOf(Network.Bluesky, Network.Mastodon, Network.Misskey)
        val domain = Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,}""")
        val username = Regex("[a-z0-9_]+")
        val anchors = Regex("""<a\s+[^>]+>""", RegexOption.IGNORE_CASE)
        val attributes = Regex("""\s+([\w:-]+)\s*=\s*(['"])(.*?)\2""")
        val plain = Regex("""(?:^|[\s(])(https://[^\s<>"']+)""")
    }
}
