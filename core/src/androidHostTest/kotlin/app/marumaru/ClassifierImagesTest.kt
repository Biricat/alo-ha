package app.marumaru

import app.marumaru.ai.Classify
import app.marumaru.model.Account
import app.marumaru.model.AccountImage
import app.marumaru.model.Epoch
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.imageModel
import app.marumaru.networks.private.PrivateNet
import org.junit.Assert.*
import org.junit.Test

class ClassifierImagesTest {
    @Test fun checksAndDisplayBindToTheSameReaderIncludingExternalThumbnails() {
        val a = Account(Network.Private, "photos.invalid", "@a", "fixture-a")
        val b = a.copy(handle = "@b", token = "fixture-b")
        val other = a.copy(host = "other.invalid", token = "fixture-other")
        val thumb = "https://${a.host}/thumbnail"
        val external = "https://${other.host}/thumbnail?signature=fixture"
        val media = listOf(Media("original", thumb, null), Media(external, null, null))
        val post = Post("shared", Network.Private, "A", "@a", null, Epoch, "", host = a.host, via = a.key, media = media)
        try {
            PrivateNet.useAccounts(listOf(a, b, other))
            val models = Classify.looked(post)
            assertEquals(listOf(post.imageModel(thumb), post.imageModel(external)), models)
            val (local, remote) = models.map { it as AccountImage }
            assertEquals(a.token, PrivateNet.imageToken(a.host, true, local.session))
            assertEquals(local.session, remote.session)
            assertNull(PrivateNet.imageToken(other.host, true, remote.session))
            assertFalse(remote.toString().contains("signature"))
            val second = Classify.looked(post.copy(via = b.key)).first() as AccountImage
            assertNotEquals(local, second)
            assertEquals(b.token, PrivateNet.imageToken(b.host, true, second.session))
            PrivateNet.useAccounts(listOf(b, other))
            assertNull(PrivateNet.imageToken(a.host, true, local.session))
            assertNull((Classify.looked(post).first() as AccountImage).session)
            assertEquals(second, Classify.looked(post.copy(via = b.key)).first())
            PrivateNet.useAccounts(listOf(a.copy(token = "rotated"), b, other))
            assertNotEquals(models, Classify.looked(post))
        } finally {
            PrivateNet.useAccounts(emptyList())
        }
    }

    @Test fun aFragmentCannotMakeAMovieOrOriginalIntoAPreview() {
        val url = "https://images.invalid/full.jpg?size=full"
        val original = Media("$url#one", "$url#two", null)
        val video = Media("https://images.invalid/main.mp4", "https://images.invalid/other.MP4#poster", null, video = true)
        val thumb = "https://images.invalid/full.jpg?size=small#one"
        assertNull(original.preview)
        assertNull(original.feedImage(savingData = true))
        assertNull(video.preview)
        assertNull(video.feedImage(savingData = false))
        assertNull(video.copy(thumb = "${video.url}#poster").preview)
        assertEquals(thumb, original.copy(thumb = thumb).preview)
        val post = Post("public", Network.Mastodon, "A", "@a", null, Epoch, "",
            media = listOf(original.copy(thumb = thumb), video))
        assertEquals(listOf(thumb), Classify.looked(post))
    }
}
