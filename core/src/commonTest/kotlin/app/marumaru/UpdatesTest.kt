package app.marumaru

import app.marumaru.config.Brand
import app.marumaru.features.Updates
import app.marumaru.net.json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatesTest {
    private val base = "https://github.com/${Brand.REPO}/releases/download/v0.5.0/alo-ha-0.5.0"
    private fun release(vararg urls: String) =
        json.parseToJsonElement("""{"tag_name":"v0.5.0","assets":[${urls.joinToString(",") { """{"browser_download_url":"$it"}""" }}]}""")

    @Test fun comparesVersionsByNumber() {
        assertTrue(Updates.isNewer("0.10.0", "0.9.1"))
        assertTrue(Updates.isNewer("v0.5", "0.4.1"))
        assertFalse(Updates.isNewer("0.5.0", "0.5"))
        assertFalse(Updates.isNewer("0.4.1", "0.5.0"))
    }

    @Test fun picksTheApkForThePhone() {
        val r = release("$base-armeabi-v7a.apk", "$base-arm64-v8a.apk", "$base-x86_64.apk")
        assertEquals(Updates.Release("0.5.0", "$base-arm64-v8a.apk"), Updates.pick(r, listOf("arm64-v8a", "armeabi-v7a")))
        assertNull(Updates.pick(r, listOf("riscv64")))
    }

    @Test fun ignoresFilesFromElsewhere() {
        assertNull(Updates.pick(release("https://example.com/alo-ha-0.5.0-arm64-v8a.apk"), listOf("arm64-v8a")))
        assertNull(Updates.pick(null, listOf("arm64-v8a")))
    }
}
