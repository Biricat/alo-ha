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
    /** The network's pointer to the newest message, where it needs one to read or answer (Mastodon's last post). */
    val anchor: String? = null,
    /** Someone asked to talk (an invite); it's accepted or declined before replying. */
    val request: Boolean = false,
    /** A group or room rather than a chat with one person. */
    val group: Boolean = false,
)

/** One page of a list and the cursor for the next, or null when there is nothing further. */
data class Chunk<T>(val items: List<T>, val next: String?)

@Serializable
data class Message(
    val id: String, val mine: Boolean, val text: String, @Serializable(with = InstantSerializer::class) val at: Instant,
    /** Who wrote it, where a conversation has several people (Matrix rooms), so blocked people's messages can be hidden. */
    val from: String? = null,
)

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

    /** One page of [a]'s conversations; the first is kept on disk. */
    suspend fun conversations(a: Account, cursor: String? = null): Chunk<Conversation> =
        of(a).let { m -> m.conversations(a, cursor).also { if (m.cachePlain && cursor == null) save(a, CONVERSATIONS, it.items) } }

    /** What [messages] last returned for [c], from disk. */
    suspend fun cachedMessages(a: Account, c: Conversation): List<Message> =
        of(a).let { m -> if (m.cachePlain) load(a, messagesKey(c)) ?: emptyList() else m.cachedMessages(a, c) }

    /** A page of [c]'s messages (the newest first, oldest first within it); opening a conversation marks it read. */
    suspend fun messages(a: Account, c: Conversation, cursor: String? = null): Chunk<Message> = of(a).let { m ->
        m.messages(a, c, cursor).also { if (cursor == null) { m.markRead(a, c); if (m.cachePlain) save(a, messagesKey(c), it.items) } }
    }

    suspend fun send(a: Account, c: Conversation, text: String) = of(a).send(a, c, text)

    /** Opens (or finds) the conversation with [person], ready for [send]. */
    suspend fun start(a: Account, person: Person): Conversation = of(a).start(a, person)

    suspend fun answerRequest(a: Account, c: Conversation, accept: Boolean) = of(a).answerRequest(a, c, accept)
    suspend fun leave(a: Account, c: Conversation) = of(a).leave(a, c)
    suspend fun startWith(a: Account, people: List<String>, name: String?) = of(a).startWith(a, people, name)
}
