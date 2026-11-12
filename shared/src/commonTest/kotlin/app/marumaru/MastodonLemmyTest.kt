package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MastodonLemmyTest {
    private val trends = json.parseToJsonElement(Fixtures.MASTODON_TRENDS).list

    @Test fun mastodonPostsMap() {
        val posts = trends.map { mastodonPost(Network.Mastodon, "mastodon.social", it, null) }
        assertEquals(2, posts.map { it.id }.distinct().size)
        posts.forEach {
            assertEquals(Network.Mastodon, it.network)
            assertTrue(it.author.isNotBlank() && it.handle.startsWith("@"))
            assertTrue(it.text.isNotBlank() || it.media.isNotEmpty())
            assertTrue(it.url != null)
        }
        assertEquals(MASTODON_ROOT_ID, posts[0].nativeId)
    }

    @Test fun mastodonRepliesNestUnderWhatTheyAnswer() {
        val root = mastodonPost(Network.Mastodon, "mastodon.social", trends[0], null)
        val t = mastodonApi(Network.Mastodon).shapeThread(root, json.parseToJsonElement(Fixtures.MASTODON_CONTEXT))
        val ctx = json.parseToJsonElement(Fixtures.MASTODON_CONTEXT)["descendants"].list
        assertEquals(ctx.size, t.replies.size)
        t.replies.zip(ctx).forEach { (r, raw) -> assertEquals(if (raw["in_reply_to_id"].str == MASTODON_ROOT_ID) 1 else 2, r.second) }
    }

    @Test fun lemmyPostsMap() {
        val posts = json.parseToJsonElement(Fixtures.LEMMY_POSTS)["posts"].list.map { lemmyPost(it, "lemmy.world", null) }
        assertEquals(2, posts.size)
        posts.forEach { assertEquals(Network.Lemmy, it.network); assertTrue(it.title != null || it.text.isNotBlank()) }
    }

    @Test fun lemmyCommentDepthComesFromItsPath() {
        val list = json.parseToJsonElement(Fixtures.LEMMY_COMMENTS)["comments"].list
        val post = Post("lemmy:$LEMMY_POST_ID", Network.Lemmy, "", "", null, Epoch, "", nativeId = LEMMY_POST_ID, host = "lemmy.world")
        val (replies, next) = LemmyClient.shapeReplies(post, list, 1)
        assertEquals(list.map { it["comment"]["path"].str!!.count { c -> c == '.' } }, replies.map { it.second })
        assertEquals("2", next)
        assertEquals(null, LemmyClient.shapeReplies(post, emptyList(), 3).second)
    }
}

class BlueskyTest {
    @Test fun feedItemsMap() {
        val posts = json.parseToJsonElement(Fixtures.BLUESKY_FEED)["feed"].list.map { blueskyPost(it, null) }
        assertEquals(2, posts.size)
        posts.forEach {
            assertEquals(Network.Bluesky, it.network)
            assertTrue(it.nativeId.startsWith("at://"))
            assertTrue(it.cid != null && it.handle.startsWith("@"))
        }
    }

    @Test fun mentionsAreResolvedBeforeFacets() {
        val text = "hi @alice.bsky.social and @bob.example."
        assertEquals(listOf("alice.bsky.social", "bob.example"), bskyMentions(text))
        assertEquals(1, bskyFacets(text) { if (it == "alice.bsky.social") "did:plc:alice" else null }.size)
    }
}
