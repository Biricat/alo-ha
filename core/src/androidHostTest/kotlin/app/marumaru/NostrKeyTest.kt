package app.marumaru

import app.marumaru.model.bech32
import app.marumaru.model.nostrPubkeyHex
import app.marumaru.model.nostrSecretHex
import app.marumaru.net.get
import app.marumaru.net.str
import app.marumaru.networks.nostr.NostrSign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NostrKeyTest {
    private val hex = "3bf0c63fcb93463407af97a5e5ee64fa883d107ef9e558472c4eb9aaaefa459d"
    private val npub = "npub180cvv07tjdrrgpa0j7j7tmnyl2yr6yr7l8j4s3evf6u64th6gkwsyjh6w6"

    @Test fun decodesNpub() = assertEquals(hex, nostrPubkeyHex(npub))
    @Test fun acceptsHexAndWhitespace() = assertEquals(hex, nostrPubkeyHex("  ${hex.uppercase()} "))
    @Test fun rejectsBadChecksum() = assertNull(nostrPubkeyHex(npub.dropLast(1) + "7"))
    @Test fun rejectsOtherPrefixes() = assertNull(nostrPubkeyHex(npub.replaceFirst("npub", "nsec")))
}

class NostrSignTest {
    @Test fun bech32RoundTrips() {
        val hex = "3bf0c63fcb93463407af97a5e5ee64fa883d107ef9e558472c4eb9aaaefa459d"
        assertEquals("npub180cvv07tjdrrgpa0j7j7tmnyl2yr6yr7l8j4s3evf6u64th6gkwsyjh6w6", bech32("npub", hex))
        assertEquals(hex, nostrSecretHex(bech32("nsec", hex)))
    }

    // BIP-340 test vector 0.
    @Test fun derivesPublicKey() = assertEquals(
        "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9",
        NostrSign.pubkey("0000000000000000000000000000000000000000000000000000000000000003"),
    )

    @Test fun signsVerifiableEvents() {
        val secret = NostrSign.newSecret()
        val e = NostrSign.event(secret, 1, "hello \"world\"\n", listOf(listOf("t", "test")), createdAt = 1_700_000_000)
        val serial = """[0,"${NostrSign.pubkey(secret)}",1700000000,1,[["t","test"]],"hello \"world\"\n"]"""
        val id = java.security.MessageDigest.getInstance("SHA-256").digest(serial.toByteArray())
        assertEquals(NostrSign.hex(id), e["id"].str)
        org.junit.Assert.assertTrue(
            fr.acinq.secp256k1.Secp256k1.verifySchnorr(NostrSign.bytes(e["sig"].str!!), id, NostrSign.bytes(e["pubkey"].str!!)),
        )
    }
}
