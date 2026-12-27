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
    ImageVector.Builder(
        name, 24.dp, 24.dp, size, size,
        // Navigation follows reading order. Playback, logos and physical directions stay fixed.
        autoMirror = name == "ArrowLeft" || name == "ArrowRight",
    ).apply(draw).build()

/** One SVG path; [fill] and [stroke] are how opaque each is (0 leaves it out), so an icon keeps its tones in any tint. [color] is for a logo in its own colors. */
internal fun ImageVector.Builder.shape(d: String, fill: Float = 0f, stroke: Float = 0f, width: Float = 0f, color: Long? = null) {
    val ink = color?.let { SolidColor(Color(it)) } ?: ink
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
            shape("M4 11.4C.7 11.6 1.35 9.1 4.4 7.75L9.75 3.85Q12.05 2.05 14.45 3.75L20.55 8.3Q23.75 11.4 20 11.4L19.65 17.5Q19.55 21.5 15.65 21.15H8.25Q4.3 21.45 4.25 17Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M9.1 21V17.45C9.1 13.1 14.9 13.1 14.9 17.45V21", stroke = 1f, width = 2.15f)
            group(scaleX = 0.3021f, scaleY = 0.3021f, translationX = 8.375f, translationY = 5.625f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
        }
    }
    val HomeBold: ImageVector by lazy {
        icon("HomeBold") {
            shape("M4 11.4C.7 11.6 1.35 9.1 4.4 7.75L9.75 3.85Q12.05 2.05 14.45 3.75L20.55 8.3Q23.75 11.4 20 11.4L19.65 17.5Q19.55 21.5 15.65 21.15H15.45V17.2C15.45 12.1 8.55 12.1 8.55 17.25V21.15H8.25Q4.3 21.45 4.25 17ZM10.8 8C10.7 5.3 13.6 5.3 13.3 8C15.9 6.9 16.65 10.15 14.05 10.3C15.8 12.35 12.85 13.65 12 11.55C10.75 13.45 8.3 12 9.95 10.2C7.55 9.95 8.45 6.85 10.8 8Z", fill = 1f)
            shape("M4 11.4C.7 11.6 1.35 9.1 4.4 7.75L9.75 3.85Q12.05 2.05 14.45 3.75L20.55 8.3Q23.75 11.4 20 11.4L19.65 17.5Q19.55 21.5 15.65 21.15H15.45V17.2C15.45 12.1 8.55 12.1 8.55 17.25V21.15H8.25Q4.3 21.45 4.25 17Z", stroke = 1f, width = 1.86f)
        }
    }
    val Search: ImageVector by lazy {
        icon("Search") {
            shape("M2.1 10.05a8.05 8.05 0 1 0 16.1 0a8.05 8.05 0 1 0 -16.1 0Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M2.85 11.55C8.45 13.9 8.65 7.45 12.35 8Q14.65 8.5 14.4 10.5M16 15.65L21.3 21.05", stroke = 1f, width = 2.35f)
        }
    }
    val SearchBold: ImageVector by lazy {
        icon("SearchBold") {
            shape("M2.07 10.05a8.08 8.08 0 1 0 16.16 0a8.08 8.08 0 1 0 -16.16 0ZM4.4 10.7C6.95 11.25 7.75 10.15 9.25 8.5C12.55 4.9 16.35 7.6 15.45 10.6C15.05 11.9 13.45 11.75 13.1 10.65C12.9 9.2 11.9 9 10.8 10.45C9.15 12.8 6.85 14.1 4.05 12.95C2.65 12.4 2.85 10.4 4.4 10.7Z", fill = 1f)
            shape("M2.07 10.05a8.08 8.08 0 1 0 16.16 0a8.08 8.08 0 1 0 -16.16 0Z", stroke = 1f, width = 1.86f)
            shape("M16 15.65L21 20.8", stroke = 1f, width = 3.7f)
        }
    }
    val AddSquare: ImageVector by lazy {
        icon("AddSquare") {
            group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM10.76 7.95A1.22 1.22 0 0 1 13.2 7.95V10.7H15.95A1.22 1.22 0 0 1 15.95 13.14H13.2V15.95A1.22 1.22 0 0 1 10.76 15.95V13.14H8.05A1.22 1.22 0 0 1 8.05 10.7H10.76Z", fill = 1f) }
            group(rotate = -7f, pivotX = 12f, pivotY = 12f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2Z", stroke = 1f, width = 1.35f) }
        }
    }
    val AddSquareBold: ImageVector by lazy {
        icon("AddSquareBold") {
            group(rotate = 6f, pivotX = 12f, pivotY = 12f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM10.65 8.25A1.35 1.35 0 0 1 13.35 8.25V10.65H15.75A1.35 1.35 0 0 1 15.75 13.35H13.35V15.75A1.35 1.35 0 0 1 10.65 15.75V13.35H8.25A1.35 1.35 0 0 1 8.25 10.65H10.65Z", fill = 1f) }
            group(rotate = 6f, pivotX = 12f, pivotY = 12f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2Z", stroke = 1f, width = 2.15f) }
        }
    }
    val Notification: ImageVector by lazy {
        icon("Notification") {
            group(rotate = 9f, pivotX = 12f, pivotY = 12f) { shape("M3.15 14.5C6.85 10.4 3.1 3.05 11.9 3.05C20.25 3.05 17.65 11.3 20.85 14.35C23.2 16.6 20 17.95 16.3 16.95C11.4 15.5 10.25 19.15 4.8 17.5Q1.3 16.45 3.15 14.5Z", fill = 0.125f, stroke = 1f, width = 2.05f) }
            group(rotate = 9f, pivotX = 12f, pivotY = 12f) { shape("M9.6 9.25v1.65M14.45 9.25v1.65", stroke = 1f, width = 2.05f) }
            group(rotate = 9f, pivotX = 12f, pivotY = 12f) { shape("M10.35 20.7a1.95 1.95 0 1 0 3.9 0a1.95 1.95 0 1 0 -3.9 0Z", fill = 1f) }
        }
    }
    val NotificationBold: ImageVector by lazy {
        icon("NotificationBold") {
            group(rotate = 9f, pivotX = 12f, pivotY = 12f) { shape("M3.15 14.5C6.85 10.4 3.1 3.05 11.9 3.05C20.25 3.05 17.65 11.3 20.85 14.35C23.2 16.6 20 17.95 16.3 16.95C11.4 15.5 10.25 19.15 4.8 17.5Q1.3 16.45 3.15 14.5ZM8.5 9.2a1.1 1.1 0 1 1 2.2 0v1.65a1.1 1.1 0 1 1 -2.2 0ZM13.35 9.2a1.1 1.1 0 1 1 2.2 0v1.65a1.1 1.1 0 1 1 -2.2 0Z", fill = 1f) }
            group(rotate = 9f, pivotX = 12f, pivotY = 12f) { shape("M3.15 14.5C6.85 10.4 3.1 3.05 11.9 3.05C20.25 3.05 17.65 11.3 20.85 14.35C23.2 16.6 20 17.95 16.3 16.95C11.4 15.5 10.25 19.15 4.8 17.5Q1.3 16.45 3.15 14.5Z", stroke = 1f, width = 1.86f) }
            group(rotate = 9f, pivotX = 12f, pivotY = 12f) { shape("M10.18 20.7a2.12 2.12 0 1 0 4.24 0a2.12 2.12 0 1 0 -4.24 0Z", fill = 1f) }
        }
    }
    val User: ImageVector by lazy {
        icon("User") {
            shape("M12.3 3.7C6.7 3.15 2.1 7.1 2.1 12.8C2.1 18.05 5.9 21.55 11.8 21.5C17.4 21.45 21.6 18.5 21.15 11.6", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M8.2 11.8v1.65M13.95 11.8v1.65", stroke = 1f, width = 2.05f)
            shape("M8.4 16.05q2.85 3.6 5.7 0", stroke = 1f, width = 1.9f)
            group(scaleX = 0.4437f, scaleY = 0.4437f, translationX = 13.025f, translationY = 0.175f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
        }
    }
    val UserBold: ImageVector by lazy {
        icon("UserBold") {
            shape("M12.3 3.7C6.7 3.15 2.1 7.1 2.1 12.8C2.1 18.05 5.9 21.55 11.8 21.5C17.4 21.45 21.6 18.5 21.15 11.6Q12.5 12.1 12.3 3.7ZM7.05 10.75a1.1 1.1 0 1 1 2.2 0v1.65a1.1 1.1 0 1 1 -2.2 0ZM12.6 10.75a1.1 1.1 0 1 1 2.2 0v1.65a1.1 1.1 0 1 1 -2.2 0ZM7.55 16.65C6.65 15.1 8.25 14 9.3 15.25Q11.2 17.95 13.25 15.3C14.35 14 15.85 15.3 14.9 16.7C12.65 19.65 9.65 19.65 7.55 16.65Z", fill = 1f)
            shape("M12.3 3.7C6.7 3.15 2.1 7.1 2.1 12.8C2.1 18.05 5.9 21.55 11.8 21.5C17.4 21.45 21.6 18.5 21.15 11.6", stroke = 1f, width = 1.86f)
            group(scaleX = 0.4437f, scaleY = 0.4437f, translationX = 13.025f, translationY = 0.175f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
        }
    }
    val UserAdd: ImageVector by lazy {
        icon("UserAdd") {
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M2.45 13.1C1.9 7.5 6.1 2.6 11.8 2.5C18.65 2.35 21.2 6.7 21.6 11.1C22.05 17.4 18.5 21.25 12 21.5C6.85 21.65 3 18.6 2.45 13.1Z", fill = 0.125f, stroke = 1f, width = 2.05f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M3.8 8.45C10.15 12.25 11.7 2.9 19.55 6.95", stroke = 1f, width = 2.15f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M9.3 11.65v1.65M14.6 11.65v1.65", stroke = 1f, width = 2.05f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M9.6 16.25q2.85 3.6 5.7 0", stroke = 1f, width = 1.9f) }
            shape("M11.1 16.55C7.45 14.85 2.6 17.15 2.3 20.4Q2.4 21.7 10 21.05", stroke = 1f, width = 2.05f)
            shape("M14.45 17.5H21.8M18.15 13.85V21.15", stroke = 1f, width = 2.4f)
        }
    }
    val Accounts: ImageVector by lazy {
        icon("Accounts") {
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M2.45 13.1C1.9 7.5 6.1 2.6 11.8 2.5C18.65 2.35 21.2 6.7 21.6 11.1C22.05 17.4 18.5 21.25 12 21.5C6.85 21.65 3 18.6 2.45 13.1Z", fill = 0.125f, stroke = 1f, width = 2.05f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M3.8 8.45C10.15 12.25 11.7 2.9 19.55 6.95", stroke = 1f, width = 2.15f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M9.3 11.65v1.65M14.6 11.65v1.65", stroke = 1f, width = 2.05f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M9.6 16.25q2.85 3.6 5.7 0", stroke = 1f, width = 1.9f) }
            shape("M2 20Q2.1 15.7 8.1 15.7Q14.45 15.7 14.65 20Q14.9 21.6 8.4 21.6T2 20Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M17 4.7C22.2 4.4 22.4 12 17.05 12.65M17.35 16Q22 16.4 22 19.35Q22 20.35 18.05 20.5", stroke = 1f, width = 2.15f)
        }
    }
    val Heart: ImageVector by lazy {
        icon("Heart") {
            group(rotate = -10f, pivotX = 12f, pivotY = 12f) { shape("M12 6.8C6.6-1.3 -2.55 6.75 4.6 15.05C5.85 16.5 10.05 21.1 12 21.1C14.65 21.1 21.5 14.3 21.75 9.65C22.15 3.35 15.75 1.55 12 6.8Z", fill = 0.125f, stroke = 1f, width = 2.05f) }
            group(rotate = -10f, pivotX = 12f, pivotY = 12f) { shape("M7.45 11.05Q9 8.35 10.35 11.05M13.65 11.05Q15.1 8.35 16.55 11.05M10.85 13.85Q12 15.8 13.15 13.85", stroke = 1f, width = 1.8f) }
        }
    }
    val HeartBold: ImageVector by lazy {
        icon("HeartBold") {
            group(rotate = -10f, pivotX = 12f, pivotY = 12f) { shape("M12 6.8C6.6-1.3 -2.55 6.75 4.6 15.05C5.85 16.5 10.05 21.1 12 21.1C14.65 21.1 21.5 14.3 21.75 9.65C22.15 3.35 15.75 1.55 12 6.8ZM6.4 10C8 7.25 11.85 9.8 10.6 11.25Q10 11.9 9.2 11Q8.65 10.4 7.9 11.15C7.2 12 5.75 11.3 6.4 10ZM13.15 10C15 7 18.5 9.65 17.5 11.2Q16.9 12 16 11Q15.35 10.2 14.7 11.15C13.9 12 12.5 11.2 13.15 10ZM9.9 14C9.25 12.95 10.7 12.3 11.3 13.2Q12 14.4 12.7 13.2C13.4 12.2 14.8 13.15 14.1 14.15Q12 17.15 9.9 14Z", fill = 1f) }
            group(rotate = -10f, pivotX = 12f, pivotY = 12f) { shape("M12 6.8C6.6-1.3 -2.55 6.75 4.6 15.05C5.85 16.5 10.05 21.1 12 21.1C14.65 21.1 21.5 14.3 21.75 9.65C22.15 3.35 15.75 1.55 12 6.8Z", stroke = 1f, width = 1.86f) }
        }
    }
    val Message: ImageVector by lazy {
        icon("Message") {
            shape("M2 11C2 5.4 6.6 2.7 12.5 2.7C18 2.7 22 5.85 22 10.85C22 16.9 17.55 19.1 12.15 19.1C10.75 19.1 9.1 21.35 5 21.65C3.5 21.85 5.6 18.25 4.8 17.25C2.9 15.55 2 13.75 2 11Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M6.1 11.8C10.95 15.25 12.8 6.55 17.75 10.35", stroke = 1f, width = 2.25f)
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
            shape("M1.85 12.65a2.15 2.15 0 1 0 4.3 0a2.15 2.15 0 1 0 -4.3 0Z", fill = 1f)
            group(scaleX = 0.3458f, scaleY = 0.3458f, translationX = 7.85f, translationY = 7.15f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
            shape("M17.85 12.65a2.15 2.15 0 1 0 4.3 0a2.15 2.15 0 1 0 -4.3 0Z", fill = 1f)
        }
    }
    val PictureFrame: ImageVector by lazy {
        icon("PictureFrame") {
            shape("M2 12C2 5.2 3.35 4.1 11.6 3.95C20.7 3.75 22 4.6 22 11.95C22 19.15 20.8 20.15 12.3 20.15C3.55 20.15 2 19.75 2 12Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M11 14.25Q11 10.75 15.35 10.75T19.7 14.25T15.35 17.7T11 14.25Z", fill = 1f)
            shape("M4.4 9.25Q7.85 9.85 9.1 7.4", stroke = 1f, width = 1.8f)
        }
    }
    val Maximize: ImageVector by lazy {
        icon("Maximize") {
            shape("M3 9Q2 2 9 3M15 3Q22 2 21 9M3 15Q2 22 9 21M15 21Q22 22 21 15", stroke = 1f, width = 2.35f)
        }
    }
    val Setting: ImageVector by lazy {
        icon("Setting") {
            group(rotate = -5f, pivotX = 12f, pivotY = 12f) { shape("M8 6.2C8 -0.1 16.5 .55 16.05 6.3C21.65 4.15 24.6 11.2 19.05 13.65C23.5 18.75 16.6 24.35 12 19.25C7.4 24.35 .55 18.6 5 13.65C-.55 11.2 2.05 4.25 8 6.2Z", fill = 0.125f, stroke = 1f, width = 2.05f) }
            group(rotate = -5f, pivotX = 12f, pivotY = 12f) { shape("M8.75 12.1a3.25 3.25 0 1 0 6.5 0a3.25 3.25 0 1 0 -6.5 0Z", fill = 0.125f, stroke = 1f, width = 2.2f) }
        }
    }
    val Filter: ImageVector by lazy {
        icon("Filter") {
            shape("M2.1 7.2Q3.3 7.55 5.2 7.3M13.25 7.05Q18 6.2 21.8 6.95M2.2 17Q6 17.9 11.5 16.85M18.2 16.9H21.85", stroke = 1f, width = 2.05f)
            group(scaleX = 0.4333f, scaleY = 0.4333f, translationX = 4f, translationY = 1.9f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
            shape("M11.75 16.85a3.1 3.1 0 1 0 6.2 0a3.1 3.1 0 1 0 -6.2 0Z", fill = 0.125f, stroke = 1f, width = 2.05f)
        }
    }
    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            shape("M2.9 10.35C3.25 3.15 12.95 -.8 19.2 6.45Q22.65 9.55 15.4 8M20.95 13.65C20.25 20.85 11.4 24.55 4.95 17.65Q1.35 14.15 8.4 15.9M20.15 7.5Q20.95 5.25 20 3M3.9 16.65Q3.15 18.4 3.85 21", stroke = 1f, width = 2.15f)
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
            shape("M12.1 4Q2 3.4 2 11.95T12 20Q22.6 20.6 21.8 11.95", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M5.9 9.1a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0Z", fill = 1f)
            shape("M3 14.65C7.45 17.3 9.85 12.2 13.15 13.55C16 14.65 17 16.6 21.05 13.15M15.25 5.8L21.95 5.65M18.65 2.4V9.05", stroke = 1f, width = 2f)
        }
    }
    val Gallery: ImageVector by lazy {
        icon("Gallery") {
            shape("M2 12C2 5.2 3.35 4.1 11.6 3.95C20.7 3.75 22 4.6 22 11.95C22 19.15 20.8 20.15 12.3 20.15C3.55 20.15 2 19.75 2 12Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M6.14 9.15a1.96 1.96 0 1 0 3.92 0a1.96 1.96 0 1 0 -3.92 0Z", fill = 1f)
            shape("M3 14.65C7.45 17.3 9.85 12.2 13.15 13.55C16 14.65 17 16.6 21.05 13.15", stroke = 1f, width = 2f)
        }
    }
    val Eye: ImageVector by lazy {
        icon("Eye") {
            shape("M2.2 11.15C6.55 2.15 18.25 2.35 21.8 11.4Q22.1 12 21.7 12.85C16.5 21.6 6.1 21.35 2.25 12.95Q1.8 12 2.2 11.15Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            group(scaleX = 0.4354f, scaleY = 0.4354f, translationX = 6.775f, translationY = 6.775f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
        }
    }
    val Blur: ImageVector by lazy {
        icon("Blur") {
            shape("M1.6 3.7a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0 -4.2 0Z", fill = 1f)
            shape("M1.6 9.2a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0 -4.2 0Z", fill = 1f)
            shape("M1.6 14.7a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0 -4.2 0Z", fill = 1f)
            shape("M1.6 20.2a2.1 2.1 0 1 0 4.2 0a2.1 2.1 0 1 0 -4.2 0Z", fill = 1f)
            shape("M7.35 4.3a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M7.35 9.8a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M7.35 15.3a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M7.35 20.8a1.85 1.85 0 1 0 3.7 0a1.85 1.85 0 1 0 -3.7 0Z", fill = 1f)
            shape("M13.22 3.2a1.48 1.48 0 1 0 2.96 0a1.48 1.48 0 1 0 -2.96 0Z", fill = 1f)
            shape("M13.22 8.7a1.48 1.48 0 1 0 2.96 0a1.48 1.48 0 1 0 -2.96 0Z", fill = 1f)
            shape("M13.22 14.2a1.48 1.48 0 1 0 2.96 0a1.48 1.48 0 1 0 -2.96 0Z", fill = 1f)
            shape("M13.22 19.7a1.48 1.48 0 1 0 2.96 0a1.48 1.48 0 1 0 -2.96 0Z", fill = 1f)
            shape("M19.15 3.8a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0Z", fill = 1f)
            shape("M19.15 9.3a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0Z", fill = 1f)
            shape("M19.15 14.8a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0Z", fill = 1f)
            shape("M19.15 20.3a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0Z", fill = 1f)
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
            shape("M2.25 12.8C2 6.1 6.6 2.1 12.8 2.25C19.2 2.4 22.05 6.8 21.65 12.4C21.25 18.75 17.7 22.1 10.85 21.7C5.3 21.4 2.45 18.05 2.25 12.8Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M2.65 12C8.6 15.9 15 8.7 21.35 11.9M11.85 2.45C5.6 5.7 6.1 18.55 11.95 21.55C17.95 18.3 18.15 5.15 11.85 2.45Z", stroke = 1f, width = 1.9f)
        }
    }
    val Mention: ImageVector by lazy {
        icon("Mention") {
            shape("M2 12C2 5.2 3.35 4.1 11.6 3.95C20.7 3.75 22 4.6 22 11.95C22 19.15 20.8 20.15 12.3 20.15C3.55 20.15 2 19.75 2 12Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M3.65 6.2Q7.95 10.1 8.85 10.25M15.15 10.25Q17.55 9.2 20.3 5.75", stroke = 1f, width = 2.15f)
            group(scaleX = 0.4021f, scaleY = 0.4021f, translationX = 7.175f, translationY = 8.275f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
        }
    }
    val Feeds: ImageVector by lazy {
        icon("Feeds") {
            shape("M5.15 6.6Q11.2 5.8 19 6.45M8.4 2.75Q12 2.35 15.9 2.65", stroke = 1f, width = 2.05f)
            shape("M2.25 15.6C2.3 10.25 3.55 9.8 11.6 9.8C20.05 9.8 21.75 10.1 21.75 15.75C21.75 20.8 20.65 21.55 11.8 21.55C3.8 21.55 2.25 20.8 2.25 15.6Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M6.2 16.2C10.7 19.6 13.25 11.9 17.9 15.4", stroke = 1f, width = 2f)
        }
    }
    val Flag: ImageVector by lazy {
        icon("Flag") {
            shape("M4 3.1L4.6 21.8", stroke = 1f, width = 2.3f)
            shape("M4 4.65C9.15 .4 13.6 6.95 19.2 3.8C21.05 2.7 20.6 6.8 20.5 11.8C20.45 17.3 9.65 10.15 4.35 14.7Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            group(scaleX = 0.35f, scaleY = 0.35f, translationX = 7.65f, translationY = 4.6f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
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
            shape("M3.3 7.3C3.35 4.5 5.05 5.05 10.65 2.7Q12 2.05 13.45 2.7C19 5.05 20.8 4.25 20.7 7.8C20.5 16.7 14.75 21.5 12.15 21.8C8.9 22.15 2.8 15.15 3.3 7.3Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            group(scaleX = 0.4375f, scaleY = 0.4375f, translationX = 6.75f, translationY = 6.15f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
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
            shape("M4.45 18.45C4 3.75 3.95 2.25 12.1 2.25C19.65 2.25 20.3 3.7 19.45 19.4C19.1 25.65 14.35 16.85 11.65 17.55C8.65 18.3 4.6 25.45 4.45 18.45Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            group(scaleX = 0.425f, scaleY = 0.425f, translationX = 6.9f, translationY = 4.85f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
        }
    }
    val BookmarkBold: ImageVector by lazy {
        icon("BookmarkBold") {
            shape("M4.45 18.45C4 3.75 3.95 2.25 12.1 2.25C19.65 2.25 20.3 3.7 19.45 19.4C19.1 25.65 14.35 16.85 11.65 17.55C8.65 18.3 4.6 25.45 4.45 18.45ZM10.45 8.3C10.2 5 13.9 5 13.7 8.3C16.95 7.2 17.2 11.07 14.6 11.2C16.6 13.9 13.2 15 12 12.65C10.7 15 7.25 13.5 9.45 11.1C6.1 10.55 7.8 6.65 10.45 8.3Z", fill = 1f)
            shape("M4.45 18.45C4 3.75 3.95 2.25 12.1 2.25C19.65 2.25 20.3 3.7 19.45 19.4C19.1 25.65 14.35 16.85 11.65 17.55C8.65 18.3 4.6 25.45 4.45 18.45Z", stroke = 1f, width = 1.86f)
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
            shape("M4.05 15.45C4.15 10.65 4.65 9.45 11.75 9.45C19.6 9.45 20.15 10.4 20.05 15.55C19.95 20.7 19.45 21.95 11.8 21.8C4.65 21.65 3.9 20.9 4.05 15.45Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            group(scaleX = 0.3937f, scaleY = 0.3937f, translationX = 7.275f, translationY = 10.875f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
        }
    }
    val UserMinus: ImageVector by lazy {
        icon("UserMinus") {
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M2.45 13.1C1.9 7.5 6.1 2.6 11.8 2.5C18.65 2.35 21.2 6.7 21.6 11.1C22.05 17.4 18.5 21.25 12 21.5C6.85 21.65 3 18.6 2.45 13.1Z", fill = 0.125f, stroke = 1f, width = 2.05f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M3.8 8.45C10.15 12.25 11.7 2.9 19.55 6.95", stroke = 1f, width = 2.15f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M9.3 11.65v1.65M14.6 11.65v1.65", stroke = 1f, width = 2.05f) }
            group(scaleX = 0.5458f, scaleY = 0.5458f, translationX = 2.15f, translationY = 1.25f) { shape("M9.6 16.25q2.85 3.6 5.7 0", stroke = 1f, width = 1.9f) }
            shape("M11.1 16.55C7.45 14.85 2.6 17.15 2.3 20.4Q2.4 21.7 10 21.05", stroke = 1f, width = 2.05f)
            shape("M14.45 17.5H21.8", stroke = 1f, width = 2.5f)
        }
    }
    val Magic: ImageVector by lazy {
        icon("Magic") {
            group(scaleX = 0.8958f, scaleY = 0.8958f, translationX = -0.65f, translationY = 2.85f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
            shape("M19 2.05V7.35M16.35 4.7H21.65", stroke = 1f, width = 1.9f)
            shape("M2.6 4.75a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0Z", fill = 1f)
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
            shape("M5.15 6.8C5.8 19.8 5.25 21.85 12.25 21.7C18.25 21.6 18.8 20.25 18.95 6.45Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M2.8 6.7Q11.5 6.9 21.2 6.1M8.9 6.55C8.55 .5 15.35 .65 15.1 6.2", stroke = 1f, width = 2.15f)
            shape("M5.75 13.55C10.15 16.7 13.1 10.2 18.4 13.3", stroke = 1f, width = 1.95f)
        }
    }
    val Messages: ImageVector by lazy {
        icon("Messages") {
            group(scaleX = 0.75f, scaleY = 0.75f, translationX = 0.55f, translationY = 0.3f) { shape("M2 11C2 5.4 6.6 2.7 12.5 2.7C18 2.7 22 5.85 22 10.85C22 16.9 17.55 19.1 12.15 19.1C10.75 19.1 9.1 21.35 5 21.65C3.5 21.85 5.6 18.25 4.8 17.25C2.9 15.55 2 13.75 2 11Z", fill = 0.125f, stroke = 1f, width = 2.65f) }
            group(scaleX = 0.75f, scaleY = 0.75f, translationX = 0.55f, translationY = 0.3f) { shape("M8.9 9.9v1.65M15 9.9v1.65", stroke = 1f, width = 2.05f) }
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
            shape("M3.6 12Q3.4 3.95 9 4.15L15.15 4.05Q20.95 3.8 20.65 11.1L20.55 15.7Q20.3 21.5 15 21.55L9.05 21.7Q3.15 21.7 3.6 12Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M8 2.25V6.3M16 2.15V6.2M7.75 11.55Q11.65 9.15 16 11.55M7.8 15.55Q10.45 14 13.4 15.55", stroke = 1f, width = 2f)
        }
    }
    val People: ImageVector by lazy {
        icon("People") {
            shape("M7.65 7.8a4.35 4.35 0 1 0 8.7 0a4.35 4.35 0 1 0 -8.7 0Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M8.2 7.4Q10.1 8.5 12.1 6.85Q14.1 5.25 15.7 6.55", stroke = 1f, width = 1.55f)
            shape("M5.85 19Q6 14.8 12 14.8T18.15 19Q18.3 21 12 21T5.85 19Z", fill = 0.125f, stroke = 1f, width = 2.05f)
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
            shape("M2 12C2 5.2 3.35 4.1 11.6 3.95C20.7 3.75 22 4.6 22 11.95C22 19.15 20.8 20.15 12.3 20.15C3.55 20.15 2 19.75 2 12Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            group(scaleX = 0.5271f, scaleY = 0.5271f, translationX = 5.775f, translationY = 5.525f) { shape("M5.2 5.4C5.15 2.55 7.2 1.8 10.2 3.65L19.55 9.4Q23.25 12 19.55 14.6L10.15 20.45C6.25 22.55 5.05 20.9 5.05 18.1Q4.7 12 5.2 5.4Z", fill = 1f) }
            group(scaleX = 0.5271f, scaleY = 0.5271f, translationX = 5.775f, translationY = 5.525f) { shape("M5.2 5.4C5.15 2.55 7.2 1.8 10.2 3.65L19.55 9.4Q23.25 12 19.55 14.6L10.15 20.45C6.25 22.55 5.05 20.9 5.05 18.1Q4.7 12 5.2 5.4Z", stroke = 1f, width = 1.8f) }
            shape("M5.6 15.1Q6.65 15.95 7.65 15.65M16.75 15.4Q18.15 15.15 18.6 14.5", stroke = 1f, width = 1.65f)
        }
    }
    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown") {
            group(rotate = 180f, pivotX = 12f, pivotY = 12f) { shape("M8.95 19.3L9 12.7C6.15 13.05 .65 13.45 4.75 8.8L9.65 3.35Q12 .75 14.45 3.5L19.7 9.25C23 13.5 17.3 12.9 15.2 12.75L15.15 19.3C15.1 22.7 8.95 22.9 8.95 19.3Z", fill = 0.13f, stroke = 1f, width = 2.1f) }
        }
    }
    val ArrowDownBold: ImageVector by lazy {
        icon("ArrowDownBold") {
            group(rotate = 180f, pivotX = 12f, pivotY = 12f) { shape("M8.95 19.3L9 12.7C6.15 13.05 .65 13.45 4.75 8.8L9.65 3.35Q12 .75 14.45 3.5L19.7 9.25C23 13.5 17.3 12.9 15.2 12.75L15.15 19.3C15.1 22.7 8.95 22.9 8.95 19.3Z", fill = 1f, stroke = 1f, width = 1.8f) }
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
            shape("M7.65 13.1C9.5 7.45 20.1 .9 21.35 2.95C22.45 4.8 15.3 14.65 11.55 16.1Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M11.55 16.1C12 21.3 5.45 22.25 2.25 20.6C5.35 19.05 2.85 14.05 7.65 13.1Q10.6 13.05 11.55 16.1Z", fill = 1f)
            shape("M11.55 16.1C12 21.3 5.45 22.25 2.25 20.6C5.35 19.05 2.85 14.05 7.65 13.1", stroke = 1f, width = 1.85f)
            shape("M1.45 11.4a1.65 1.65 0 1 0 3.3 0a1.65 1.65 0 1 0 -3.3 0Z", fill = 1f)
        }
    }
    val Volume: ImageVector by lazy {
        icon("Volume") {
            shape("M2.15 12C2.15 8.8 2.85 8.4 5.65 8.4C7.6 8.4 12.7 -.1 13.1 5.7Q13.75 12 13.05 18.35C12.65 23.65 8.25 15.65 5.75 15.65Q2.05 16 2.15 12Z", fill = 0.125f, stroke = 1f, width = 2.05f)
            shape("M16.85 8.7Q19.35 12.15 16.7 15.45M19.4 5.6Q24.2 11.8 19.55 18.5", stroke = 1f, width = 1.95f)
        }
    }
    val CheckBox: ImageVector by lazy {
        icon("CheckBox") {
            shape("M2.35 12C2.35 3.15 4.35 1.45 11.1 2.85C15.65 3.8 21.5 -1.35 21.6 10.5C21.65 20.25 20.2 22.25 12 21.25C6.9 20.65 2.35 24.95 2.35 12ZM6.5 13.45C5.25 11.85 7.5 10.05 8.9 11.55L10.65 13.55C10.9 13.85 11.1 13.85 11.35 13.55L15.75 8.45C17.05 6.9 19.45 8.65 18.15 10.35L12.8 16.8Q11.05 18.9 9.2 16.65Z", fill = 1f)
            shape("M2.35 12C2.35 3.15 4.35 1.45 11.1 2.85C15.65 3.8 21.5 -1.35 21.6 10.5C21.65 20.25 20.2 22.25 12 21.25C6.9 20.65 2.35 24.95 2.35 12Z", stroke = 1f, width = 2.05f)
        }
    }
    val CheckBoxEmpty: ImageVector by lazy {
        icon("CheckBoxEmpty") {
            shape("M2.35 12C2.35 3.15 4.35 1.45 11.1 2.85C15.65 3.8 21.5 -1.35 21.6 10.5C21.65 20.25 20.2 22.25 12 21.25C6.9 20.65 2.35 24.95 2.35 12Z", fill = 0.075f, stroke = 1f, width = 2.1f)
        }
    }
    val CheckBoxNot: ImageVector by lazy {
        icon("CheckBoxNot") {
            shape("M2.35 12C2.35 3.15 4.35 1.45 11.1 2.85C15.65 3.8 21.5 -1.35 21.6 10.5C21.65 20.25 20.2 22.25 12 21.25C6.9 20.65 2.35 24.95 2.35 12ZM7.65 10.5C6.15 9 8.25 6.95 9.8 8.4L12 10.6L14.25 8.35C15.7 6.9 17.8 9 16.35 10.5L14.1 12.75L16.35 15C17.8 16.5 15.7 18.55 14.2 17.1L12 14.9L9.8 17.1C8.3 18.55 6.15 16.5 7.65 15L9.9 12.75Z", fill = 1f)
            shape("M2.35 12C2.35 3.15 4.35 1.45 11.1 2.85C15.65 3.8 21.5 -1.35 21.6 10.5C21.65 20.25 20.2 22.25 12 21.25C6.9 20.65 2.35 24.95 2.35 12Z", stroke = 1f, width = 2.05f)
        }
    }
    val RadioOn: ImageVector by lazy {
        icon("RadioOn") {
            shape("M2.4 12a9.6 9.6 0 1 1 19.2 0a9.6 9.6 0 1 1 -19.2 0Z", fill = 0.13f, stroke = 1f, width = 2.1f)
            group(scaleX = 0.5583f, scaleY = 0.5583f, translationX = 5.3f, translationY = 5.3f) { shape("M8.35 7.2C8.25 .15 17.15 .4 16 7.4C22.75 4.55 25.35 13.25 18.25 14.65C23.15 20.35 15.25 25.1 11.85 18.5C8.15 25.05 .6 19.6 5.65 14.25C-1.4 12.45 1.9 4.3 8.35 7.2ZM9.55 12a2.45 2.45 0 1 0 4.9 0a2.45 2.45 0 1 0 -4.9 0Z", fill = 1f) }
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
            group(rotate = 6f, pivotX = 50f, pivotY = 51f) { shape("M37.2 26.5C33.7 17.3 40.4 9.5 49.25 9.5C57.2 9.5 63 14.4 62.65 22.1C62.2 32.9 52.65 38.45 44.6 40.75C41.05 41.75 43.85 36.15 40.85 32.55Q38.3 29.55 37.2 26.5Z", fill = 1f) }
            group(rotate = 78f, pivotX = 50f, pivotY = 51f) { shape("M37.2 26.5C33.7 17.3 40.4 9.5 49.25 9.5C57.2 9.5 63 14.4 62.65 22.1C62.2 32.9 52.65 38.45 44.6 40.75C41.05 41.75 43.85 36.15 40.85 32.55Q38.3 29.55 37.2 26.5Z", fill = 1f) }
            group(rotate = 150f, pivotX = 50f, pivotY = 51f) { shape("M37.2 26.5C33.7 17.3 40.4 9.5 49.25 9.5C57.2 9.5 63 14.4 62.65 22.1C62.2 32.9 52.65 38.45 44.6 40.75C41.05 41.75 43.85 36.15 40.85 32.55Q38.3 29.55 37.2 26.5Z", fill = 1f) }
            group(rotate = 222f, pivotX = 50f, pivotY = 51f) { shape("M37.2 26.5C33.7 17.3 40.4 9.5 49.25 9.5C57.2 9.5 63 14.4 62.65 22.1C62.2 32.9 52.65 38.45 44.6 40.75C41.05 41.75 43.85 36.15 40.85 32.55Q38.3 29.55 37.2 26.5Z", fill = 1f) }
            group(rotate = 294f, pivotX = 50f, pivotY = 51f) { shape("M37.2 26.5C33.7 17.3 40.4 9.5 49.25 9.5C57.2 9.5 63 14.4 62.65 22.1C62.2 32.9 52.65 38.45 44.6 40.75C41.05 41.75 43.85 36.15 40.85 32.55Q38.3 29.55 37.2 26.5Z", fill = 1f) }
            shape("M43.55 51a6.45 6.45 0 1 0 12.9 0a6.45 6.45 0 1 0 -12.9 0Z", fill = 1f)
        }
    }
}
