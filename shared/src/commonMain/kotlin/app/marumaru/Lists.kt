package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

data class UserList(val id: String, val title: String)

/** Lists of people (Mastodon lists, Bluesky curation lists, Misskey user lists). Blocking; run on Dispatchers.IO. */
object Lists {
    fun supported(n: Network) = n.client?.let { it.lists != null } ?: (n in setOf(Network.Bluesky, Network.Misskey))

    suspend fun lists(a: Account): List<UserList> = a.network.client?.lists?.lists(a) ?: listsLegacy(a)

    private fun listsLegacy(a: Account): List<UserList> = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> get("$h/xrpc/app.bsky.graph.getLists?${query("actor" to a.extra.orEmpty(), "limit" to "100")}", t)["lists"].list
                .filter { it["purpose"].str == "app.bsky.graph.defs#curatelist" }
                .map { UserList(it["uri"].str.orEmpty(), it["name"].str.orEmpty()) }
            Network.Misskey -> post("$h/api/users/lists/list", buildJsonObject { put("i", t) }).list.map { UserList(it["id"].str.orEmpty(), it["name"].str.orEmpty()) }
            else -> emptyList()
        }
    }

    suspend fun create(a: Account, title: String) { a.network.client?.lists?.let { return it.create(a, title) }; createLegacy(a, title) }

    private fun createLegacy(a: Account, title: String): Unit = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> Social.bskyCreate(a, t, "app.bsky.graph.list", buildJsonObject { put("name", title); put("purpose", "app.bsky.graph.defs#curatelist") })
            Network.Misskey -> post("$h/api/users/lists/create", buildJsonObject { put("i", t); put("name", title) })
            else -> error("${networkName(a.network, a.host)} doesn't have lists.")
        }
        Unit
    }

    suspend fun delete(a: Account, l: UserList) { a.network.client?.lists?.let { return it.delete(a, l) }; deleteLegacy(a, l) }

    private fun deleteLegacy(a: Account, l: UserList): Unit = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> Social.bskyDelete(a, t, l.id)
            Network.Misskey -> post("$h/api/users/lists/delete", buildJsonObject { put("i", t); put("listId", l.id) })
            else -> Unit
        }
        Unit
    }

    /** Members, each with the id needed to remove them (Bluesky: the list-item record). */
    suspend fun members(a: Account, l: UserList): List<Pair<Person, String>> = a.network.client?.lists?.members(a, l) ?: membersLegacy(a, l)

    private fun membersLegacy(a: Account, l: UserList): List<Pair<Person, String>> = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> get("$h/xrpc/app.bsky.graph.getList?${query("list" to l.id, "limit" to "100")}", t)["items"].list.map { blueskyPerson(it["subject"]!!, a.key) to it["uri"].str.orEmpty() }
            Network.Misskey -> {
                val ids = post("$h/api/users/lists/show", buildJsonObject { put("i", t); put("listId", l.id) })["userIds"].list.mapNotNull { it.str }
                if (ids.isEmpty()) emptyList() else post("$h/api/users/show", buildJsonObject { put("i", t); putJsonArray("userIds") { ids.forEach { add(JsonPrimitive(it)) } } })
                    .list.map { misskeyPerson(it, a.host, a.key).let { p -> p to p.id } }
            }
            else -> emptyList()
        }
    }

    suspend fun add(a: Account, l: UserList, person: Person) { a.network.client?.lists?.let { return it.add(a, l, person) }; addLegacy(a, l, person) }

    private fun addLegacy(a: Account, l: UserList, person: Person): Unit = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        val x = person.target()
        when (a.network) {
            Network.Bluesky -> Social.bskyCreate(a, t, "app.bsky.graph.listitem", buildJsonObject { put("subject", person.id); put("list", l.id) })
            Network.Misskey -> post("$h/api/users/lists/push", buildJsonObject { put("i", t); put("listId", l.id); put("userId", person.id) })
            else -> Unit
        }
        Unit
    }

    suspend fun remove(a: Account, l: UserList, memberRef: String) { a.network.client?.lists?.let { return it.remove(a, l, memberRef) }; removeLegacy(a, l, memberRef) }

    private fun removeLegacy(a: Account, l: UserList, memberRef: String): Unit = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> Social.bskyDelete(a, t, memberRef)
            Network.Misskey -> post("$h/api/users/lists/pull", buildJsonObject { put("i", t); put("listId", l.id); put("userId", memberRef) })
            else -> Unit
        }
        Unit
    }

}
