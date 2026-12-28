package app.marumaru

import app.marumaru.config.Has
import app.marumaru.model.CwMode
import app.marumaru.model.FilterSpec
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.Sort
import app.marumaru.model.filtered
import kotlin.time.Instant
import kotlin.test.assertEquals
import kotlin.test.Test

class FilterTest {
    private fun post(id: String, n: Network, minutesAgo: Long, likes: Int = 0, media: Boolean = false, repost: Boolean = false, reply: Boolean = false, cw: String? = null, text: String = "hello") =
        Post(
            id = id, network = n, author = id, handle = "@$id", avatar = null,
            createdAt = Instant.fromEpochSeconds(Instant.parse("2026-11-08T12:00:00Z").epochSeconds - minutesAgo * 60),
            text = text, cw = cw, appreciations = likes,
            media = if (media) listOf(Media("u", null, null)) else emptyList(),
            repostBy = if (repost) "x" else null, isReply = reply,
        )

    private val posts = listOf(
        post("a", Network.Bluesky, 30, likes = 5),
        post("b", Network.Misskey, 10, likes = 50, media = true),
        post("c", Network.Mastodon, 20, repost = true, cw = "spoilers"),
        post("d", Network.Lemmy, 5, reply = true, text = "Crypto news"),
    )

    private fun ids(f: FilterSpec) = posts.filtered(f).map { it.id }

    @Test fun latestFirstByDefault() = assertEquals(listOf("d", "b", "c", "a"), ids(FilterSpec()))
    @Test fun topSortsByAppreciation() = assertEquals("b", ids(FilterSpec(sort = Sort.Top)).first())
    @Test fun networksFilter() = assertEquals(listOf("b"), ids(FilterSpec(networks = setOf(Network.Misskey))))
    @Test fun mediaOnly() = assertEquals(listOf("b"), ids(FilterSpec(mediaOnly = true)))
    @Test fun dropRepostsAndReplies() = assertEquals(listOf("b", "a"), ids(FilterSpec(reposts = false, replies = false)))
    @Test fun hideCw() = assertEquals(listOf("d", "b", "a"), ids(FilterSpec(cw = CwMode.Hide)))
    @Test fun sensitiveHiddenByDefault() {
        val nsfw = post("x", Network.Lemmy, 1).copy(nsfw = true)
        val blurred = post("y", Network.Misskey, 2).copy(media = listOf(Media("u", null, null, sensitive = true)))
        assertEquals(emptyList<String>(), listOf(nsfw, blurred).filtered(FilterSpec()).map { it.id })
        val expected = if (Has.client.sensitiveContent) listOf("x", "y") else emptyList()
        assertEquals(expected, listOf(nsfw, blurred).filtered(FilterSpec(showSensitive = true)).map { it.id })
    }

    @Test fun mutedWordsIgnoreCase() = assertEquals(listOf("b", "c", "a"), ids(FilterSpec(muted = listOf("crypto"))))
}
