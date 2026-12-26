package app.marumaru.features

import app.marumaru.config.Brand
import kotlinx.coroutines.IO
import app.marumaru.net.Request
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.net.HttpError
import app.marumaru.net.Pixelfed
import app.marumaru.net.bool
import app.marumaru.net.call
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.nostrQuery
import app.marumaru.net.post
import app.marumaru.net.postForm
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.networks.bluesky.blueskyPerson
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.lemmy.lemmyPerson
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.mastodon.mastodonPerson
import app.marumaru.networks.misskey.misskeyPerson
import app.marumaru.networks.nostr.NostrSign
import app.marumaru.networks.nostr.nostrPerson
import app.marumaru.networks.nostr.nostrProfiles
import app.marumaru.networks.nostr.nostrSecret
import kotlin.time.Instant
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** A private conversation. [ref] is the network's id for it: a conversation id, or the other person's id. */
data class Conversation(val account: String, val network: Network, val ref: String, val people: List<Person>, val last: String, val at: Instant, val unread: Boolean)

data class Message(val id: String, val mine: Boolean, val text: String, val at: Instant)

/** Direct messages on every network that has them. Blocking; run on Dispatchers.IO. */
object Messages {
    fun supported(n: Network) = Brand.MESSAGES && n != Network.PeerTube && n != Network.Loops && n != Network.Private

    private const val BSKY_CHAT = "did:web:api.bsky.chat#bsky_chat"

    private fun chatGet(a: Account, t: String, path: String) =
        call(Request.Builder().url("https://${a.host}/xrpc/$path").header("atproto-proxy", BSKY_CHAT), t)

    fun conversations(a: Account, renewed: Renewed): List<Conversation> = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> get("$h/api/v1/conversations?limit=40", t).list.map { c ->
                Conversation(a.key, a.network, c["id"].str.orEmpty(), c["accounts"].list.map { mastodonPerson(a.network, a.host, it, a.key) },
                    html(c["last_status"]["content"].str), time(c["last_status"]["created_at"].str), c["unread"].bool)
            }
            Network.Bluesky -> try {
                chatGet(a, t, "chat.bsky.convo.listConvos?limit=50")["convos"].list.map { c ->
                    Conversation(a.key, a.network, c["id"].str.orEmpty(), c["members"].list.filter { it["did"].str != a.extra }.map { blueskyPerson(it, a.key) },
                        c["lastMessage"]["text"].str.orEmpty(), time(c["lastMessage"]["sentAt"].str), (c["unreadCount"].int ?: 0) > 0)
                }
            } catch (e: HttpError) {
                if (e.code == 401 || "Bad token scope" in e.body) error("Bluesky messages need an app password with \"Allow access to your direct messages\" turned on.") else throw e
            }
            Network.Misskey -> misskeyHistory(a, t)
            Network.Lemmy -> {
                val me = lemmyMe(a, t)
                get("$h/api/v3/private_message/list?unread_only=false&limit=50", t)["private_messages"].list
                    .groupBy { pm -> if (pm["creator"]["id"].int == me) pm["recipient"] else pm["creator"] }
                    .map { (_, msgs) ->
                        val newest = msgs.maxBy { it["private_message"]["published"].str.orEmpty() }
                        val other = if (newest["creator"]["id"].int == me) newest["recipient"] else newest["creator"]
                        Conversation(a.key, a.network, other["id"].str.orEmpty(), listOf(lemmyPerson(buildJsonObject { put("person", other!!) }, a.host, a.key)),
                            newest["private_message"]["content"].str.orEmpty(), time(newest["private_message"]["published"].str),
                            msgs.any { !it["private_message"]["read"].bool && it["creator"]["id"].int != me })
                    }
                    .sortedByDescending { it.at }
            }
            Network.Private -> emptyList()
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val key = a.nostrSecret()
                val events = nostrDms(a.token)
                val peers = events.groupBy { peerOf(it, a.token) }
                val profiles = runCatching { nostrProfiles(peers.keys) }.getOrDefault(emptyMap())
                peers.map { (peer, list) ->
                    val newest = list.maxBy { it["created_at"].str?.toLongOrNull() ?: 0 }
                    Conversation(a.key, a.network, peer, listOf(nostrPerson(peer, profiles[peer])),
                        runCatching { NostrSign.decrypt(key, peer, newest["content"].str.orEmpty()) }.getOrDefault("Encrypted message"),
                        kotlin.time.Instant.fromEpochSeconds(newest["created_at"].str?.toLongOrNull() ?: 0), false)
                }.sortedByDescending { it.at }
            }
            Network.PeerTube, Network.Hubzilla, Network.Loops -> emptyList()
        }
    }

    fun messages(a: Account, c: Conversation, renewed: Renewed): List<Message> = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val conv = get("$h/api/v1/conversations?limit=40", t).list.firstOrNull { it["id"].str == c.ref } ?: return@authed emptyList()
                val last = conv["last_status"]
                val ctx = get("$h/api/v1/statuses/${last["id"].str}/context", t)
                postForm("$h/api/v1/conversations/${c.ref}/read", token = t)
                (ctx["ancestors"].list + listOfNotNull(last) + ctx["descendants"].list).map { s ->
                    Message(s["id"].str.orEmpty(), s["account"]["id"].str == a.extra, html(s["content"].str), time(s["created_at"].str))
                }
            }
            Network.Bluesky -> chatGet(a, t, "chat.bsky.convo.getMessages?${query("convoId" to c.ref, "limit" to "100")}")["messages"].list.map { m ->
                Message(m["id"].str.orEmpty(), m["sender"]["did"].str == a.extra, m["text"].str ?: "Message deleted", time(m["sentAt"].str))
            }.reversed()
            Network.Misskey -> runCatching {
                post("$h/api/chat/messages/user-timeline", buildJsonObject { put("i", t); put("userId", c.ref); put("limit", 100) }).list
            }.getOrElse {
                post("$h/api/messaging/messages", buildJsonObject { put("i", t); put("userId", c.ref); put("limit", 100) }).list
            }.map { m -> Message(m["id"].str.orEmpty(), m["fromUserId"].str != c.ref, m["text"].str.orEmpty(), time(m["createdAt"].str)) }
                .sortedBy { it.at }
            Network.Lemmy -> {
                val me = lemmyMe(a, t)
                get("$h/api/v3/private_message/list?unread_only=false&limit=50&creator_id=${c.ref}", t)["private_messages"].list
                    .filter { it["creator"]["id"].str == c.ref || it["recipient"]["id"].str == c.ref }
                    .map { pm -> Message(pm["private_message"]["id"].str.orEmpty(), pm["creator"]["id"].int == me, pm["private_message"]["content"].str.orEmpty(), time(pm["private_message"]["published"].str)) }
                    .sortedBy { it.at }
            }
            Network.Private -> emptyList()
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val key = a.nostrSecret()
                nostrDms(a.token).filter { peerOf(it, a.token) == c.ref }.map { e ->
                    Message(e["id"].str.orEmpty(), e["pubkey"].str == a.token, runCatching { NostrSign.decrypt(key, c.ref, e["content"].str.orEmpty()) }.getOrDefault("Couldn't decrypt"),
                        kotlin.time.Instant.fromEpochSeconds(e["created_at"].str?.toLongOrNull() ?: 0))
                }.sortedBy { it.at }
            }
            Network.PeerTube, Network.Hubzilla, Network.Loops -> emptyList()
        }
    }

    fun send(a: Account, c: Conversation, text: String, renewed: Renewed): Unit = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val last = get("$h/api/v1/conversations?limit=40", t).list.firstOrNull { it["id"].str == c.ref }?.get("last_status")
                // A direct message reaches whoever it mentions.
                val mentions = c.people.joinToString(" ") { it.handle }
                postForm("$h/api/v1/statuses", *listOfNotNull("status" to "$mentions $text", "visibility" to "direct", last?.get("id").str?.let { "in_reply_to_id" to it }).toTypedArray(), token = t)
            }
            Network.Bluesky -> post("$h/xrpc/chat.bsky.convo.sendMessage", buildJsonObject { put("convoId", c.ref); putJsonObject("message") { put("text", text) } }, t, mapOf("atproto-proxy" to BSKY_CHAT))
            Network.Misskey -> runCatching {
                post("$h/api/chat/messages/create-to-user", buildJsonObject { put("i", t); put("toUserId", c.ref); put("text", text) })
            }.getOrElse { post("$h/api/messaging/messages/create", buildJsonObject { put("i", t); put("userId", c.ref); put("text", text) }) }
            Network.Lemmy -> post("$h/api/v3/private_message", buildJsonObject { put("content", text); put("recipient_id", c.ref.toInt()) }, t)
            Network.Private -> error("Private networks don't have messages in ${Brand.NAME} yet.")
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val key = a.nostrSecret()
                NostrSign.publish(NostrSign.event(key, 4, NostrSign.encrypt(key, c.ref, text), listOf(listOf("p", c.ref))))
            }
            Network.PeerTube -> error("PeerTube has no direct messages.")
            Network.Loops -> error("Loops messages aren't supported yet.")
            Network.Hubzilla -> error("Send Hubzilla messages on ${a.host}.")
        }
        Unit
    }

    /** Opens (or finds) the conversation with [person], ready for [send]. */
    fun start(a: Account, person: Person, renewed: Renewed): Conversation = Sources.authed(a, renewed) { t ->
        val ref = when (a.network) {
            Network.Bluesky -> chatGet(a, t, "chat.bsky.convo.getConvoForMembers?${query("members" to person.id)}")["convo"]["id"].str
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> "new"
            Network.Misskey -> if (person.host == a.host) person.id else person.handle.removePrefix("@").split('@').let { parts ->
                post("https://${a.host}/api/users/show", buildJsonObject { put("i", t); put("username", parts[0]); parts.getOrNull(1)?.takeIf { it != a.host }?.let { put("host", it) } })["id"].str
            }
            Network.Lemmy -> get("https://${a.host}/api/v3/user?${query("username" to person.handle.removePrefix("@"))}", t)["person_view"]["person"]["id"].str
            Network.Private -> error("Private networks don't have messages in ${Brand.NAME} yet.")
            Network.Nostr -> person.id
            Network.PeerTube, Network.Hubzilla, Network.Loops -> null
        } ?: error("Can't message ${person.handle} from ${a.host}.")
        Conversation(a.key, a.network, ref, listOf(person), "", kotlin.time.Clock.System.now(), false)
    }

    // ---------- helpers ----------

    private fun misskeyHistory(a: Account, t: String): List<Conversation> {
        val h = "https://${a.host}"
        val list = runCatching { post("$h/api/chat/history", buildJsonObject { put("i", t); put("limit", 30) }).list }
            .getOrElse { post("$h/api/messaging/history", buildJsonObject { put("i", t); put("limit", 30) }).list }
        return list.mapNotNull { m ->
            val other: JsonElement = (if (m["fromUserId"].str == a.extra) m["toUser"] else m["fromUser"]) ?: return@mapNotNull null
            Conversation(a.key, a.network, other["id"].str.orEmpty(), listOf(misskeyPerson(other, a.host, a.key)), m["text"].str.orEmpty(), time(m["createdAt"].str),
                !m["isRead"].bool && m["fromUserId"].str != a.extra)
        }
    }

    private fun lemmyMe(a: Account, t: String) = get("https://${a.host}/api/v3/site", t)["my_user"]["local_user_view"]["person"]["id"].int

    private suspend fun nostrDms(me: String) =
        (nostrQuery("""{"kinds":[4],"#p":["$me"],"limit":200}""") + nostrQuery("""{"kinds":[4],"authors":["$me"],"limit":200}""")).distinctBy { it["id"].str }

    private fun peerOf(e: JsonElement, me: String) =
        if (e["pubkey"].str == me) e["tags"].list.firstOrNull { it[0].str == "p" }?.get(1).str.orEmpty() else e["pubkey"].str.orEmpty()
}
