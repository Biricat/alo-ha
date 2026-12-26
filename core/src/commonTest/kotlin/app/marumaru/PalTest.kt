package app.marumaru

import app.marumaru.avatar.PalGroup
import app.marumaru.avatar.PalPart
import app.marumaru.avatar.PalShape
import app.marumaru.avatar.palOf
import app.marumaru.model.Network
import app.marumaru.model.authorAddress
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PalTest {
    /** The drawing as text, numbers in hundredths. */
    private fun drawing(username: String) = palOf(username).let { p -> buildString { append("B ${hex(p.background)}\n"); p.parts.forEach { write(it) } } }

    private fun StringBuilder.write(p: PalPart) {
        when (p) {
            is PalShape -> append("S ${p.fill?.let(::hex) ?: "-"} ${p.stroke?.let(::hex) ?: "-"} ${cents(p.width)} ${path(p.d)}\n")
            is PalGroup -> {
                append("G ${cents(p.x)} ${cents(p.y)} ${cents(p.turn)} ${cents(p.scaleX)} ${cents(p.scaleY)}${p.clip?.let { " clip " + path(it) } ?: ""}\n")
                p.parts.forEach { write(it) }
                append("E\n")
            }
        }
    }

    private fun hex(rgb: Int) = rgb.toString(16).padStart(6, '0')
    private fun cents(v: Double) = floor(v * 100 + 0.5).toLong().toString()
    private fun path(d: String) = Regex("""[A-Za-z]|-?(?:\d+\.?\d*|\.\d+)""").findAll(d).joinToString(" ") { m -> m.value.toDoubleOrNull()?.let(::cents) ?: m.value }

    /** Hashes of what the original JavaScript (Continue avatars, version 2) draws. If one changes, people's faces change. */
    @Test fun everyoneKeepsTheirFace() {
        mapOf(
            "alok" to -1599124839,
            "jun" to -1784339786,
            "kira" to -50701036,
            "sage" to -979107388,
            "Kama3" to 1067979712,
            "ALÓK" to 524826469,
            "नदी" to 662847098,
            "🐨" to 1549661009,
            "mira@a.example" to 449417815,
            "mira@b.example" to -666588714,
        ).forEach { (name, hash) -> assertEquals(hash, drawing(name).hashCode(), name) }
    }

    @Test fun aNameIsTheSameHoweverItsWritten() {
        assertEquals(drawing("alok"), drawing("  @Alok "))
        assertEquals(drawing("al\u00f3k"), drawing("ALO\u0301K"))
        assertNotEquals(drawing("mira@a.example"), drawing("mira@b.example"))
    }

    @Test fun onePersonHasOneFaceWhereverTheyreRead() {
        val home = authorAddress(Network.Mastodon, "@Mira", "a.example")
        val away = authorAddress(Network.Misskey, "@mira@a.example", "b.example")
        assertEquals(drawing(home), drawing(away))
        // On a private network it's the username.
        assertEquals(drawing("sam"), drawing(authorAddress(Network.Private, "@Sam", "friends.example")))
    }
}
