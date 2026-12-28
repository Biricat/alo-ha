package app.marumaru.features

import kotlinx.coroutines.IO
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.net.Pixelfed
import app.marumaru.net.get
import app.marumaru.net.getPaged
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.nostrQuery
import app.marumaru.net.post
import app.marumaru.net.query
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.networks.bluesky.blueskyPerson
import app.marumaru.networks.mastodon.mastodonPerson
import app.marumaru.networks.misskey.misskeyPerson
import app.marumaru.networks.nostr.nostrPerson
import app.marumaru.networks.nostr.nostrProfiles
import app.marumaru.networks.private.PrivateNet
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

enum class Connection(val label: String) { Followers("Followers"), Following("Following"), Mutuals("Mutuals") }

/** Who follows someone, who they follow, and the overlap. Blocking or suspend; run off the main thread. */
object Connections {
    fun supported(n: Network) = n in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Bluesky, Network.Misskey, Network.Nostr, Network.Private)

    /** One page of followers or following; the cursor is null at the end. */
    suspend fun page(ref: ProfileRef, kind: Connection, a: Account?, renewed: Renewed, cursor: String?): Pair<List<Person>, String?> {
        val same = a != null && a.host == ref.host && a.network == ref.network
        val following = kind == Connection.Following
        return when (ref.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val first = "https://${ref.host}/api/v1/accounts/${ref.id}/${if (following) "following" else "followers"}?limit=80"
                require(cursor == null || app.marumaru.net.sameHttpsOrigin(first, cursor))
                val url = cursor ?: first
                val (list, next) = getPaged(url, a?.token.takeIf { same })
                list.list.map { mastodonPerson(ref.network, ref.host, it, a?.key.takeIf { same }) } to next
            }
            Network.Bluesky -> {
                val bsky = a?.takeIf { it.network == Network.Bluesky }
                val path = "app.bsky.graph.${if (following) "getFollows" else "getFollowers"}?" +
                    query(*listOfNotNull("actor" to ref.id, "limit" to "100", cursor?.let { "cursor" to it }).toTypedArray())
                val r = if (bsky != null) Sources.authed(bsky, renewed) { t -> get("https://${bsky.host}/xrpc/$path", t) } else get("https://public.api.bsky.app/xrpc/$path")
                r[if (following) "follows" else "followers"].list.map { blueskyPerson(it, bsky?.key) } to r["cursor"].str
            }
            Network.Misskey -> {
                val list = post("https://${ref.host}/api/users/${if (following) "following" else "followers"}", buildJsonObject {
                    put("userId", ref.id); put("limit", 100); cursor?.let { put("untilId", it) }; a?.takeIf { same }?.let { put("i", it.token) }
                }).list
                list.mapNotNull { it[if (following) "followee" else "follower"]?.let { u -> misskeyPerson(u, ref.host, a?.key.takeIf { same }) } } to list.lastOrNull()?.get("id").str
            }
            Network.Private -> PrivateNet.connections(a?.takeIf { it.network == Network.Private && it.host == ref.host } ?: error("Sign in to ${ref.host} to see this."), ref.id, following, cursor)
            Network.Nostr -> {
                val keys = if (following) Sources.nostrFollows(ref.id) else
                    nostrQuery("""{"kinds":[3],"#p":["${ref.id}"],"limit":500}""").mapNotNull { it["pubkey"].str }.distinct()
                val profiles = runCatching { nostrProfiles(keys.take(300)) }.getOrDefault(emptyMap())
                keys.map { nostrPerson(it, profiles[it]) } to null
            }
            else -> emptyList<Person>() to null
        }
    }

    /** People who follow [ref] and whom [ref] follows back, from up to [maxPages] pages of each list. */
    /**
     * People who follow [ref] and whom [ref] follows back. Both lists are paged through at the same time, and [show]
     * gets the mutuals found so far after every page, new ones added at the end.
     */
    suspend fun mutuals(ref: ProfileRef, a: Account?, renewed: Renewed, maxPages: Int = 8, show: suspend (List<Person>) -> Unit = {}): List<Person> = kotlinx.coroutines.coroutineScope {
        val following = mutableListOf<Person>()
        val followers = HashSet<String>()
        val found = LinkedHashMap<String, Person>()
        val lock = kotlinx.coroutines.sync.Mutex()
        suspend fun walk(kind: Connection, onPage: (List<Person>) -> Unit) {
            var cursor: String? = null
            repeat(maxPages) {
                val (people, next) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { page(ref, kind, a, renewed, cursor) }
                lock.lock()
                try {
                    onPage(people)
                    following.forEach { p -> p.handle.lowercase().let { h -> if (h in followers && h !in found) found[h] = p } }
                    show(found.values.toList())
                } finally { lock.unlock() }
                cursor = next ?: return
            }
        }
        listOf(
            launch { walk(Connection.Following) { following += it } },
            launch { walk(Connection.Followers) { people -> people.forEach { followers += it.handle.lowercase() } } },
        ).joinAll()
        found.values.toList()
    }
}
