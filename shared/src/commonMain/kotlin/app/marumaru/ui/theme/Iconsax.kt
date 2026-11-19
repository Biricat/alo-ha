package app.marumaru.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Iconsax icons (Linear, plus Bold for "active" states) from iconsax-react 0.0.8 (MIT), as Compose vectors built on
 * first use; generated from the app's former res/drawable/ic_ix_*.xml. Use as `Icon(Ix.Heart, …)`.
 */
object Ix {
    val Home: ImageVector by lazy {
        ImageVector.Builder("ic_ix_home2", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(9.02f, 2.84f)
                lineToRelative(-5.39f, 4.2f)
                curveTo(2.73f, 7.74f, 2f, 9.23f, 2f, 10.36f)
                verticalLineToRelative(7.41f)
                curveToRelative(0f, 2.32f, 1.89f, 4.22f, 4.21f, 4.22f)
                horizontalLineToRelative(11.58f)
                curveToRelative(2.32f, 0f, 4.21f, -1.9f, 4.21f, -4.21f)
                verticalLineTo(10.5f)
                curveToRelative(0f, -1.21f, -0.81f, -2.76f, -1.8f, -3.45f)
                lineToRelative(-6.18f, -4.33f)
                curveToRelative(-1.4f, -0.98f, -3.65f, -0.93f, -5f, 0.12f)
                close()
                moveTo(12f, 17.99f)
                verticalLineToRelative(-3f)
            }
        }.build()
    }
    val HomeBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_home2_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveToRelative(20.04f, 6.822f)
                lineToRelative(-5.76f, -4.03f)
                curveToRelative(-1.57f, -1.1f, -3.98f, -1.04f, -5.49f, 0.13f)
                lineToRelative(-5.01f, 3.91f)
                curveToRelative(-1f, 0.78f, -1.79f, 2.38f, -1.79f, 3.64f)
                verticalLineToRelative(6.9f)
                curveToRelative(0f, 2.55f, 2.07f, 4.63f, 4.62f, 4.63f)
                horizontalLineToRelative(10.78f)
                curveToRelative(2.55f, 0f, 4.62f, -2.07f, 4.62f, -4.62f)
                verticalLineToRelative(-6.78f)
                curveToRelative(0f, -1.35f, -0.87f, -3.01f, -1.97f, -3.78f)
                close()
                moveToRelative(-7.29f, 11.18f)
                curveToRelative(0f, 0.41f, -0.34f, 0.75f, -0.75f, 0.75f)
                reflectiveCurveToRelative(-0.75f, -0.34f, -0.75f, -0.75f)
                verticalLineToRelative(-3f)
                curveToRelative(0f, -0.41f, 0.34f, -0.75f, 0.75f, -0.75f)
                reflectiveCurveToRelative(0.75f, 0.34f, 0.75f, 0.75f)
                verticalLineToRelative(3f)
                close()
            }
        }.build()
    }
    val Search: ImageVector by lazy {
        ImageVector.Builder("ic_ix_search_normal1", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11.5f, 21f)
                arcToRelative(9.5f, 9.5f, 0f, true, false, 0f, -19f)
                arcToRelative(9.5f, 9.5f, 0f, false, false, 0f, 19f)
                close()
                moveTo(22f, 22f)
                lineToRelative(-2f, -2f)
            }
        }.build()
    }
    val SearchBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_search_normal1_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(11.5f, 21f)
                arcToRelative(9.5f, 9.5f, 0f, true, false, 0f, -19f)
                arcToRelative(9.5f, 9.5f, 0f, false, false, 0f, 19f)
                close()
                moveTo(21.3f, 21.999f)
                curveToRelative(-0.18f, 0f, -0.36f, -0.07f, -0.49f, -0.2f)
                lineToRelative(-1.86f, -1.86f)
                arcToRelative(0.706f, 0.706f, 0f, false, true, 0f, -0.99f)
                curveToRelative(0.27f, -0.27f, 0.71f, -0.27f, 0.99f, 0f)
                lineToRelative(1.86f, 1.86f)
                curveToRelative(0.27f, 0.27f, 0.27f, 0.71f, 0f, 0.99f)
                curveToRelative(-0.14f, 0.13f, -0.32f, 0.2f, -0.5f, 0.2f)
                close()
            }
        }.build()
    }
    val AddSquare: ImageVector by lazy {
        ImageVector.Builder("ic_ix_add_square", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8f, 12f)
                horizontalLineToRelative(8f)
                moveTo(12f, 16f)
                verticalLineTo(8f)
                moveTo(9f, 22f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                verticalLineTo(9f)
                curveToRelative(0f, -5f, -2f, -7f, -7f, -7f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                close()
            }
        }.build()
    }
    val AddSquareBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_add_square_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(16.19f, 2f)
                horizontalLineTo(7.81f)
                curveTo(4.17f, 2f, 2f, 4.17f, 2f, 7.81f)
                verticalLineToRelative(8.37f)
                curveTo(2f, 19.83f, 4.17f, 22f, 7.81f, 22f)
                horizontalLineToRelative(8.37f)
                curveToRelative(3.64f, 0f, 5.81f, -2.17f, 5.81f, -5.81f)
                verticalLineTo(7.81f)
                curveTo(22f, 4.17f, 19.83f, 2f, 16.19f, 2f)
                close()
                moveTo(16f, 12.75f)
                horizontalLineToRelative(-3.25f)
                verticalLineTo(16f)
                curveToRelative(0f, 0.41f, -0.34f, 0.75f, -0.75f, 0.75f)
                reflectiveCurveToRelative(-0.75f, -0.34f, -0.75f, -0.75f)
                verticalLineToRelative(-3.25f)
                horizontalLineTo(8f)
                curveToRelative(-0.41f, 0f, -0.75f, -0.34f, -0.75f, -0.75f)
                reflectiveCurveToRelative(0.34f, -0.75f, 0.75f, -0.75f)
                horizontalLineToRelative(3.25f)
                verticalLineTo(8f)
                curveToRelative(0f, -0.41f, 0.34f, -0.75f, 0.75f, -0.75f)
                reflectiveCurveToRelative(0.75f, 0.34f, 0.75f, 0.75f)
                verticalLineToRelative(3.25f)
                horizontalLineTo(16f)
                curveToRelative(0.41f, 0f, 0.75f, 0.34f, 0.75f, 0.75f)
                reflectiveCurveToRelative(-0.34f, 0.75f, -0.75f, 0.75f)
                close()
            }
        }.build()
    }
    val Notification: ImageVector by lazy {
        ImageVector.Builder("ic_ix_notification", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(12.02f, 2.91f)
                curveToRelative(-3.31f, 0f, -6f, 2.69f, -6f, 6f)
                verticalLineToRelative(2.89f)
                curveToRelative(0f, 0.61f, -0.26f, 1.54f, -0.57f, 2.06f)
                lineTo(4.3f, 15.77f)
                curveToRelative(-0.71f, 1.18f, -0.22f, 2.49f, 1.08f, 2.93f)
                curveToRelative(4.31f, 1.44f, 8.96f, 1.44f, 13.27f, 0f)
                curveToRelative(1.21f, -0.4f, 1.74f, -1.83f, 1.08f, -2.93f)
                lineToRelative(-1.15f, -1.91f)
                curveToRelative(-0.3f, -0.52f, -0.56f, -1.45f, -0.56f, -2.06f)
                verticalLineTo(8.91f)
                curveToRelative(0f, -3.3f, -2.7f, -6f, -6f, -6f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13.87f, 3.2f)
                arcToRelative(6.754f, 6.754f, 0f, false, false, -3.7f, 0f)
                curveToRelative(0.29f, -0.74f, 1.01f, -1.26f, 1.85f, -1.26f)
                curveToRelative(0.84f, 0f, 1.56f, 0.52f, 1.85f, 1.26f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f) {
                moveTo(15.02f, 19.06f)
                curveToRelative(0f, 1.65f, -1.35f, 3f, -3f, 3f)
                curveToRelative(-0.82f, 0f, -1.58f, -0.34f, -2.12f, -0.88f)
                arcToRelative(3.01f, 3.01f, 0f, false, true, -0.88f, -2.12f)
            }
        }.build()
    }
    val NotificationBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_notification_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveToRelative(19.34f, 14.49f)
                lineToRelative(-1f, -1.66f)
                curveToRelative(-0.21f, -0.37f, -0.4f, -1.07f, -0.4f, -1.48f)
                verticalLineTo(8.82f)
                arcToRelative(5.91f, 5.91f, 0f, false, false, -3.37f, -5.33f)
                arcTo(2.926f, 2.926f, 0f, false, false, 11.99f, 2f)
                curveToRelative(-1.09f, 0f, -2.07f, 0.59f, -2.59f, 1.52f)
                curveToRelative(-1.95f, 0.97f, -3.3f, 2.98f, -3.3f, 5.3f)
                verticalLineToRelative(2.53f)
                curveToRelative(0f, 0.41f, -0.19f, 1.11f, -0.4f, 1.47f)
                lineToRelative(-1.01f, 1.67f)
                curveToRelative(-0.4f, 0.67f, -0.49f, 1.41f, -0.24f, 2.09f)
                curveToRelative(0.24f, 0.67f, 0.81f, 1.19f, 1.55f, 1.44f)
                curveToRelative(1.94f, 0.66f, 3.98f, 0.98f, 6.02f, 0.98f)
                curveToRelative(2.04f, 0f, 4.08f, -0.32f, 6.02f, -0.97f)
                curveToRelative(0.7f, -0.23f, 1.24f, -0.76f, 1.5f, -1.45f)
                reflectiveCurveToRelative(0.19f, -1.45f, -0.2f, -2.09f)
                close()
                moveTo(14.83f, 20.01f)
                arcTo(3.014f, 3.014f, 0f, false, true, 12f, 22f)
                curveToRelative(-0.79f, 0f, -1.57f, -0.32f, -2.12f, -0.89f)
                curveToRelative(-0.32f, -0.3f, -0.56f, -0.7f, -0.7f, -1.11f)
                curveToRelative(0.13f, 0.02f, 0.26f, 0.03f, 0.4f, 0.05f)
                curveToRelative(0.23f, 0.03f, 0.47f, 0.06f, 0.71f, 0.08f)
                curveToRelative(0.57f, 0.05f, 1.15f, 0.08f, 1.73f, 0.08f)
                curveToRelative(0.57f, 0f, 1.14f, -0.03f, 1.7f, -0.08f)
                curveToRelative(0.21f, -0.02f, 0.42f, -0.03f, 0.62f, -0.06f)
                lineToRelative(0.49f, -0.06f)
                close()
            }
        }.build()
    }
    val User: ImageVector by lazy {
        ImageVector.Builder("ic_ix_user", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 12f)
                arcToRelative(5f, 5f, 0f, true, false, 0f, -10f)
                arcToRelative(5f, 5f, 0f, false, false, 0f, 10f)
                close()
                moveTo(20.59f, 22f)
                curveToRelative(0f, -3.87f, -3.85f, -7f, -8.59f, -7f)
                reflectiveCurveToRelative(-8.59f, 3.13f, -8.59f, 7f)
            }
        }.build()
    }
    val UserBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_user_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(12f, 12f)
                arcToRelative(5f, 5f, 0f, true, false, 0f, -10f)
                arcToRelative(5f, 5f, 0f, false, false, 0f, 10f)
                close()
                moveTo(12f, 14.5f)
                curveToRelative(-5.01f, 0f, -9.09f, 3.36f, -9.09f, 7.5f)
                curveToRelative(0f, 0.28f, 0.22f, 0.5f, 0.5f, 0.5f)
                horizontalLineToRelative(17.18f)
                curveToRelative(0.28f, 0f, 0.5f, -0.22f, 0.5f, -0.5f)
                curveToRelative(0f, -4.14f, -4.08f, -7.5f, -9.09f, -7.5f)
                close()
            }
        }.build()
    }
    val UserAdd: ImageVector by lazy {
        ImageVector.Builder("ic_ix_user_add", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 12f)
                arcToRelative(5f, 5f, 0f, true, false, 0f, -10f)
                arcToRelative(5f, 5f, 0f, false, false, 0f, 10f)
                close()
                moveTo(3.41f, 22f)
                curveToRelative(0f, -3.87f, 3.85f, -7f, 8.59f, -7f)
                curveToRelative(0.96f, 0f, 1.89f, 0.13f, 2.76f, 0.37f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 18f)
                curveToRelative(0f, 0.32f, -0.04f, 0.63f, -0.12f, 0.93f)
                curveToRelative(-0.09f, 0.4f, -0.25f, 0.79f, -0.46f, 1.13f)
                arcTo(3.97f, 3.97f, 0f, false, true, 18f, 22f)
                arcToRelative(3.92f, 3.92f, 0f, false, true, -2.66f, -1.03f)
                curveToRelative(-0.3f, -0.26f, -0.56f, -0.57f, -0.76f, -0.91f)
                arcTo(3.92f, 3.92f, 0f, false, true, 14f, 18f)
                arcToRelative(3.995f, 3.995f, 0f, false, true, 4f, -4f)
                curveToRelative(1.18f, 0f, 2.25f, 0.51f, 2.97f, 1.33f)
                curveToRelative(0.64f, 0.71f, 1.03f, 1.65f, 1.03f, 2.67f)
                close()
                moveTo(19.49f, 17.98f)
                horizontalLineToRelative(-2.98f)
                moveTo(18f, 16.52f)
                verticalLineToRelative(2.99f)
            }
        }.build()
    }
    val Accounts: ImageVector by lazy {
        ImageVector.Builder("ic_ix_profile2_user", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.16f, 10.87f)
                curveToRelative(-0.1f, -0.01f, -0.22f, -0.01f, -0.33f, 0f)
                arcToRelative(4.42f, 4.42f, 0f, false, true, -4.27f, -4.43f)
                curveTo(4.56f, 3.99f, 6.54f, 2f, 9f, 2f)
                arcToRelative(4.435f, 4.435f, 0f, false, true, 0.16f, 8.87f)
                close()
                moveTo(16.41f, 4f)
                curveToRelative(1.94f, 0f, 3.5f, 1.57f, 3.5f, 3.5f)
                curveToRelative(0f, 1.89f, -1.5f, 3.43f, -3.37f, 3.5f)
                arcToRelative(1.13f, 1.13f, 0f, false, false, -0.26f, 0f)
                moveTo(4.16f, 14.56f)
                curveToRelative(-2.42f, 1.62f, -2.42f, 4.26f, 0f, 5.87f)
                curveToRelative(2.75f, 1.84f, 7.26f, 1.84f, 10.01f, 0f)
                curveToRelative(2.42f, -1.62f, 2.42f, -4.26f, 0f, -5.87f)
                curveToRelative(-2.74f, -1.83f, -7.25f, -1.83f, -10.01f, 0f)
                close()
                moveTo(18.34f, 20f)
                curveToRelative(0.72f, -0.15f, 1.4f, -0.44f, 1.96f, -0.87f)
                curveToRelative(1.56f, -1.17f, 1.56f, -3.1f, 0f, -4.27f)
                curveToRelative(-0.55f, -0.42f, -1.22f, -0.7f, -1.93f, -0.86f)
            }
        }.build()
    }
    val Heart: ImageVector by lazy {
        ImageVector.Builder("ic_ix_heart", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12.62f, 20.81f)
                curveToRelative(-0.34f, 0.12f, -0.9f, 0.12f, -1.24f, 0f)
                curveTo(8.48f, 19.82f, 2f, 15.69f, 2f, 8.69f)
                curveTo(2f, 5.6f, 4.49f, 3.1f, 7.56f, 3.1f)
                curveToRelative(1.82f, 0f, 3.43f, 0.88f, 4.44f, 2.24f)
                arcToRelative(5.53f, 5.53f, 0f, false, true, 4.44f, -2.24f)
                curveTo(19.51f, 3.1f, 22f, 5.6f, 22f, 8.69f)
                curveToRelative(0f, 7f, -6.48f, 11.13f, -9.38f, 12.12f)
                close()
            }
        }.build()
    }
    val HeartBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_heart_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(16.44f, 3.102f)
                curveToRelative(-1.81f, 0f, -3.43f, 0.88f, -4.44f, 2.23f)
                arcToRelative(5.549f, 5.549f, 0f, false, false, -4.44f, -2.23f)
                curveToRelative(-3.07f, 0f, -5.56f, 2.5f, -5.56f, 5.59f)
                curveToRelative(0f, 1.19f, 0.19f, 2.29f, 0.52f, 3.31f)
                curveToRelative(1.58f, 5f, 6.45f, 7.99f, 8.86f, 8.81f)
                curveToRelative(0.34f, 0.12f, 0.9f, 0.12f, 1.24f, 0f)
                curveToRelative(2.41f, -0.82f, 7.28f, -3.81f, 8.86f, -8.81f)
                curveToRelative(0.33f, -1.02f, 0.52f, -2.12f, 0.52f, -3.31f)
                curveToRelative(0f, -3.09f, -2.49f, -5.59f, -5.56f, -5.59f)
                close()
            }
        }.build()
    }
    val Message: ImageVector by lazy {
        ImageVector.Builder("ic_ix_message", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8.5f, 19f)
                horizontalLineTo(8f)
                curveToRelative(-4f, 0f, -6f, -1f, -6f, -6f)
                verticalLineTo(8f)
                curveToRelative(0f, -4f, 2f, -6f, 6f, -6f)
                horizontalLineToRelative(8f)
                curveToRelative(4f, 0f, 6f, 2f, 6f, 6f)
                verticalLineToRelative(5f)
                curveToRelative(0f, 4f, -2f, 6f, -6f, 6f)
                horizontalLineToRelative(-0.5f)
                curveToRelative(-0.31f, 0f, -0.61f, 0.15f, -0.8f, 0.4f)
                lineToRelative(-1.5f, 2f)
                curveToRelative(-0.66f, 0.88f, -1.74f, 0.88f, -2.4f, 0f)
                lineToRelative(-1.5f, -2f)
                curveToRelative(-0.16f, -0.22f, -0.53f, -0.4f, -0.8f, -0.4f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15.996f, 11f)
                horizontalLineToRelative(0.01f)
                moveTo(11.995f, 11f)
                horizontalLineToRelative(0.01f)
                moveTo(7.995f, 11f)
                horizontalLineToRelative(0.008f)
            }
        }.build()
    }
    val Repeat: ImageVector by lazy {
        ImageVector.Builder("ic_ix_repeat", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3.58f, 5.16f)
                horizontalLineToRelative(13.84f)
                curveToRelative(1.66f, 0f, 3f, 1.34f, 3f, 3f)
                verticalLineToRelative(3.32f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.74f, 2f)
                lineTo(3.58f, 5.16f)
                lineToRelative(3.16f, 3.16f)
                moveTo(20.42f, 18.84f)
                horizontalLineTo(6.58f)
                curveToRelative(-1.66f, 0f, -3f, -1.34f, -3f, -3f)
                verticalLineToRelative(-3.32f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17.26f, 22f)
                lineToRelative(3.16f, -3.16f)
                lineToRelative(-3.16f, -3.16f)
            }
        }.build()
    }
    val RepeatBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_repeat_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(17.418f, 4.411f)
                horizontalLineTo(5.388f)
                lineToRelative(1.88f, -1.88f)
                curveToRelative(0.29f, -0.29f, 0.29f, -0.77f, 0f, -1.06f)
                arcToRelative(0.754f, 0.754f, 0f, false, false, -1.06f, 0f)
                lineToRelative(-3.16f, 3.16f)
                arcToRelative(0.776f, 0.776f, 0f, false, false, -0.22f, 0.53f)
                arcToRelative(0.776f, 0.776f, 0f, false, false, 0.22f, 0.53f)
                lineToRelative(3.16f, 3.16f)
                curveToRelative(0.15f, 0.15f, 0.34f, 0.22f, 0.53f, 0.22f)
                reflectiveCurveToRelative(0.38f, -0.07f, 0.53f, -0.22f)
                curveToRelative(0.29f, -0.29f, 0.29f, -0.77f, 0f, -1.06f)
                lineToRelative(-1.88f, -1.88f)
                horizontalLineToRelative(12.03f)
                curveToRelative(1.24f, 0f, 2.25f, 1.01f, 2.25f, 2.25f)
                verticalLineToRelative(3.32f)
                curveToRelative(0f, 0.41f, 0.34f, 0.75f, 0.75f, 0.75f)
                reflectiveCurveToRelative(0.75f, -0.34f, 0.75f, -0.75f)
                verticalLineToRelative(-3.32f)
                curveToRelative(0f, -2.07f, -1.68f, -3.75f, -3.75f, -3.75f)
                close()
                moveTo(21.168f, 18.84f)
                arcToRelative(0.776f, 0.776f, 0f, false, false, -0.22f, -0.53f)
                lineToRelative(-3.16f, -3.16f)
                arcToRelative(0.754f, 0.754f, 0f, false, false, -1.06f, 0f)
                curveToRelative(-0.29f, 0.29f, -0.29f, 0.77f, 0f, 1.06f)
                lineToRelative(1.88f, 1.88f)
                horizontalLineTo(6.578f)
                curveToRelative(-1.24f, 0f, -2.25f, -1.01f, -2.25f, -2.25f)
                verticalLineToRelative(-3.32f)
                curveToRelative(0f, -0.41f, -0.34f, -0.75f, -0.75f, -0.75f)
                reflectiveCurveToRelative(-0.75f, 0.34f, -0.75f, 0.75f)
                verticalLineToRelative(3.32f)
                curveToRelative(0f, 2.07f, 1.68f, 3.75f, 3.75f, 3.75f)
                horizontalLineToRelative(12.03f)
                lineToRelative(-1.88f, 1.88f)
                curveToRelative(-0.29f, 0.29f, -0.29f, 0.77f, 0f, 1.06f)
                curveToRelative(0.15f, 0.15f, 0.34f, 0.22f, 0.53f, 0.22f)
                reflectiveCurveToRelative(0.38f, -0.07f, 0.53f, -0.22f)
                lineToRelative(3.16f, -3.16f)
                arcToRelative(0.776f, 0.776f, 0f, false, false, 0.22f, -0.53f)
                close()
            }
        }.build()
    }
    val Send: ImageVector by lazy {
        ImageVector.Builder("ic_ix_send2", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(7.4f, 6.32f)
                lineToRelative(8.49f, -2.83f)
                curveToRelative(3.81f, -1.27f, 5.88f, 0.81f, 4.62f, 4.62f)
                lineToRelative(-2.83f, 8.49f)
                curveToRelative(-1.9f, 5.71f, -5.02f, 5.71f, -6.92f, 0f)
                lineToRelative(-0.84f, -2.52f)
                lineToRelative(-2.52f, -0.84f)
                curveToRelative(-5.71f, -1.9f, -5.71f, -5.01f, 0f, -6.92f)
                close()
                moveTo(10.11f, 13.65f)
                lineToRelative(3.58f, -3.59f)
            }
        }.build()
    }
    val More: ImageVector by lazy {
        ImageVector.Builder("ic_ix_more", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f) {
                moveTo(5f, 10f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
                reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
                reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
                close()
                moveTo(19f, 10f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
                reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
                reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
                close()
                moveTo(12f, 10f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
                reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
                reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
                close()
            }
        }.build()
    }
    val PictureFrame: ImageVector by lazy {
        ImageVector.Builder("ic_ix_pip", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 9f)
                verticalLineTo(8f)
                curveToRelative(0f, -3f, 2f, -5f, 5f, -5f)
                horizontalLineToRelative(10f)
                curveToRelative(3f, 0f, 5f, 2f, 5f, 5f)
                verticalLineToRelative(8f)
                curveToRelative(0f, 3f, -2f, 5f, -5f, 5f)
                horizontalLineToRelative(-1f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3.69f, 11.71f)
                curveToRelative(4.62f, 0.59f, 8.01f, 3.99f, 8.61f, 8.61f)
                moveTo(2.62f, 15.07f)
                curveToRelative(3.39f, 0.43f, 5.88f, 2.93f, 6.32f, 6.32f)
                moveTo(1.98f, 18.86f)
                curveToRelative(1.69f, 0.22f, 2.94f, 1.46f, 3.16f, 3.16f)
            }
        }.build()
    }
    val Maximize: ImageVector by lazy {
        ImageVector.Builder("ic_ix_maximize", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(21f, 9f)
                verticalLineTo(3f)
                horizontalLineToRelative(-6f)
                moveTo(3f, 15f)
                verticalLineToRelative(6f)
                horizontalLineToRelative(6f)
                moveTo(21f, 3f)
                lineToRelative(-7.5f, 7.5f)
                moveTo(10.5f, 13.5f)
                lineTo(3f, 21f)
            }
        }.build()
    }
    val Setting: ImageVector by lazy {
        ImageVector.Builder("ic_ix_setting2", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 15f)
                arcToRelative(3f, 3f, 0f, true, false, 0f, -6f)
                arcToRelative(3f, 3f, 0f, false, false, 0f, 6f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 12.88f)
                verticalLineToRelative(-1.76f)
                curveToRelative(0f, -1.04f, 0.85f, -1.9f, 1.9f, -1.9f)
                curveToRelative(1.81f, 0f, 2.55f, -1.28f, 1.64f, -2.85f)
                curveToRelative(-0.52f, -0.9f, -0.21f, -2.07f, 0.7f, -2.59f)
                lineToRelative(1.73f, -0.99f)
                curveToRelative(0.79f, -0.47f, 1.81f, -0.19f, 2.28f, 0.6f)
                lineToRelative(0.11f, 0.19f)
                curveToRelative(0.9f, 1.57f, 2.38f, 1.57f, 3.29f, 0f)
                lineToRelative(0.11f, -0.19f)
                curveToRelative(0.47f, -0.79f, 1.49f, -1.07f, 2.28f, -0.6f)
                lineToRelative(1.73f, 0.99f)
                curveToRelative(0.91f, 0.52f, 1.22f, 1.69f, 0.7f, 2.59f)
                curveToRelative(-0.91f, 1.57f, -0.17f, 2.85f, 1.64f, 2.85f)
                curveToRelative(1.04f, 0f, 1.9f, 0.85f, 1.9f, 1.9f)
                verticalLineToRelative(1.76f)
                curveToRelative(0f, 1.04f, -0.85f, 1.9f, -1.9f, 1.9f)
                curveToRelative(-1.81f, 0f, -2.55f, 1.28f, -1.64f, 2.85f)
                curveToRelative(0.52f, 0.91f, 0.21f, 2.07f, -0.7f, 2.59f)
                lineToRelative(-1.73f, 0.99f)
                curveToRelative(-0.79f, 0.47f, -1.81f, 0.19f, -2.28f, -0.6f)
                lineToRelative(-0.11f, -0.19f)
                curveToRelative(-0.9f, -1.57f, -2.38f, -1.57f, -3.29f, 0f)
                lineToRelative(-0.11f, 0.19f)
                curveToRelative(-0.47f, 0.79f, -1.49f, 1.07f, -2.28f, 0.6f)
                lineToRelative(-1.73f, -0.99f)
                arcToRelative(1.899f, 1.899f, 0f, false, true, -0.7f, -2.59f)
                curveToRelative(0.91f, -1.57f, 0.17f, -2.85f, -1.64f, -2.85f)
                curveToRelative(-1.05f, 0f, -1.9f, -0.86f, -1.9f, -1.9f)
                close()
            }
        }.build()
    }
    val Filter: ImageVector by lazy {
        ImageVector.Builder("ic_ix_setting4", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 6.5f)
                horizontalLineToRelative(-6f)
                moveTo(6f, 6.5f)
                horizontalLineTo(2f)
                moveTo(10f, 10f)
                arcToRelative(3.5f, 3.5f, 0f, true, false, 0f, -7f)
                arcToRelative(3.5f, 3.5f, 0f, false, false, 0f, 7f)
                close()
                moveTo(22f, 17.5f)
                horizontalLineToRelative(-4f)
                moveTo(8f, 17.5f)
                horizontalLineTo(2f)
                moveTo(14f, 21f)
                arcToRelative(3.5f, 3.5f, 0f, true, false, 0f, -7f)
                arcToRelative(3.5f, 3.5f, 0f, false, false, 0f, 7f)
                close()
            }
        }.build()
    }
    val Refresh: ImageVector by lazy {
        ImageVector.Builder("ic_ix_refresh", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 12f)
                curveToRelative(0f, 5.52f, -4.48f, 10f, -10f, 10f)
                reflectiveCurveToRelative(-8.89f, -5.56f, -8.89f, -5.56f)
                moveToRelative(0f, 0f)
                horizontalLineToRelative(4.52f)
                moveToRelative(-4.52f, 0f)
                verticalLineToRelative(5f)
                moveTo(2f, 12f)
                curveTo(2f, 6.48f, 6.44f, 2f, 12f, 2f)
                curveToRelative(6.67f, 0f, 10f, 5.56f, 10f, 5.56f)
                moveToRelative(0f, 0f)
                verticalLineToRelative(-5f)
                moveToRelative(0f, 5f)
                horizontalLineToRelative(-4.44f)
            }
        }.build()
    }
    val Close: ImageVector by lazy {
        ImageVector.Builder("ic_ix_close_circle", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 22f)
                curveToRelative(5.5f, 0f, 10f, -4.5f, 10f, -10f)
                reflectiveCurveTo(17.5f, 2f, 12f, 2f)
                reflectiveCurveTo(2f, 6.5f, 2f, 12f)
                reflectiveCurveToRelative(4.5f, 10f, 10f, 10f)
                close()
                moveTo(9.17f, 14.83f)
                lineToRelative(5.66f, -5.66f)
                moveTo(14.83f, 14.83f)
                lineTo(9.17f, 9.17f)
            }
        }.build()
    }
    val ArrowLeft: ImageVector by lazy {
        ImageVector.Builder("ic_ix_arrow_left", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.57f, 5.93f)
                lineTo(3.5f, 12f)
                lineToRelative(6.07f, 6.07f)
                moveTo(20.5f, 12f)
                horizontalLineTo(3.67f)
            }
        }.build()
    }
    val ArrowRight: ImageVector by lazy {
        ImageVector.Builder("ic_ix_arrow_right2", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8.91f, 19.92f)
                lineToRelative(6.52f, -6.52f)
                curveToRelative(0.77f, -0.77f, 0.77f, -2.03f, 0f, -2.8f)
                lineTo(8.91f, 4.08f)
            }
        }.build()
    }
    val GalleryAdd: ImageVector by lazy {
        ImageVector.Builder("ic_ix_gallery_add", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 10f)
                arcToRelative(2f, 2f, 0f, true, false, 0f, -4f)
                arcToRelative(2f, 2f, 0f, false, false, 0f, 4f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13f, 2f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                verticalLineToRelative(-5f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(15.75f, 5f)
                horizontalLineToRelative(5.5f)
                moveTo(18.5f, 7.75f)
                verticalLineToRelative(-5.5f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(2.67f, 18.95f)
                lineToRelative(4.93f, -3.31f)
                curveToRelative(0.79f, -0.53f, 1.93f, -0.47f, 2.64f, 0.14f)
                lineToRelative(0.33f, 0.29f)
                curveToRelative(0.78f, 0.67f, 2.04f, 0.67f, 2.82f, 0f)
                lineToRelative(4.16f, -3.57f)
                curveToRelative(0.78f, -0.67f, 2.04f, -0.67f, 2.82f, 0f)
                lineTo(22f, 13.9f)
            }
        }.build()
    }
    val Gallery: ImageVector by lazy {
        ImageVector.Builder("ic_ix_gallery", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 22f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                verticalLineTo(9f)
                curveToRelative(0f, -5f, -2f, -7f, -7f, -7f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 10f)
                arcToRelative(2f, 2f, 0f, true, false, 0f, -4f)
                arcToRelative(2f, 2f, 0f, false, false, 0f, 4f)
                close()
                moveTo(2.67f, 18.95f)
                lineToRelative(4.93f, -3.31f)
                curveToRelative(0.79f, -0.53f, 1.93f, -0.47f, 2.64f, 0.14f)
                lineToRelative(0.33f, 0.29f)
                curveToRelative(0.78f, 0.67f, 2.04f, 0.67f, 2.82f, 0f)
                lineToRelative(4.16f, -3.57f)
                curveToRelative(0.78f, -0.67f, 2.04f, -0.67f, 2.82f, 0f)
                lineTo(22f, 13.9f)
            }
        }.build()
    }
    val Eye: ImageVector by lazy {
        ImageVector.Builder("ic_ix_eye", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15.58f, 12f)
                curveToRelative(0f, 1.98f, -1.6f, 3.58f, -3.58f, 3.58f)
                reflectiveCurveTo(8.42f, 13.98f, 8.42f, 12f)
                reflectiveCurveToRelative(1.6f, -3.58f, 3.58f, -3.58f)
                reflectiveCurveToRelative(3.58f, 1.6f, 3.58f, 3.58f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 20.27f)
                curveToRelative(3.53f, 0f, 6.82f, -2.08f, 9.11f, -5.68f)
                curveToRelative(0.9f, -1.41f, 0.9f, -3.78f, 0f, -5.19f)
                curveToRelative(-2.29f, -3.6f, -5.58f, -5.68f, -9.11f, -5.68f)
                curveToRelative(-3.53f, 0f, -6.82f, 2.08f, -9.11f, 5.68f)
                curveToRelative(-0.9f, 1.41f, -0.9f, 3.78f, 0f, 5.19f)
                curveToRelative(2.29f, 3.6f, 5.58f, 5.68f, 9.11f, 5.68f)
                close()
            }
        }.build()
    }
    val Blur: ImageVector by lazy {
        ImageVector.Builder("ic_ix_blur", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f) {
                moveTo(12.61f, 2.21f)
                arcToRelative(0.991f, 0.991f, 0f, false, false, -1.22f, 0f)
                curveTo(9.49f, 3.66f, 3.88f, 8.39f, 3.91f, 13.9f)
                curveToRelative(0f, 4.46f, 3.63f, 8.1f, 8.1f, 8.1f)
                reflectiveCurveToRelative(8.1f, -3.63f, 8.1f, -8.09f)
                curveToRelative(0.01f, -5.43f, -5.61f, -10.24f, -7.5f, -11.7f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 2f)
                verticalLineToRelative(20f)
                moveTo(12f, 18.96f)
                lineToRelative(7.7f, -3.74f)
                moveTo(12f, 13.96f)
                lineToRelative(7.37f, -3.58f)
                moveTo(12f, 8.96f)
                lineToRelative(5.03f, -2.45f)
            }
        }.build()
    }
    val Info: ImageVector by lazy {
        ImageVector.Builder("ic_ix_info_circle", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 22f)
                curveToRelative(5.5f, 0f, 10f, -4.5f, 10f, -10f)
                reflectiveCurveTo(17.5f, 2f, 12f, 2f)
                reflectiveCurveTo(2f, 6.5f, 2f, 12f)
                reflectiveCurveToRelative(4.5f, 10f, 10f, 10f)
                close()
                moveTo(12f, 8f)
                verticalLineToRelative(5f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11.995f, 16f)
                horizontalLineToRelative(0.009f)
            }
        }.build()
    }
    val Document: ImageVector by lazy {
        ImageVector.Builder("ic_ix_document_text", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(21f, 7f)
                verticalLineToRelative(10f)
                curveToRelative(0f, 3f, -1.5f, 5f, -5f, 5f)
                horizontalLineTo(8f)
                curveToRelative(-3.5f, 0f, -5f, -2f, -5f, -5f)
                verticalLineTo(7f)
                curveToRelative(0f, -3f, 1.5f, -5f, 5f, -5f)
                horizontalLineToRelative(8f)
                curveToRelative(3.5f, 0f, 5f, 2f, 5f, 5f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.5f, 4.5f)
                verticalLineToRelative(2f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(2f)
                moveTo(8f, 13f)
                horizontalLineToRelative(4f)
                moveTo(8f, 17f)
                horizontalLineToRelative(8f)
            }
        }.build()
    }
    val Logout: ImageVector by lazy {
        ImageVector.Builder("ic_ix_logout", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17.44f, 14.62f)
                lineTo(20f, 12.06f)
                lineTo(17.44f, 9.5f)
                moveTo(9.76f, 12.06f)
                horizontalLineToRelative(10.17f)
                moveTo(11.76f, 20f)
                curveToRelative(-4.42f, 0f, -8f, -3f, -8f, -8f)
                reflectiveCurveToRelative(3.58f, -8f, 8f, -8f)
            }
        }.build()
    }
    val Open: ImageVector by lazy {
        ImageVector.Builder("ic_ix_export_square", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13f, 11f)
                lineToRelative(8.2f, -8.2f)
                moveTo(22f, 6.8f)
                verticalLineTo(2f)
                horizontalLineToRelative(-4.8f)
                moveTo(11f, 2f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                verticalLineToRelative(-2f)
            }
        }.build()
    }
    val ArrowUp: ImageVector by lazy {
        ImageVector.Builder("ic_ix_arrow_up", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(18.07f, 9.57f)
                lineTo(12f, 3.5f)
                lineTo(5.93f, 9.57f)
                moveTo(12f, 20.5f)
                verticalLineTo(3.67f)
            }
        }.build()
    }
    val ArrowUpBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_arrow_up_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(16.19f, 2f)
                horizontalLineTo(7.81f)
                curveTo(4.17f, 2f, 2f, 4.17f, 2f, 7.81f)
                verticalLineToRelative(8.37f)
                curveTo(2f, 19.83f, 4.17f, 22f, 7.81f, 22f)
                horizontalLineToRelative(8.37f)
                curveToRelative(3.64f, 0f, 5.81f, -2.17f, 5.81f, -5.81f)
                verticalLineTo(7.81f)
                curveTo(22f, 4.17f, 19.83f, 2f, 16.19f, 2f)
                close()
                moveToRelative(0.63f, 8.82f)
                curveToRelative(-0.29f, 0.29f, -0.77f, 0.29f, -1.06f, 0f)
                lineToRelative(-3.01f, -3.01f)
                verticalLineTo(18f)
                curveToRelative(0f, 0.41f, -0.34f, 0.75f, -0.75f, 0.75f)
                reflectiveCurveToRelative(-0.75f, -0.34f, -0.75f, -0.75f)
                verticalLineTo(7.81f)
                lineToRelative(-3.01f, 3.01f)
                curveToRelative(-0.29f, 0.29f, -0.77f, 0.29f, -1.06f, 0f)
                arcToRelative(0.742f, 0.742f, 0f, false, true, -0.22f, -0.53f)
                curveToRelative(0f, -0.19f, 0.08f, -0.39f, 0.22f, -0.53f)
                lineToRelative(4.29f, -4.29f)
                arcToRelative(0.75f, 0.75f, 0f, false, true, 1.06f, 0f)
                lineToRelative(4.29f, 4.29f)
                curveToRelative(0.29f, 0.29f, 0.29f, 0.76f, 0f, 1.06f)
                close()
            }
        }.build()
    }
    val Flash: ImageVector by lazy {
        ImageVector.Builder("ic_ix_flash", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.09f, 13.28f)
                horizontalLineToRelative(3.09f)
                verticalLineToRelative(7.2f)
                curveToRelative(0f, 1.68f, 0.91f, 2.02f, 2.02f, 0.76f)
                lineToRelative(7.57f, -8.6f)
                curveToRelative(0.93f, -1.05f, 0.54f, -1.92f, -0.87f, -1.92f)
                horizontalLineToRelative(-3.09f)
                verticalLineToRelative(-7.2f)
                curveToRelative(0f, -1.68f, -0.91f, -2.02f, -2.02f, -0.76f)
                lineToRelative(-7.57f, 8.6f)
                curveToRelative(-0.92f, 1.06f, -0.53f, 1.92f, 0.87f, 1.92f)
                close()
            }
        }.build()
    }
    val FlashBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_flash_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(17.91f, 10.72f)
                horizontalLineToRelative(-3.09f)
                verticalLineToRelative(-7.2f)
                curveToRelative(0f, -1.68f, -0.91f, -2.02f, -2.02f, -0.76f)
                lineToRelative(-0.8f, 0.91f)
                lineToRelative(-6.77f, 7.7f)
                curveToRelative(-0.93f, 1.05f, -0.54f, 1.91f, 0.86f, 1.91f)
                horizontalLineToRelative(3.09f)
                verticalLineToRelative(7.2f)
                curveToRelative(0f, 1.68f, 0.91f, 2.02f, 2.02f, 0.76f)
                lineToRelative(0.8f, -0.91f)
                lineToRelative(6.77f, -7.7f)
                curveToRelative(0.93f, -1.05f, 0.54f, -1.91f, -0.86f, -1.91f)
                close()
            }
        }.build()
    }
    val Emoji: ImageVector by lazy {
        ImageVector.Builder("ic_ix_emoji_happy", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 22f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                verticalLineTo(9f)
                curveToRelative(0f, -5f, -2f, -7f, -7f, -7f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15.5f, 9.75f)
                arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, -3f)
                arcToRelative(1.5f, 1.5f, 0f, false, false, 0f, 3f)
                close()
                moveTo(8.5f, 9.75f)
                arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, -3f)
                arcToRelative(1.5f, 1.5f, 0f, false, false, 0f, 3f)
                close()
                moveTo(8.4f, 13.3f)
                horizontalLineToRelative(7.2f)
                curveToRelative(0.5f, 0f, 0.9f, 0.4f, 0.9f, 0.9f)
                curveToRelative(0f, 2.49f, -2.01f, 4.5f, -4.5f, 4.5f)
                reflectiveCurveToRelative(-4.5f, -2.01f, -4.5f, -4.5f)
                curveToRelative(0f, -0.5f, 0.4f, -0.9f, 0.9f, -0.9f)
                close()
            }
        }.build()
    }
    val EmojiBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_emoji_happy_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(16.19f, 2f)
                horizontalLineTo(7.81f)
                curveTo(4.17f, 2f, 2f, 4.17f, 2f, 7.81f)
                verticalLineToRelative(8.37f)
                curveTo(2f, 19.83f, 4.17f, 22f, 7.81f, 22f)
                horizontalLineToRelative(8.37f)
                curveToRelative(3.64f, 0f, 5.81f, -2.17f, 5.81f, -5.81f)
                verticalLineTo(7.81f)
                curveTo(22f, 4.17f, 19.83f, 2f, 16.19f, 2f)
                close()
                moveTo(8.5f, 6.38f)
                curveToRelative(1.03f, 0f, 1.88f, 0.84f, 1.88f, 1.88f)
                reflectiveCurveToRelative(-0.84f, 1.88f, -1.88f, 1.88f)
                reflectiveCurveToRelative(-1.88f, -0.86f, -1.88f, -1.89f)
                curveToRelative(0f, -1.03f, 0.85f, -1.87f, 1.88f, -1.87f)
                close()
                moveToRelative(3.5f, 12.7f)
                curveToRelative(-2.69f, 0f, -4.88f, -2.19f, -4.88f, -4.88f)
                curveToRelative(0f, -0.7f, 0.57f, -1.28f, 1.27f, -1.28f)
                horizontalLineToRelative(7.2f)
                curveToRelative(0.7f, 0f, 1.27f, 0.57f, 1.27f, 1.28f)
                curveToRelative(0.02f, 2.69f, -2.17f, 4.88f, -4.86f, 4.88f)
                close()
                moveToRelative(3.5f, -8.96f)
                curveToRelative(-1.03f, 0f, -1.88f, -0.84f, -1.88f, -1.88f)
                reflectiveCurveToRelative(0.84f, -1.88f, 1.88f, -1.88f)
                reflectiveCurveToRelative(1.88f, 0.84f, 1.88f, 1.88f)
                reflectiveCurveToRelative(-0.85f, 1.88f, -1.88f, 1.88f)
                close()
            }
        }.build()
    }
    val Star: ImageVector by lazy {
        ImageVector.Builder("ic_ix_star1", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(13.73f, 3.51f)
                lineToRelative(1.76f, 3.52f)
                curveToRelative(0.24f, 0.49f, 0.88f, 0.96f, 1.42f, 1.05f)
                lineToRelative(3.19f, 0.53f)
                curveToRelative(2.04f, 0.34f, 2.52f, 1.82f, 1.05f, 3.28f)
                lineToRelative(-2.48f, 2.48f)
                curveToRelative(-0.42f, 0.42f, -0.65f, 1.23f, -0.52f, 1.81f)
                lineToRelative(0.71f, 3.07f)
                curveToRelative(0.56f, 2.43f, -0.73f, 3.37f, -2.88f, 2.1f)
                lineToRelative(-2.99f, -1.77f)
                curveToRelative(-0.54f, -0.32f, -1.43f, -0.32f, -1.98f, 0f)
                lineToRelative(-2.99f, 1.77f)
                curveToRelative(-2.14f, 1.27f, -3.44f, 0.32f, -2.88f, -2.1f)
                lineToRelative(0.71f, -3.07f)
                curveToRelative(0.13f, -0.58f, -0.1f, -1.39f, -0.52f, -1.81f)
                lineToRelative(-2.48f, -2.48f)
                curveToRelative(-1.46f, -1.46f, -0.99f, -2.94f, 1.05f, -3.28f)
                lineToRelative(3.19f, -0.53f)
                curveToRelative(0.53f, -0.09f, 1.17f, -0.56f, 1.41f, -1.05f)
                lineToRelative(1.76f, -3.52f)
                curveToRelative(0.96f, -1.91f, 2.52f, -1.91f, 3.47f, 0f)
                close()
            }
        }.build()
    }
    val StarBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_star1_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(5.74f, 16f)
                curveToRelative(0.11f, -0.49f, -0.09f, -1.19f, -0.44f, -1.54f)
                lineToRelative(-2.43f, -2.43f)
                curveToRelative(-0.76f, -0.76f, -1.06f, -1.57f, -0.84f, -2.27f)
                curveToRelative(0.23f, -0.7f, 0.94f, -1.18f, 2f, -1.36f)
                lineToRelative(3.12f, -0.52f)
                curveToRelative(0.45f, -0.08f, 1f, -0.48f, 1.21f, -0.89f)
                lineToRelative(1.72f, -3.45f)
                curveTo(10.58f, 2.55f, 11.26f, 2f, 12f, 2f)
                reflectiveCurveToRelative(1.42f, 0.55f, 1.92f, 1.54f)
                lineToRelative(1.72f, 3.45f)
                curveToRelative(0.13f, 0.26f, 0.4f, 0.51f, 0.69f, 0.68f)
                lineTo(5.56f, 18.44f)
                curveToRelative(-0.14f, 0.14f, -0.38f, 0.01f, -0.34f, -0.19f)
                lineTo(5.74f, 16f)
                close()
                moveTo(18.7f, 14.462f)
                curveToRelative(-0.36f, 0.36f, -0.56f, 1.05f, -0.44f, 1.54f)
                lineToRelative(0.69f, 3.01f)
                curveToRelative(0.29f, 1.25f, 0.11f, 2.19f, -0.51f, 2.64f)
                arcToRelative(1.5f, 1.5f, 0f, false, true, -0.9f, 0.27f)
                curveToRelative(-0.51f, 0f, -1.11f, -0.19f, -1.77f, -0.58f)
                lineToRelative(-2.93f, -1.74f)
                curveToRelative(-0.46f, -0.27f, -1.22f, -0.27f, -1.68f, 0f)
                lineToRelative(-2.93f, 1.74f)
                curveToRelative(-1.11f, 0.65f, -2.06f, 0.76f, -2.67f, 0.31f)
                curveToRelative(-0.23f, -0.17f, -0.4f, -0.4f, -0.51f, -0.7f)
                lineToRelative(12.16f, -12.16f)
                curveToRelative(0.46f, -0.46f, 1.11f, -0.67f, 1.74f, -0.56f)
                lineToRelative(1.01f, 0.17f)
                curveToRelative(1.06f, 0.18f, 1.77f, 0.66f, 2f, 1.36f)
                curveToRelative(0.22f, 0.7f, -0.08f, 1.51f, -0.84f, 2.27f)
                lineToRelative(-2.42f, 2.43f)
                close()
            }
        }.build()
    }
    val PlayBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_play_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(17.49f, 9.6f)
                lineTo(5.6f, 16.77f)
                curveToRelative(-0.7f, 0.42f, -1.6f, -0.08f, -1.6f, -0.9f)
                verticalLineToRelative(-8f)
                curveToRelative(0f, -3.49f, 3.77f, -5.67f, 6.8f, -3.93f)
                lineToRelative(4.59f, 2.64f)
                lineToRelative(2.09f, 1.2f)
                curveToRelative(0.69f, 0.41f, 0.7f, 1.41f, 0.01f, 1.82f)
                close()
                moveTo(18.089f, 15.46f)
                lineToRelative(-4.05f, 2.34f)
                lineToRelative(-4.04f, 2.33f)
                curveToRelative(-1.45f, 0.83f, -3.09f, 0.66f, -4.28f, -0.18f)
                curveToRelative(-0.58f, -0.4f, -0.51f, -1.29f, 0.1f, -1.65f)
                lineToRelative(12.71f, -7.62f)
                curveToRelative(0.6f, -0.36f, 1.39f, -0.02f, 1.5f, 0.67f)
                curveToRelative(0.25f, 1.55f, -0.39f, 3.22f, -1.94f, 4.11f)
                close()
            }
        }.build()
    }
    val Global: ImageVector by lazy {
        ImageVector.Builder("ic_ix_global", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 22f)
                curveToRelative(5.523f, 0f, 10f, -4.477f, 10f, -10f)
                reflectiveCurveTo(17.523f, 2f, 12f, 2f)
                reflectiveCurveTo(2f, 6.477f, 2f, 12f)
                reflectiveCurveToRelative(4.477f, 10f, 10f, 10f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8f, 3f)
                horizontalLineToRelative(1f)
                arcToRelative(28.424f, 28.424f, 0f, false, false, 0f, 18f)
                horizontalLineTo(8f)
                moveTo(15f, 3f)
                arcToRelative(28.424f, 28.424f, 0f, false, true, 0f, 18f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 16f)
                verticalLineToRelative(-1f)
                arcToRelative(28.424f, 28.424f, 0f, false, false, 18f, 0f)
                verticalLineToRelative(1f)
                moveTo(3f, 9f)
                arcToRelative(28.424f, 28.424f, 0f, false, true, 18f, 0f)
            }
        }.build()
    }
    val Mention: ImageVector by lazy {
        ImageVector.Builder("ic_ix_sms", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17f, 20.5f)
                horizontalLineTo(7f)
                curveToRelative(-3f, 0f, -5f, -1.5f, -5f, -5f)
                verticalLineToRelative(-7f)
                curveToRelative(0f, -3.5f, 2f, -5f, 5f, -5f)
                horizontalLineToRelative(10f)
                curveToRelative(3f, 0f, 5f, 1.5f, 5f, 5f)
                verticalLineToRelative(7f)
                curveToRelative(0f, 3.5f, -2f, 5f, -5f, 5f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(17f, 9f)
                lineToRelative(-3.13f, 2.5f)
                curveToRelative(-1.03f, 0.82f, -2.72f, 0.82f, -3.75f, 0f)
                lineTo(7f, 9f)
            }
        }.build()
    }
    val Feeds: ImageVector by lazy {
        ImageVector.Builder("ic_ix_category", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 10f)
                horizontalLineToRelative(2f)
                curveToRelative(2f, 0f, 3f, -1f, 3f, -3f)
                verticalLineTo(5f)
                curveToRelative(0f, -2f, -1f, -3f, -3f, -3f)
                horizontalLineTo(5f)
                curveTo(3f, 2f, 2f, 3f, 2f, 5f)
                verticalLineToRelative(2f)
                curveToRelative(0f, 2f, 1f, 3f, 3f, 3f)
                close()
                moveTo(17f, 10f)
                horizontalLineToRelative(2f)
                curveToRelative(2f, 0f, 3f, -1f, 3f, -3f)
                verticalLineTo(5f)
                curveToRelative(0f, -2f, -1f, -3f, -3f, -3f)
                horizontalLineToRelative(-2f)
                curveToRelative(-2f, 0f, -3f, 1f, -3f, 3f)
                verticalLineToRelative(2f)
                curveToRelative(0f, 2f, 1f, 3f, 3f, 3f)
                close()
                moveTo(17f, 22f)
                horizontalLineToRelative(2f)
                curveToRelative(2f, 0f, 3f, -1f, 3f, -3f)
                verticalLineToRelative(-2f)
                curveToRelative(0f, -2f, -1f, -3f, -3f, -3f)
                horizontalLineToRelative(-2f)
                curveToRelative(-2f, 0f, -3f, 1f, -3f, 3f)
                verticalLineToRelative(2f)
                curveToRelative(0f, 2f, 1f, 3f, 3f, 3f)
                close()
                moveTo(5f, 22f)
                horizontalLineToRelative(2f)
                curveToRelative(2f, 0f, 3f, -1f, 3f, -3f)
                verticalLineToRelative(-2f)
                curveToRelative(0f, -2f, -1f, -3f, -3f, -3f)
                horizontalLineTo(5f)
                curveToRelative(-2f, 0f, -3f, 1f, -3f, 3f)
                verticalLineToRelative(2f)
                curveToRelative(0f, 2f, 1f, 3f, 3f, 3f)
                close()
            }
        }.build()
    }
    val Flag: ImageVector by lazy {
        ImageVector.Builder("ic_ix_flag", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.15f, 2f)
                verticalLineToRelative(20f)
                moveTo(5.15f, 4f)
                horizontalLineToRelative(11.2f)
                curveToRelative(2.7f, 0f, 3.3f, 1.5f, 1.4f, 3.4f)
                lineToRelative(-1.2f, 1.2f)
                curveToRelative(-0.8f, 0.8f, -0.8f, 2.1f, 0f, 2.8f)
                lineToRelative(1.2f, 1.2f)
                curveToRelative(1.9f, 1.9f, 1.2f, 3.4f, -1.4f, 3.4f)
                horizontalLineTo(5.15f)
            }
        }.build()
    }
    val Forbidden: ImageVector by lazy {
        ImageVector.Builder("ic_ix_forbidden", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.9f, 2f)
                horizontalLineTo(9.1f)
                curveToRelative(-0.68f, 0f, -1.64f, 0.4f, -2.12f, 0.88f)
                lineToRelative(-4.1f, 4.1f)
                curveTo(2.4f, 7.46f, 2f, 8.42f, 2f, 9.1f)
                verticalLineToRelative(5.8f)
                curveToRelative(0f, 0.68f, 0.4f, 1.64f, 0.88f, 2.12f)
                lineToRelative(4.1f, 4.1f)
                curveToRelative(0.48f, 0.48f, 1.44f, 0.88f, 2.12f, 0.88f)
                horizontalLineToRelative(5.8f)
                curveToRelative(0.68f, 0f, 1.64f, -0.4f, 2.12f, -0.88f)
                lineToRelative(4.1f, -4.1f)
                curveToRelative(0.48f, -0.48f, 0.88f, -1.44f, 0.88f, -2.12f)
                verticalLineTo(9.1f)
                curveToRelative(0f, -0.68f, -0.4f, -1.64f, -0.88f, -2.12f)
                lineToRelative(-4.1f, -4.1f)
                curveTo(16.54f, 2.4f, 15.58f, 2f, 14.9f, 2f)
                close()
                moveTo(4.94f, 19.08f)
                lineTo(19.08f, 4.94f)
            }
        }.build()
    }
    val VolumeSlash: ImageVector by lazy {
        ImageVector.Builder("ic_ix_volume_slash", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 8.37f)
                verticalLineToRelative(-0.96f)
                curveToRelative(0f, -2.98f, -2.07f, -4.12f, -4.59f, -2.54f)
                lineTo(7.49f, 6.7f)
                curveToRelative(-0.32f, 0.19f, -0.69f, 0.3f, -1.06f, 0.3f)
                horizontalLineTo(5f)
                curveToRelative(-2f, 0f, -3f, 1f, -3f, 3f)
                verticalLineToRelative(4f)
                curveToRelative(0f, 2f, 1f, 3f, 3f, 3f)
                horizontalLineToRelative(2f)
                moveTo(10.41f, 19.13f)
                curveToRelative(2.52f, 1.58f, 4.59f, 0.43f, 4.59f, -2.54f)
                verticalLineToRelative(-3.64f)
                moveTo(18.81f, 9.42f)
                curveToRelative(0.9f, 2.15f, 0.63f, 4.66f, -0.81f, 6.58f)
                moveTo(21.15f, 7.8f)
                arcToRelative(10.82f, 10.82f, 0f, false, true, -1.32f, 10.7f)
                moveTo(22f, 2f)
                lineTo(2f, 22f)
            }
        }.build()
    }
    val Shield: ImageVector by lazy {
        ImageVector.Builder("ic_ix_shield_security", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(10.49f, 2.23f)
                lineTo(5.5f, 4.11f)
                curveToRelative(-1.15f, 0.43f, -2.09f, 1.79f, -2.09f, 3.01f)
                verticalLineToRelative(7.43f)
                curveToRelative(0f, 1.18f, 0.78f, 2.73f, 1.73f, 3.44f)
                lineToRelative(4.3f, 3.21f)
                curveToRelative(1.41f, 1.06f, 3.73f, 1.06f, 5.14f, 0f)
                lineToRelative(4.3f, -3.21f)
                curveToRelative(0.95f, -0.71f, 1.73f, -2.26f, 1.73f, -3.44f)
                verticalLineTo(7.12f)
                curveToRelative(0f, -1.23f, -0.94f, -2.59f, -2.09f, -3.02f)
                lineToRelative(-4.99f, -1.87f)
                curveToRelative(-0.85f, -0.31f, -2.21f, -0.31f, -3.04f, 0f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 12.5f)
                arcToRelative(2f, 2f, 0f, true, false, 0f, -4f)
                arcToRelative(2f, 2f, 0f, false, false, 0f, 4f)
                close()
                moveTo(12f, 12.5f)
                verticalLineToRelative(3f)
            }
        }.build()
    }
    val Translate: ImageVector by lazy {
        ImageVector.Builder("ic_ix_translate", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(19.06f, 18.67f)
                lineToRelative(-2.14f, -4.27f)
                lineToRelative(-2.14f, 4.27f)
                moveTo(15.17f, 17.91f)
                horizontalLineToRelative(3.52f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(16.92f, 22f)
                arcToRelative(5.08f, 5.08f, 0f, true, true, 0.002f, -10.162f)
                arcTo(5.08f, 5.08f, 0f, false, true, 16.92f, 22f)
                close()
                moveTo(5.02f, 2f)
                horizontalLineToRelative(3.92f)
                curveToRelative(2.07f, 0f, 3.07f, 1f, 3.02f, 3.02f)
                verticalLineToRelative(3.92f)
                curveToRelative(0.05f, 2.07f, -0.95f, 3.07f, -3.02f, 3.02f)
                horizontalLineTo(5.02f)
                curveTo(3f, 12f, 2f, 11f, 2f, 8.93f)
                verticalLineTo(5.01f)
                curveTo(2f, 3f, 3f, 2f, 5.02f, 2f)
                close()
                moveTo(9.01f, 5.85f)
                horizontalLineTo(4.95f)
                moveTo(6.97f, 5.17f)
                verticalLineToRelative(0.68f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7.99f, 5.84f)
                curveToRelative(0f, 1.75f, -1.37f, 3.17f, -3.05f, 3.17f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.01f, 9.01f)
                curveToRelative(-0.73f, 0f, -1.39f, -0.39f, -1.85f, -1.01f)
                moveTo(2f, 15f)
                curveToRelative(0f, 3.87f, 3.13f, 7f, 7f, 7f)
                lineToRelative(-1.05f, -1.75f)
                moveTo(22f, 9f)
                curveToRelative(0f, -3.87f, -3.13f, -7f, -7f, -7f)
                lineToRelative(1.05f, 1.75f)
            }
        }.build()
    }
    val Language: ImageVector by lazy {
        ImageVector.Builder("ic_ix_language_square", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(16.99f, 8.96f)
                horizontalLineTo(7.01f)
                moveTo(12f, 7.28f)
                verticalLineToRelative(1.68f)
                moveTo(14.5f, 8.94f)
                curveToRelative(0f, 4.3f, -3.36f, 7.78f, -7.5f, 7.78f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17f, 16.72f)
                curveToRelative(-1.8f, 0f, -3.4f, -0.96f, -4.55f, -2.47f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 22f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                verticalLineTo(9f)
                curveToRelative(0f, -5f, -2f, -7f, -7f, -7f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                close()
            }
        }.build()
    }
    val Bookmark: ImageVector by lazy {
        ImageVector.Builder("ic_ix_bookmark", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 22f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                verticalLineTo(9f)
                curveToRelative(0f, -5f, -2f, -7f, -7f, -7f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17f, 2.44f)
                verticalLineToRelative(9.98f)
                curveToRelative(0f, 1.97f, -1.41f, 2.74f, -3.14f, 1.7f)
                lineToRelative(-1.32f, -0.79f)
                curveToRelative(-0.3f, -0.18f, -0.78f, -0.18f, -1.08f, 0f)
                lineToRelative(-1.32f, 0.79f)
                curveTo(8.41f, 15.15f, 7f, 14.39f, 7f, 12.42f)
                verticalLineTo(2.44f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 22f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                verticalLineTo(9f)
                curveToRelative(0f, -5f, -2f, -7f, -7f, -7f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17f, 2.44f)
                verticalLineToRelative(9.98f)
                curveToRelative(0f, 1.97f, -1.41f, 2.74f, -3.14f, 1.7f)
                lineToRelative(-1.32f, -0.79f)
                curveToRelative(-0.3f, -0.18f, -0.78f, -0.18f, -1.08f, 0f)
                lineToRelative(-1.32f, 0.79f)
                curveTo(8.41f, 15.15f, 7f, 14.39f, 7f, 12.42f)
                verticalLineTo(2.44f)
            }
        }.build()
    }
    val BookmarkBold: ImageVector by lazy {
        ImageVector.Builder("ic_ix_bookmark_bold", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(22f, 7.81f)
                verticalLineToRelative(8.38f)
                curveTo(22f, 19.4f, 19.4f, 22f, 16.19f, 22f)
                horizontalLineTo(7.81f)
                curveTo(4.6f, 22f, 2f, 19.4f, 2f, 16.19f)
                verticalLineTo(7.81f)
                curveToRelative(0f, -2.49f, 1.02f, -4.3f, 2.83f, -5.18f)
                curveToRelative(0.66f, -0.32f, 1.42f, 0.18f, 1.42f, 0.91f)
                verticalLineToRelative(8.88f)
                curveToRelative(0f, 1.19f, 0.46f, 2.14f, 1.29f, 2.62f)
                curveToRelative(0.84f, 0.47f, 1.9f, 0.37f, 2.98f, -0.28f)
                lineToRelative(1.3f, -0.78f)
                curveToRelative(0.08f, -0.04f, 0.28f, -0.04f, 0.34f, -0.01f)
                lineToRelative(1.32f, 0.79f)
                curveToRelative(0.72f, 0.43f, 1.34f, 0.57f, 1.84f, 0.57f)
                curveToRelative(0.52f, 0f, 0.92f, -0.16f, 1.16f, -0.3f)
                curveToRelative(0.81f, -0.47f, 1.27f, -1.42f, 1.27f, -2.61f)
                verticalLineTo(3.54f)
                curveToRelative(0f, -0.73f, 0.77f, -1.23f, 1.42f, -0.91f)
                curveTo(20.98f, 3.51f, 22f, 5.32f, 22f, 7.81f)
                close()
            }
            path(fill = SolidColor(Color(0xFF000000))) {
                moveTo(15.25f, 2f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                verticalLineToRelative(9.42f)
                curveToRelative(0f, 0.64f, -0.19f, 1.12f, -0.52f, 1.31f)
                curveToRelative(-0.34f, 0.2f, -0.88f, 0.1f, -1.48f, -0.26f)
                lineToRelative(-1.32f, -0.79f)
                curveToRelative(-0.51f, -0.31f, -1.35f, -0.31f, -1.86f, 0f)
                lineToRelative(-1.32f, 0.79f)
                curveToRelative(-0.6f, 0.36f, -1.14f, 0.45f, -1.48f, 0.26f)
                curveToRelative(-0.33f, -0.19f, -0.52f, -0.67f, -0.52f, -1.31f)
                verticalLineTo(3f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(6.5f)
                close()
            }
        }.build()
    }
    val Chart: ImageVector by lazy {
        ImageVector.Builder("ic_ix_chart", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 22f)
                horizontalLineToRelative(18f)
                moveTo(5.6f, 8.38f)
                horizontalLineTo(4f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineTo(18f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(1.6f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineTo(9.38f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                close()
                moveTo(12.8f, 5.19f)
                horizontalLineToRelative(-1.6f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineTo(18f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(1.6f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineTo(6.19f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                close()
                moveTo(20f, 2f)
                horizontalLineToRelative(-1.6f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineToRelative(15f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineTo(20f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineTo(3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                close()
            }
        }.build()
    }
    val Key: ImageVector by lazy {
        ImageVector.Builder("ic_ix_key", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19.79f, 14.93f)
                arcToRelative(7.575f, 7.575f, 0f, false, true, -7.6f, 1.87f)
                lineToRelative(-4.71f, 4.7f)
                curveToRelative(-0.34f, 0.35f, -1.01f, 0.56f, -1.49f, 0.49f)
                lineToRelative(-2.18f, -0.3f)
                curveToRelative(-0.72f, -0.1f, -1.39f, -0.78f, -1.5f, -1.5f)
                lineToRelative(-0.3f, -2.18f)
                curveToRelative(-0.07f, -0.48f, 0.16f, -1.15f, 0.49f, -1.49f)
                lineToRelative(4.7f, -4.7f)
                curveToRelative(-0.8f, -2.6f, -0.18f, -5.55f, 1.88f, -7.6f)
                curveToRelative(2.95f, -2.95f, 7.74f, -2.95f, 10.7f, 0f)
                curveToRelative(2.96f, 2.95f, 2.96f, 7.76f, 0.01f, 10.71f)
                close()
                moveTo(6.89f, 17.49f)
                lineToRelative(2.3f, 2.3f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.5f, 11f)
                arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, -3f)
                arcToRelative(1.5f, 1.5f, 0f, false, false, 0f, 3f)
                close()
            }
        }.build()
    }
    val Lock: ImageVector by lazy {
        ImageVector.Builder("ic_ix_lock", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 10f)
                verticalLineTo(8f)
                curveToRelative(0f, -3.31f, 1f, -6f, 6f, -6f)
                reflectiveCurveToRelative(6f, 2.69f, 6f, 6f)
                verticalLineToRelative(2f)
                moveTo(17f, 22f)
                horizontalLineTo(7f)
                curveToRelative(-4f, 0f, -5f, -1f, -5f, -5f)
                verticalLineToRelative(-2f)
                curveToRelative(0f, -4f, 1f, -5f, 5f, -5f)
                horizontalLineToRelative(10f)
                curveToRelative(4f, 0f, 5f, 1f, 5f, 5f)
                verticalLineToRelative(2f)
                curveToRelative(0f, 4f, -1f, 5f, -5f, 5f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15.996f, 16f)
                horizontalLineToRelative(0.01f)
                moveTo(11.995f, 16f)
                horizontalLineToRelative(0.01f)
                moveTo(7.995f, 16f)
                horizontalLineToRelative(0.008f)
            }
        }.build()
    }
    val UserMinus: ImageVector by lazy {
        ImageVector.Builder("ic_ix_user_minus", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 12f)
                arcToRelative(5f, 5f, 0f, true, false, 0f, -10f)
                arcToRelative(5f, 5f, 0f, false, false, 0f, 10f)
                close()
                moveTo(3.41f, 22f)
                curveToRelative(0f, -3.87f, 3.85f, -7f, 8.59f, -7f)
                curveToRelative(0.96f, 0f, 1.89f, 0.13f, 2.76f, 0.37f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 18f)
                curveToRelative(0f, 0.32f, -0.04f, 0.63f, -0.12f, 0.93f)
                curveToRelative(-0.09f, 0.4f, -0.25f, 0.79f, -0.46f, 1.13f)
                arcTo(3.97f, 3.97f, 0f, false, true, 18f, 22f)
                arcToRelative(3.92f, 3.92f, 0f, false, true, -2.66f, -1.03f)
                curveToRelative(-0.3f, -0.26f, -0.56f, -0.57f, -0.76f, -0.91f)
                arcTo(3.92f, 3.92f, 0f, false, true, 14f, 18f)
                arcToRelative(3.995f, 3.995f, 0f, false, true, 4f, -4f)
                curveToRelative(1.18f, 0f, 2.25f, 0.51f, 2.97f, 1.33f)
                curveToRelative(0.64f, 0.71f, 1.03f, 1.65f, 1.03f, 2.67f)
                close()
                moveTo(19.49f, 17.98f)
                horizontalLineToRelative(-2.98f)
            }
        }.build()
    }
    val Magic: ImageVector by lazy {
        ImageVector.Builder("ic_ix_magicpen", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3.5f, 20.5f)
                curveToRelative(0.83f, 0.83f, 2.17f, 0.83f, 3f, 0f)
                lineToRelative(13f, -13f)
                curveToRelative(0.83f, -0.83f, 0.83f, -2.17f, 0f, -3f)
                curveToRelative(-0.83f, -0.83f, -2.17f, -0.83f, -3f, 0f)
                lineToRelative(-13f, 13f)
                curveToRelative(-0.83f, 0.83f, -0.83f, 2.17f, 0f, 3f)
                close()
                moveTo(18.01f, 8.99f)
                lineToRelative(-3f, -3f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8.5f, 2.44f)
                lineTo(10f, 2f)
                lineToRelative(-0.44f, 1.5f)
                lineTo(10f, 5f)
                lineToRelative(-1.5f, -0.44f)
                lineTo(7f, 5f)
                lineToRelative(0.44f, -1.5f)
                lineTo(7f, 2f)
                lineToRelative(1.5f, 0.44f)
                close()
                moveTo(4.5f, 8.44f)
                lineTo(6f, 8f)
                lineToRelative(-0.44f, 1.5f)
                lineTo(6f, 11f)
                lineToRelative(-1.5f, -0.44f)
                lineTo(3f, 11f)
                lineToRelative(0.44f, -1.5f)
                lineTo(3f, 8f)
                lineToRelative(1.5f, 0.44f)
                close()
                moveTo(19.5f, 13.44f)
                lineTo(21f, 13f)
                lineToRelative(-0.44f, 1.5f)
                lineTo(21f, 16f)
                lineToRelative(-1.5f, -0.44f)
                lineTo(18f, 16f)
                lineToRelative(0.44f, -1.5f)
                lineTo(18f, 13f)
                lineToRelative(1.5f, 0.44f)
                close()
            }
        }.build()
    }
    val Danger: ImageVector by lazy {
        ImageVector.Builder("ic_ix_danger", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 9f)
                verticalLineToRelative(5f)
                moveTo(12f, 21.41f)
                horizontalLineTo(5.94f)
                curveToRelative(-3.47f, 0f, -4.92f, -2.48f, -3.24f, -5.51f)
                lineToRelative(3.12f, -5.62f)
                lineTo(8.76f, 5f)
                curveToRelative(1.78f, -3.21f, 4.7f, -3.21f, 6.48f, 0f)
                lineToRelative(2.94f, 5.29f)
                lineToRelative(3.12f, 5.62f)
                curveToRelative(1.68f, 3.03f, 0.22f, 5.51f, -3.24f, 5.51f)
                horizontalLineTo(12f)
                verticalLineToRelative(-0.01f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11.995f, 17f)
                horizontalLineToRelative(0.009f)
            }
        }.build()
    }
    val Clock: ImageVector by lazy {
        ImageVector.Builder("ic_ix_clock", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 12f)
                curveToRelative(0f, 5.52f, -4.48f, 10f, -10f, 10f)
                reflectiveCurveTo(2f, 17.52f, 2f, 12f)
                reflectiveCurveTo(6.48f, 2f, 12f, 2f)
                reflectiveCurveToRelative(10f, 4.48f, 10f, 10f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(15.71f, 15.18f)
                lineToRelative(-3.1f, -1.85f)
                curveToRelative(-0.54f, -0.32f, -0.98f, -1.09f, -0.98f, -1.72f)
                verticalLineToRelative(-4.1f)
            }
        }.build()
    }
    val Copy: ImageVector by lazy {
        ImageVector.Builder("ic_ix_copy", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(16f, 12.9f)
                verticalLineToRelative(4.2f)
                curveToRelative(0f, 3.5f, -1.4f, 4.9f, -4.9f, 4.9f)
                horizontalLineTo(6.9f)
                curveTo(3.4f, 22f, 2f, 20.6f, 2f, 17.1f)
                verticalLineToRelative(-4.2f)
                curveTo(2f, 9.4f, 3.4f, 8f, 6.9f, 8f)
                horizontalLineToRelative(4.2f)
                curveToRelative(3.5f, 0f, 4.9f, 1.4f, 4.9f, 4.9f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 6.9f)
                verticalLineToRelative(4.2f)
                curveToRelative(0f, 3.5f, -1.4f, 4.9f, -4.9f, 4.9f)
                horizontalLineTo(16f)
                verticalLineToRelative(-3.1f)
                curveTo(16f, 9.4f, 14.6f, 8f, 11.1f, 8f)
                horizontalLineTo(8f)
                verticalLineTo(6.9f)
                curveTo(8f, 3.4f, 9.4f, 2f, 12.9f, 2f)
                horizontalLineToRelative(4.2f)
                curveTo(20.6f, 2f, 22f, 3.4f, 22f, 6.9f)
                close()
            }
        }.build()
    }
    val Edit: ImageVector by lazy {
        ImageVector.Builder("ic_ix_edit2", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(13.26f, 3.6f)
                lineToRelative(-8.21f, 8.69f)
                curveToRelative(-0.31f, 0.33f, -0.61f, 0.98f, -0.67f, 1.43f)
                lineToRelative(-0.37f, 3.24f)
                curveToRelative(-0.13f, 1.17f, 0.71f, 1.97f, 1.87f, 1.77f)
                lineToRelative(3.22f, -0.55f)
                curveToRelative(0.45f, -0.08f, 1.08f, -0.41f, 1.39f, -0.75f)
                lineToRelative(8.21f, -8.69f)
                curveToRelative(1.42f, -1.5f, 2.06f, -3.21f, -0.15f, -5.3f)
                curveToRelative(-2.2f, -2.07f, -3.87f, -1.34f, -5.29f, 0.16f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11.89f, 5.05f)
                arcToRelative(6.126f, 6.126f, 0f, false, false, 5.45f, 5.15f)
                moveTo(3f, 22f)
                horizontalLineToRelative(18f)
            }
        }.build()
    }
    val Trash: ImageVector by lazy {
        ImageVector.Builder("ic_ix_trash", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(21f, 5.98f)
                curveToRelative(-3.33f, -0.33f, -6.68f, -0.5f, -10.02f, -0.5f)
                curveToRelative(-1.98f, 0f, -3.96f, 0.1f, -5.94f, 0.3f)
                lineTo(3f, 5.98f)
                moveTo(8.5f, 4.97f)
                lineToRelative(0.22f, -1.31f)
                curveTo(8.88f, 2.71f, 9f, 2f, 10.69f, 2f)
                horizontalLineToRelative(2.62f)
                curveToRelative(1.69f, 0f, 1.82f, 0.75f, 1.97f, 1.67f)
                lineToRelative(0.22f, 1.3f)
                moveTo(18.85f, 9.14f)
                lineToRelative(-0.65f, 10.07f)
                curveTo(18.09f, 20.78f, 18f, 22f, 15.21f, 22f)
                horizontalLineTo(8.79f)
                curveTo(6f, 22f, 5.91f, 20.78f, 5.8f, 19.21f)
                lineTo(5.15f, 9.14f)
                moveTo(10.33f, 16.5f)
                horizontalLineToRelative(3.33f)
                moveTo(9.5f, 12.5f)
                horizontalLineToRelative(5f)
            }
        }.build()
    }
    val Messages: ImageVector by lazy {
        ImageVector.Builder("ic_ix_messages2", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(18.47f, 16.83f)
                lineToRelative(0.39f, 3.16f)
                curveToRelative(0.1f, 0.83f, -0.79f, 1.41f, -1.5f, 0.98f)
                lineToRelative(-4.19f, -2.49f)
                curveToRelative(-0.46f, 0f, -0.91f, -0.03f, -1.35f, -0.09f)
                arcTo(4.86f, 4.86f, 0f, false, false, 13f, 15.23f)
                curveToRelative(0f, -2.84f, -2.46f, -5.14f, -5.5f, -5.14f)
                curveToRelative(-1.16f, 0f, -2.23f, 0.33f, -3.12f, 0.91f)
                curveToRelative(-0.03f, -0.25f, -0.04f, -0.5f, -0.04f, -0.76f)
                curveTo(4.34f, 5.69f, 8.29f, 2f, 13.17f, 2f)
                reflectiveCurveTo(22f, 5.69f, 22f, 10.24f)
                curveToRelative(0f, 2.7f, -1.39f, 5.09f, -3.53f, 6.59f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13f, 15.23f)
                curveToRelative(0f, 1.19f, -0.44f, 2.29f, -1.18f, 3.16f)
                curveToRelative(-0.99f, 1.2f, -2.56f, 1.97f, -4.32f, 1.97f)
                lineToRelative(-2.61f, 1.55f)
                curveToRelative(-0.44f, 0.27f, -1f, -0.1f, -0.94f, -0.61f)
                lineToRelative(0.25f, -1.97f)
                curveTo(2.86f, 18.4f, 2f, 16.91f, 2f, 15.23f)
                curveToRelative(0f, -1.76f, 0.94f, -3.31f, 2.38f, -4.23f)
                curveToRelative(0.89f, -0.58f, 1.96f, -0.91f, 3.12f, -0.91f)
                curveToRelative(3.04f, 0f, 5.5f, 2.3f, 5.5f, 5.14f)
                close()
            }
        }.build()
    }
    val Link: ImageVector by lazy {
        ImageVector.Builder("ic_ix_link21", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13.06f, 10.94f)
                arcToRelative(5.74f, 5.74f, 0f, false, true, 0f, 8.13f)
                curveToRelative(-2.25f, 2.24f, -5.89f, 2.25f, -8.13f, 0f)
                curveToRelative(-2.24f, -2.25f, -2.25f, -5.89f, 0f, -8.13f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(10.59f, 13.41f)
                curveToRelative(-2.34f, -2.34f, -2.34f, -6.14f, 0f, -8.49f)
                curveToRelative(2.34f, -2.35f, 6.14f, -2.34f, 8.49f, 0f)
                curveToRelative(2.35f, 2.34f, 2.34f, 6.14f, 0f, 8.49f)
            }
        }.build()
    }
    val Tick: ImageVector by lazy {
        ImageVector.Builder("ic_ix_tick_circle", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 22f)
                curveToRelative(5.5f, 0f, 10f, -4.5f, 10f, -10f)
                reflectiveCurveTo(17.5f, 2f, 12f, 2f)
                reflectiveCurveTo(2f, 6.5f, 2f, 12f)
                reflectiveCurveToRelative(4.5f, 10f, 10f, 10f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(7.75f, 12f)
                lineToRelative(2.83f, 2.83f)
                lineToRelative(5.67f, -5.66f)
            }
        }.build()
    }
    val Add: ImageVector by lazy {
        ImageVector.Builder("ic_ix_add", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 12f)
                horizontalLineToRelative(12f)
                moveTo(12f, 18f)
                verticalLineTo(6f)
            }
        }.build()
    }
    val Hashtag: ImageVector by lazy {
        ImageVector.Builder("ic_ix_hashtag", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(10f, 3f)
                lineTo(8f, 21f)
                moveTo(16f, 3f)
                lineToRelative(-2f, 18f)
                moveTo(3.5f, 9f)
                horizontalLineToRelative(18f)
                moveTo(2.5f, 15f)
                horizontalLineToRelative(18f)
            }
        }.build()
    }
    val QuoteUp: ImageVector by lazy {
        ImageVector.Builder("ic_ix_quote_up", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 12.35f)
                horizontalLineToRelative(5.8f)
                curveToRelative(1.53f, 0f, 2.58f, 1.16f, 2.58f, 2.58f)
                verticalLineToRelative(3.22f)
                curveToRelative(0f, 1.42f, -1.05f, 2.58f, -2.58f, 2.58f)
                horizontalLineTo(4.58f)
                curveTo(3.16f, 20.73f, 2f, 19.57f, 2f, 18.15f)
                verticalLineToRelative(-5.8f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 12.35f)
                curveTo(2f, 6.3f, 3.13f, 5.3f, 6.53f, 3.28f)
                moveTo(13.63f, 12.35f)
                horizontalLineToRelative(5.8f)
                curveToRelative(1.53f, 0f, 2.58f, 1.16f, 2.58f, 2.58f)
                verticalLineToRelative(3.22f)
                curveToRelative(0f, 1.42f, -1.05f, 2.58f, -2.58f, 2.58f)
                horizontalLineToRelative(-3.22f)
                curveToRelative(-1.42f, 0f, -2.58f, -1.16f, -2.58f, -2.58f)
                verticalLineToRelative(-5.8f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13.63f, 12.35f)
                curveToRelative(0f, -6.05f, 1.13f, -7.05f, 4.53f, -9.07f)
            }
        }.build()
    }
    val Server: ImageVector by lazy {
        ImageVector.Builder("ic_ix_driver", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19.32f, 10f)
                horizontalLineTo(4.69f)
                curveToRelative(-1.48f, 0f, -2.68f, -1.21f, -2.68f, -2.68f)
                verticalLineTo(4.69f)
                curveToRelative(0f, -1.48f, 1.21f, -2.68f, 2.68f, -2.68f)
                horizontalLineToRelative(14.63f)
                curveTo(20.8f, 2.01f, 22f, 3.22f, 22f, 4.69f)
                verticalLineToRelative(2.63f)
                curveTo(22f, 8.79f, 20.79f, 10f, 19.32f, 10f)
                close()
                moveTo(19.32f, 22f)
                horizontalLineTo(4.69f)
                curveToRelative(-1.48f, 0f, -2.68f, -1.21f, -2.68f, -2.68f)
                verticalLineToRelative(-2.63f)
                curveToRelative(0f, -1.48f, 1.21f, -2.68f, 2.68f, -2.68f)
                horizontalLineToRelative(14.63f)
                curveToRelative(1.48f, 0f, 2.68f, 1.21f, 2.68f, 2.68f)
                verticalLineToRelative(2.63f)
                curveToRelative(0f, 1.47f, -1.21f, 2.68f, -2.68f, 2.68f)
                close()
                moveTo(6f, 5f)
                verticalLineToRelative(2f)
                moveTo(10f, 5f)
                verticalLineToRelative(2f)
                moveTo(6f, 17f)
                verticalLineToRelative(2f)
                moveTo(10f, 17f)
                verticalLineToRelative(2f)
                moveTo(14f, 6f)
                horizontalLineToRelative(4f)
                moveTo(14f, 18f)
                horizontalLineToRelative(4f)
            }
        }.build()
    }
    val Note: ImageVector by lazy {
        ImageVector.Builder("ic_ix_note", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20f, 8.25f)
                verticalLineTo(18f)
                curveToRelative(0f, 3f, -1.79f, 4f, -4f, 4f)
                horizontalLineTo(8f)
                curveToRelative(-2.21f, 0f, -4f, -1f, -4f, -4f)
                verticalLineTo(8.25f)
                curveToRelative(0f, -3.25f, 1.79f, -4f, 4f, -4f)
                curveToRelative(0f, 0.62f, 0.25f, 1.18f, 0.66f, 1.59f)
                curveToRelative(0.41f, 0.41f, 0.97f, 0.66f, 1.59f, 0.66f)
                horizontalLineToRelative(3.5f)
                curveTo(14.99f, 6.5f, 16f, 5.49f, 16f, 4.25f)
                curveToRelative(2.21f, 0f, 4f, 0.75f, 4f, 4f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(16f, 4.25f)
                curveToRelative(0f, 1.24f, -1.01f, 2.25f, -2.25f, 2.25f)
                horizontalLineToRelative(-3.5f)
                curveToRelative(-0.62f, 0f, -1.18f, -0.25f, -1.59f, -0.66f)
                curveTo(8.25f, 5.43f, 8f, 4.87f, 8f, 4.25f)
                curveTo(8f, 3.01f, 9.01f, 2f, 10.25f, 2f)
                horizontalLineToRelative(3.5f)
                curveToRelative(0.62f, 0f, 1.18f, 0.25f, 1.59f, 0.66f)
                curveToRelative(0.41f, 0.41f, 0.66f, 0.97f, 0.66f, 1.59f)
                close()
                moveTo(8f, 13f)
                horizontalLineToRelative(4f)
                moveTo(8f, 17f)
                horizontalLineToRelative(8f)
            }
        }.build()
    }
    val People: ImageVector by lazy {
        ImageVector.Builder("ic_ix_people", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(18f, 7.16f)
                arcToRelative(0.605f, 0.605f, 0f, false, false, -0.19f, 0f)
                arcToRelative(2.573f, 2.573f, 0f, false, true, -2.48f, -2.58f)
                curveToRelative(0f, -1.43f, 1.15f, -2.58f, 2.58f, -2.58f)
                arcToRelative(2.58f, 2.58f, 0f, false, true, 2.58f, 2.58f)
                arcTo(2.589f, 2.589f, 0f, false, true, 18f, 7.16f)
                close()
                moveTo(16.97f, 14.44f)
                curveToRelative(1.37f, 0.23f, 2.88f, -0.01f, 3.94f, -0.72f)
                curveToRelative(1.41f, -0.94f, 1.41f, -2.48f, 0f, -3.42f)
                curveToRelative(-1.07f, -0.71f, -2.6f, -0.95f, -3.97f, -0.71f)
                moveTo(5.97f, 7.16f)
                curveToRelative(0.06f, -0.01f, 0.13f, -0.01f, 0.19f, 0f)
                arcToRelative(2.573f, 2.573f, 0f, false, false, 2.48f, -2.58f)
                curveTo(8.64f, 3.15f, 7.49f, 2f, 6.06f, 2f)
                arcToRelative(2.58f, 2.58f, 0f, false, false, -2.58f, 2.58f)
                curveToRelative(0.01f, 1.4f, 1.11f, 2.53f, 2.49f, 2.58f)
                close()
                moveTo(7f, 14.44f)
                curveToRelative(-1.37f, 0.23f, -2.88f, -0.01f, -3.94f, -0.72f)
                curveToRelative(-1.41f, -0.94f, -1.41f, -2.48f, 0f, -3.42f)
                curveToRelative(1.07f, -0.71f, 2.6f, -0.95f, 3.97f, -0.71f)
                moveTo(12f, 14.63f)
                arcToRelative(0.605f, 0.605f, 0f, false, false, -0.19f, 0f)
                arcToRelative(2.573f, 2.573f, 0f, false, true, -2.48f, -2.58f)
                curveToRelative(0f, -1.43f, 1.15f, -2.58f, 2.58f, -2.58f)
                arcToRelative(2.58f, 2.58f, 0f, false, true, 2.58f, 2.58f)
                curveToRelative(-0.01f, 1.4f, -1.11f, 2.54f, -2.49f, 2.58f)
                close()
                moveTo(9.09f, 17.78f)
                curveToRelative(-1.41f, 0.94f, -1.41f, 2.48f, 0f, 3.42f)
                curveToRelative(1.6f, 1.07f, 4.22f, 1.07f, 5.82f, 0f)
                curveToRelative(1.41f, -0.94f, 1.41f, -2.48f, 0f, -3.42f)
                curveToRelative(-1.59f, -1.06f, -4.22f, -1.06f, -5.82f, 0f)
                close()
            }
        }.build()
    }
    val EyeSlash: ImageVector by lazy {
        ImageVector.Builder("ic_ix_eye_slash", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveToRelative(14.53f, 9.47f)
                lineToRelative(-5.06f, 5.06f)
                arcToRelative(3.576f, 3.576f, 0f, true, true, 5.06f, -5.06f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17.82f, 5.77f)
                curveTo(16.07f, 4.45f, 14.07f, 3.73f, 12f, 3.73f)
                curveToRelative(-3.53f, 0f, -6.82f, 2.08f, -9.11f, 5.68f)
                curveToRelative(-0.9f, 1.41f, -0.9f, 3.78f, 0f, 5.19f)
                curveToRelative(0.79f, 1.24f, 1.71f, 2.31f, 2.71f, 3.17f)
                moveTo(8.42f, 19.53f)
                curveToRelative(1.14f, 0.48f, 2.35f, 0.74f, 3.58f, 0.74f)
                curveToRelative(3.53f, 0f, 6.82f, -2.08f, 9.11f, -5.68f)
                curveToRelative(0.9f, -1.41f, 0.9f, -3.78f, 0f, -5.19f)
                curveToRelative(-0.33f, -0.52f, -0.69f, -1.01f, -1.06f, -1.47f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15.51f, 12.7f)
                arcToRelative(3.565f, 3.565f, 0f, false, true, -2.82f, 2.82f)
                moveTo(9.47f, 14.53f)
                lineTo(2f, 22f)
                moveTo(22f, 2f)
                lineToRelative(-7.47f, 7.47f)
            }
        }.build()
    }
    val Video: ImageVector by lazy {
        ImageVector.Builder("ic_ix_video_play", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 15f)
                verticalLineTo(9f)
                curveToRelative(0f, -5f, -2f, -7f, -7f, -7f)
                horizontalLineTo(9f)
                curveTo(4f, 2f, 2f, 4f, 2f, 9f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 5f, 2f, 7f, 7f, 7f)
                horizontalLineToRelative(6f)
                curveToRelative(5f, 0f, 7f, -2f, 7f, -7f)
                close()
                moveTo(2.52f, 7.11f)
                horizontalLineToRelative(18.96f)
                moveTo(8.52f, 2.11f)
                verticalLineToRelative(4.86f)
                moveTo(15.48f, 2.11f)
                verticalLineToRelative(4.41f)
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.75f, 14.45f)
                verticalLineToRelative(-1.2f)
                curveToRelative(0f, -1.54f, 1.09f, -2.17f, 2.42f, -1.4f)
                lineToRelative(1.04f, 0.6f)
                lineToRelative(1.04f, 0.6f)
                curveToRelative(1.33f, 0.77f, 1.33f, 2.03f, 0f, 2.8f)
                lineToRelative(-1.04f, 0.6f)
                lineToRelative(-1.04f, 0.6f)
                curveToRelative(-1.33f, 0.77f, -2.42f, 0.14f, -2.42f, -1.4f)
                verticalLineToRelative(-1.2f)
                verticalLineToRelative(0f)
                close()
            }
        }.build()
    }
    val ArrowDown: ImageVector by lazy {
        ImageVector.Builder("ic_ix_arrow_down", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(18.07f, 14.43f)
                lineTo(12f, 20.5f)
                lineToRelative(-6.07f, -6.07f)
                moveTo(12f, 3.5f)
                verticalLineToRelative(16.83f)
            }
        }.build()
    }
    val ChevronDown: ImageVector by lazy {
        ImageVector.Builder("ic_ix_arrow_down2", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19.92f, 8.95f)
                lineToRelative(-6.52f, 6.52f)
                curveToRelative(-0.77f, 0.77f, -2.03f, 0.77f, -2.8f, 0f)
                lineTo(4.08f, 8.95f)
            }
        }.build()
    }
    val ChevronUp: ImageVector by lazy {
        ImageVector.Builder("ic_ix_arrow_up2", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19.92f, 15.05f)
                lineTo(13.4f, 8.53f)
                curveToRelative(-0.77f, -0.77f, -2.03f, -0.77f, -2.8f, 0f)
                lineToRelative(-6.52f, 6.52f)
            }
        }.build()
    }
    val Minus: ImageVector by lazy {
        ImageVector.Builder("ic_ix_minus_circle", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11.92f, 22f)
                curveToRelative(5.5f, 0f, 10f, -4.5f, 10f, -10f)
                reflectiveCurveToRelative(-4.5f, -10f, -10f, -10f)
                reflectiveCurveToRelative(-10f, 4.5f, -10f, 10f)
                reflectiveCurveToRelative(4.5f, 10f, 10f, 10f)
                close()
                moveTo(7.92f, 12f)
                horizontalLineToRelative(8f)
            }
        }.build()
    }
    val Brush: ImageVector by lazy {
        ImageVector.Builder("ic_ix_brush", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(21.81f, 3.94f)
                curveToRelative(-1.54f, 3.84f, -5.4f, 9.06f, -8.63f, 11.65f)
                lineToRelative(-1.97f, 1.58f)
                curveToRelative(-0.25f, 0.18f, -0.5f, 0.34f, -0.78f, 0.45f)
                curveToRelative(0f, -0.18f, -0.01f, -0.38f, -0.04f, -0.57f)
                curveToRelative(-0.11f, -0.84f, -0.49f, -1.62f, -1.16f, -2.29f)
                curveToRelative(-0.68f, -0.68f, -1.51f, -1.08f, -2.36f, -1.19f)
                curveToRelative(-0.2f, -0.01f, -0.4f, -0.03f, -0.6f, -0.01f)
                curveToRelative(0.11f, -0.31f, 0.28f, -0.6f, 0.49f, -0.84f)
                lineToRelative(1.56f, -1.97f)
                curveToRelative(2.58f, -3.23f, 7.82f, -7.11f, 11.65f, -8.64f)
                curveToRelative(0.59f, -0.22f, 1.16f, -0.06f, 1.52f, 0.31f)
                curveToRelative(0.38f, 0.37f, 0.56f, 0.94f, 0.32f, 1.52f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(10.43f, 17.62f)
                curveToRelative(0f, 1.1f, -0.42f, 2.15f, -1.21f, 2.95f)
                curveToRelative(-0.61f, 0.61f, -1.44f, 1.03f, -2.43f, 1.16f)
                lineTo(4.33f, 22f)
                curveToRelative(-1.34f, 0.15f, -2.49f, -0.99f, -2.33f, -2.35f)
                lineToRelative(0.27f, -2.46f)
                curveToRelative(0.24f, -2.19f, 2.07f, -3.59f, 4.01f, -3.63f)
                curveToRelative(0.2f, -0.01f, 0.41f, 0f, 0.6f, 0.01f)
                curveToRelative(0.85f, 0.11f, 1.68f, 0.5f, 2.36f, 1.19f)
                curveToRelative(0.67f, 0.67f, 1.05f, 1.45f, 1.16f, 2.29f)
                curveToRelative(0.01f, 0.19f, 0.03f, 0.38f, 0.03f, 0.57f)
                close()
                moveTo(14.24f, 14.47f)
                curveToRelative(0f, -2.61f, -2.12f, -4.73f, -4.73f, -4.73f)
            }
        }.build()
    }
    val Volume: ImageVector by lazy {
        ImageVector.Builder("ic_ix_volume_high", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f) {
                moveTo(2f, 10f)
                verticalLineToRelative(4f)
                curveToRelative(0f, 2f, 1f, 3f, 3f, 3f)
                horizontalLineToRelative(1.43f)
                curveToRelative(0.37f, 0f, 0.74f, 0.11f, 1.06f, 0.3f)
                lineToRelative(2.92f, 1.83f)
                curveToRelative(2.52f, 1.58f, 4.59f, 0.43f, 4.59f, -2.54f)
                verticalLineTo(7.41f)
                curveToRelative(0f, -2.98f, -2.07f, -4.12f, -4.59f, -2.54f)
                lineTo(7.49f, 6.7f)
                curveToRelative(-0.32f, 0.19f, -0.69f, 0.3f, -1.06f, 0.3f)
                horizontalLineTo(5f)
                curveToRelative(-2f, 0f, -3f, 1f, -3f, 3f)
                close()
            }
            path(stroke = SolidColor(Color(0xFF000000)), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(18f, 8f)
                arcToRelative(6.66f, 6.66f, 0f, false, true, 0f, 8f)
                moveTo(19.83f, 5.5f)
                arcToRelative(10.83f, 10.83f, 0f, false, true, 0f, 13f)
            }
        }.build()
    }
}
