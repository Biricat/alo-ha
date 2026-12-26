package app.marumaru.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

private val ink = SolidColor(Color.Black)

/** The icon called [name]: the app's own (brand/icons, see docs/forking.md) if it has one, else drawn here. */
private fun icon(name: String, size: Float = 24f, draw: ImageVector.Builder.() -> Unit) = brandIcon(name) ?: drawIcon(name, size, draw)

internal fun drawIcon(name: String, size: Float, draw: ImageVector.Builder.() -> Unit) =
    ImageVector.Builder(name, 24.dp, 24.dp, size, size).apply(draw).build()

/** One SVG path; [fill] and [stroke] are how opaque each is (0 leaves it out), so an icon keeps its tones in any tint. */
internal fun ImageVector.Builder.shape(d: String, fill: Float = 0f, stroke: Float = 0f, width: Float = 0f) {
    addPath(
        addPathNodes(d), PathFillType.EvenOdd,
        fill = ink.takeIf { fill > 0f }, fillAlpha = fill,
        stroke = ink.takeIf { stroke > 0f }, strokeAlpha = stroke, strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    )
}

/** Alo-ha's icons (regular, plus Bold for "active" states), generated from SVG and built on first use. Use as `Icon(Ix.Heart, …)`. */
object Ix {
    val Home: ImageVector by lazy {
        icon("Home") {
            shape("M4.3 11.7C1 12 .85 9.25 4.65 7C7.6 5.2 9.55 2.6 12.2 2.6C14.65 2.6 17.45 5.2 20.4 7.85C22.7 9.9 22.25 12.1 19.55 11.9C19.8 19.65 19.95 21.05 12.15 21.2C4 21.4 3.95 19.6 4.3 11.7Z", fill = 0.13f, stroke = 1f, width = 2.15f)
            shape("M9.6 12.75l.1 1.85M14.4 12.4l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val HomeBold: ImageVector by lazy {
        icon("HomeBold") {
            shape("M4.3 11.7C1 12 .85 9.25 4.65 7C7.6 5.2 9.55 2.6 12.2 2.6C14.65 2.6 17.45 5.2 20.4 7.85C22.7 9.9 22.25 12.1 19.55 11.9C19.8 19.65 19.95 21.05 12.15 21.2C4 21.4 3.95 19.6 4.3 11.7ZM8.48 12.75a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM13.28 12.4a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0Z", fill = 1f)
            shape("M4.3 11.7C1 12 .85 9.25 4.65 7C7.6 5.2 9.55 2.6 12.2 2.6C14.65 2.6 17.45 5.2 20.4 7.85C22.7 9.9 22.25 12.1 19.55 11.9C19.8 19.65 19.95 21.05 12.15 21.2C4 21.4 3.95 19.6 4.3 11.7Z", stroke = 1f, width = 1.8f)
        }
    }
    val Search: ImageVector by lazy {
        icon("Search") {
            shape("M2.1 10.65C2.2 4.45 6.9 1.55 12.35 2.55C16.4 3.3 18.4 6.45 17.5 11.65C16.85 15.35 13.2 18.55 7.85 17.15C4.25 16.2 2.05 14.25 2.1 10.65Z", fill = 0.13f, stroke = 1f, width = 2.15f)
            shape("M8.35 8.8l.1 1.85M12.7 8.45l.1 1.85", stroke = 1f, width = 2.05f)
            shape("M15.5 15.8Q16.3 18.4 20.65 20.95", stroke = 1f, width = 3.25f)
        }
    }
    val SearchBold: ImageVector by lazy {
        icon("SearchBold") {
            shape("M2.1 10.65C2.2 4.45 6.9 1.55 12.35 2.55C16.4 3.3 18.4 6.45 17.5 11.65C16.85 15.35 13.2 18.55 7.85 17.15C4.25 16.2 2.05 14.25 2.1 10.65ZM7.23 8.8a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM11.58 8.45a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0Z", fill = 1f)
            shape("M2.1 10.65C2.2 4.45 6.9 1.55 12.35 2.55C16.4 3.3 18.4 6.45 17.5 11.65C16.85 15.35 13.2 18.55 7.85 17.15C4.25 16.2 2.05 14.25 2.1 10.65Z", stroke = 1f, width = 1.8f)
            shape("M15.5 15.8Q16.3 18.4 20.65 20.95", stroke = 1f, width = 3.75f)
        }
    }
    val AddSquare: ImageVector by lazy {
        icon("AddSquare") {
            group(rotate = -6f, pivotX = 12f, pivotY = 12f) { shape("M8.45 8.45C8.3 4.7 8.45 2.2 12 2.15C15.55 2.1 15.65 4.8 15.45 8.55C19.2 8.25 21.8 8.65 21.8 12.1C21.8 15.35 19.3 15.8 15.55 15.5C15.7 19.75 15.3 21.8 11.8 21.8C8.5 21.8 8.25 19.4 8.45 15.6C4.6 15.8 2.2 15.45 2.2 12C2.2 8.55 4.65 8.25 8.45 8.45Z", fill = 0.13f, stroke = 1f, width = 2.15f) }
            group(rotate = -6f, pivotX = 12f, pivotY = 12f) { shape("M9.8 11.25l.1 1.85M14.3 10.9l.1 1.85", stroke = 1f, width = 2.05f) }
        }
    }
    val AddSquareBold: ImageVector by lazy {
        icon("AddSquareBold") {
            group(rotate = -6f, pivotX = 12f, pivotY = 12f) { shape("M8.45 8.45C8.3 4.7 8.45 2.2 12 2.15C15.55 2.1 15.65 4.8 15.45 8.55C19.2 8.25 21.8 8.65 21.8 12.1C21.8 15.35 19.3 15.8 15.55 15.5C15.7 19.75 15.3 21.8 11.8 21.8C8.5 21.8 8.25 19.4 8.45 15.6C4.6 15.8 2.2 15.45 2.2 12C2.2 8.55 4.65 8.25 8.45 8.45ZM8.68 11.25a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM13.18 10.9a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0Z", fill = 1f) }
            group(rotate = -6f, pivotX = 12f, pivotY = 12f) { shape("M8.45 8.45C8.3 4.7 8.45 2.2 12 2.15C15.55 2.1 15.65 4.8 15.45 8.55C19.2 8.25 21.8 8.65 21.8 12.1C21.8 15.35 19.3 15.8 15.55 15.5C15.7 19.75 15.3 21.8 11.8 21.8C8.5 21.8 8.25 19.4 8.45 15.6C4.6 15.8 2.2 15.45 2.2 12C2.2 8.55 4.65 8.25 8.45 8.45Z", stroke = 1f, width = 1.8f) }
        }
    }
    val Notification: ImageVector by lazy {
        icon("Notification") {
            group(rotate = 12f, pivotX = 12f, pivotY = 12f) { shape("M3 14.9C3 12.5 5 12.75 5.1 9C5.2 .75 18.7 .55 18.9 8.85C19 12.7 21 12.3 21 14.9C21 18.4 3 18.4 3 14.9Z", fill = 0.13f, stroke = 1f, width = 2.15f) }
            group(rotate = 12f, pivotX = 12f, pivotY = 12f) { shape("M9.2 9.15l.1 1.85M14 8.8l.1 1.85", stroke = 1f, width = 2.05f) }
            group(rotate = 12f, pivotX = 12f, pivotY = 12f) { shape("M9.6 20.15Q12.05 22.95 14.4 20.15", stroke = 1f, width = 2.15f) }
        }
    }
    val NotificationBold: ImageVector by lazy {
        icon("NotificationBold") {
            group(rotate = 12f, pivotX = 12f, pivotY = 12f) { shape("M3 14.9C3 12.5 5 12.75 5.1 9C5.2 .75 18.7 .55 18.9 8.85C19 12.7 21 12.3 21 14.9C21 18.4 3 18.4 3 14.9ZM8.08 9.15a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM12.88 8.8a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0Z", fill = 1f) }
            group(rotate = 12f, pivotX = 12f, pivotY = 12f) { shape("M3 14.9C3 12.5 5 12.75 5.1 9C5.2 .75 18.7 .55 18.9 8.85C19 12.7 21 12.3 21 14.9C21 18.4 3 18.4 3 14.9Z", stroke = 1f, width = 1.8f) }
            group(rotate = 12f, pivotX = 12f, pivotY = 12f) { shape("M9.6 20.15Q12.05 22.95 14.4 20.15", stroke = 1f, width = 2.65f) }
        }
    }
    val User: ImageVector by lazy {
        icon("User") {
            shape("M2.15 14C2 11.8 3 10.9 4 9.5C4.6 8.65 3.05 4.1 5.35 3.5C7.25 3 9.1 6.1 10.2 5.85Q12 5.45 14.05 5.75C15.4 5.95 16.7 2.2 18.9 3C20.7 3.65 19.15 8.1 19.9 9C21.2 10.55 21.9 11.65 21.8 14C21.6 18.75 17.85 20.95 11.95 21.05C6.2 21.1 2.5 19.2 2.15 14Z", fill = 0.13f, stroke = 1f, width = 2.15f)
            shape("M9.5 11.65l.1 1.85M14.9 11.3l.1 1.85", stroke = 1f, width = 2.05f)
            shape("M10.8 15.65Q12.4 17.5 13.85 15.3", stroke = 1f, width = 1.5f)
        }
    }
    val UserBold: ImageVector by lazy {
        icon("UserBold") {
            shape("M2.15 14C2 11.8 3 10.9 4 9.5C4.6 8.65 3.05 4.1 5.35 3.5C7.25 3 9.1 6.1 10.2 5.85Q12 5.45 14.05 5.75C15.4 5.95 16.7 2.2 18.9 3C20.7 3.65 19.15 8.1 19.9 9C21.2 10.55 21.9 11.65 21.8 14C21.6 18.75 17.85 20.95 11.95 21.05C6.2 21.1 2.5 19.2 2.15 14ZM8.38 11.65a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM13.78 11.3a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM10 15.85C9.6 14.7 10.7 14.1 11.4 15.05Q12.4 16.1 13.2 14.85C13.9 13.8 15.05 14.7 14.55 15.7Q12.35 18.8 10 15.85Z", fill = 1f)
            shape("M2.15 14C2 11.8 3 10.9 4 9.5C4.6 8.65 3.05 4.1 5.35 3.5C7.25 3 9.1 6.1 10.2 5.85Q12 5.45 14.05 5.75C15.4 5.95 16.7 2.2 18.9 3C20.7 3.65 19.15 8.1 19.9 9C21.2 10.55 21.9 11.65 21.8 14C21.6 18.75 17.85 20.95 11.95 21.05C6.2 21.1 2.5 19.2 2.15 14Z", stroke = 1f, width = 1.8f)
        }
    }
    val UserAdd: ImageVector by lazy {
        icon("UserAdd") {
            shape("M2.9 8.4C2.5 4.7 5.05 2.55 8.6 2.55C12.45 2.55 14.05 5.3 13.8 8.15C13.5 11.45 11.65 13 8 13C4.9 13 3.25 11.55 2.9 8.4Z", fill = 0.13f, stroke = 1f, width = 2f)
            shape("M6.85 7.35l.1 1.85M10.4 7l.1 1.85", stroke = 1f, width = 2.05f)
            shape("M11.35 16.1C7.3 14.75 1.8 16.9 1.95 20.3Q2 21.95 10.5 21.3", fill = 0.13f, stroke = 1f, width = 1.95f)
            shape("M14.95 17.4Q17.5 17.7 22 17.1M18.5 13.8V21", stroke = 1f, width = 2.45f)
        }
    }
    val Accounts: ImageVector by lazy {
        icon("Accounts") {
            shape("M2.9 8.4C2.5 4.7 5.05 2.55 8.6 2.55C12.45 2.55 14.05 5.3 13.8 8.15C13.5 11.45 11.65 13 8 13C4.9 13 3.25 11.55 2.9 8.4Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M6.85 7.35l.1 1.85M10.3 7l.1 1.85", stroke = 1f, width = 2.05f)
            shape("M2 20Q2.1 15.7 8.1 15.7Q14.45 15.7 14.65 20Q14.9 21.6 8.4 21.6T2 20Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M17 4.7C22.2 4.4 22.4 12 17.05 12.65M17.35 16Q22 16.4 22 19.35Q22 20.35 18.05 20.5", stroke = 1f, width = 2.1f)
        }
    }
    val Heart: ImageVector by lazy {
        icon("Heart") {
            group(rotate = -9f, pivotX = 12f, pivotY = 12f) { shape("M11.95 6.8C15.8 1 22.95 4.05 21.95 10.45C21.15 15.9 14.6 21.1 12.1 21.1C9.3 21.1 2.4 15.5 2.1 10.5C1.7 3.65 8.15 1.2 11.95 6.8Z", fill = 0.13f, stroke = 1f, width = 2.15f) }
            group(rotate = -9f, pivotX = 12f, pivotY = 12f) { shape("M7.2 10.75Q8.85 8.6 10 10.75M13.95 10.75Q15.3 8.6 16.75 10.75", stroke = 1f, width = 1.8f) }
            group(rotate = -9f, pivotX = 12f, pivotY = 12f) { shape("M10.6 13.7Q12 15.75 13.4 13.7", stroke = 1f, width = 1.65f) }
        }
    }
    val HeartBold: ImageVector by lazy {
        icon("HeartBold") {
            group(rotate = -9f, pivotX = 12f, pivotY = 12f) { shape("M11.95 6.8C15.8 1 22.95 4.05 21.95 10.45C21.15 15.9 14.6 21.1 12.1 21.1C9.3 21.1 2.4 15.5 2.1 10.5C1.7 3.65 8.15 1.2 11.95 6.8ZM6.4 10C8 7.25 11.85 9.8 10.6 11.25Q10 11.9 9.2 11Q8.65 10.4 7.9 11.15C7.2 12 5.75 11.3 6.4 10ZM13.15 10C15 7 18.5 9.65 17.5 11.2Q16.9 12 16 11Q15.35 10.2 14.7 11.15C13.9 12 12.5 11.2 13.15 10ZM9.9 14C9.25 12.95 10.7 12.3 11.3 13.2Q12 14.4 12.7 13.2C13.4 12.2 14.8 13.15 14.1 14.15Q12 17.15 9.9 14Z", fill = 1f) }
            group(rotate = -9f, pivotX = 12f, pivotY = 12f) { shape("M11.95 6.8C15.8 1 22.95 4.05 21.95 10.45C21.15 15.9 14.6 21.1 12.1 21.1C9.3 21.1 2.4 15.5 2.1 10.5C1.7 3.65 8.15 1.2 11.95 6.8Z", stroke = 1f, width = 1.8f) }
        }
    }
    val Message: ImageVector by lazy {
        icon("Message") {
            shape("M2.2 11.2C2.2 4.05 8 2.95 12.9 3.05C19.5 3.2 22.35 5.95 21.85 11.5C21.55 14.75 20.05 15.7 18 17C16.5 17.95 20.25 21.8 16.95 21.35C13.85 20.95 12.9 18.85 10.55 18.85C5 18.85 2.2 15.8 2.2 11.2Z", fill = 0.13f, stroke = 1f, width = 2.15f)
            shape("M8.1 9.3l.1 1.85M14.95 8.95l.1 1.85", stroke = 1f, width = 2.05f)
            shape("M10.34 12.65a1.36 1.36 0 1 0 2.72 0a1.36 1.36 0 1 0 -2.72 0Z", fill = 1f)
        }
    }
    val Repeat: ImageVector by lazy {
        icon("Repeat") {
            shape("M2.65 10.3C2.65 5.35 5.9 5.45 10 5.45H19.45M16.55 2.25Q21.35 5.3 19.85 6.25L16.7 9", stroke = 1f, width = 2.1f)
            group(rotate = 180f, pivotX = 12f, pivotY = 12f) { shape("M2.65 10.3C2.65 5.35 5.9 5.45 10 5.45H19.45M16.55 2.25Q21.35 5.3 19.85 6.25L16.7 9", stroke = 1f, width = 2.1f) }
        }
    }
    val RepeatBold: ImageVector by lazy {
        icon("RepeatBold") {
            shape("M2.65 10.3C2.65 5.35 5.9 5.45 10 5.45H19.45M16.55 2.25Q21.35 5.3 19.85 6.25L16.7 9", stroke = 1f, width = 3.05f)
            group(rotate = 180f, pivotX = 12f, pivotY = 12f) { shape("M2.65 10.3C2.65 5.35 5.9 5.45 10 5.45H19.45M16.55 2.25Q21.35 5.3 19.85 6.25L16.7 9", stroke = 1f, width = 3.05f) }
        }
    }
    val Send: ImageVector by lazy {
        icon("Send") {
            shape("M3.05 9.25C10 5.15 19.6 1.45 21.1 2.95C22.7 4.55 18.95 15.7 15.55 20.85C13.1 24.5 11.1 16 9.35 14.35C7.5 12.6 -.6 11.45 3.05 9.25Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M9.35 14.35Q12.05 11.4 15.95 8.65", stroke = 1f, width = 2.1f)
        }
    }
    val More: ImageVector by lazy {
        icon("More") {
            shape("M2 12.35a2.25 2.25 0 1 0 4.5 0a2.25 2.25 0 1 0 -4.5 0Z", fill = 1f)
            shape("M9.65 11.4a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0Z", fill = 1f)
            shape("M17.45 12.1a2.25 2.25 0 1 0 4.5 0a2.25 2.25 0 1 0 -4.5 0Z", fill = 1f)
        }
    }
    val PictureFrame: ImageVector by lazy {
        icon("PictureFrame") {
            shape("M2 12C2 5.2 3.35 4.1 11.6 3.95C20.7 3.75 22 4.6 22 11.95C22 19.15 20.8 20.15 12.3 20.15C3.55 20.15 2 19.75 2 12Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M11 14.25Q11 10.75 15.35 10.75T19.7 14.25T15.35 17.7T11 14.25Z", fill = 1f)
            shape("M5.65 7.75L8.3 10.1", stroke = 1f, width = 1.9f)
        }
    }
    val Maximize: ImageVector by lazy {
        icon("Maximize") {
            shape("M3 9Q2 2 9 3M15 3Q22 2 21 9M3 15Q2 22 9 21M15 21Q22 22 21 15", stroke = 1f, width = 2.35f)
        }
    }
    val Setting: ImageVector by lazy {
        icon("Setting") {
            shape("M10 3C11 .9 13 .9 14 3Q14.65 4.45 16.5 4.1C19.65 3.4 20.75 5.6 20 7.95Q19.55 9.1 21 10C23.15 11.35 22.6 13.65 20.85 14.25Q19.45 14.8 20 16.55C20.85 19.35 18.4 20.5 16.45 20Q14.75 19.55 14.05 21C13.15 22.9 10.65 22.9 9.75 20.95Q9.05 19.35 7.3 20C4.45 20.8 3.25 18.3 4 16.25Q4.5 14.75 2.85 14.05C.85 13.1 1.1 10.7 3 9.85Q4.6 9.1 4 7.5C3.1 5.1 5.65 3.35 7.4 4.1Q9.05 4.75 10 3Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M9.65 11.25l.1 1.85M14.5 10.9l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val Filter: ImageVector by lazy {
        icon("Filter") {
            shape("M2 7.2Q4.5 7.5 6.25 7.25M12.7 7.2Q17.7 6.6 22 6.95M2 17Q6 17.4 11.6 16.9M18.2 16.9H22", stroke = 1f, width = 2.1f)
            shape("M6.35 7.1a3.1 3.1 0 1 1 6.2 0a3.1 3.1 0 1 1 -6.2 0Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M11.8 16.95a3.1 3.1 0 1 1 6.2 0a3.1 3.1 0 1 1 -6.2 0Z", fill = 0.13f, stroke = 1f, width = 2.1f)
        }
    }
    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            shape("M3.05 10C4.55 1.55 15.5 .6 20.5 7.4M20.55 2.8Q22.4 9.15 19.7 8.55L15.25 8", stroke = 1f, width = 2.2f)
            group(rotate = 180f, pivotX = 12f, pivotY = 12f) { shape("M3.05 10C4.55 1.55 15.5 .6 20.5 7.4M20.55 2.8Q22.4 9.15 19.7 8.55L15.25 8", stroke = 1f, width = 2.2f) }
        }
    }
    val Close: ImageVector by lazy {
        icon("Close") {
            shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M8.95 9.15L15.1 15M15 8.9L9.15 15.15", stroke = 1f, width = 2.25f)
        }
    }
    val ArrowLeft: ImageVector by lazy {
        icon("ArrowLeft") {
            shape("M20.9 12Q12.3 12.75 3.45 12M10.5 4.35C.5 11.8 .45 12.15 10.8 19.65", stroke = 1f, width = 2.45f)
        }
    }
    val ArrowRight: ImageVector by lazy {
        icon("ArrowRight") {
            shape("M9.25 5.15C18.1 11.75 17.8 12.5 9.3 19.1", stroke = 1f, width = 2.55f)
        }
    }
    val GalleryAdd: ImageVector by lazy {
        icon("GalleryAdd") {
            shape("M12.1 4Q2 3.4 2 11.95T12 20Q22.6 20.6 21.8 11.95", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M5.6 9.1a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0Z", fill = 1f)
            shape("M2.7 16C7.8 10.2 8 18.85 13.05 13.1Q16.9 8.95 21.75 14.7M15.1 5.7L22 5.45M18.45 2.1V9", stroke = 1f, width = 2.1f)
        }
    }
    val Gallery: ImageVector by lazy {
        icon("Gallery") {
            shape("M2 12C2 5.2 3.35 4.1 11.6 3.95C20.7 3.75 22 4.6 22 11.95C22 19.15 20.8 20.15 12.3 20.15C3.55 20.15 2 19.75 2 12Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M5.7 9.1a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M2.7 16C7.8 10.2 8 18.85 13.05 13.1Q18.2 7.2 21.75 14.7", stroke = 1f, width = 1.95f)
        }
    }
    val Eye: ImageVector by lazy {
        icon("Eye") {
            shape("M2.2 11.15C6.55 2.15 18.25 2.35 21.8 11.4Q22.1 12 21.7 12.85C16.5 21.6 6.1 21.35 2.25 12.95Q1.8 12 2.2 11.15Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M8.1 12a3.9 3.9 0 1 1 7.8 0a3.9 3.9 0 1 1 -7.8 0ZM12.15 10.85a1.15 1.15 0 1 1 2.3 0a1.15 1.15 0 1 1 -2.3 0Z", fill = 1f)
        }
    }
    val Blur: ImageVector by lazy {
        icon("Blur") {
            shape("M1.6 3.7a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0 -4.2 0Z", fill = 1f)
            shape("M1.6 9.2a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0 -4.2 0Z", fill = 1f)
            shape("M1.6 14.7a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0 -4.2 0Z", fill = 1f)
            shape("M1.6 20.2a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0 -4.2 0Z", fill = 1f)
            shape("M7.35 3.7a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M7.35 9.2a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M7.35 14.7a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M7.35 20.2a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M13.22 3.7a1.48 1.48 0 1 0 2.96 0a1.48 1.48 0 1 0 -2.96 0Z", fill = 1f)
            shape("M13.22 9.2a1.48 1.48 0 1 0 2.96 0a1.48 1.48 0 1 0 -2.96 0Z", fill = 1f)
            shape("M13.22 14.7a1.48 1.48 0 1 0 2.96 0a1.48 1.48 0 1 0 -2.96 0Z", fill = 1f)
            shape("M13.22 20.2a1.48 1.48 0 1 0 2.96 0a1.48 1.48 0 1 0 -2.96 0Z", fill = 1f)
            shape("M19.15 3.7a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0Z", fill = 1f)
            shape("M19.15 9.2a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0Z", fill = 1f)
            shape("M19.15 14.7a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0Z", fill = 1f)
            shape("M19.15 20.2a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0Z", fill = 1f)
        }
    }
    val Info: ImageVector by lazy {
        icon("Info") {
            shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M10.3 7.7a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z", fill = 1f)
            shape("M10.75 11.85L12.05 11.75L12.25 16.45L13.6 16.35", stroke = 1f, width = 2.1f)
        }
    }
    val Document: ImageVector by lazy {
        icon("Document") {
            shape("M4 12Q3.65 2 8.35 2.3L13.2 2.2C15.5 2.1 20.25 6.95 20.2 9.2L20 16.55Q20 21.85 14.55 21.65L9.15 21.8Q3.6 22 4 15.55Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M13.25 2.65Q12.65 9.65 19.7 8.35M8.25 12.05L15.5 11.85M8.35 16.15H12.9", stroke = 1f, width = 1.95f)
        }
    }
    val Logout: ImageVector by lazy {
        icon("Logout") {
            shape("M13.65 6.35Q13.55 2 8.2 2.6Q2.05 2.9 2.25 12.5Q2.2 21.6 8.55 21.5Q14.1 21.55 13.75 17.8", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M9 12.05Q15.5 11.6 21.7 12M17.3 7.35Q22 11.05 21.7 12Q21.6 13.2 17.3 16.5", stroke = 1f, width = 2.25f)
        }
    }
    val Open: ImageVector by lazy {
        icon("Open") {
            shape("M10.2 3.9C4.35 3.8 2.55 5.5 2.65 12.7C2.75 20.05 3.65 21.45 11.75 21.3Q20.95 21.25 20.1 13.75", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M10.95 13Q15.65 7.5 21.05 2.95M14.8 2.85Q21.2 2 21.25 3.35L21.25 9.35", stroke = 1f, width = 2.25f)
        }
    }
    val ArrowUp: ImageVector by lazy {
        icon("ArrowUp") {
            shape("M8.95 19.3L9 12.7C6.15 13.05 .65 13.45 4.75 8.8L9.65 3.35Q12 .75 14.45 3.5L19.7 9.25C23 13.5 17.3 12.9 15.2 12.75L15.15 19.3C15.1 22.7 8.95 22.9 8.95 19.3Z", fill = 0.13f, stroke = 1f, width = 2.1f)
        }
    }
    val ArrowUpBold: ImageVector by lazy {
        icon("ArrowUpBold") {
            shape("M8.95 19.3L9 12.7C6.15 13.05 .65 13.45 4.75 8.8L9.65 3.35Q12 .75 14.45 3.5L19.7 9.25C23 13.5 17.3 12.9 15.2 12.75L15.15 19.3C15.1 22.7 8.95 22.9 8.95 19.3Z", fill = 1f)
            shape("M8.95 19.3L9 12.7C6.15 13.05 .65 13.45 4.75 8.8L9.65 3.35Q12 .75 14.45 3.5L19.7 9.25C23 13.5 17.3 12.9 15.2 12.75L15.15 19.3C15.1 22.7 8.95 22.9 8.95 19.3Z", stroke = 1f, width = 1.8f)
        }
    }
    val Flash: ImageVector by lazy {
        icon("Flash") {
            shape("M14.65 3.45C15.2 .55 12.1 2.3 10.8 3.9L3.9 12.3C1.9 15.35 7.4 14.6 10.35 14.6L9.3 20.45C8.75 23.15 11.5 21.6 12.85 19.95L19.9 11.6C22.65 8.1 16.65 9.3 13.55 9Z", fill = 0.13f, stroke = 1f, width = 2.1f)
        }
    }
    val FlashBold: ImageVector by lazy {
        icon("FlashBold") {
            shape("M14.65 3.45C15.2 .55 12.1 2.3 10.8 3.9L3.9 12.3C1.9 15.35 7.4 14.6 10.35 14.6L9.3 20.45C8.75 23.15 11.5 21.6 12.85 19.95L19.9 11.6C22.65 8.1 16.65 9.3 13.55 9Z", fill = 1f)
            shape("M14.65 3.45C15.2 .55 12.1 2.3 10.8 3.9L3.9 12.3C1.9 15.35 7.4 14.6 10.35 14.6L9.3 20.45C8.75 23.15 11.5 21.6 12.85 19.95L19.9 11.6C22.65 8.1 16.65 9.3 13.55 9Z", stroke = 1f, width = 1.8f)
        }
    }
    val Emoji: ImageVector by lazy {
        icon("Emoji") {
            group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.13f, stroke = 1f, width = 2.1f) }
            group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M8.5 8.6l.1 1.85M15 8.25l.1 1.85", stroke = 1f, width = 2.05f) }
            group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M7.85 14Q11.8 14.4 16.2 13.75C15.1 18.85 9.35 19.15 7.85 14Z", fill = 0.13f, stroke = 1f, width = 1.7f) }
        }
    }
    val EmojiBold: ImageVector by lazy {
        icon("EmojiBold") {
            group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8ZM7.38 8.6a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM13.88 8.25a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM7.45 13.5Q11.9 13.85 16.65 13.25C15.5 19.2 8.65 19.75 7.45 13.5Z", fill = 1f) }
            group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", stroke = 1f, width = 1.8f) }
        }
    }
    val Star: ImageVector by lazy {
        icon("Star") {
            group(scaleX = 0.96f, scaleY = 0.96f, translationX = 0.8f, translationY = 0.55f) { group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M8.55 7.3Q12 -3.25 15.35 7.25C15.95 8.95 27.75 6.7 18.45 14.7C17 15.95 23.4 25.45 12.8 19.15C10.55 17.8 2.35 26.6 5.55 15.55C6.25 13.15 -5.2 7.85 6.9 7.95Q8.35 7.9 8.55 7.3Z", fill = 0.13f, stroke = 1f, width = 2.1f) } }
            group(scaleX = 0.96f, scaleY = 0.96f, translationX = 0.8f, translationY = 0.55f) { group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M9.7 11.5l.1 1.85M14.3 11.15l.1 1.85", stroke = 1f, width = 2.05f) } }
        }
    }
    val StarBold: ImageVector by lazy {
        icon("StarBold") {
            group(scaleX = 0.96f, scaleY = 0.96f, translationX = 0.8f, translationY = 0.55f) { group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M8.55 7.3Q12 -3.25 15.35 7.25C15.95 8.95 27.75 6.7 18.45 14.7C17 15.95 23.4 25.45 12.8 19.15C10.55 17.8 2.35 26.6 5.55 15.55C6.25 13.15 -5.2 7.85 6.9 7.95Q8.35 7.9 8.55 7.3ZM8.58 11.5a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM13.18 11.15a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0Z", fill = 1f) } }
            group(scaleX = 0.96f, scaleY = 0.96f, translationX = 0.8f, translationY = 0.55f) { group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M8.55 7.3Q12 -3.25 15.35 7.25C15.95 8.95 27.75 6.7 18.45 14.7C17 15.95 23.4 25.45 12.8 19.15C10.55 17.8 2.35 26.6 5.55 15.55C6.25 13.15 -5.2 7.85 6.9 7.95Q8.35 7.9 8.55 7.3Z", stroke = 1f, width = 1.8f) } }
        }
    }
    val PlayBold: ImageVector by lazy {
        icon("PlayBold") {
            shape("M5.2 5.4C5.15 2.55 7.2 1.8 10.2 3.65L19.55 9.4Q23.25 12 19.55 14.6L10.15 20.45C6.25 22.55 5.05 20.9 5.05 18.1Q4.7 12 5.2 5.4Z", fill = 1f)
            shape("M5.2 5.4C5.15 2.55 7.2 1.8 10.2 3.65L19.55 9.4Q23.25 12 19.55 14.6L10.15 20.45C6.25 22.55 5.05 20.9 5.05 18.1Q4.7 12 5.2 5.4Z", stroke = 1f, width = 1.8f)
        }
    }
    val Global: ImageVector by lazy {
        icon("Global") {
            shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M2.55 11.85Q11.85 13.2 21.6 11.35M11.5 2.5C6.1 5.85 6.65 19.65 11.5 21.5C16.65 20.25 18 5.15 11.5 2.5Z", stroke = 1f, width = 1.9f)
        }
    }
    val Mention: ImageVector by lazy {
        icon("Mention") {
            shape("M2 12C2 5.2 3.35 4.1 11.6 3.95C20.7 3.75 22 4.6 22 11.95C22 19.15 20.8 20.15 12.3 20.15C3.55 20.15 2 19.75 2 12Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M3.65 6.2C12.5 14.95 12.15 14.1 20.3 5.75", stroke = 1f, width = 2.1f)
            shape("M10 14.95l.1 1.85M14.1 14.6l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val Feeds: ImageVector by lazy {
        icon("Feeds") {
            shape("M4.95 6.55Q12.05 5.35 19.15 6.35M8.2 2.95Q12.05 2.4 15.85 2.8", stroke = 1f, width = 1.95f)
            shape("M2.3 15.65C2.45 10.25 3.55 9.45 11.75 9.55C20.65 9.45 21.95 10 21.7 15.35C21.45 20.85 20.4 21.5 11.9 21.55C3.55 21.65 2.15 20.75 2.3 15.65Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M9.5 14.8l.1 1.85M14.55 14.45l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val Flag: ImageVector by lazy {
        icon("Flag") {
            shape("M4 3.1L4.6 21.8", stroke = 1f, width = 2.3f)
            shape("M4 4.65C9.15 .4 13.6 6.95 19.2 3.8C21.05 2.7 20.6 6.8 20.5 11.8C20.45 17.3 9.65 10.15 4.35 14.7Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M9.5 7.65l.1 1.85M13.85 7.3l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val Forbidden: ImageVector by lazy {
        icon("Forbidden") {
            shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M5.65 19L18.8 5.1", stroke = 1f, width = 2.3f)
        }
    }
    val VolumeSlash: ImageVector by lazy {
        icon("VolumeSlash") {
            shape("M2.15 12C2.15 8.8 2.85 8.4 5.65 8.4C7.6 8.4 12.7 -.1 13.1 5.7Q13.75 12 13.05 18.35C12.65 23.65 8.25 15.65 5.75 15.65Q2.05 16 2.15 12Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M17.15 9.25L22 14.35M21.95 9.2L17.2 14.55", stroke = 1f, width = 2.1f)
        }
    }
    val Shield: ImageVector by lazy {
        icon("Shield") {
            shape("M3.3 7.3C3.35 4.5 5.05 5.05 10.65 2.7Q12 2.05 13.45 2.7C19 5.05 20.8 4.25 20.7 7.8C20.5 16.7 14.75 21.5 12.15 21.8C8.9 22.15 2.8 15.15 3.3 7.3Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M9.65 9.95l.1 1.85M14.4 9.6l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val Translate: ImageVector by lazy {
        icon("Translate") {
            shape("M2.3 5.3Q8.55 5.65 15.25 4.95M8.4 2.15L8.55 5M12.45 5.4Q11.35 13.55 2.7 16.6M5.45 9.05Q7.2 12.8 11.55 15.35M13 21.1L16.5 12.9Q17.45 10.9 18.35 12.95L21.85 21M14.35 18.25H20.3", stroke = 1f, width = 2.1f)
        }
    }
    val Language: ImageVector by lazy {
        icon("Language") {
            shape("M11.1 2.25C18.9 1.9 21.75 4.1 21.8 11.1C21.85 18.25 19.65 21.4 12.45 21.7C5.3 22 2.55 20 2.2 12.95C1.85 6.4 4.2 2.6 11.1 2.25Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M7.4 16.85L10.75 8.3Q12.05 5.35 13.25 8.1L16.85 16.7M8.7 13.9L15.1 13.75", stroke = 1f, width = 2.15f)
        }
    }
    val Bookmark: ImageVector by lazy {
        icon("Bookmark") {
            shape("M4.45 18.45C4 3.75 3.95 2.25 12.1 2.25C19.65 2.25 20.3 3.7 19.45 19.4C19.1 25.65 14.35 16.85 11.65 17.55C8.65 18.3 4.6 25.45 4.45 18.45Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M9.55 8.95l.1 1.85M14.5 8.6l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val BookmarkBold: ImageVector by lazy {
        icon("BookmarkBold") {
            shape("M4.45 18.45C4 3.75 3.95 2.25 12.1 2.25C19.65 2.25 20.3 3.7 19.45 19.4C19.1 25.65 14.35 16.85 11.65 17.55C8.65 18.3 4.6 25.45 4.45 18.45ZM8.43 8.95a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0ZM13.38 8.6a1.12 1.12 0 0 1 2.24 0v1.85a1.12 1.12 0 0 1 -2.24 0Z", fill = 1f)
            shape("M4.45 18.45C4 3.75 3.95 2.25 12.1 2.25C19.65 2.25 20.3 3.7 19.45 19.4C19.1 25.65 14.35 16.85 11.65 17.55C8.65 18.3 4.6 25.45 4.45 18.45Z", stroke = 1f, width = 1.8f)
        }
    }
    val Chart: ImageVector by lazy {
        icon("Chart") {
            shape("M2.25 14.2c0 -3.15 4.45 -3.15 4.45 0V19c0 2.9 -4.45 2.9 -4.45 0Z", fill = 0.13f, stroke = 1f, width = 1.85f)
            shape("M9.75 5.05c0 -3.15 4.45 -3.15 4.45 0V19c0 2.9 -4.45 2.9 -4.45 0Z", fill = 0.13f, stroke = 1f, width = 1.85f)
            shape("M17.25 10c0 -3.15 4.45 -3.15 4.45 0V19c0 2.9 -4.45 2.9 -4.45 0Z", fill = 0.13f, stroke = 1f, width = 1.85f)
        }
    }
    val Key: ImageVector by lazy {
        icon("Key") {
            shape("M10.15 9C9.8 4.35 13.65 1.4 17.45 2.6C23.8 4.65 22.6 14.65 14.95 13.95L12 16.9L9.35 16.8L9.15 19.6L7.4 21.4Q2.1 22.2 2.55 19.9L2.7 16.35Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M14.8 7.3a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0Z", fill = 1f)
        }
    }
    val Lock: ImageVector by lazy {
        icon("Lock") {
            shape("M7.5 9.5C6.85 -.45 17.55 -.45 16.75 9.5", stroke = 1f, width = 2.25f)
            shape("M4.05 15.45C4.15 10.65 4.65 9.45 11.75 9.45C19.6 9.45 20.15 10.4 20.05 15.55C19.95 20.7 19.45 21.95 11.8 21.8C4.65 21.65 3.9 20.9 4.05 15.45Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M9.65 14.85l.1 1.85M14.35 14.5l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val UserMinus: ImageVector by lazy {
        icon("UserMinus") {
            shape("M2.9 8.4C2.5 4.7 5.05 2.55 8.6 2.55C12.45 2.55 14.05 5.3 13.8 8.15C13.5 11.45 11.65 13 8 13C4.9 13 3.25 11.55 2.9 8.4Z", fill = 0.13f, stroke = 1f, width = 2f)
            shape("M6.85 7.35l.1 1.85M10.4 7l.1 1.85", stroke = 1f, width = 2.05f)
            shape("M11.35 16.1C7.3 14.75 1.8 16.9 1.95 20.3Q2 21.95 10.5 21.3", fill = 0.13f, stroke = 1f, width = 1.95f)
            shape("M14.95 17.4Q17.5 17.7 22 17.1", stroke = 1f, width = 2.55f)
        }
    }
    val Magic: ImageVector by lazy {
        icon("Magic") {
            group(scaleX = 0.85f, scaleY = 0.85f, translationX = 0.55f, translationY = 3f) { shape("M12 2.6C13.8 2.55 13.2 9.4 20.75 10.75Q23.5 11.7 20.95 12.8C13.8 14.75 14.3 21.6 12 21.65C10.35 21.65 10.75 15.1 3.35 13.35Q.35 12.45 3.25 11.1C10.35 9.3 10.15 3 12 2.6Z", fill = 0.13f, stroke = 1f, width = 2.4f) }
            group(scaleX = 0.85f, scaleY = 0.85f, translationX = 0.55f, translationY = 3f) { shape("M9.95 11.5l.1 1.85M14.3 11.15l.1 1.85", stroke = 1f, width = 2.05f) }
            shape("M18.55 2.1V7.55M15.85 4.8H21.4", stroke = 1f, width = 1.95f)
            shape("M2.45 5.05a1.55 1.55 0 1 0 3.1 0a1.55 1.55 0 1 0 -3.1 0Z", fill = 1f)
        }
    }
    val Danger: ImageVector by lazy {
        icon("Danger") {
            shape("M3.55 14.1C10 -.9 13.55 -1.8 20.6 14.45C22.65 19.15 22 20.85 12 20.85C1.85 20.85 1.25 19.45 3.55 14.1Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M11.8 9L12 13", stroke = 1f, width = 2.35f)
            shape("M10.83 16.65a1.22 1.22 0 1 0 2.44 0a1.22 1.22 0 1 0 -2.44 0Z", fill = 1f)
        }
    }
    val Clock: ImageVector by lazy {
        icon("Clock") {
            shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M11.85 6.65Q11.35 11.55 12.15 12.25L15.6 14.5", stroke = 1f, width = 2.25f)
        }
    }
    val Copy: ImageVector by lazy {
        icon("Copy") {
            shape("M7.15 14.55Q6.9 7.35 14.15 7.35C20.25 7.35 21.8 7.55 21.6 14.7Q21.8 21.85 14.65 21.65Q7 22 7.15 14.55Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M3.5 15.55Q2.1 14.4 2.35 8.4Q2.5 2.55 8.75 2.4Q14 2 15.2 3.6", stroke = 1f, width = 2.1f)
            shape("M12.2 13.75l.1 1.85M16.65 13.4l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val Edit: ImageVector by lazy {
        icon("Edit") {
            shape("M3.9 14.6L15.05 3.65C18.7 .1 23.95 5.5 20.4 9.05L9.2 20.05Q7.55 21.25 3.5 21.6C1.6 21.75 2.8 16.2 3.9 14.6Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M13.6 5.2L18.8 10.25M4.5 14.65Q7.8 15.6 9 19.55", stroke = 1f, width = 2.1f)
        }
    }
    val Trash: ImageVector by lazy {
        icon("Trash") {
            shape("M5.15 6.8C5.8 19.8 5.25 21.85 12.25 21.7C18.25 21.6 18.8 20.25 18.95 6.45Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M2.8 6.7Q11.5 6.9 21.2 6.1M8.9 6.55C8.55 .5 15.35 .65 15.1 6.2", stroke = 1f, width = 2.1f)
            shape("M9.6 12.2l.1 1.85M14.5 11.85l.1 1.85", stroke = 1f, width = 2.05f)
        }
    }
    val Messages: ImageVector by lazy {
        icon("Messages") {
            group(scaleX = 0.75f, scaleY = 0.75f, translationX = 0.55f, translationY = 0.4f) { shape("M2.15 11.5C1.9 5.95 6.5 3.05 12.8 3C18.65 2.95 22.4 5.95 21.95 11.4C21.5 16.8 16.6 19.2 11.2 18.85C8.3 20.95 3 22.9 4.5 19.2C6 15.75 2.35 16.9 2.15 11.5Z", fill = 0.13f, stroke = 1f, width = 2.65f) }
            group(scaleX = 0.75f, scaleY = 0.75f, translationX = 0.55f, translationY = 0.4f) { shape("M8.9 9.8l.1 1.85M15 9.45l.1 1.85", stroke = 1f, width = 2.05f) }
            shape("M19.45 8.9C23 10.95 22.2 15.55 19.55 17.25C18.75 17.75 19.3 19.4 19.6 20.55C19.9 21.9 17.4 21.05 15.35 19.7C13.95 18.8 10.95 20.25 8.65 18.2", stroke = 1f, width = 2.05f)
        }
    }
    val Link: ImageVector by lazy {
        icon("Link") {
            shape("M8.45 12.3Q6.2 12.55 4.35 14.4C-.7 19.8 6.95 25.4 11.8 19.05L14.95 15.85Q17.55 12.65 14.95 10.15", stroke = 1f, width = 2.35f)
            group(rotate = 180f, pivotX = 12f, pivotY = 12f) { shape("M8.45 12.3Q6.2 12.55 4.35 14.4C-.7 19.8 6.95 25.4 11.8 19.05L14.95 15.85Q17.55 12.65 14.95 10.15", stroke = 1f, width = 2.35f) }
        }
    }
    val Tick: ImageVector by lazy {
        icon("Tick") {
            shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M7.25 12.05C11.2 16.75 10.3 17.1 16.9 8.5", stroke = 1f, width = 2.35f)
        }
    }
    val Add: ImageVector by lazy {
        icon("Add") {
            shape("M3.8 12.15Q11.7 12.65 20.2 11.7M11.85 3.85Q11.75 12.55 12.4 20.15", stroke = 1f, width = 2.6f)
        }
    }
    val Hashtag: ImageVector by lazy {
        icon("Hashtag") {
            shape("M9.5 3L6 21M18.1 3L14.5 21M3.8 8.4L21 7.85M2.9 16.45L20 15.95", stroke = 1f, width = 2.45f)
        }
    }
    val QuoteUp: ImageVector by lazy {
        icon("QuoteUp") {
            shape("M9.95 5.55C6 5.25 2.15 10.15 2.2 14.35C2.25 19.45 9.7 19.85 10.05 15.1C10.3 12.25 8.8 11.2 6.5 11.1Q7.2 9.05 9.45 8.05Q10.85 7.25 9.95 5.55Z", fill = 0.13f, stroke = 1f, width = 1.85f)
            group(translationX = 11.7f, translationY = -0.5f) { shape("M9.95 5.55C6 5.25 2.15 10.15 2.2 14.35C2.25 19.45 9.7 19.85 10.05 15.1C10.3 12.25 8.8 11.2 6.5 11.1Q7.2 9.05 9.45 8.05Q10.85 7.25 9.95 5.55Z", fill = 0.13f, stroke = 1f, width = 1.85f) }
        }
    }
    val Server: ImageVector by lazy {
        icon("Server") {
            shape("M2.5 6.7Q2.4 2.75 7.5 2.9L16.9 2.75Q21.5 2.6 21.5 6.65Q21.5 10.55 16.85 10.55L7.3 10.7Q2.5 10.85 2.5 6.7Z", fill = 0.13f, stroke = 1f, width = 1.95f)
            shape("M5.7 6.8a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0Z", fill = 1f)
            shape("M13.75 6.7H17", stroke = 1f, width = 1.9f)
            group(translationY = 10.65f) { shape("M2.5 6.7Q2.4 2.75 7.5 2.9L16.9 2.75Q21.5 2.6 21.5 6.65Q21.5 10.55 16.85 10.55L7.3 10.7Q2.5 10.85 2.5 6.7Z", fill = 0.13f, stroke = 1f, width = 1.95f) }
            group(translationY = 10.65f) { shape("M5.7 6.8a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0Z", fill = 1f) }
            group(translationY = 10.65f) { shape("M13.75 6.7H17", stroke = 1f, width = 1.9f) }
        }
    }
    val Note: ImageVector by lazy {
        icon("Note") {
            shape("M3.6 12Q3.4 3.95 9 4.15L15.15 4.05Q20.95 3.8 20.65 11.1L20.55 15.7Q20.3 21.5 15 21.55L9.05 21.7Q3.15 21.7 3.6 12Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M8 2.25V6.3M16 2.15V6.2M8 11.65L16 11.4M8 16H13", stroke = 1f, width = 2.1f)
        }
    }
    val People: ImageVector by lazy {
        icon("People") {
            shape("M7.7 7.9a4.3 4.3 0 1 1 8.6 0a4.3 4.3 0 1 1 -8.6 0Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M5.85 19Q6 14.8 12 14.8T18.15 19Q18.3 21 12 21T5.85 19Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M4.7 6.7C1.1 6.65 1 12.55 4.8 12.55M4.15 15.55Q1.5 16.4 1.95 19M19.3 6.7C22.9 6.65 23 12.55 19.2 12.55M19.85 15.55Q22.5 16.4 22.05 19", stroke = 1f, width = 1.95f)
        }
    }
    val EyeSlash: ImageVector by lazy {
        icon("EyeSlash") {
            shape("M2.3 10C6.3 18.8 17.75 18 21.7 9.7M5.95 14.45L3.9 17.3M12.05 15.95L12.1 19.35M18 14.2L20.05 17.1M4.5 4.25L19.1 20.45", stroke = 1f, width = 2.1f)
        }
    }
    val Video: ImageVector by lazy {
        icon("Video") {
            shape("M2 12C2 5.2 3.35 4.1 11.6 3.95C20.7 3.75 22 4.6 22 11.95C22 19.15 20.8 20.15 12.3 20.15C3.55 20.15 2 19.75 2 12Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            group(scaleX = 0.525f, scaleY = 0.525f, translationX = 5.7f, translationY = 5.75f) { shape("M5.2 5.4C5.15 2.55 7.2 1.8 10.2 3.65L19.55 9.4Q23.25 12 19.55 14.6L10.15 20.45C6.25 22.55 5.05 20.9 5.05 18.1Q4.7 12 5.2 5.4Z", fill = 1f) }
            group(scaleX = 0.525f, scaleY = 0.525f, translationX = 5.7f, translationY = 5.75f) { shape("M5.2 5.4C5.15 2.55 7.2 1.8 10.2 3.65L19.55 9.4Q23.25 12 19.55 14.6L10.15 20.45C6.25 22.55 5.05 20.9 5.05 18.1Q4.7 12 5.2 5.4Z", stroke = 1f, width = 1.8f) }
        }
    }
    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown") {
            group(rotate = 180f, pivotX = 12f, pivotY = 12f) { shape("M8.95 19.3L9 12.7C6.15 13.05 .65 13.45 4.75 8.8L9.65 3.35Q12 .75 14.45 3.5L19.7 9.25C23 13.5 17.3 12.9 15.2 12.75L15.15 19.3C15.1 22.7 8.95 22.9 8.95 19.3Z", fill = 0.13f, stroke = 1f, width = 2.1f) }
        }
    }
    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            group(rotate = 90f, pivotX = 12f, pivotY = 12f) { shape("M9.25 5.15C18.1 11.75 17.8 12.5 9.3 19.1", stroke = 1f, width = 2.55f) }
        }
    }
    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            group(rotate = -90f, pivotX = 12f, pivotY = 12f) { shape("M9.25 5.15C18.1 11.75 17.8 12.5 9.3 19.1", stroke = 1f, width = 2.55f) }
        }
    }
    val Minus: ImageVector by lazy {
        icon("Minus") {
            shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M7.95 12.15L16.15 11.95", stroke = 1f, width = 2.4f)
        }
    }
    val Brush: ImageVector by lazy {
        icon("Brush") {
            shape("M7.65 13.1C9.5 7.45 20.1 .9 21.35 2.95C22.45 4.8 15.3 14.65 11.55 16.1Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M11.55 16.1C12 21.3 5.45 22.25 2.25 20.6C5.35 19.05 2.85 14.05 7.65 13.1Q10.6 13.05 11.55 16.1Z", fill = 0.13f, stroke = 1f, width = 2.1f)
        }
    }
    val Volume: ImageVector by lazy {
        icon("Volume") {
            shape("M2.15 12C2.15 8.8 2.85 8.4 5.65 8.4C7.6 8.4 12.7 -.1 13.1 5.7Q13.75 12 13.05 18.35C12.65 23.65 8.25 15.65 5.75 15.65Q2.05 16 2.15 12Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M16.6 8.65Q19.4 12 16.6 15.4M19.7 5.5Q24.3 12 19.7 18.45", stroke = 1f, width = 1.95f)
        }
    }
    val CheckBox: ImageVector by lazy {
        icon("CheckBox") {
            shape("M2.35 11.8C2.35 8.4 2.2 4.25 4.3 3.45C6.05 2.8 8.35 4.9 10.05 4.75Q12 4.55 13.95 4.75C15.65 4.9 18.1 2.65 19.8 3.45C21.95 4.45 21.65 8.4 21.65 11.8C21.65 19.05 20.05 21.5 12 21.5C3.95 21.5 2.35 19.05 2.35 11.8ZM6.5 13.45C5.25 11.85 7.5 10.05 8.9 11.55L10.65 13.55C10.9 13.85 11.1 13.85 11.35 13.55L15.75 8.45C17.05 6.9 19.45 8.65 18.15 10.35L12.8 16.8Q11.05 18.9 9.2 16.65Z", fill = 1f)
            shape("M2.35 11.8C2.35 8.4 2.2 4.25 4.3 3.45C6.05 2.8 8.35 4.9 10.05 4.75Q12 4.55 13.95 4.75C15.65 4.9 18.1 2.65 19.8 3.45C21.95 4.45 21.65 8.4 21.65 11.8C21.65 19.05 20.05 21.5 12 21.5C3.95 21.5 2.35 19.05 2.35 11.8Z", stroke = 1f, width = 2f)
        }
    }
    val CheckBoxEmpty: ImageVector by lazy {
        icon("CheckBoxEmpty") {
            shape("M2.35 11.8C2.35 8.4 2.2 4.25 4.3 3.45C6.05 2.8 8.35 4.9 10.05 4.75Q12 4.55 13.95 4.75C15.65 4.9 18.1 2.65 19.8 3.45C21.95 4.45 21.65 8.4 21.65 11.8C21.65 19.05 20.05 21.5 12 21.5C3.95 21.5 2.35 19.05 2.35 11.8Z", fill = 0.07f, stroke = 1f, width = 2.15f)
        }
    }
    val CheckBoxNot: ImageVector by lazy {
        icon("CheckBoxNot") {
            shape("M2.35 11.8C2.35 8.4 2.2 4.25 4.3 3.45C6.05 2.8 8.35 4.9 10.05 4.75Q12 4.55 13.95 4.75C15.65 4.9 18.1 2.65 19.8 3.45C21.95 4.45 21.65 8.4 21.65 11.8C21.65 19.05 20.05 21.5 12 21.5C3.95 21.5 2.35 19.05 2.35 11.8ZM7.65 10.5C6.15 9 8.25 6.95 9.8 8.4L12 10.6L14.25 8.35C15.7 6.9 17.8 9 16.35 10.5L14.1 12.75L16.35 15C17.8 16.5 15.7 18.55 14.2 17.1L12 14.9L9.8 17.1C8.3 18.55 6.15 16.5 7.65 15L9.9 12.75Z", fill = 1f)
            shape("M2.35 11.8C2.35 8.4 2.2 4.25 4.3 3.45C6.05 2.8 8.35 4.9 10.05 4.75Q12 4.55 13.95 4.75C15.65 4.9 18.1 2.65 19.8 3.45C21.95 4.45 21.65 8.4 21.65 11.8C21.65 19.05 20.05 21.5 12 21.5C3.95 21.5 2.35 19.05 2.35 11.8Z", stroke = 1f, width = 2f)
        }
    }
    val RadioOn: ImageVector by lazy {
        icon("RadioOn") {
            shape("M2.4 12a9.6 9.6 0 1 1 19.2 0a9.6 9.6 0 1 1 -19.2 0Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            shape("M7 12a5 5 0 1 0 10 0a5 5 0 1 0 -10 0Z", fill = 1f)
        }
    }
    val RadioOff: ImageVector by lazy {
        icon("RadioOff") {
            shape("M2.4 12a9.6 9.6 0 1 1 19.2 0a9.6 9.6 0 1 1 -19.2 0Z", fill = 0.13f, stroke = 1f, width = 2.1f)
        }
    }
    val SortDown: ImageVector by lazy {
        icon("SortDown") {
            group(rotate = -90f, pivotX = 12f, pivotY = 12f) { shape("M20.9 12Q12.3 12.75 3.45 12M10.5 4.35C.5 11.8 .45 12.15 10.8 19.65", stroke = 1f, width = 2.45f) }
        }
    }
    val SortUp: ImageVector by lazy {
        icon("SortUp") {
            group(rotate = 90f, pivotX = 12f, pivotY = 12f) { shape("M20.9 12Q12.3 12.75 3.45 12M10.5 4.35C.5 11.8 .45 12.15 10.8 19.65", stroke = 1f, width = 2.45f) }
        }
    }
    /** Alo-ha's mark, as on the app icon. */
    val Mark: ImageVector by lazy {
        icon("Mark", size = 100f) {
            group(translationY = 1f) { group(pivotX = 50f, pivotY = 53f) { shape("M29 23C29 11 38 3 50 3C62 3 71 11 71 23C71 34.5 62 43 50 43C43.5 43 38.6 39.9 32.4 39.45C29.4 39.25 25.7 40.05 23.95 40.05C22 40.05 21.45 38.75 22.85 36.95C26.05 32.8 29 28.7 29 23ZM41.3 23a8.7 8.7 0 1 0 17.4 0a8.7 8.7 0 1 0 -17.4 0Z", fill = 1f) } }
            group(translationY = 1f) { group(rotate = 120f, pivotX = 50f, pivotY = 53f) { shape("M29 23C29 11 38 3 50 3C62 3 71 11 71 23C71 34.5 62 43 50 43C43.5 43 38.6 39.9 32.4 39.45C29.4 39.25 25.7 40.05 23.95 40.05C22 40.05 21.45 38.75 22.85 36.95C26.05 32.8 29 28.7 29 23ZM41.3 23a8.7 8.7 0 1 0 17.4 0a8.7 8.7 0 1 0 -17.4 0Z", fill = 1f) } }
            group(translationY = 1f) { group(rotate = 240f, pivotX = 50f, pivotY = 53f) { shape("M29 23C29 11 38 3 50 3C62 3 71 11 71 23C71 34.5 62 43 50 43C43.5 43 38.6 39.9 32.4 39.45C29.4 39.25 25.7 40.05 23.95 40.05C22 40.05 21.45 38.75 22.85 36.95C26.05 32.8 29 28.7 29 23ZM41.3 23a8.7 8.7 0 1 0 17.4 0a8.7 8.7 0 1 0 -17.4 0Z", fill = 1f) } }
        }
    }
}
