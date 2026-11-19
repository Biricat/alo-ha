package app.marumaru.networks.nostr

import app.marumaru.model.Account
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.jsonList
import app.marumaru.net.list
import app.marumaru.net.nostrQuery
import app.marumaru.net.str
import app.marumaru.net.time
import kotlin.time.Instant
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.json.JsonElement

/** JSON -> Post / Person for Nostr. `via` is the Account.key that fetched it, if any. */

// ---------------- Nostr ----------------

private val imageUrl = Regex("""https?://\S+\.(?:jpe?g|png|gif|webp)(?:\?\S*)?""", RegexOption.IGNORE_CASE)

/** Kind-0 profile JSON for each pubkey that has one. */
suspend fun nostrProfiles(pubkeys: Collection<String>): Map<String, JsonElement?> =
    if (pubkeys.isEmpty()) emptyMap() else nostrQuery("""{"kinds":[0],"authors":${jsonList(pubkeys)}}""")
        .associate { it["pubkey"].str.orEmpty() to runCatching { json.parseToJsonElement(it["content"].str.orEmpty()) }.getOrNull() }

fun nostrPost(e: JsonElement, profile: JsonElement?, via: String?): Post {
    val pk = e["pubkey"].str.orEmpty()
    val content = e["content"].str.orEmpty()
    val tags = e["tags"].list
    return Post(
        id = "nostr:${e["id"].str}",
        network = Network.Nostr,
        author = profile["display_name"].str?.ifBlank { null } ?: profile["name"].str ?: pk.take(8),
        handle = profile["nip05"].str ?: "${pk.take(12)}…",
        avatar = profile["picture"].str,
        createdAt = kotlin.time.Instant.fromEpochSeconds(e["created_at"].str?.toLongOrNull() ?: 0),
        text = imageUrl.replace(content, "").trim(),
        cw = tags.firstOrNull { it[0].str == "content-warning" }?.let { it[1].str ?: "Content warning" },
        // NIP-36: the author marked it sensitive.
        nsfw = tags.any { it[0].str == "content-warning" },
        media = imageUrl.findAll(content).map { Media(it.value, it.value, null) }.toList(),
        url = "https://njump.me/${e["id"].str}",
        isReply = tags.any { it[0].str == "e" },
        replyRoot = tags.firstOrNull { it[0].str == "e" && it[3].str == "root" }?.let { (it[1].str ?: "") to "" },
        nativeId = e["id"].str.orEmpty(),
        host = "relays",
        via = via,
        authorId = pk,
    )
}

fun nostrPerson(pk: String, profile: JsonElement?) = Person(
    network = Network.Nostr,
    id = pk,
    name = profile["display_name"].str?.ifBlank { null } ?: profile["name"].str ?: pk.take(8),
    handle = profile["nip05"].str ?: "${pk.take(12)}…",
    avatar = profile["picture"].str,
    host = "relays",
    bio = profile["about"].str.orEmpty(),
)

/**
 * Notes matching [filter], with their authors' profiles. With [skipBots], notes from keys with no
 * profile and notes whose content is a JSON payload (presence pings and the like) are dropped;
 * the public firehose is mostly those.
 */
suspend fun nostrFeed(filter: String, via: String? = null, skipBots: Boolean = false): List<Post> {
    val notes = nostrQuery(filter)
    val profiles = nostrProfiles(notes.mapNotNull { it["pubkey"].str }.toSet())
    return notes
        .filterNot { skipBots && (profiles[it["pubkey"].str] == null || it["content"].str.orEmpty().trim().let { c -> c.startsWith("{") && c.endsWith("}") }) }
        .map { nostrPost(it, profiles[it["pubkey"].str], via) }
}
