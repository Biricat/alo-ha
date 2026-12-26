package app.marumaru.features

import kotlinx.coroutines.IO
import app.marumaru.net.FormBody
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.networks.private.networkName
import app.marumaru.net.delete
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.postForm
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.networks.bluesky.blueskyPerson
import app.marumaru.networks.mastodon.mastodonPerson
import app.marumaru.networks.misskey.misskeyPerson
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

data class UserList(val id: String, val title: String)

/** Lists of people (Mastodon lists, Bluesky curation lists, Misskey user lists). Blocking; run on Dispatchers.IO. */
object Lists {
    fun supported(n: Network) = n in setOf(Network.Mastodon, Network.Friendica, Network.Bluesky, Network.Misskey)

    fun lists(a: Account, renewed: Renewed): List<UserList> = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Friendica -> get("$h/api/v1/lists", t).list.map { UserList(it["id"].str.orEmpty(), it["title"].str.orEmpty()) }
            Network.Bluesky -> get("$h/xrpc/app.bsky.graph.getLists?${query("actor" to a.extra.orEmpty(), "limit" to "100")}", t)["lists"].list
                .filter { it["purpose"].str == "app.bsky.graph.defs#curatelist" }
                .map { UserList(it["uri"].str.orEmpty(), it["name"].str.orEmpty()) }
            Network.Misskey -> post("$h/api/users/lists/list", buildJsonObject { put("i", t) }).list.map { UserList(it["id"].str.orEmpty(), it["name"].str.orEmpty()) }
            else -> emptyList()
        }
    }

    fun create(a: Account, title: String, renewed: Renewed): Unit = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Friendica -> postForm("$h/api/v1/lists", "title" to title, token = t)
            Network.Bluesky -> Social.bskyCreate(a, t, "app.bsky.graph.list", buildJsonObject { put("name", title); put("purpose", "app.bsky.graph.defs#curatelist") })
            Network.Misskey -> post("$h/api/users/lists/create", buildJsonObject { put("i", t); put("name", title) })
            else -> error("${networkName(a.network, a.host)} doesn't have lists.")
        }
        Unit
    }

    fun delete(a: Account, l: UserList, renewed: Renewed): Unit = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Friendica -> delete("$h/api/v1/lists/${l.id}", t)
            Network.Bluesky -> Social.bskyDelete(a, t, l.id)
            Network.Misskey -> post("$h/api/users/lists/delete", buildJsonObject { put("i", t); put("listId", l.id) })
            else -> Unit
        }
        Unit
    }

    /** Members, each with the id needed to remove them (Bluesky: the list-item record). */
    fun members(a: Account, l: UserList, renewed: Renewed): List<Pair<Person, String>> = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Friendica -> get("$h/api/v1/lists/${l.id}/accounts?limit=0", t).list.map { mastodonPerson(a.network, a.host, it, a.key).let { p -> p to p.id } }
            Network.Bluesky -> get("$h/xrpc/app.bsky.graph.getList?${query("list" to l.id, "limit" to "100")}", t)["items"].list.map { blueskyPerson(it["subject"]!!, a.key) to it["uri"].str.orEmpty() }
            Network.Misskey -> {
                val ids = post("$h/api/users/lists/show", buildJsonObject { put("i", t); put("listId", l.id) })["userIds"].list.mapNotNull { it.str }
                if (ids.isEmpty()) emptyList() else post("$h/api/users/show", buildJsonObject { put("i", t); putJsonArray("userIds") { ids.forEach { add(JsonPrimitive(it)) } } })
                    .list.map { misskeyPerson(it, a.host, a.key).let { p -> p to p.id } }
            }
            else -> emptyList()
        }
    }

    fun add(a: Account, l: UserList, person: Person, renewed: Renewed): Unit = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        val x = person.target()
        when (a.network) {
            Network.Mastodon, Network.Friendica -> {
                val id = if (person.host == a.host) person.id else get("$h/api/v2/search?${query("q" to "@" + x.fullHandle, "resolve" to "true", "type" to "accounts", "limit" to "1")}", t)["accounts"][0]["id"].str
                postForm("$h/api/v1/lists/${l.id}/accounts", "account_ids[]" to (id ?: error("${a.host} couldn't find ${person.handle}.")), token = t)
            }
            Network.Bluesky -> Social.bskyCreate(a, t, "app.bsky.graph.listitem", buildJsonObject { put("subject", person.id); put("list", l.id) })
            Network.Misskey -> post("$h/api/users/lists/push", buildJsonObject { put("i", t); put("listId", l.id); put("userId", person.id) })
            else -> Unit
        }
        Unit
    }

    fun remove(a: Account, l: UserList, memberRef: String, renewed: Renewed): Unit = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Friendica -> send("$h/api/v1/lists/${l.id}/accounts", "DELETE", FormBody.Builder().add("account_ids[]", memberRef).build(), t)
            Network.Bluesky -> Social.bskyDelete(a, t, memberRef)
            Network.Misskey -> post("$h/api/users/lists/pull", buildJsonObject { put("i", t); put("listId", l.id); put("userId", memberRef) })
            else -> Unit
        }
        Unit
    }

}
