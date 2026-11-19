package app.marumaru.networks.lemmy

import app.marumaru.model.Account
import app.marumaru.model.LinkCard
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.TextFormat
import app.marumaru.model.cleanHost
import app.marumaru.net.bool
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.post
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.text.markdownImages
import app.marumaru.text.plainMarkdown
import kotlin.time.Instant
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.json.JsonElement

/** JSON -> Post / Person for Lemmy. `via` is the Account.key that fetched it, if any. */

// ---------------- Lemmy ----------------

private val imageExt = Regex("""\.(jpe?g|png|gif|webp|avif)$""", RegexOption.IGNORE_CASE)

fun lemmyPost(pv: JsonElement, host: String, via: String?): Post {
    val p = pv["post"]
    val c = pv["creator"]
    val community = pv["community"]
    val thumb = p["thumbnail_url"].str
    val creatorHost = cleanHost(c["actor_id"].str.orEmpty())
    val title = p["name"].str.orEmpty()
    val link = p["url"].str
    val linkIsImage = link != null && imageExt.containsMatchIn(link.substringBefore('?'))
    // Many link posts repeat the title as the first line of the body; drop the repeat.
    val body = p["body"].str.orEmpty().trim().let { b -> if (title.isNotEmpty() && b.startsWith(title)) b.removePrefix(title).trimStart() else b }
    val nsfw = p["nsfw"].bool
    return Post(
        id = "lemmy:${p["ap_id"].str}",
        network = Network.Lemmy,
        author = c["display_name"].str ?: c["name"].str.orEmpty(),
        handle = "@${c["name"].str}@$creatorHost",
        avatar = c["avatar"].str,
        createdAt = time(p["published"].str),
        title = title,
        // A link post that isn't an image shows its link; an image post shows the image instead.
        text = plainMarkdown(body).ifBlank { if (linkIsImage) "" else link.orEmpty() },
        body = body.ifBlank { if (linkIsImage) "" else link.orEmpty() },
        format = TextFormat.Markdown,
        // A link post's thumbnail is the linked page's picture: it belongs on the link's card, not as a photo too.
        media = (listOfNotNull(if (linkIsImage) Media(link!!, thumb ?: link, null, nsfw) else thumb?.takeIf { link == null }?.let { Media(it, it, null, nsfw) }) +
            markdownImages(body).map { Media(it, it, null, nsfw) }).distinctBy { it.url },
        card = link?.takeIf { !linkIsImage }?.let { LinkCard(it, p["embed_title"].str ?: title, p["embed_description"].str.orEmpty(), thumb) },
        url = p["ap_id"].str,
        replies = pv["counts"]["comments"].int,
        appreciations = pv["counts"]["score"].int,
        upvotes = pv["counts"]["upvotes"].int,
        downvotes = pv["counts"]["downvotes"].int,
        disliked = pv["my_vote"].int == -1,
        community = "c/${community["name"].str}@${cleanHost(community["actor_id"].str.orEmpty())}",
        nsfw = nsfw || community["nsfw"].bool,
        nativeId = p["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = "${c["name"].str}@$creatorHost",
        liked = pv["my_vote"].int == 1,
        bookmarked = pv["saved"].bool,
        locked = p["locked"].bool,
        featured = p["featured_community"].bool,
    )
}

/** A Lemmy comment shown as a reply in a thread. */
fun lemmyComment(cv: JsonElement, host: String, via: String?): Post {
    val c = cv["comment"]
    val u = cv["creator"]
    val creatorHost = cleanHost(u["actor_id"].str.orEmpty())
    return Post(
        id = "lemmy-c:${c["ap_id"].str}",
        network = Network.Lemmy,
        author = u["display_name"].str ?: u["name"].str.orEmpty(),
        handle = "@${u["name"].str}@$creatorHost",
        avatar = u["avatar"].str,
        createdAt = time(c["published"].str),
        text = plainMarkdown(c["content"].str.orEmpty()),
        body = c["content"].str.orEmpty(),
        format = TextFormat.Markdown,
        media = markdownImages(c["content"].str.orEmpty()).map { Media(it, it, null) },
        url = c["ap_id"].str,
        replies = cv["counts"]["child_count"].int,
        appreciations = cv["counts"]["score"].int,
        upvotes = cv["counts"]["upvotes"].int,
        downvotes = cv["counts"]["downvotes"].int,
        disliked = cv["my_vote"].int == -1,
        isReply = true,
        nativeId = c["id"].str.orEmpty(),
        host = host,
        via = via,
        authorId = "${u["name"].str}@$creatorHost",
        liked = cv["my_vote"].int == 1,
        bookmarked = cv["saved"].bool,
        threadId = c["post_id"].str,
    )
}

fun lemmyPerson(pv: JsonElement?, host: String, via: String?): Person {
    val p = pv["person"]
    val h = cleanHost(p["actor_id"].str.orEmpty())
    return Person(
        network = Network.Lemmy,
        id = "${p["name"].str}@$h",
        name = p["display_name"].str ?: p["name"].str.orEmpty(),
        handle = "@${p["name"].str}@$h",
        avatar = p["avatar"].str,
        host = host,
        bio = p["bio"].str.orEmpty(),
        posts = pv["counts"]["post_count"].int,
        via = via,
    )
}
