package app.marumaru

import app.marumaru.ai.Classify
import app.marumaru.model.Epoch
import app.marumaru.model.Media
import app.marumaru.model.Network
import app.marumaru.model.Post
import org.junit.Assert.*
import org.junit.Test

class PictureIdentityTest {
    @Test fun editsAndAccountsCannotInheritAnOldPictureVerdict() {
        val photo = Media("https://files.invalid/a", "https://files.invalid/a?signature=example", null)
        val p = Post("same", Network.Mastodon, "Lee", "@lee", null, Epoch, "Hi",
            host = "social.invalid", via = "account-one", media = listOf(photo))
        val key = Classify.pictureKey(p)
        assertEquals(key, Classify.pictureKey(p.copy(liked = true)))
        assertFalse(key.contains("signature") || key.contains("invalid") || key.contains("account-one"))
        for (changed in listOf(p.copy(host = "other.invalid"), p.copy(via = "account-two"),
            p.copy(media = listOf(photo.copy(url = "other"))),
            p.copy(media = listOf(photo.copy(thumb = null))), p.copy(media = listOf(photo, photo)))) {
            assertNotEquals(key, Classify.pictureKey(changed))
        }
    }
}
