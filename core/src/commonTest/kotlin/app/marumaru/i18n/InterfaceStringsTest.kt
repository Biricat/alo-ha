package app.marumaru.i18n

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class InterfaceStringsTest {
    @Test fun unknownLanguageFallsBackToEnglish() {
        val english = stringsFor("en")
        assertSame(english, stringsFor("zz-ZZ"))
        assertSame(english, stringsFor(""))
        assertEquals("Sign in to see this.", english.signInRequired)
        assertEquals("Show password", english.showPassword)
        assertEquals("Who can see this", english.whoCanSeeThis)
        assertEquals("No notifications yet.", english.noNotificationsYet)
        assertEquals("Filter and display", english.filterAndDisplay)
    }

    @Test fun partialCatalogInheritsEnglishForMissingMessages() {
        val translated = object : UiStrings() {
            override val home get() = "Inicio"
        }
        assertEquals("Inicio", translated.home)
        assertEquals("Settings", translated.settings)
        assertEquals("Sign in to Mastodon", translated.signInTo("Mastodon"))
    }

    @Test fun insertedTextIsNeverInterpretedAsMarkupOrAnotherArgument() {
        val account = "@{network} · 50% \$1 \\ 🔆"
        val network = "Blue{handle}"
        val english = stringsFor("en")
        assertEquals("Signed in as $account on $network.", english.signedInAsHandleOnNetwork(account, network))
        assertEquals("Pinned \"$account\" to Home.", english.pinnedTitleToHome(account))
        val preview = stringsFor("en-XA")
        if (previewStrings) {
            assertTrue(preview.home.startsWith("⟦"))
            assertTrue(account in preview.signedInAsHandleOnNetwork(account, network))
            assertTrue(network in preview.signedInAsHandleOnNetwork(account, network))
        } else {
            assertSame(english, preview)
        }
    }
}
