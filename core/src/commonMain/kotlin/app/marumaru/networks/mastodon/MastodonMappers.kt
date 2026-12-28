package app.marumaru.networks.mastodon

import app.marumaru.model.Account
import app.marumaru.model.LinkCard
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Poll
import app.marumaru.model.PollOption
import app.marumaru.model.Post
import app.marumaru.model.TextFormat
import app.marumaru.net.Pixelfed
import app.marumaru.net.bool
import app.marumaru.net.float
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.ratio
import app.marumaru.net.str
import app.marumaru.net.time
import kotlin.time.Instant
import kotlinx.serialization.json.JsonElement

/** JSON -> Post / Person for the Mastodon API (Mastodon, Pixelfed, Friendica and others). `via` is the Account.key that fetched it, if any. */

// ---------------- Mastodon API (Mastodon, Pixelfed, GoToSocial, Akkoma, ...) ----------------

fun mastodonPost(n: Network, host: String, outer: JsonElement, via: String?): Post {
    val boost = outer["reblog"]
    val s = boost ?: outer
    val a = s["account"]
    return Post(
        id = "${n.name}:${s["uri"].str ?: "$host/${s["id"].str}"}",
        network = n,
        author = a["display_name"].str?.ifBlank { null } ?: a["username"].str.orEmpty(),
        handle = "@" + a["acct"].str.orEmpty(),
        avatar = a["avatar"].str,
        createdAt = time(s["created_at"].str),
        text = html(s["content"].str),
        body = s["content"].str.orEmpty(),
        format = TextFormat.Html,
        emojis = (s["emojis"].list + a["emojis"].list).mapNotNull { e -> e["shortcode"].str?.let { it to (e["url"].str ?: return@mapNotNull null) } }.toMap(),
        cw = s["spoiler_text"].str?.ifBlank { null },
        // The author marked it sensitive: the whole post, not just its pictures (a warning alone is left to the CW setting).
        nsfw = s["sensitive"].bool && s["spoiler_text"].str.isNullOrBlank(),
        media = s["media_attachments"].list.map { m ->
            Media(
                url = m["url"].str ?: m["remote_url"].str.orEmpty(),
                thumb = m["preview_url"].str,
                aspect = m["meta"]["original"]["aspect"].float?.takeIf { it.isFinite() && it > 0 }
                    ?: ratio(m["meta"]["original"])?.takeIf { it.isFinite() && it > 0 }
                    ?: ratio(m["meta"]["small"])?.takeIf { it.isFinite() && it > 0 },
                sensitive = s["sensitive"].bool,
                video = m["type"].str in setOf("video", "gifv"),
                durationSec = m["meta"]["original"]["duration"].float?.toInt(),
                alt = m["description"].str,
                blurHash = m["blurhash"].str?.takeIf { it.length in 6..166 },
            )
        },
        publicUri = publicStatusUri(outer),
        url = s["url"].str ?: s["uri"].str,
        replies = (s["replies_count"] ?: s["reply_count"]).int,
        forwards = s["reblogs_count"].int,
        appreciations = s["favourites_count"].int,
        repostBy = if (boost != null) outer["account"].let { it["display_name"].str?.ifBlank { null } ?: it["username"].str } else null,
        repostByHandle = if (boost != null) outer["account"]["acct"].str?.let { "@$it" } else null,
        visibility = s["visibility"].str,
        isReply = s["in_reply_to_id"] != null,
        replyingTo = s["in_reply_to_account_id"].str?.let { id ->
            s["mentions"].list.firstOrNull { it["id"].str == id }?.get("acct").str?.let { "@$it" }
                ?: if (id == a["id"].str) "@" + a["acct"].str.orEmpty() else null
        },
        nativeId = s["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = a["id"].str.orEmpty(),
        liked = s["favourited"].bool,
        reposted = s["reblogged"].bool,
        bookmarked = s["bookmarked"].bool,
        lang = s["language"].str,
        card = s["card"]?.takeIf { s["media_attachments"].list.isEmpty() && it["url"] != null }?.let { c ->
            LinkCard(c["url"].str.orEmpty(), c["title"].str.orEmpty(), c["description"].str.orEmpty(), c["image"].str)
        },
        // Mastodon 4.5 nests the quoted status under quote.quoted_status; Akkoma/Fedibird put it under quote directly.
        quoted = (s["quote"]["quoted_status"] ?: s["quote"]?.takeIf { it["content"] != null })
            ?.let { mastodonPost(n, host, it, via).copy(quoted = null) },
        poll = s["poll"]?.let { pl ->
            Poll(
                id = pl["id"].str.orEmpty(),
                options = pl["options"].list.map { PollOption(it["title"].str.orEmpty(), it["votes_count"].int) },
                multiple = pl["multiple"].bool,
                expiresAt = pl["expires_at"].str?.let(::time),
                voted = pl["own_votes"].list.mapNotNull { it.int }.toSet(),
                voters = pl["voters_count"].int ?: pl["votes_count"].int,
            )
        },
    )
}

fun mastodonPerson(n: Network, host: String, a: JsonElement, via: String?) = Person(
    network = n,
    id = a["id"].str.orEmpty(),
    name = a["display_name"].str?.ifBlank { null } ?: a["username"].str.orEmpty(),
    handle = "@" + a["acct"].str.orEmpty(),
    avatar = a["avatar"].str,
    host = host,
    bio = html(a["note"].str),
    bioBody = a["note"].str.orEmpty(),
    bioFormat = TextFormat.Html,
    emojis = a["emojis"].list.mapNotNull { e -> e["shortcode"].str?.let { it to (e["url"].str ?: return@mapNotNull null) } }.toMap(),
    followers = a["followers_count"].int,
    following = a["following_count"].int,
    posts = a["statuses_count"].int,
    via = via,
)


internal fun publicStatusUri(status: JsonElement): String? = status["uri"].str?.takeIf {
    status["visibility"].str == "public" && !status["local_only"].bool &&
        status["quote"] == null && status["quote_id"] == null && status["reblog"] == null
}
