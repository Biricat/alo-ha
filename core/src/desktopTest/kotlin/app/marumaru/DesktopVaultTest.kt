package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class DesktopVaultTest {
    @Test fun accountsAreEncryptedOnDiskAndReadBack() {
        val dir = kotlin.io.path.createTempDirectory("vault").toString()
        val key = ByteArray(32) { it.toByte() }
        val v = DesktopAccountVault(dir) { key }
        v.writeAccounts("""[{"token":"secret-token"}]""")
        v.writeSecret("aiList", "sk-123")
        assertFalse("secret-token" in java.io.File(dir, "vault-accounts.bin").readBytes().toString(Charsets.ISO_8859_1))
        val again = DesktopAccountVault(dir) { key }
        assertEquals("""[{"token":"secret-token"}]""", again.readAccounts())
        assertEquals("sk-123", again.readSecret("aiList"))
        assertNull(DesktopAccountVault(dir) { ByteArray(32) }.readAccounts()) // wrong key: nothing readable
    }

    @Test fun withoutAKeychainNothingIsWritten() {
        val dir = kotlin.io.path.createTempDirectory("vault").toString()
        val v = DesktopAccountVault(dir) { null }
        v.writeAccounts("[]")
        assertEquals("[]", v.readAccounts())
        assertEquals(0, java.io.File(dir).listFiles()!!.size)
    }
}
