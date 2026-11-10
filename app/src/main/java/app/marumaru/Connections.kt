package app.marumaru

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class Connection(val label: String) { Followers("Followers"), Following("Following"), Mutuals("Mutuals") }

/** Who follows someone, who they follow, and the overlap. Blocking or suspend; run off the main thread. */
object Connections {
    fun supported(n: Network) = n in setOf(Network.Mastodon, Network.Pixelfed, Network.Bluesky, Network.Misskey, Network.Nostr, Network.Private)

    /** One page of followers or following; the cursor is null at the end. */
    suspend fun page(ref: ProfileRef, kind: Connection, a: Account?, renewed: Renewed, cursor: String?): Pair<List<Person>, String?> {
        val same = a != null && a.host == ref.host && a.network == ref.network
        val following = kind == Connection.Following
        return when (ref.network) {
            Network.Mastodon, Network.Pixelfed -> {
                val url = cursor ?: "https://${ref.host}/api/v1/accounts/${ref.id}/${if (following) "following" else "followers"}?limit=80"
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
    suspend fun mutuals(ref: ProfileRef, a: Account?, renewed: Renewed, maxPages: Int = 8): List<Person> {
        suspend fun all(kind: Connection): List<Person> {
            val out = mutableListOf<Person>()
            var cursor: String? = null
            repeat(maxPages) {
                val (people, next) = page(ref, kind, a, renewed, cursor)
                out += people
                cursor = next ?: return out
            }
            return out
        }
        val following = all(Connection.Following)
        val followerIds = all(Connection.Followers).map { it.handle.lowercase() }.toSet()
        return following.filter { it.handle.lowercase() in followerIds }
    }
}
