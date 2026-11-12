package app.marumaru

import kotlin.time.Instant

/** A private conversation. [ref] is the network's id for it: a conversation id, or the other person's id. */
data class Conversation(val account: String, val network: Network, val ref: String, val people: List<Person>, val last: String, val at: Instant, val unread: Boolean)

data class Message(val id: String, val mine: Boolean, val text: String, val at: Instant)

/** Direct messages on every network that has them. */
object Messages {
    fun supported(n: Network) = n.client.messages != null

    private fun of(a: Account) = a.network.client.messages ?: error("${networkName(a.network, a.host)} has no direct messages.")

    suspend fun conversations(a: Account): List<Conversation> = of(a).conversations(a)

    /** [c]'s messages, oldest first; opening a conversation marks it read. */
    suspend fun messages(a: Account, c: Conversation): List<Message> = of(a).let { m -> m.messages(a, c).also { m.markRead(a, c) } }

    suspend fun send(a: Account, c: Conversation, text: String) = of(a).send(a, c, text)

    /** Opens (or finds) the conversation with [person], ready for [send]. */
    suspend fun start(a: Account, person: Person): Conversation = of(a).start(a, person)
}
