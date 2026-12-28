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
        json.parseToJsonElement("""{"url":"https://api.github.com/repos/${Brand.REPO}/releases/1","tag_name":"v0.5.0","assets":[${urls.joinToString(",") { """{"browser_download_url":"$it"}""" }}]}""")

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

    @Test fun followsThePinnedRepositoryAcrossOwnerChanges() {
        val link = "https://github.com/new-owner/project/releases/download/0.4.2/demo-arm64-v8a.apk"
        val data = json.parseToJsonElement(
            """{"url":"https://api.github.com/repos/new-owner/project/releases/123","tag_name":"0.4.2",
               "assets":[{"browser_download_url":"$base-arm64-v8a.apk"},{"browser_download_url":"$link"}]}"""
        )
        val result = Updates.pick(data, listOf("arm64-v8a"))
        if (Brand.REPO_ID.isNotEmpty()) assertEquals(Updates.Release("0.4.2", link), result)
        else assertNull(result)
    }

    @Test fun rejectsAnUnrelatedOwnerOrTag() {
        val asset = "$base-arm64-v8a.apk"
        assertNull(Updates.pick(release(asset.replace("/v0.5.0/", "/v0.4.0/")), listOf("arm64-v8a")))
        assertNull(Updates.pick(release(asset.replace("/${Brand.REPO}/", "/another/app/")), listOf("arm64-v8a")))
        assertNull(Updates.pick(release(asset.replace("/alo-ha-0", "/../alo-ha-0")), listOf("arm64-v8a")))
    }

    @Test fun ignoresFilesFromElsewhere() {
        assertNull(Updates.pick(release("https://example.com/alo-ha-0.5.0-arm64-v8a.apk"), listOf("arm64-v8a")))
        assertNull(Updates.pick(null, listOf("arm64-v8a")))
    }
}
