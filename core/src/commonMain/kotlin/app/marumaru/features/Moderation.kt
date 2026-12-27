package app.marumaru.features

import kotlinx.coroutines.IO
import app.marumaru.i18n.uiText
import app.marumaru.net.FormBody
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.cleanHost
import app.marumaru.networks.private.networkName
import app.marumaru.net.Pixelfed
import app.marumaru.net.delete
import app.marumaru.net.enc
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.postForm
import app.marumaru.net.query
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.nostr.NostrSign
import app.marumaru.networks.nostr.nostrPerson
import app.marumaru.networks.nostr.nostrProfiles
import app.marumaru.networks.nostr.nostrSecret
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Someone (and optionally one of their posts) to report, block or mute. */
data class Target(val network: Network, val host: String, val authorId: String, val handle: String, val name: String, val post: Post? = null, val via: String? = post?.via) {
    /** user@host, with the server filled in for local handles like "@alice". */
    val fullHandle get() = handle.removePrefix("@").let { if ('@' in it || network == Network.Bluesky || network == Network.Nostr) it else "$it@$host" }
    val domain get() = fullHandle.substringAfterLast('@').lowercase()
}

fun Post.target() = Target(network, host, authorId, handle, author, this)
fun Person.target() = Target(network, host, id, handle, name, via = via)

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
class BlockEntry(val kind: BlockKind, val label: String, val detail: String, val undo: () -> Unit)

/** Reporting, blocking and muting through each network's own moderation. Blocking; run on Dispatchers.IO. */
object Moderation {

    fun canReport(n: Network, post: Boolean) = reachable(n) && (n != Network.Lemmy || post)

    /** Private networks and Hubzilla have no way for an app to report, block or mute, or to see what is. */
    fun reachable(n: Network) = n != Network.Private && n != Network.Hubzilla
    fun canMute(n: Network) = n in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Bluesky, Network.Misskey, Network.Nostr)
    fun canBlockServer(n: Network) = n in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Misskey, Network.Lemmy, Network.PeerTube)

    // ---------- resolving ids on your own server ----------

    internal fun resolvedId(a: Account, x: Target, hits: List<JsonElement>): String {
        // A federated search can also return similarly named accounts.
        val person = hits.firstOrNull { hit ->
            val acct = hit["acct"].str?.removePrefix("@") ?: return@firstOrNull false
            val full = if ('@' in acct) acct else "$acct@${a.host}"
            full.equals(x.fullHandle, ignoreCase = true)
        }
        return person["id"].str?.takeIf { it.isNotBlank() } ?: error("${a.host} couldn't find ${x.handle}.")
    }

    private fun mastodonId(a: Account, t: String, x: Target): String {
        if (x.host == a.host && x.network == a.network && x.authorId.isNotBlank()) return x.authorId
        val q = query("q" to "@" + x.fullHandle, "resolve" to "true", "type" to "accounts", "limit" to "5")
        return resolvedId(a, x, get("https://${a.host}/api/v2/search?$q", t)["accounts"].list)
    }

    private fun misskeyId(a: Account, t: String, x: Target) = if (x.host == a.host && x.network == a.network && x.authorId.isNotBlank()) x.authorId else x.fullHandle.split('@').let { (user, host) ->
        post("https://${a.host}/api/users/show", buildJsonObject { put("i", t); put("username", user); if (host != a.host) put("host", host) })["id"].str
    } ?: error("${a.host} couldn't find ${x.handle}.")

    private fun lemmyPersonId(a: Account, t: String, x: Target) =
        get("https://${a.host}/api/v3/user?${query("username" to x.fullHandle)}", t)["person_view"]["person"]["id"].int ?: error("${a.host} couldn't find ${x.handle}.")

    /** PeerTube people in this app are channels; blocks and reports apply to the account that owns one. */
    private fun peertubeAccount(a: Account, x: Target): JsonElement {
        val base = "https://${a.host}/api/v1"
        return runCatching { get("$base/video-channels/${enc(x.fullHandle)}")["ownerAccount"] }.getOrNull()
            ?: get("$base/accounts/${enc(x.fullHandle)}")
    }

    // ---------- reports ----------

    fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean, renewed: Renewed) = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        val text = listOf(reason.label, comment.trim()).filter { it.isNotEmpty() }.joinToString(": ")
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> postForm(
                "$h/api/v1/reports",
                *listOfNotNull(
                    "account_id" to mastodonId(a, t, x),
                    x.post?.let { "status_ids[]" to Social.localId(a, it) },
                    "comment" to text,
                    "category" to reason.mastodon,
                    "forward" to forward.toString(), // also tells the other server's moderators
                ).toTypedArray(),
                token = t,
            )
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
            Network.Lemmy -> {
                val p = x.post ?: error("Lemmy takes reports on posts and comments, not people.")
                val comment = p.id.startsWith("lemmy-c:")
                post("$h/api/v3/${if (comment) "comment" else "post"}/report", buildJsonObject {
                    put(if (comment) "comment_id" else "post_id", Social.localId(a, p).toInt())
                    put("reason", text)
                }, t)
            }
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
        }
    }

    // ---------- people ----------

    /** Some endpoints return no body on success. If they return a relationship, check its state. */
    internal fun confirmState(response: JsonElement, field: String, on: Boolean) {
        val state = response[field]?.str ?: return
        check(state == on.toString()) { uiText.moderationUnconfirmed }
    }

    fun block(a: Account, x: Target, on: Boolean, renewed: Renewed) = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> confirmState(
                postForm("$h/api/v1/accounts/${mastodonId(a, t, x)}/${if (on) "block" else "unblock"}", token = t), "blocking", on,
            )
            Network.Bluesky -> if (on) {
                Social.bskyCreate(a, t, "app.bsky.graph.block", buildJsonObject { put("subject", x.authorId) })
            } else {
                get("$h/xrpc/app.bsky.actor.getProfile?${query("actor" to x.authorId)}", t)["viewer"]["blocking"].str?.let { Social.bskyDelete(a, t, it) }
            }
            Network.Misskey -> post("$h/api/blocking/${if (on) "create" else "delete"}", buildJsonObject { put("i", t); put("userId", misskeyId(a, t, x)) })
            Network.Lemmy -> confirmState(
                post("$h/api/v3/user/block", buildJsonObject { put("person_id", lemmyPersonId(a, t, x)); put("block", on) }, t), "blocked", on,
            )
            Network.PeerTube -> {
                val acct = peertubeAccount(a, x).let { "${it["name"].str}@${it["host"].str}" }
                if (on) post("$h/api/v1/users/me/blocklist/accounts", buildJsonObject { put("accountName", acct) }, t)
                else delete("$h/api/v1/users/me/blocklist/accounts/${enc(acct)}", t)
            }
            Network.Loops -> if (x.host == a.host) Loops.block(a.copy(token = t), x.authorId, on) else error("Block people from other servers on ${a.host}.")
            // Nostr has no blocks; a mute list entry is the closest thing.
            Network.Private, Network.Hubzilla -> error("Block people on ${a.host}.")
            Network.Nostr -> mute(a, x, on, renewed)
        }
    }

    fun mute(a: Account, x: Target, on: Boolean, renewed: Renewed): Any? = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> confirmState(
                postForm("$h/api/v1/accounts/${mastodonId(a, t, x)}/${if (on) "mute" else "unmute"}", token = t), "muting", on,
            )
            Network.Bluesky -> post("$h/xrpc/app.bsky.graph.${if (on) "muteActor" else "unmuteActor"}", buildJsonObject { put("actor", x.authorId) }, t)
            Network.Misskey -> post("$h/api/mute/${if (on) "create" else "delete"}", buildJsonObject { put("i", t); put("userId", misskeyId(a, t, x)) })
            Network.Nostr -> kotlinx.coroutines.runBlocking {
                NostrSign.updateList(a.nostrSecret(), 10000) { tags -> tags.filterNot { it.getOrNull(0) == "p" && it.getOrNull(1) == x.authorId } + if (on) listOf(listOf("p", x.authorId)) else emptyList() }
            }
            else -> error("This account does not support muting.")
        }
    }

    // ---------- muted words ----------

    /** Whether [a]'s network keeps muted words that Alo-ha can set. */
    fun canMuteWords(n: Network) = n in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Bluesky, Network.Misskey, Network.Nostr)

    /** Mutes (or unmutes) [word] on [a]'s server, so that network's own apps and timelines hide it too. */
    fun muteWord(a: Account, word: String, on: Boolean, renewed: Renewed): Any? = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                // A filter of its own per word, hiding it everywhere; v1 filters on servers without v2 (Pixelfed, Friendica).
                val contexts = listOf("home", "notifications", "public", "thread", "account")
                val v2 = runCatching { get("$h/api/v2/filters", t).list }
                if (v2.isSuccess) {
                    val mine = v2.getOrThrow().filter { f -> f["keywords"].list.any { it["keyword"].str.equals(word, ignoreCase = true) } }
                    if (on) { if (mine.isEmpty()) postForm("$h/api/v2/filters", "title" to word, *contexts.map { "context[]" to it }.toTypedArray(), "filter_action" to "hide",
                        "keywords_attributes[][keyword]" to word, "keywords_attributes[][whole_word]" to "false", token = t) }
                    else {
                        // Deleting an entire multi-keyword filter would also unmute unrelated rules.
                        check(mine.all { it["keywords"].list.size == 1 && it["statuses"].list.isEmpty() }) { uiText.editFilterOnServer }
                        mine.forEach { f -> delete("$h/api/v2/filters/${f["id"].str}", t) }
                    }
                } else {
                    val mine = get("$h/api/v1/filters", t).list.filter { it["phrase"].str.equals(word, ignoreCase = true) }
                    if (on) { if (mine.isEmpty()) postForm("$h/api/v1/filters", "phrase" to word, *contexts.map { "context[]" to it }.toTypedArray(), "irreversible" to "true", "whole_word" to "false", token = t) }
                    else mine.forEach { f -> delete("$h/api/v1/filters/${f["id"].str}", t) }
                }
            }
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

    fun blockServer(a: Account, domain: String, on: Boolean, renewed: Renewed): Any? = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> if (on) postForm("$h/api/v1/domain_blocks", "domain" to domain, token = t)
                else send("$h/api/v1/domain_blocks", "DELETE", FormBody.Builder().add("domain", domain).build(), t)
            Network.Misskey -> {
                val current = post("$h/api/i", buildJsonObject { put("i", t) })["mutedInstances"].list.mapNotNull { it.str }
                val next = if (on) (current + domain).distinct() else current - domain
                post("$h/api/i/update", buildJsonObject { put("i", t); putJsonArray("mutedInstances") { next.forEach { add(JsonPrimitive(it)) } } })
            }
            Network.Lemmy -> {
                val linked = get("$h/api/v3/federated_instances", t)["federated_instances"]["linked"].list
                val id = linked.firstOrNull { it["domain"].str == domain }?.get("id").int ?: error("${a.host} doesn't know $domain yet.")
                post("$h/api/v3/site/block", buildJsonObject { put("instance_id", id); put("block", on) }, t)
            }
            Network.PeerTube -> if (on) post("$h/api/v1/users/me/blocklist/servers", buildJsonObject { put("host", domain) }, t)
                else delete("$h/api/v1/users/me/blocklist/servers/${enc(domain)}", t)
            else -> error("${networkName(a.network, a.host)} can't block whole servers.")
        }
    }

    /** Lemmy only. [name] is community@host. */
    fun blockCommunity(a: Account, name: String, on: Boolean, renewed: Renewed) = Sources.authed(a, renewed) { t ->
        val id = get("https://${a.host}/api/v3/community?${query("name" to name.removePrefix("c/"))}", t)["community_view"]["community"]["id"].int
            ?: error("${a.host} couldn't find $name.")
        post("https://${a.host}/api/v3/community/block", buildJsonObject { put("community_id", id); put("block", on) }, t)
    }

    // ---------- what's blocked ----------

    fun blocks(a: Account, renewed: Renewed): List<BlockEntry> = Sources.authed(a, renewed) { t ->
        val h = "https://${a.host}"
        fun target(handle: String, id: String = "") = Target(a.network, a.host, id, handle, handle)
        when (a.network) {
            Network.Mastodon, Network.Pixelfed, Network.Friendica -> {
                val people = { path: String, kind: BlockKind, undo: String ->
                    get("$h/api/v1/$path?limit=80", t).list.map { p ->
                        BlockEntry(kind, p["display_name"].str?.ifBlank { null } ?: p["username"].str.orEmpty(), "@" + p["acct"].str) {
                            postForm("$h/api/v1/accounts/${p["id"].str}/$undo", token = t)
                        }
                    }
                }
                people("blocks", BlockKind.Blocked, "unblock") + people("mutes", BlockKind.Muted, "unmute") +
                    get("$h/api/v1/domain_blocks?limit=200", t).list.mapNotNull { it.str }.map { d -> BlockEntry(BlockKind.Server, d, "") { blockServer(a, d, false, renewed) } }
            }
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
                    BlockEntry(BlockKind.Server, d, "") { blockServer(a, d, false, renewed) }
                }
            }
            Network.Lemmy -> {
                val me = get("$h/api/v3/site", t)["my_user"]
                me["person_blocks"].list.map { b ->
                    val p = b["target"] ?: b["person"]
                    BlockEntry(BlockKind.Blocked, p["display_name"].str ?: p["name"].str.orEmpty(), "@${p["name"].str}@${cleanHost(p["actor_id"].str.orEmpty())}") {
                        post("$h/api/v3/user/block", buildJsonObject { put("person_id", p["id"].int); put("block", false) }, t)
                    }
                } + me["community_blocks"].list.map { b ->
                    val c = b["community"]
                    BlockEntry(BlockKind.Community, c["title"].str ?: c["name"].str.orEmpty(), "c/${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}") {
                        post("$h/api/v3/community/block", buildJsonObject { put("community_id", c["id"].int); put("block", false) }, t)
                    }
                } + me["instance_blocks"].list.map { b ->
                    val i = b["instance"]
                    BlockEntry(BlockKind.Server, i["domain"].str.orEmpty(), "") {
                        post("$h/api/v3/site/block", buildJsonObject { put("instance_id", i["id"].int); put("block", false) }, t)
                    }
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
                    BlockEntry(BlockKind.Muted, person.name, person.handle) { mute(a, target(person.handle, pk), false, renewed) }
                }
            }
        }
    }
}

