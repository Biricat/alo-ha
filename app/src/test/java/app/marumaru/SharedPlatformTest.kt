package app.marumaru

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedPlatformTest {
    @Test fun compactNumbersLikeBefore() {
        listOf(0, 999, 1000, 1234, 1250, 1999, 9999, 10_000, 12_345, 999_999, 1_000_000, 1_250_000).forEach { n ->
            val old = when {
                n >= 1_000_000 -> "%.1fM".format(java.util.Locale.ROOT, n / 1_000_000f)
                n >= 10_000 -> "${n / 1000}K"
                n >= 1_000 -> "%.1fK".format(java.util.Locale.ROOT, n / 1000f)
                else -> n.toString()
            }
            assertEquals("$n", old, compact(n))
        }
    }

    @Test fun nostrKeysRoundTrip() {
        val hex = "7e7e9c42a91bfef19fa929e5fda1b72e0ebc1a4c1141673e2794234d86addf4e"
        assertEquals(hex, nostrPubkeyHex(bech32("npub", hex)))
        assertNull(nostrPubkeyHex("npub1notakey"))
    }

    @Test fun nostrMessagesDecryptWhatTheyEncrypt() {
        val a = NostrSign.newSecret(); val b = NostrSign.newSecret()
        val sealed = NostrSign.encrypt(a, NostrSign.pubkey(b), "hello 世界")
        assertEquals("hello 世界", NostrSign.decrypt(b, NostrSign.pubkey(a), sealed))
    }

    @Test fun safeMapBasics() {
        val m = SafeMap<String, Int>()
        m["a"] = 1; m.merge("a", 2, Int::plus); m.putIfAbsent("b", 5); m.putIfAbsent("b", 9)
        assertEquals(mapOf("a" to 3, "b" to 5), m.toMap())
    }
}
