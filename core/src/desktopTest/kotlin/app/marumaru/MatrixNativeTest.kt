package app.marumaru

import androidx.room3.useReaderConnection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Matrix's native parts load on the computer: vodozemac (Olm keys) and the bundled SQLite under Trixnity's Room store. */
class MatrixNativeTest {
    @Test fun olmAccountMakesKeys() {
        val account = de.connect2x.trixnity.vodozemac.olm.Account()
        assertEquals(43, account.curve25519Key.base64.length)
    }

    @Test fun storeOpens() = kotlinx.coroutines.test.runTest {
        val dir = kotlin.io.path.createTempDirectory("matrix").toFile()
        val db = matrixDatabase("${dir.path}/store.db").build()
        val tables = db.useReaderConnection { c -> c.usePrepared("SELECT count(*) FROM sqlite_master WHERE type = 'table'") { s -> s.step(); s.getLong(0) } }
        assertTrue(tables > 20, "Trixnity's tables: $tables")
        db.close()
        dir.deleteRecursively()
    }
}
