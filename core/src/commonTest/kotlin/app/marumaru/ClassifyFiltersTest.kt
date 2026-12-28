package app.marumaru

import app.marumaru.config.Has
import app.marumaru.model.Epoch
import app.marumaru.ai.Classify
import app.marumaru.features.Browse
import app.marumaru.model.CommentRules
import app.marumaru.model.FilterSpec
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.commentLabels
import app.marumaru.model.filtered
import app.marumaru.model.pickComments
import app.marumaru.model.withoutSubtrees
import app.marumaru.networks.bluesky.tenorGif
import app.marumaru.text.unwrapMfm
import kotlin.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class ClassifyFiltersTest {
    private fun p(id: String, text: String = "hi", topics: Set<String> = emptySet(), emotion: String? = null, media: Boolean = false) =
        Post(id, Network.Mastodon, id, "@$id@x.org", null, Epoch, text, topics = topics, emotion = emotion,
            media = if (media) listOf(Media("u", null, null)) else emptyList())

    @Test fun hidesPostsByTopicAndEmotion() {
        val f = FilterSpec(hiddenTopics = setOf("crypto"), hiddenEmotions = setOf("anger"))
        val kept = listOf(p("a", topics = setOf("crypto", "tech")), p("b", emotion = "anger"), p("c", topics = setOf("tech"), emotion = "joy")).filtered(f, keepOrder = true)
        assertEquals(listOf("c"), kept.map { it.id })
    }

    @Test fun mutedWordsMatchWhatsInPictures() {
        val spider = p("a").copy(imageLabels = listOf("Spider"))
        assertTrue(listOf(spider).filtered(FilterSpec(muted = listOf("spider"))).isEmpty())
    }

    @Test fun commentRulesSayWhyAReplyIsUnwelcome() {
        val r = CommentRules(on = true, noImages = true, noLinks = true, topics = setOf("news"), emotions = setOf("anger"))
        assertEquals("has a picture or video", r.broken(p("a", media = true)))
        assertEquals("has a link", r.broken(p("b", text = "see https://x.com")))
        assertEquals("angry or hostile", r.broken(p("c", emotion = "anger")))
        assertEquals("about news and politics", r.broken(p("d", topics = setOf("news"))))
        assertNull(r.broken(p("e", text = "lovely", emotion = "joy")))
        assertNull(r.copy(on = false).broken(p("f", media = true)))
    }

    @Test fun hidingACommentTakesItsRepliesWithIt() {
        val replies = listOf(p("a") to 1, p("bad") to 1, p("b1") to 2, p("b2") to 3, p("c") to 1, p("c1") to 2)
        assertEquals(listOf("a", "c", "c1"), replies.withoutSubtrees { it.id == "bad" }.map { it.first.id })
    }

    @Test fun pickedChipsNarrowCommentsAndRulesCanBeShown() {
        val replies = listOf(p("a", emotion = "joy") to 1, p("b", emotion = "anger") to 1, p("b1", topics = setOf("sports")) to 2)
        val ruled = mapOf("b" to "angry")
        val hidden = pickComments(replies, FilterSpec(), ruled, showRuled = false, picked = emptySet())
        assertEquals(listOf("a"), hidden.list.map { it.first.id })
        assertEquals(1, hidden.ruled)
        val sports = pickComments(replies, FilterSpec(), ruled, showRuled = true, picked = setOf("sports"))
        assertEquals(listOf("b1" to 1), sports.list.map { it.first.id to it.second })
        assertEquals(listOf("joy" to 1, "anger" to 1, "sports" to 1), commentLabels(replies))
    }

    @Test fun tenorLinksBecomeGifs() {
        val m = tenorGif("https://media.tenor.com/abc/happy-dance.gif?hh=280&ww=498")!!
        assertEquals(498f / 280f, m.aspect!!, 0.001f)
        assertEquals("happy dance", m.alt)
        assertNull(tenorGif("https://example.com/a.gif"))
    }

    @Test fun nudityThresholds() {
        assertTrue(Classify.isNude(0.1f, 0.6f, 0.1f))
        assertTrue(!Classify.isNude(0.05f, 0.1f, 0.3f))
    }
}

class MfmTest {
    @Test fun nestedEffectsKeepOnlyTheText() {
        assertEquals("** モダニア **", unwrapMfm("$[border.radius=1,width=1.5 $[bg.color=ffffff $[fg.color=c22828 ** モダニア **]]]"))
        assertEquals("see [a link](https://x.y) ok", unwrapMfm("$[x2 see [a link](https://x.y) ok]"))
        assertEquals("[not mfm]", unwrapMfm("[not mfm]"))
    }
}

class TrustTest {
    private fun p(handle: String, n: Network = Network.Mastodon, host: String = "x.org", nudity: Boolean = false, topics: Set<String> = emptySet()) =
        Post(handle, n, "a", handle, null, Epoch, "hi", host = host, nudity = nudity, topics = topics)

    @Test fun trustedPeopleAndServersSkipPersonalFiltersWithinClientLimits() {
        val f = FilterSpec(hiddenTopics = setOf("crypto"), trustedPeople = setOf("Mastodon:sam@good.social"), trustedServers = setOf("art.example", "friends.test"))
        val posts = listOf(
            p("@sam@good.social", nudity = true),                // trusted person
            p("@ana@art.example", topics = setOf("crypto")),     // trusted server
            p("@zed", Network.Private, "friends.test", nudity = true), // trusted private network
            p("@bob@bad.social", nudity = true),                 // hidden: detected nudity
            p("@eve@x.social", topics = setOf("crypto")),        // hidden: topic
        )
        val expected = if (Has.client.sensitiveContent) listOf("@sam@good.social", "@ana@art.example", "@zed") else listOf("@ana@art.example")
        assertEquals(expected, posts.filtered(f, keepOrder = true).map { it.handle })
    }
}

class BrowseDefaultsTest {
    @Test fun defaultServersFollowLanguage() {
        assertEquals("misskey.social", Browse.default(Network.Misskey, "en"))
        assertEquals("misskey.io", Browse.default(Network.Misskey, "ja"))
        assertEquals("norden.social", Browse.default(Network.Mastodon, "de"))
        assertEquals("mastodon.world", Browse.default(Network.Mastodon, "en"))
    }
}
