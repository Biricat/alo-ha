package app.marumaru

import app.marumaru.config.Brand
import app.marumaru.model.Epoch
import app.marumaru.ai.ForYou
import app.marumaru.features.Lang
import app.marumaru.features.Links
import app.marumaru.features.Social
import app.marumaru.features.Target
import app.marumaru.features.bskyFacets
import app.marumaru.model.Account
import app.marumaru.model.FilterSpec
import app.marumaru.model.LinkSpan
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.ReplySort
import app.marumaru.model.Sort
import app.marumaru.model.TextFormat
import app.marumaru.model.filtered
import app.marumaru.model.fromThreads
import app.marumaru.model.personKey
import app.marumaru.model.sortReplies
import app.marumaru.model.threadsDomains
import app.marumaru.net.Pixelfed
import app.marumaru.net.get
import app.marumaru.net.int
import app.marumaru.net.json
import app.marumaru.net.post
import app.marumaru.net.str
import app.marumaru.net.time
import app.marumaru.text.RichStyles
import app.marumaru.ui.screens.commentRows
import app.marumaru.ui.screens.threadLines
import app.marumaru.ui.screens.wikiBlocks
import app.marumaru.ui.text.appLink
import app.marumaru.ui.text.richBody
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class BlueskyFacetTest {
    @Test fun linksMentionsAndTagsUseUtf8Bytes() {
        // "é" is 2 bytes and the emoji 4, so byte offsets differ from string indices.
        val text = "é😀 see https://example.com/a. @alice.bsky.social #kotlin"
        val facets = bskyFacets(text) { if (it == "alice.bsky.social") "did:plc:alice" else null }
        val ranges = facets.map { f -> f["index"]["byteStart"].int!! to f["index"]["byteEnd"].int!! }
        val bytes = text.toByteArray()
        val slices = ranges.map { (a, b) -> String(bytes.copyOfRange(a, b)) }
        assertEquals(listOf("https://example.com/a", "@alice.bsky.social", "#kotlin"), slices)
        assertEquals("did:plc:alice", facets[1]["features"][0]["did"].str)
    }

    @Test fun unresolvedMentionsStayPlain() = assertEquals(0, bskyFacets("hi @nobody.example") { null }.size)
}

class ModerationFilterTest {
    private fun post(handle: String, lang: String? = null, community: String? = null) =
        Post(handle, Network.Mastodon, "a", handle, null, Epoch, "text", lang = lang, community = community)

    @Test fun hidesBlockedServersAndTheirSubdomains() {
        val f = FilterSpec(blockedDomains = setOf("bad.social"))
        val kept = listOf(post("@a@bad.social"), post("@b@x.bad.social"), post("@c@good.social"), post("@d@notbad.social")).filtered(f)
        assertEquals(listOf("@c@good.social", "@d@notbad.social"), kept.map { it.handle }.sorted())
    }

    @Test fun hidesLemmyCommunitiesOnBlockedServers() =
        assertEquals(0, listOf(post("@a@ok.org", community = "c/memes@bad.social")).filtered(FilterSpec(blockedDomains = setOf("bad.social"))).size)

    @Test fun hidesPeopleAndLanguages() {
        val f = FilterSpec(hiddenPeople = setOf(personKey(Network.Mastodon, "@Troll@x.org")), hiddenLanguages = setOf("de"))
        val kept = listOf(post("@troll@x.org"), post("@a@y.org", "de-AT"), post("@b@y.org", "en"), post("@c@y.org")).filtered(f)
        assertEquals(listOf("@b@y.org", "@c@y.org"), kept.map { it.handle }.sorted())
    }

    @Test fun keepOrderLeavesRankingAlone() {
        val ranked = listOf(post("@1@a.b"), post("@2@a.b"), post("@3@a.b")).reversed()
        assertEquals(ranked, ranked.filtered(FilterSpec(sort = Sort.Top), keepOrder = true))
    }
}

class ForYouMathTest {
    @Test fun similarityIsMeanOfTopThree() {
        val v = floatArrayOf(1f, 0f)
        val set = listOf(listOf(1f, 0f), listOf(0.5f, 0f), listOf(0f, 1f), listOf(0.9f, 0f))
        val now = 1_000_000_000_000L
        assertEquals((1.0 + 0.9 + 0.5) / 3, ForYou.similarity(v, set, null, emptyList(), now), 1e-6)
        assertEquals(0.0, ForYou.similarity(v, emptyList(), null, emptyList(), now), 0.0)
    }

    @Test fun olderAndWeakerEngagementCountsLess() {
        val v = floatArrayOf(1f, 0f)
        val now = 1_000_000_000_000L
        val twoWeeks = 14L * 24 * 3600_000
        // A match from two weeks ago counts half.
        assertEquals(0.5, ForYou.similarity(v, listOf(listOf(1f, 0f)), null, listOf(now - twoWeeks), now), 1e-6)
        // A weak action (an open, 0.5) counts less than a like.
        assertEquals(0.5, ForYou.similarity(v, listOf(listOf(1f, 0f)), listOf(0.5), listOf(now), now), 1e-6)
    }

    @Test fun startingGuessesFavourRepliesLessThanOpens() {
        // Before learning, an open is far likelier than a reply, and engagement models lean toward familiar content.
        assert(ForYou.prior(ForYou.Action.Open)[ForYou.F_BIAS] > ForYou.prior(ForYou.Action.Reply)[ForYou.F_BIAS])
        assert(ForYou.prior(ForYou.Action.Like)[ForYou.F_LIKE_SIM] > 0 && ForYou.prior(ForYou.Action.NotInterested)[ForYou.F_LIKE_SIM] < 0)
    }
}

class LinkedBadgeTest {
    @Test fun linkedImageKeepsItsLinkAndAltText() {
        val s = RichStyles(androidx.compose.ui.text.TextLinkStyles(), androidx.compose.ui.text.SpanStyle(), androidx.compose.ui.text.SpanStyle(), androidx.compose.ui.text.SpanStyle())
        val p = Post("x", Network.Lemmy, "", "", null, Epoch, "", body = "[![Matrix](https://img.shields.io/m.svg?a=b)](https://matrix.to/#/#x:matrix.org)", format = TextFormat.Markdown)
        val out = richBody(p, s)
        assertEquals("Matrix", out.text)
        assertEquals("https://matrix.to/#/#x:matrix.org", (out.getLinkAnnotations(0, out.length).single().item as androidx.compose.ui.text.LinkAnnotation.Url).url)
    }
}

class ScriptLanguageTest {
    @Test fun recognisesScripts() {
        assertEquals("ja", Lang.byScript("菓子パンを食べたいらくがき（未練）"))
        assertEquals("ko", Lang.byScript("안녕하세요 반갑습니다"))
        assertEquals("zh", Lang.byScript("今天天气很好"))
        assertEquals(null, Lang.byScript("plain English text"))
    }
}

class TranslateSegmentsTest {
    @Test fun protectsEmojiTagsMentionsLinksAndCustomEmoji() {
        val text = "可愛い😺👍🏽 #猫 @mia@misskey.io :blobcat: https://ex.com/a ですね"
        val segs = Lang.segments(text)
        assertEquals(text, segs.joinToString("") { it.first })
        val kept = segs.filterNot { it.second }.map { it.first }
        assertEquals(listOf("😺👍🏽", "#猫", "@mia@misskey.io", ":blobcat:", "https://ex.com/a"), kept)
        assertEquals(listOf("可愛い", " ", " ", " ", " ", " ですね"), segs.filter { it.second }.map { it.first })
    }
}

class ReplySortTest {
    private fun r(id: String, likes: Int, minute: Long) =
        Post(id, Network.Bluesky, "", "", null, kotlin.time.Instant.fromEpochSeconds(minute * 60), "", appreciations = likes)

    @Test fun sortsSiblingsAndKeepsSubThreadsUnderTheirParent() {
        val a = r("a", 1, 1); val a1 = r("a1", 9, 5); val a2 = r("a2", 3, 2)
        val b = r("b", 7, 3); val b1 = r("b1", 0, 4)
        val tree = listOf(a to 1, a1 to 2, a2 to 2, b to 1, b1 to 2)
        assertEquals(listOf("b", "b1", "a", "a1", "a2"), sortReplies(tree, ReplySort.Liked).map { it.first.id })
        assertEquals(listOf("a", "a2", "a1", "b", "b1"), sortReplies(tree, ReplySort.Oldest).map { it.first.id })
        assertEquals(listOf(2), sortReplies(tree, ReplySort.Newest).filter { it.first.id == "b1" }.map { it.second })
        assertEquals(tree, sortReplies(tree, ReplySort.Top))
    }
}

class LinksTest {
    @Test fun parsesInAppTargets() {
        assertEquals(Links.Target.Tag("kotlin"), Links.parse("${Brand.SCHEME}://tag/kotlin"))
        assertEquals(Links.Target.Tag("cats"), Links.parse("https://bsky.app/hashtag/cats"))
        assertEquals(Links.Target.Tag("art"), Links.parse("https://mastodon.social/tags/art"))
        assertEquals(Links.Target.User(Network.Bluesky, "bsky.app", "guygy.bsky.social"), Links.parse("https://bsky.app/profile/guygy.bsky.social"))
        assertEquals(Links.Target.User(null, "mastodon.social", "Gargron@mastodon.social"), Links.parse("https://mastodon.social/@Gargron"))
        assertEquals(Links.Target.PostAt("https://bsky.app/profile/a.bsky.social/post/3abc"), Links.parse("https://bsky.app/profile/a.bsky.social/post/3abc"))
        assertEquals(Links.Target.PostAt("https://mastodon.social/@Gargron/123456"), Links.parse("https://mastodon.social/@Gargron/123456"))
        assertEquals(null, Links.parse("https://example.com/blog"))
    }

    @Test fun mentionsAndTagsPointIntoTheApp() {
        val p = Post("x", Network.Mastodon, "", "", null, Epoch, "", host = "mastodon.social")
        assertEquals("${Brand.SCHEME}://tag/kotlin", appLink("#kotlin", "https://mastodon.social/tags/kotlin", p))
        assertEquals("${Brand.SCHEME}://user/Mastodon/mastodon.social/alice%40fosstodon.org", appLink("@alice", "https://fosstodon.org/@alice", p))
        assertEquals("https://example.com", appLink("example.com", "https://example.com", p))
        assertEquals(
            Links.Target.User(Network.Mastodon, "mastodon.social", "alice@fosstodon.org"),
            Links.parse(appLink("@alice", "https://fosstodon.org/@alice", p)),
        )
    }
}

class WikiLinkTest {
    @Test fun wikipediaLinksOpenInApp() {
        assertEquals(Links.Target.Wiki("en.wikipedia.org", "Mastodon_(social_network)"), Links.parse("https://en.wikipedia.org/wiki/Mastodon_(social_network)"))
        assertEquals(Links.Target.Wiki("ja.wikipedia.org", "東京"), Links.parse("https://ja.m.wikipedia.org/wiki/%E6%9D%B1%E4%BA%AC#history"))
    }
}

class TagLinkTest {
    private val s = RichStyles(androidx.compose.ui.text.TextLinkStyles(), androidx.compose.ui.text.SpanStyle(), androidx.compose.ui.text.SpanStyle(), androidx.compose.ui.text.SpanStyle())
    private fun urls(p: Post) = richBody(p, s).let { a -> a.getLinkAnnotations(0, a.length).map { a.text.substring(it.start, it.end) to (it.item as androidx.compose.ui.text.LinkAnnotation.Url).url } }

    @Test fun markdownTagsAndMentionsOpenInApp() {
        val p = Post("x", Network.Misskey, "", "", null, Epoch, "", host = "misskey.io", body = "hi #猫 and @mia@misskey.io", format = TextFormat.Markdown)
        assertEquals(listOf("#猫" to "${Brand.SCHEME}://tag/%E7%8C%AB", "@mia@misskey.io" to "${Brand.SCHEME}://user/Misskey/misskey.io/mia%40misskey.io"), urls(p))
    }

    @Test fun blueskyFacetTagsOpenInApp() {
        val text = "Sunday #SilentSunday"
        val p = Post("x", Network.Bluesky, "", "", null, Epoch, text, host = "bsky.app", links = listOf(LinkSpan(7, 20, "https://bsky.app/hashtag/SilentSunday")))
        assertEquals(listOf("#SilentSunday" to "${Brand.SCHEME}://tag/SilentSunday"), urls(p))
    }
}

class CrossNetworkTest {
    private fun acct(n: Network, host: String) = Account(n, host, "@me@$host", "t")
    private fun post(n: Network) = Post("p", n, "a", "@a@x.org", null, Epoch, "", host = "x.org")

    @Test fun fediverseAccountsActOnEachOthersPosts() {
        val masto = acct(Network.Mastodon, "mastodon.social")
        val lemmy = acct(Network.Lemmy, "lemmy.world")
        val bsky = acct(Network.Bluesky, "bsky.social")
        val accounts = listOf(bsky, lemmy, masto)
        assertEquals(listOf(lemmy, masto), Social.actors(post(Network.Lemmy), accounts))
        assertEquals(masto, Social.accountFor(post(Network.Pixelfed), accounts))
        assertEquals(null, Social.accountFor(post(Network.Nostr), accounts))
        assertEquals(listOf(bsky), Social.actors(post(Network.Bluesky), accounts))
    }

    @Test fun threadsPostsAreRecognised() {
        assertEquals(true, Post("p", Network.Mastodon, "", "@zuck@threads.net", null, Epoch, "").fromThreads)
        assertEquals(1, listOf(Post("p", Network.Mastodon, "", "@zuck@threads.net", null, Epoch, "")).filtered(FilterSpec()).size)
        assertEquals(0, listOf(Post("p", Network.Mastodon, "", "@zuck@threads.net", null, Epoch, "")).filtered(FilterSpec(blockedDomains = threadsDomains)).size)
    }
}

class CrossQuoteTest {
    private fun post(n: Network, url: String? = "https://x/p/1") = Post("p", n, "", "", null, Epoch, "", host = "misskey.io", url = url)
    private val masto = Account(Network.Mastodon, "mastodon.social", "@me", "t")
    private val priv = Account(Network.Private, "friends.example", "@me", "t")

    @Test fun mastodonQuotesMisskeyNativelyAndBlueskyAsLink() {
        assert(Social.quotesNatively(masto, post(Network.Misskey)))
        assert(!Social.quotesNatively(masto, post(Network.Bluesky)) && Social.canQuote(masto, post(Network.Bluesky)))
    }

    @Test fun privatePostsAndLinklessPostsStay() {
        assert(!Social.canQuote(masto, post(Network.Private)))
        assert(!Social.canQuote(masto, post(Network.Bluesky, url = null)))
        assert(Social.canQuote(priv, post(Network.Bluesky)))
    }
}

class CommentThreadTest {
    private fun p(id: String) = Post(id, Network.Mastodon, "", id, null, Epoch, "")

    @Test fun deepRepliesFoldUntilOpened() {
        val c = listOf(p("a") to 0, p("b") to 1, p("c") to 2, p("d") to 3, p("e") to 0)
        assertEquals(listOf("down:a", "down:b", "more:b", "down:e"), commentRows(c, emptySet()).map { it.key })
        assertEquals(2, commentRows(c, emptySet())[2].hidden.size)
        assertEquals(listOf("down:a", "down:b", "down:c", "down:d", "down:e"), commentRows(c, setOf("more:b")).map { it.key })
    }

    @Test fun linesRunOnlyWhileMoreRepliesFollow() {
        // a, its two replies b and c, then a new top-level comment d.
        val l = threadLines(listOf(0, 1, 1, 0))
        assertEquals(true, l[0].down)
        assertEquals(setOf(0), l[1].through) // a still has c below
        assertEquals(emptySet<Int>(), l[2].through) // c is a's last reply
        assertEquals(false, l[3].down)
    }
}

class WikiBlocksTest {
    @Test fun headingsParagraphsAndListsKeepEmptySectionsOut() {
        val h = "<p class=\"mw-empty-elt\">\n</p><p><b>Mastodon</b> is.</p><h2 data-x=\"\">History</h2><p>Begun.</p><h3>Early</h3><ul><li>One</li></ul><h2>See also</h2><h2>References</h2>"
        assertEquals(listOf("p", "h2", "p", "h3", "li"), wikiBlocks(h).map { it.kind })
    }
}

class SavedFeedTest {
    @Test fun postsSurviveSaving() {
        val p = Post("x", Network.Mastodon, "A", "@a", null, kotlin.time.Instant.fromEpochMilliseconds(5), "hi", media = listOf(Media("u", null, 1f)), replyRoot = "r" to "c")
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        assertEquals(p, json.decodeFromString<List<Post>>(json.encodeToString(listOf(p))).single())
    }
}
