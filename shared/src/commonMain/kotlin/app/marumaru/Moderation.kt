package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Someone (and optionally one of their posts) to report, block or mute. */
data class Target(val network: Network, val host: String, val authorId: String, val handle: String, val name: String, val post: Post? = null) {
    /** user@host, with the server filled in for local handles like "@alice". */
    val fullHandle get() = handle.removePrefix("@").let { if ('@' in it || network == Network.Bluesky || network == Network.Nostr) it else "$it@$host" }
    val domain get() = fullHandle.substringAfterLast('@').lowercase()
}

fun Post.target() = Target(network, host, authorId, handle, author, this)
fun Person.target() = Target(network, host, id, handle, name)

enum class ReportReason(val label: String, val mastodon: String, val bluesky: String, val peertube: String, val nostr: String) {
    Spam("Spam", "spam", "reasonSpam", "spamOrMisleading", "spam"),
    Harassment("Harassment or hate", "violation", "reasonRude", "hatefulOrAbusive", "profanity"),
    Sexual("Unwanted sexual content", "violation", "reasonSexual", "violentOrRepulsive", "nudity"),
    Violence("Violence or gore", "violation", "reasonViolation", "violentOrRepulsive", "other"),
    Illegal("Illegal content", "legal", "reasonViolation", "serverRules", "illegal"),
    Misleading("Misleading or impersonation", "other", "reasonMisleading", "spamOrMisleading", "impersonation"),
    Other("Something else", "other", "reasonOther", "serverRules", "other"),
}

enum class BlockKind(val label: String) { Blocked("Blocked"), Muted("Muted"), Server("Blocked servers"), Community("Blocked communities") }

/** One block or mute stored on a server, with how to undo it. */
class BlockEntry(val kind: BlockKind, val label: String, val detail: String, val undo: suspend () -> Unit)

/** Reporting, blocking and muting through each network's own moderation. Blocking; run on Dispatchers.IO. */
object Moderation {

    fun canReport(n: Network, post: Boolean) = n.client?.moderation?.canReport(post) ?: true
    fun canMute(n: Network) = n.client?.moderation?.canMute ?: (n in setOf(Network.Bluesky, Network.Misskey, Network.Nostr, Network.PeerTube))
    fun canBlockServer(n: Network) = n.client?.moderation?.canBlockServer ?: (n in setOf(Network.Misskey, Network.PeerTube))

    // ---------- resolving ids on your own server ----------

    private fun misskeyId(a: Account, t: String, x: Target) = if (x.host == a.host) x.authorId else x.fullHandle.split('@').let { (user, host) ->
        post("https://${a.host}/api/users/show", buildJsonObject { put("i", t); put("username", user); if (host != a.host) put("host", host) })["id"].str
    } ?: error("${a.host} couldn't find ${x.handle}.")

    /** PeerTube people in this app are channels; blocks and reports apply to the account that owns one. */
    private fun peertubeAccount(a: Account, x: Target): JsonElement {
        val base = "https://${a.host}/api/v1"
        return runCatching { get("$base/video-channels/${enc(x.fullHandle)}")["ownerAccount"] }.getOrNull()
            ?: get("$base/accounts/${enc(x.fullHandle)}")
    }

    // ---------- reports ----------

    suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        a.network.client?.moderation?.let { return it.report(a, x, reason, comment, forward) }
        reportLegacy(a, x, reason, comment, forward)
    }

    private fun reportLegacy(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        val text = listOf(reason.label, comment.trim()).filter { it.isNotEmpty() }.joinToString(": ")
        when (a.network) {
            Network.Bluesky -> post(
                "$h/xrpc/com.atproto.moderation.createReport",
                buildJsonObject {
                    put("reasonType", "com.atproto.moderation.defs#${reason.bluesky}")
                    put("reason", comment.trim())
                    putJsonObject("subject") {
                        val p = x.post
                        if (p != null) { put("\$type", "com.atproto.repo.strongRef"); put("uri", p.nativeId); put("cid", p.cid) }
                        else { put("\$type", "com.atproto.admin.defs#repoRef"); put("did", x.authorId) }
                    }
                },
                t,
                // Route the report to Bluesky's moderation service.
                headers = mapOf("atproto-proxy" to "did:plc:ar7c4by46qjdydhdevvrndac#atproto_labeler"),
            )
            Network.Misskey -> post("$h/api/users/report-abuse", buildJsonObject {
                put("i", t)
                put("userId", misskeyId(a, t, x))
                put("comment", listOfNotNull(text, x.post?.url).joinToString("\n"))
            })
            Network.Loops -> post("$h/api/v1/report", buildJsonObject {
                val p = x.post
                put("type", when { p == null -> "profile"; p.id.startsWith("loops-c:") -> if (p.replyRoot != null) "reply" else "comment"; else -> "video" })
                put("id", p?.let { Social.localId(a, it) } ?: x.authorId)
                put("key", when (reason) {
                    ReportReason.Spam -> 1019; ReportReason.Harassment -> 1012; ReportReason.Sexual -> 1016; ReportReason.Violence -> 1011
                    ReportReason.Illegal -> 1020; ReportReason.Misleading -> 1018; ReportReason.Other -> 1026
                })
                comment.trim().takeIf { it.isNotEmpty() }?.let { put("comment", it.take(500)) }
            }, t)
            Network.PeerTube -> post("$h/api/v1/abuses", buildJsonObject {
                put("reason", text.padEnd(2, '.'))
                putJsonArray("predefinedReasons") { add(JsonPrimitive(reason.peertube)) }
                val p = x.post
                when {
                    p == null -> putJsonObject("account") { put("id", peertubeAccount(a, x)["id"].int) }
                    p.id.startsWith("tube-c:") -> putJsonObject("comment") { put("id", p.nativeId.toInt()) }
                    else -> putJsonObject("video") { put("id", p.nativeId) }
                }
            }, t)
            Network.Private, Network.Hubzilla -> error("Report it on ${a.host}.")
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val tags = listOfNotNull(listOf("p", x.authorId, reason.nostr), x.post?.let { listOf("e", it.nativeId, reason.nostr) })
                NostrSign.publish(NostrSign.event(a.nostrSecret(), 1984, comment.trim(), tags))
            }
            else -> Unit
        }
    }

    // ---------- people ----------

    suspend fun block(a: Account, x: Target, on: Boolean) {
        a.network.client?.moderation?.let { return it.block(a, x, on) }
        if (a.network == Network.Nostr) return mute(a, x, on)
        blockLegacy(a, x, on)
    }

    private fun blockLegacy(a: Account, x: Target, on: Boolean) = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> if (on) {
                Social.bskyCreate(a, t, "app.bsky.graph.block", buildJsonObject { put("subject", x.authorId) })
            } else {
                get("$h/xrpc/app.bsky.actor.getProfile?${query("actor" to x.authorId)}", t)["viewer"]["blocking"].str?.let { Social.bskyDelete(a, t, it) }
            }
            Network.Misskey -> post("$h/api/blocking/${if (on) "create" else "delete"}", buildJsonObject { put("i", t); put("userId", misskeyId(a, t, x)) })
            Network.PeerTube -> {
                val acct = peertubeAccount(a, x).let { "${it["name"].str}@${it["host"].str}" }
                if (on) post("$h/api/v1/users/me/blocklist/accounts", buildJsonObject { put("accountName", acct) }, t)
                else delete("$h/api/v1/users/me/blocklist/accounts/${enc(acct)}", t)
            }
            Network.Loops -> if (x.host == a.host) Loops.block(a.copy(token = t), x.authorId, on) else error("Block people from other servers on ${a.host}.")
            // Nostr has no blocks; a mute list entry is the closest thing (see [block]).
            Network.Private, Network.Hubzilla -> error("Block people on ${a.host}.")
            else -> Unit
        }
    }

    suspend fun mute(a: Account, x: Target, on: Boolean) {
        a.network.client?.moderation?.let { return it.mute(a, x, on) }
        // Lemmy and PeerTube only block.
        if (a.network == Network.PeerTube) return block(a, x, on)
        muteLegacy(a, x, on)
    }

    private fun muteLegacy(a: Account, x: Target, on: Boolean): Any? = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> post("$h/xrpc/app.bsky.graph.${if (on) "muteActor" else "unmuteActor"}", buildJsonObject { put("actor", x.authorId) }, t)
            Network.Misskey -> post("$h/api/mute/${if (on) "create" else "delete"}", buildJsonObject { put("i", t); put("userId", misskeyId(a, t, x)) })
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                NostrSign.updateList(a.nostrSecret(), 10000) { tags -> tags.filterNot { it.getOrNull(0) == "p" && it.getOrNull(1) == x.authorId } + if (on) listOf(listOf("p", x.authorId)) else emptyList() }
            }
            else -> Unit
        }
    }

    // ---------- muted words ----------

    /** Whether [a]'s network keeps muted words that MaruMaru can set. */
    fun canMuteWords(n: Network) = n.client?.moderation?.canMuteWords ?: (n in setOf(Network.Bluesky, Network.Misskey, Network.Nostr))

    /** Mutes (or unmutes) [word] on [a]'s server, so that network's own apps and timelines hide it too. */
    suspend fun muteWord(a: Account, word: String, on: Boolean) {
        a.network.client?.moderation?.let { return it.muteWord(a, word, on) }
        muteWordLegacy(a, word, on)
    }

    private fun muteWordLegacy(a: Account, word: String, on: Boolean): Any? = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Bluesky -> {
                val prefs = get("$h/xrpc/app.bsky.actor.getPreferences", t)["preferences"].list
                val muted = prefs.firstOrNull { it["\$type"].str == "app.bsky.actor.defs#mutedWordsPref" }
                val items = muted["items"].list.filterNot { it["value"].str.equals(word, ignoreCase = true) } + if (on) listOf(buildJsonObject {
                    put("value", word); putJsonArray("targets") { add(JsonPrimitive("content")); add(JsonPrimitive("tag")) }; put("actorTarget", "all")
                }) else emptyList()
                val next = prefs.filterNot { it["\$type"].str == "app.bsky.actor.defs#mutedWordsPref" } + buildJsonObject {
                    put("\$type", "app.bsky.actor.defs#mutedWordsPref"); put("items", kotlinx.serialization.json.JsonArray(items.filterNotNull()))
                }
                post("$h/xrpc/app.bsky.actor.putPreferences", buildJsonObject { put("preferences", kotlinx.serialization.json.JsonArray(next.filterNotNull())) }, t)
            }
            Network.Misskey -> {
                val current = post("$h/api/i", buildJsonObject { put("i", t) })["mutedWords"].list.filterNot { w -> w.list.singleOrNull()?.str.equals(word, ignoreCase = true) }
                post("$h/api/i/update", buildJsonObject {
                    put("i", t)
                    put("mutedWords", kotlinx.serialization.json.JsonArray(current.filterNotNull() + if (on) listOf(buildJsonArray { add(JsonPrimitive(word)) }) else emptyList()))
                })
            }
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                NostrSign.updateList(a.nostrSecret(), 10000) { tags -> tags.filterNot { it.getOrNull(0) == "word" && it.getOrNull(1).equals(word, ignoreCase = true) } + if (on) listOf(listOf("word", word.lowercase())) else emptyList() }
            }
            else -> error("${networkName(a.network, a.host)} can't mute words from apps.")
        }
    }

    // ---------- servers and communities ----------

    suspend fun blockServer(a: Account, domain: String, on: Boolean) {
        a.network.client?.moderation?.let { return it.blockServer(a, domain, on) }
        blockServerLegacy(a, domain, on)
    }

    private fun blockServerLegacy(a: Account, domain: String, on: Boolean): Any? = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Misskey -> {
                val current = post("$h/api/i", buildJsonObject { put("i", t) })["mutedInstances"].list.mapNotNull { it.str }
                val next = if (on) (current + domain).distinct() else current - domain
                post("$h/api/i/update", buildJsonObject { put("i", t); putJsonArray("mutedInstances") { next.forEach { add(JsonPrimitive(it)) } } })
            }
            Network.PeerTube -> if (on) post("$h/api/v1/users/me/blocklist/servers", buildJsonObject { put("host", domain) }, t)
                else delete("$h/api/v1/users/me/blocklist/servers/${enc(domain)}", t)
            else -> error("${networkName(a.network, a.host)} can't block whole servers.")
        }
    }

    /** Lemmy only. [name] is community@host. */
    suspend fun blockCommunity(a: Account, name: String, on: Boolean) = LemmyModeration.blockCommunity(a, name, on)

    // ---------- what's blocked ----------

    suspend fun blocks(a: Account): List<BlockEntry> = a.network.client?.moderation?.blocks(a) ?: blocksLegacy(a)

    private fun blocksLegacy(a: Account): List<BlockEntry> = Sources.authed(a) { t ->
        val h = "https://${a.host}"
        fun target(handle: String, id: String = "") = Target(a.network, a.host, id, handle, handle)
        when (a.network) {
            Network.Bluesky -> {
                get("$h/xrpc/app.bsky.graph.getBlocks?limit=100", t)["blocks"].list.map { p ->
                    BlockEntry(BlockKind.Blocked, p["displayName"].str?.ifBlank { null } ?: p["handle"].str.orEmpty(), "@" + p["handle"].str) {
                        p["viewer"]["blocking"].str?.let { Social.bskyDelete(a, t, it) }
                    }
                } + get("$h/xrpc/app.bsky.graph.getMutes?limit=100", t)["mutes"].list.map { p ->
                    BlockEntry(BlockKind.Muted, p["displayName"].str?.ifBlank { null } ?: p["handle"].str.orEmpty(), "@" + p["handle"].str) {
                        post("$h/xrpc/app.bsky.graph.unmuteActor", buildJsonObject { put("actor", p["did"].str) }, t)
                    }
                }
            }
            Network.Misskey -> {
                val body = buildJsonObject { put("i", t); put("limit", 100) }
                fun user(u: JsonElement?) = (u["name"].str?.ifBlank { null } ?: u["username"].str.orEmpty()) to "@${u["username"].str}${u["host"].str?.let { "@$it" } ?: ""}"
                post("$h/api/blocking/list", body).list.map { b ->
                    val (name, handle) = user(b["blockee"])
                    BlockEntry(BlockKind.Blocked, name, handle) { post("$h/api/blocking/delete", buildJsonObject { put("i", t); put("userId", b["blockeeId"].str) }) }
                } + post("$h/api/mute/list", body).list.map { m ->
                    val (name, handle) = user(m["mutee"])
                    BlockEntry(BlockKind.Muted, name, handle) { post("$h/api/mute/delete", buildJsonObject { put("i", t); put("userId", m["muteeId"].str) }) }
                } + post("$h/api/i", buildJsonObject { put("i", t) })["mutedInstances"].list.mapNotNull { it.str }.map { d ->
                    BlockEntry(BlockKind.Server, d, "") { blockServer(a, d, false) }
                }
            }
            Network.PeerTube -> get("$h/api/v1/users/me/blocklist/accounts?count=100", t)["data"].list.map { b ->
                val acc = b["blockedAccount"]
                val name = "${acc["name"].str}@${acc["host"].str}"
                BlockEntry(BlockKind.Blocked, acc["displayName"].str ?: name, "@$name") { delete("$h/api/v1/users/me/blocklist/accounts/${enc(name)}", t) }
            } + get("$h/api/v1/users/me/blocklist/servers?count=100", t)["data"].list.mapNotNull { it["blockedServer"]["host"].str }.map { d ->
                BlockEntry(BlockKind.Server, d, "") { delete("$h/api/v1/users/me/blocklist/servers/${enc(d)}", t) }
            }
            Network.Loops -> Loops.blocked(a.copy(token = t)).map { p ->
                BlockEntry(BlockKind.Blocked, p.name, p.handle) { Loops.block(a.copy(token = t), p.id, false) }
            }
            Network.Private, Network.Hubzilla -> emptyList()
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                val list = NostrSign.latest(a.token, 10000)["tags"].list.filter { it[0].str == "p" }.mapNotNull { it[1].str }
                val profiles = runCatching { nostrProfiles(list) }.getOrDefault(emptyMap())
                list.map { pk ->
                    val person = nostrPerson(pk, profiles[pk])
                    BlockEntry(BlockKind.Muted, person.name, person.handle) { mute(a, target(person.handle, pk), false) }
                }
            }
            else -> emptyList()
        }
    }
}

