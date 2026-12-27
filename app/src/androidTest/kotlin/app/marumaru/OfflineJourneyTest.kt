package app.marumaru

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import app.marumaru.config.Brand
import app.marumaru.model.Account
import app.marumaru.model.AccountStore
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.publicNetworks
import app.marumaru.net.json
import app.marumaru.platform.keyValues
import java.io.File
import kotlin.time.Clock
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** Run on a disposable offline emulator with -PjourneyTest=true. No credentials or live server. */
class OfflineJourneyTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext

    private fun find(node: AccessibilityNodeInfo?, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isVisibleToUser && test(node)) return node
        for (i in 0 until node.childCount) find(node.getChild(i), test)?.let { return it }
        return null
    }

    private fun await(description: String, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val end = SystemClock.uptimeMillis() + 20_000
        do {
            find(runner.uiAutomation.rootInActiveWindow, test)?.let { return it }
            SystemClock.sleep(180)
        } while (SystemClock.uptimeMillis() < end)
        throw AssertionError("Timed out waiting for $description in ${app.packageName}")
    }

    @Test fun launchLoadFollowingAndWriteDraft() {
        check(app.packageName == "${Brand.ID}.journey") { "Use -PjourneyTest=true on a disposable emulator" }
        val account = Account(Network.Mastodon, "home.invalid", "@kai", "")
        assertTrue("The sample requires Mastodon", account.network in publicNetworks)
        val post = Post("journey:7", account.network, "Lan", "@lan", null, Clock.System.now(),
            "A morning at the tide pools", host = account.host, via = account.key)
        // Seed the disk boundary. Loading, owner checks, labels and the UI use the production code.
        val cache = File(app.cacheDir, "feeds").apply { mkdirs() }
        val tab = "following"
        val generation = 7L
        val snapshot = buildJsonObject {
            putJsonObject("owner") {
                putJsonArray("keys") { add(account.key) }
                putJsonArray("preferred") {}
                put("generation", generation)
            }
            put("tab", tab)
            put("updatedAt", System.currentTimeMillis())
            put("posts", json.encodeToJsonElement(listOf(post)))
        }
        File(cache, "$generation-${tab.hashCode().toUInt()}.json").writeText(snapshot.toString())
        AccountStore().save(listOf(account))
        keyValues("home").edit { putLong("feedGeneration", generation) }
        keyValues("settings").edit {
            putBoolean("onboarded", true)
            putBoolean("notificationsAsked", true)
            putBoolean("understandPosts", false)
            putBoolean("understandImages", false)
        }
        val activity = runner.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            await("the saved Following post") { it.text?.contains(post.text) == true }
            val compose = await("the Post tab") { it.isClickable && (it.text?.toString() == "Post" ||
                it.actionList.any { action -> action.label?.toString() == "New post" }) }
            assertTrue("The Post tab must open the composer", compose.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            val field = await("an editable post field") { it.isEditable }
            val text = "A draft for the evening"
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
            assertTrue("The composer must accept text", field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
            await("the edited draft") { it.isEditable && it.text?.contains(text) == true }
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }

    @Test fun nativeLibrariesLoadWhenPackaged() {
        org.junit.Assume.assumeTrue("Native libraries not requested", InstrumentationRegistry.getArguments().getString("native") == "true")
        FastText.init(app)
        assertEquals("Check libmarumaru_lid.so and lid.176.ftz. The detector must identify English", "en",
            FastText.detect("This is the first time I have seen the ocean from my window.")?.first)
        assertTrue("Check libmarumaru_bergamot.so. The translation engine failed to load", Bergamot.supports("es"))
    }
}
