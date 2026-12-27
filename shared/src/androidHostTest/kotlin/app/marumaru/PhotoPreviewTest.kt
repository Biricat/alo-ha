package app.marumaru

import app.marumaru.model.Epoch
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.networks.mastodon.mastodonPost
import app.marumaru.networks.misskey.misskeyPost
import app.marumaru.ui.screens.decodeBlurHash
import app.marumaru.ui.screens.loadingHash
import app.marumaru.ui.screens.validAspect
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoPreviewTest {
    private val photo = Media("full", "small", 1f, blurHash = "00TI:j")
    private val post = Post("1", Network.Mastodon, "A", "@a", null, Epoch, "", media = listOf(photo))

    @Test fun boundedDecoderHandlesFlatColorAndSeparateHorizontalAndVerticalComponents() {
        val red = decodeBlurHash("00TI:j")!!
        assertEquals(144, red.size)
        assertEquals(setOf(0xffff0000.toInt()), red.toSet())
        // Black DC and a single red cosine of linear amplitude 0.5 (sRGB 188).
        val across = decodeBlurHash("1~0000|c")!!
        val down = decodeBlurHash("9~0000|c")!!
        assertEquals(0xffbc0000.toInt(), across.first())
        assertEquals(0xff000000.toInt(), across[11])
        assertEquals(0xffbc0000.toInt(), across[11 * 12])
        assertEquals(0xffbc0000.toInt(), down[11])
        assertEquals(0xff000000.toInt(), down[11 * 12])
        assertEquals(144, decodeBlurHash("|" + "0".repeat(165))!!.size)
    }

    @Test fun malformedHashesUseThePlainPlaceholder() {
        for (hash in listOf("", "00000", "00000!", "~00000", "00~~~~", "100000~~", "100000", "00000000", "0".repeat(5000))) {
            assertNull(decodeBlurHash(hash))
        }
    }

    @Test fun previewsRequireAnEligiblePhotoAndAnExistingRequest() {
        assertEquals(photo.blurHash, post.loadingHash(photo, false, photo.feedImage(true)))
        assertNull(post.loadingHash(photo, true, photo.thumb))
        assertNull(post.loadingHash(photo, false, photo.copy(thumb = null).feedImage(true)))
        assertNull(post.loadingHash(photo.copy(sensitive = true), false, photo.thumb))
        assertNull(post.loadingHash(photo.copy(video = true), false, photo.thumb))
        for (guarded in listOf(
            post.copy(covered = true), post.copy(picturesPending = true), post.copy(nsfw = true),
            post.copy(unchecked = true), post.copy(nudity = true), post.copy(cw = "warning"),
            post.copy(network = Network.Private),
        )) assertNull(guarded.loadingHash(photo, false, photo.thumb))
    }

    @Test fun oldCachedMediaStillLoadsAndInvalidRatiosDoNotReachTheLayout() {
        val cached = Json.decodeFromString<Media>("""{"url":"full","thumb":"small","aspect":1.0}""")
        assertEquals(photo.copy(blurHash = null), cached)
        for (aspect in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertNull(photo.copy(aspect = aspect).validAspect)
        }
    }

    @Test fun reserveSpaceFromDimensionsAndKeepOnlyBoundedHashes() {
        val status = Json.parseToJsonElement("""
            {"id":"1","media_attachments":[
              {"url":"one","blurhash":"00TI:j","meta":{"original":{"width":300,"height":400}}},
              {"url":"two","blurhash":"${"0".repeat(167)}","meta":{"original":{"aspect":0},"small":{"width":600,"height":400}}}
            ]}
        """)
        val media = mastodonPost(Network.Mastodon, "social.example", status, null).media
        assertEquals(listOf(0.75f, 1.5f), media.map { it.aspect })
        assertEquals(listOf("00TI:j", null), media.map { it.blurHash })
        val note = Json.parseToJsonElement("""{"id":"2","files":[{"url":"a","blurhash":"00TI:j"}]}""")
        assertEquals("00TI:j", misskeyPost(note, "social.example", null).media.single().blurHash)
    }
}
