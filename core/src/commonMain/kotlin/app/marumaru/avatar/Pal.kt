package app.marumaru.avatar

import app.marumaru.platform.composed
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** A drawing on a 100 × 100 square. */
sealed interface PalPart

/** One SVG path, filled or drawn as a line [width] thick with round ends. Colors are 0xRRGGBB. */
class PalShape(val d: String, val fill: Int? = null, val stroke: Int? = null, val width: Double = 0.0) : PalPart

/** [parts] moved, turned and scaled as SVG does it (translate, rotate, scale), and cut to [clip]. */
class PalGroup(
    val parts: List<PalPart>, val x: Double = 0.0, val y: Double = 0.0, val turn: Double = 0.0, val scaleX: Double = 1.0, val scaleY: Double = scaleX, val clip: String? = null,
) : PalPart

/** The character for one name: [background], then [parts] on it. */
class Pal(val background: Int, val parts: List<PalPart>)

/**
 * A character for someone without a profile picture, always the same one for the same [username]. Drawn on the phone, with
 * nothing looked up or sent.
 *
 * The "Pals" of Continue avatars, version 2, with the colors it assigns, number for number. The order of the draws is the
 * design: moving, adding or removing one gives everybody another face.
 */
fun palOf(username: String): Pal = PalMaker(username.trim().removePrefix("@").let { composed(composed(it).lowercase()) }).make()

private class PalMaker(private val name: String) {
    // ---------- repeatable numbers: four mixers seed an sfc32 stream ----------

    private var a = mix(0x6b0325ac)
    private var b = mix(0x45eac913)
    private var c = mix(0xf108def7.toInt())
    private var d = mix(0x19aa803b)

    private fun mix(seed: Int): Int {
        var h = seed
        for (ch in name) h = ((h xor ch.code) * 0x01000193).rotateLeft(13)
        h = (h xor (h ushr 16)) * 0x85ebca6b.toInt()
        h = (h xor (h ushr 13)) * 0xc2b2ae35.toInt()
        return h xor (h ushr 16)
    }

    private fun random(): Double {
        val q = a + b + d
        d += 1
        a = b xor (b ushr 9)
        b = c + (c shl 3)
        c = c.rotateLeft(21) + q
        return fraction(q)
    }

    private fun fraction(bits: Int) = (bits.toLong() and 0xffffffffL) / 4294967296.0
    private fun n(max: Int) = floor(random() * max).toInt()
    private fun between(lo: Double, hi: Double) = floor((lo + random() * (hi - lo)) * 100 + 0.5) / 100

    // ---------- drawing ----------

    private fun path(d: String, fill: Int) = PalShape(d, fill = fill)
    private fun line(d: String, color: Int, width: Double) = PalShape(d, stroke = color, width = width)
    private fun oval(x: Double, y: Double, rx: Double, ry: Double, fill: Int) =
        PalShape("M${x - rx} ${y}a$rx $ry 0 1 0 ${2 * rx} 0a$rx $ry 0 1 0 ${-2 * rx} 0Z", fill = fill)
    private fun dot(x: Double, y: Double, r: Double, fill: Int) = oval(x, y, r, r, fill)
    private fun at(x: Double, y: Double, turn: Double, scale: Double, vararg parts: PalPart) = PalGroup(parts.toList(), x, y, turn, scale)
    private fun heart(x: Double, y: Double, scale: Double, color: Int) =
        at(x, y, 8.0, scale, path("M0 -3C-3 -10 -13 -4 -5 3L-1 6Q0 7 1 6L5 3C13 -4 3 -10 0 -3Z", color))

    private fun flower(x: Double, y: Double, scale: Double, color: Int, middle: Int): PalPart {
        val turn = between(-32.0, 32.0)
        return PalGroup(List(5) { at(0.0, 0.0, 72.0 * it, 1.0, dot(0.0, -5.0, 4.6, color)) } + dot(0.0, 0.0, 3.4, middle), x, y, turn, scale)
    }

    // ---------- colors: from the name alone, apart from the draws above, so a change here moves nothing ----------

    private class Colors(val background: Int, val face: Int, val trim: Int, val accent: Int)

    private fun colors(): Colors {
        fun tone(i: Int) = fraction(mix(i * 0x9e3779b1.toInt()))
        /** Dark yellows and greens look muddy, so those hues turn blue. */
        fun cool(h: Double) = if (h > 32 && h < 145) 185 + (h - 32) * 1.4 else h
        fun deep(h: Double) = oklch(.42 + tone(6) * .16, .10 + tone(7) * .11, cool(h))
        val hue = (fraction(mix(0xf6aa578a.toInt())) * 360 + 109) % 360
        val sunny = hue > 63 && hue < 145
        val light = !sunny && tone(1) < .48
        val direction = if (tone(2) < .5) 1 else -1
        val backdrop = (360 + hue + direction * (if (tone(3) < .4) 32 + tone(4) * 40 else 118 + tone(4) * 79)) % 360
        val detail = (360 + hue - direction * (15 + tone(5) * 70)) % 360
        val gap = abs(cool(detail) - cool(backdrop))
        // Clothes that would vanish into a dark background get another color.
        val trim = if (!light && (gap < 55 || gap > 305)) (if (hue > 40 && hue < 220) 345.0 else 275.0) else cool(detail)
        return Colors(
            background = if (light) oklch(.89 + tone(6) * .065, .07 + tone(7) * .075, backdrop) else deep(backdrop),
            face = oklch((if (light) .70 else if (sunny) .835 else .79) + tone(8) * .085, (if (sunny) .14 else if (hue > 158 && hue < 256) .078 else .115) + tone(9) * .068, hue),
            trim = oklch((if (light) .45 else .55) + tone(10) * .08, .14 + tone(11) * .065, trim),
            accent = oklch(.90 + tone(12) * .06, .07 + tone(13) * .06, hue + 160 + tone(14) * 40),
        )
    }

    /** OKLCH as 0xRRGGBB; what a screen can't show is clipped. */
    private fun oklch(lightness: Double, chroma: Double, hue: Double): Int {
        val angle = hue * PI / 180
        val x = chroma * cos(angle)
        val y = chroma * sin(angle)
        val l = (lightness + .396337778 * x + .215803757 * y).pow(3.0)
        val m = (lightness - .105561346 * x - .063854173 * y).pow(3.0)
        val s = (lightness - .089484178 * x - 1.291485548 * y).pow(3.0)
        fun channel(v: Double): Int {
            val c = if (v <= .0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - .055
            return floor(255 * c.coerceIn(0.0, 1.0) + 0.5).toInt()
        }
        return (channel(4.076741662 * l - 3.307711591 * m + .230969929 * s) shl 16) or
            (channel(-1.268438005 * l + 2.609757401 * m - .341319397 * s) shl 8) or
            channel(-.004196086 * l - .703418615 * m + 1.707614701 * s)
    }

    /** How far apart two colors are, all channels added up. */
    private fun apart(a: Int, b: Int) = listOf(16, 8, 0).sumOf { abs((a shr it and 0xff) - (b shr it and 0xff)) }

    fun make(): Pal {
        n(24) // version 1 picked one of 24 palettes here; the characters stay who they were
        val colors = colors()
        val turn = between(-19.0, 19.0)
        val scale = between(.93, 1.15)
        val x = between(41.0, 59.0)
        val y = between(48.0, 61.0)
        val parts = mutableListOf<PalPart>(PalGroup(critter(colors.face, colors.trim, colors.accent), x, y, turn, scale))
        if (n(3) == 0) {
            val starY = between(21.0, 33.0)
            parts += at(if (x > 50) 17.0 else 83.0, starY, 0.0, between(.66, 1.0), path("M0 -7Q1 -1 6 0Q1 1 0 7Q-1 1 -6 0Q-1 -1 0 -7", CREAM))
        }
        return Pal(colors.background, parts)
    }

    private fun critter(skin: Int, detail: Int, accent: Int): List<PalPart> {
        val shape = n(SHAPES.size)
        val hat = n(10)
        val ear = n(7)
        val back = mutableListOf<PalPart>()
        val front = mutableListOf<PalPart>()
        val face = mutableListOf<PalPart>()

        // On the head
        if (hat < 4) {
            val ears = when (ear) {
                0 -> listOf(dot(0.0, 0.0, 13.0, skin), dot(0.0, 0.0, 6.7, detail))
                1 -> listOf(path("M-12 8Q-9 -30 -2 -21Q9 -12 14 7Z", skin), path("M-6 0L-3 -11L5 0Z", detail))
                2 -> listOf(oval(0.0, -8.0, 9.5, 20.0, skin), oval(0.0, -11.0, 4.3, 11.0, detail))
                3 -> listOf(oval(0.0, 0.0, 12.0, 14.0, skin))
                4 -> listOf(path("M-10 7C-20 -19 -6 -31 -2 -18Q0 -10 11 5Z", detail))
                5 -> listOf(line("M0 5L-5 -14", skin, 5.0), dot(-5.0, -14.0, 7.0, accent))
                else -> listOf(path("M-10 11C-21 -18 -11 -24 9 -10L16 8Z", skin))
            }
            val pair = PalGroup(ears, -EAR_X[ear], EAR_Y[ear], -12.0)
            back += pair
            back += PalGroup(listOf(pair), scaleX = -1.0, scaleY = 1.0)
        } else if (hat == 4) {
            back += line("M0 -25Q-3 -39 5 -46", detail, 3.8)
            back += path("M0 -38Q-18 -38 -17 -50Q-1 -52 0 -38M1 -40Q3 -55 21 -51Q17 -38 1 -40", detail)
        } else if (hat == 5) {
            back += path("M-16 -19C-18 -27 -15 -38 -9 -42Q-8 -33 -5 -34Q-3 -43 6 -46Q3 -36 9 -35Q15 -40 18 -39L14 -19Z", skin)
        }
        val side = if (n(2) == 0) -1.0 else 1.0
        if (hat == 6) front += flower(side * 24, -21.0, 1.12, accent, detail)
        if (hat == 7) front += at(side * 21, -22.0, side * 23, 1.3, line("M-4 -3H4M-4 3H4", detail, 3.25))
        if (hat == 8) front += at(side * 20, -21.0, side * 19, 1.0, heart(0.0, 0.0, 1.25, detail))
        val texture = n(8)
        if (texture == 0) front += at(-side * 13, -19.0, -side * 25, 1.0, oval(-5.0, 1.0, 3.2, 6.0, detail), oval(3.0, -2.0, 2.8, 4.6, detail))
        if (texture == 1 && shape != 5) front += at(-side * 26, -11.0, 16.0, 1.0, dot(0.0, 0.0, 3.5, detail), dot(5.0, 5.0, 2.4, detail), dot(6.0, -3.0, 1.65, detail))

        // Face
        val distance = between(10.2, 16.4)
        val kind = n(10)
        val mouth = n(9)
        val smile = between(3.6, 6.4)
        val eyeY = between(-3.0, 1.0)
        val gaze = between(-1.4, 1.4)
        val thick = between(3.6, 5.3)
        for (dir in listOf(-1.0, 1.0)) {
            val eye = when {
                kind == 0 || kind == 1 && dir == side -> listOf(line("M-4 1Q0 -5 4 1", DARK, 3.5))
                kind == 2 -> listOf(dot(0.0, 0.0, 3.8, DARK), dot(.95, -1.4, 1.25, CREAM))
                kind == 3 -> listOf(oval(0.0, 0.0, 6.25, 7.6, CREAM), oval(gaze, 0.0, 3.3, 4.75, DARK))
                kind == 4 -> listOf(dot(0.0, 0.0, 3.3, DARK))
                kind == 5 -> listOf(line("M-4 -1Q0 4.8 4 -1", DARK, 3.35))
                kind == 6 -> listOf(oval(0.0, 0.0, 3.6, 5.7, DARK), dot(-.65, -1.7, 1.28, CREAM))
                kind == 7 -> listOf(dot(0.0, 0.0, 2.9, DARK), line("M-2 -7L2 -7.5", DARK, 2.45))
                kind == 8 -> listOf(dot(gaze, 0.0, 2.5, DARK), line("M-8 0A8 8 0 1 0 8 0A8 8 0 1 0 -8 0Z", DARK, 2.7)) // glasses
                else -> listOf(line("M0 -2.6V2.6", DARK, thick))
            }
            face += PalGroup(eye, dir * distance, eyeY)
        }
        if (kind == 8) face += line("M${8 - distance} ${eyeY}h${distance * 2 - 16}", DARK, 2.5)
        face += PalGroup(mouth(mouth), 0.0, eyeY + (if (kind == 8) 10.0 else smile + 2.6))
        val cheek = n(6)
        if (cheek < 4) for (dir in listOf(-1.0, 1.0)) {
            val pink = when (cheek) { 0 -> 0xff7779; 2 -> 0xff9390; else -> null }
            val blush = when { pink == null -> detail; apart(pink, skin) < 95 -> 0xd73462; else -> pink }
            val spots = when (cheek) {
                3 -> listOf(dot(-2.5, 0.0, 1.35, blush), dot(2.5, 0.0, 1.35, blush), dot(0.0, -3.0, 1.35, blush))
                2 -> listOf(oval(0.0, 0.0, 4.0, 4.0, blush))
                else -> listOf(oval(0.0, 0.0, 5.35, 2.95, blush))
            }
            face += PalGroup(spots, dir * (distance + 6.35), eyeY + (if (kind == 8) 10.0 else 7.65))
        }

        // Clothes, cut to the body
        val bib = n(7)
        val ground = between(20.0, 31.0)
        val shirt = when {
            bib < 5 -> PalGroup(listOfNotNull(
                path(BIBS[bib] + "V65H-50Z", detail),
                when (bib) { 2 -> line("M-47 19Q0 6 47 19", accent, 6.0); 4 -> line("M-47 13H47", accent, 4.0); else -> null },
            ), 0.0, ground)
            bib == 5 -> at(0.0, ground + 12, 0.0, 1.0, heart(0.0, 0.0, 1.1, detail))
            else -> null
        }
        val faceX = between(-4.0, 4.0)
        val faceY = between(-2.0, 2.0)
        val tilt = between(-5.0, 5.0)
        return back + path(SHAPES[shape], skin) + listOfNotNull(shirt?.let { PalGroup(listOf(it), clip = SHAPES[shape]) }) + front + PalGroup(face, faceX, faceY, tilt)
    }

    private fun mouth(kind: Int): List<PalPart> = when (kind) {
        0 -> listOf(line("M-6 0Q0 9 6 0", DARK, 3.5))
        1 -> listOf(line("M-4 0Q0 5.5 4 0", DARK, 3.1))
        2 -> listOf(path("M-6 -1Q0 0 6 -1C6 9 -6 9 -6 -1", DARK), path("M-3.8 4Q0 1.1 3.8 4Q0 8 -3.8 4", 0xff7773))
        3 -> listOf(line("M-7 0Q-4 6 0 1Q4 6 7 0", DARK, 2.95))
        4 -> listOf(oval(0.0, .4, 2.9, 3.6, DARK))
        5 -> listOf(line("M-4 1Q0 4 5 -1", DARK, 3.15))
        6 -> listOf(line("M-8 -1Q0 9 8 -1", DARK, 3.45))
        7 -> listOf(path("M-4 -1C-4 -3 4 -3 4 -1Q0 5 -4 -1Z", DARK), line("M0 0V2Q-3 6 -6 3M0 2Q3 6 6 3", DARK, 2.45))
        else -> listOf(line("M-4 0Q0 4 4 0", DARK, 3.4))
    }

    private companion object {
        const val DARK = 0x231b32
        const val CREAM = 0xfff9eb

        val SHAPES = listOf(
            "M-39 70V12C-39 -21 -21 -34 0 -34C23 -34 39 -18 39 11V70Z",
            "M-44 67L-37 6C-33 -25 -19 -36 2 -36C26 -36 32 -18 37 5L47 67Z",
            "M-37 65C-39 36 -49 -33 -7 -34C42 -37 41 -15 39 64Z",
            "M-44 64L-42 2Q-42 -28 -12 -28H12Q42 -28 42 2L44 64Z",
            "M-40 68L-38 1C-39 -27 -14 -42 0 -31C24 -46 41 -19 38 2L44 68Z",
            "M-42 67C-45 38 -44 23 -33 1C-23 -23 -20 -37 1 -37C26 -37 40 15 47 65Z",
            "M-38 64C-53 16 -42 -29 0 -29C42 -29 53 16 38 64Z",
            "M-38 65L-40 -1C-40 -20 -27 -30 -13 -27Q0 -53 17 -28C35 -29 40 -15 40 4L39 65Z",
            "M-39 65Q-45 39 -39 6C-33 -25 -17 -33 0 -33S33 -25 39 6Q45 39 39 65Z",
            "M-43 70C-49 17 -45 -3 -28 -12C-22 -39 22 -39 28 -12C45 -3 49 17 43 70Z",
        )
        val EAR_X = listOf(28.0, 25.0, 20.0, 25.0, 19.0, 19.0, 24.0)
        val EAR_Y = listOf(-19.0, -16.0, -22.0, -20.0, -18.0, -20.0, -18.0)
        val BIBS = listOf("M-50 5Q0 -4 50 5", "M-50 0Q0 25 50 0", "M-50 12Q0 -6 50 12", "M-50 -4Q0 36 50 -4", "M-50 6Q0 3 50 6")
    }
}
