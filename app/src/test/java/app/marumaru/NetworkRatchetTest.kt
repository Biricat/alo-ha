package app.marumaru

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Network-specific code belongs in each network's own folder. The count of `Network.<Name>` outside `networks/` may
 * only fall: when it drops, lower [MAX] to the new count so it can't creep back.
 */
class NetworkRatchetTest {
    // 215: Matrix added one logo and one frozen-name reference, which have no home under networks/.
    private val MAX = 215

    @Test fun networkReferencesOnlyFall() {
        val root = File("..").canonicalFile
        val name = Regex("""\bNetwork\.(${Network.entries.joinToString("|") { it.name }})\b""")
        val count = listOf("app/src/main", "core/src", "shared/src", "desktopApp/src").flatMap { File(root, it).walk().filter { f -> f.extension == "kt" && "/networks/" !in f.path && "Test/" !in f.path }.toList() }
            .sumOf { name.findAll(it.readText()).count() }
        assertTrue("Network.<Name> outside networks/: $count, allowed $MAX. Move it into the network's folder.", count <= MAX)
        assertTrue("Network.<Name> outside networks/ fell to $count: lower MAX in NetworkRatchetTest to $count.", count >= MAX)
    }
}
