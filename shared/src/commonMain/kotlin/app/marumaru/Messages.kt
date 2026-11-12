package app.marumaru

import kotlinx.coroutines.IO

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
    fun supported(n: Network) = n.client?.let { it.messages != null } ?: (n != Network.PeerTube && n != Network.Loops)

    private const val BSKY_CHAT = "did:web:api.bsky.chat#bsky_chat"

    private fun chatGet(a: Account, t: String, path: String) =
        call(Req("https://${a.host}/xrpc/$path").header("atproto-proxy", BSKY_CHAT), t)

    suspend fun conversations(a: Account): List<Conversation> = a.network.client?.messages?.conversations(a) ?: conversationsLegacy(a)

    private fun conversationsLegacy(a: Account): List<Conversation> = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> try {
                chatGet(a, t, "chat.bsky.convo.listConvos?limit=50")["convos"].list.map { c ->
                    Conversation(a.key, a.network, c["id"].str.orEmpty(), c["members"].list.filter { it["did"].str != a.extra }.map { blueskyPerson(it, a.key) },
                        c["lastMessage"]["text"].str.orEmpty(), time(c["lastMessage"]["sentAt"].str), (c["unreadCount"].int ?: 0) > 0)
                }
            } catch (e: HttpError) {
                if (e.code == 401 || "Bad token scope" in e.body) error("Bluesky messages need an app password with \"Allow access to your direct messages\" turned on.") else throw e
            }
            Network.Misskey -> misskeyHistory(a, t)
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
                        Instant.fromEpochSeconds(newest["created_at"].str?.toLongOrNull() ?: 0), false)
                }.sortedByDescending { it.at }
            }
            else -> emptyList()
        }
    }

    /** [c]'s messages, oldest first; opening a conversation marks it read. */
    suspend fun messages(a: Account, c: Conversation): List<Message> = a.network.client?.messages?.let { m -> m.messages(a, c).also { m.markRead(a, c) } } ?: messagesLegacy(a, c)

    private fun messagesLegacy(a: Account, c: Conversation): List<Message> = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> chatGet(a, t, "chat.bsky.convo.getMessages?${query("convoId" to c.ref, "limit" to "100")}")["messages"].list.map { m ->
                Message(m["id"].str.orEmpty(), m["sender"]["did"].str == a.extra, m["text"].str ?: "Message deleted", time(m["sentAt"].str))
            }.reversed()
            Network.Misskey -> runCatching {
                post("$h/api/chat/messages/user-timeline", buildJsonObject { put("i", t); put("userId", c.ref); put("limit", 100) }).list
            }.getOrElse {
                post("$h/api/messaging/messages", buildJsonObject { put("i", t); put("userId", c.ref); put("limit", 100) }).list
            }.map { m -> Message(m["id"].str.orEmpty(), m["fromUserId"].str != c.ref, m["text"].str.orEmpty(), time(m["createdAt"].str)) }
                .sortedBy { it.at }
            Network.Private -> emptyList()
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val key = a.nostrSecret()
                nostrDms(a.token).filter { peerOf(it, a.token) == c.ref }.map { e ->
                    Message(e["id"].str.orEmpty(), e["pubkey"].str == a.token, runCatching { NostrSign.decrypt(key, c.ref, e["content"].str.orEmpty()) }.getOrDefault("Couldn't decrypt"),
                        Instant.fromEpochSeconds(e["created_at"].str?.toLongOrNull() ?: 0))
                }.sortedBy { it.at }
            }
            else -> emptyList()
        }
    }

    suspend fun send(a: Account, c: Conversation, text: String) { a.network.client?.messages?.let { return it.send(a, c, text) }; sendLegacy(a, c, text) }

    private fun sendLegacy(a: Account, c: Conversation, text: String): Unit = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> post("$h/xrpc/chat.bsky.convo.sendMessage", buildJsonObject { put("convoId", c.ref); putJsonObject("message") { put("text", text) } }, t, mapOf("atproto-proxy" to BSKY_CHAT))
            Network.Misskey -> runCatching {
                post("$h/api/chat/messages/create-to-user", buildJsonObject { put("i", t); put("toUserId", c.ref); put("text", text) })
            }.getOrElse { post("$h/api/messaging/messages/create", buildJsonObject { put("i", t); put("userId", c.ref); put("text", text) }) }
            Network.Private -> error("Private networks don't have messages in MaruMaru yet.")
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val key = a.nostrSecret()
                NostrSign.publish(NostrSign.event(key, 4, NostrSign.encrypt(key, c.ref, text), listOf(listOf("p", c.ref))))
            }
            Network.PeerTube -> error("PeerTube has no direct messages.")
            Network.Loops -> error("Loops messages aren't supported yet.")
            Network.Hubzilla -> error("Send Hubzilla messages on ${a.host}.")
            else -> Unit
        }
        Unit
    }

    /** Opens (or finds) the conversation with [person], ready for [send]. */
    suspend fun start(a: Account, person: Person): Conversation = a.network.client?.messages?.start(a, person) ?: startLegacy(a, person)

    private fun startLegacy(a: Account, person: Person): Conversation = Sources.authed(a) { t ->
        val ref = when (a.network) {
            Network.Bluesky -> chatGet(a, t, "chat.bsky.convo.getConvoForMembers?${query("members" to person.id)}")["convo"]["id"].str
            Network.Misskey -> if (person.host == a.host) person.id else person.handle.removePrefix("@").split('@').let { parts ->
                post("https://${a.host}/api/users/show", buildJsonObject { put("i", t); put("username", parts[0]); parts.getOrNull(1)?.takeIf { it != a.host }?.let { put("host", it) } })["id"].str
            }
            Network.Private -> error("Private networks don't have messages in MaruMaru yet.")
            Network.Nostr -> person.id
            else -> null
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

    private suspend fun nostrDms(me: String) =
        (nostrQuery("""{"kinds":[4],"#p":["$me"],"limit":200}""") + nostrQuery("""{"kinds":[4],"authors":["$me"],"limit":200}""")).distinctBy { it["id"].str }

    private fun peerOf(e: JsonElement, me: String) =
        if (e["pubkey"].str == me) e["tags"].list.firstOrNull { it[0].str == "p" }?.get(1).str.orEmpty() else e["pubkey"].str.orEmpty()
}
