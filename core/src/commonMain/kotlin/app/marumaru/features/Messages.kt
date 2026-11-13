package app.marumaru

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** Who can read a conversation: only the people in it, they plus who talks to whom (Nostr NIP-04), or the server too. */
enum class Privacy { Encrypted, ContactsVisible, ServerReads }

/** A private conversation. [ref] is the network's id for it: a conversation id, or the other person's id. */
@Serializable
data class Conversation(
    val account: String, val network: Network, val ref: String, val people: List<Person>, val last: String,
    @Serializable(with = InstantSerializer::class) val at: Instant, val unread: Boolean,
    val privacy: Privacy = Privacy.ServerReads,
)

@Serializable
data class Message(val id: String, val mine: Boolean, val text: String, @Serializable(with = InstantSerializer::class) val at: Instant)

/**
 * Direct messages on every network that has them. What each account last fetched is kept on disk so the inbox and
 * chats draw at once; networks with end-to-end encryption keep only the encrypted events ([MessagesPart.cachePlain]).
 */
object Messages {
    fun supported(n: Network) = n.client.messages != null

    private fun of(a: Account) = a.network.client.messages ?: error("${networkName(a.network, a.host)} has no direct messages.")

    private const val CONVERSATIONS = "conversations"
    private fun messagesKey(c: Conversation) = "messages|${c.ref}"

    private inline fun <reified T> load(a: Account, key: String): T? =
        runCatching { Databases.cache.cacheQueries.cached(a.key, key).executeAsOneOrNull()?.let { json.decodeFromString<T>(it.json) } }.getOrNull()

    private inline fun <reified T> save(a: Account, key: String, value: T) {
        runCatching { Databases.cache.cacheQueries.putCached(a.key, key, json.encodeToString(value), nowMillis()) }
    }

    /** What [conversations] last returned for [a], from disk. */
    suspend fun cached(a: Account): List<Conversation> = of(a).let { m -> if (m.cachePlain) load(a, CONVERSATIONS) ?: emptyList() else m.cached(a) }

    suspend fun conversations(a: Account): List<Conversation> = of(a).let { m -> m.conversations(a).also { if (m.cachePlain) save(a, CONVERSATIONS, it) } }

    /** What [messages] last returned for [c], from disk. */
    suspend fun cachedMessages(a: Account, c: Conversation): List<Message> =
        of(a).let { m -> if (m.cachePlain) load(a, messagesKey(c)) ?: emptyList() else m.cachedMessages(a, c) }

    /** [c]'s messages, oldest first; opening a conversation marks it read. */
    suspend fun messages(a: Account, c: Conversation): List<Message> = of(a).let { m ->
        m.messages(a, c).also { m.markRead(a, c); if (m.cachePlain) save(a, messagesKey(c), it) }
    }

    suspend fun send(a: Account, c: Conversation, text: String) = of(a).send(a, c, text)

    /** Opens (or finds) the conversation with [person], ready for [send]. */
    suspend fun start(a: Account, person: Person): Conversation = of(a).start(a, person)
}
