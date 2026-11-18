package app.marumaru.ui.theme

import app.marumaru.R
import app.marumaru.features.Feeds
import app.marumaru.features.Message
import app.marumaru.features.Messages
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource

/**
 * Iconsax icons (Linear, plus Bold for "active" states), converted from iconsax-react 0.0.8 (MIT)
 * into res/drawable/ic_ix_*.xml. Use as `Ix.Heart.vec()`.
 */
object Ix {
    val Home = R.drawable.ic_ix_home2
    val HomeBold = R.drawable.ic_ix_home2_bold
    val Search = R.drawable.ic_ix_search_normal1
    val SearchBold = R.drawable.ic_ix_search_normal1_bold
    val AddSquare = R.drawable.ic_ix_add_square
    val AddSquareBold = R.drawable.ic_ix_add_square_bold
    val Notification = R.drawable.ic_ix_notification
    val NotificationBold = R.drawable.ic_ix_notification_bold
    val User = R.drawable.ic_ix_user
    val UserBold = R.drawable.ic_ix_user_bold
    val UserAdd = R.drawable.ic_ix_user_add
    val Accounts = R.drawable.ic_ix_profile2_user
    val Heart = R.drawable.ic_ix_heart
    val HeartBold = R.drawable.ic_ix_heart_bold
    val Message = R.drawable.ic_ix_message
    val Repeat = R.drawable.ic_ix_repeat
    val RepeatBold = R.drawable.ic_ix_repeat_bold
    val Send = R.drawable.ic_ix_send2
    val More = R.drawable.ic_ix_more
    val PictureFrame = R.drawable.ic_ix_pip
    val Maximize = R.drawable.ic_ix_maximize
    val Setting = R.drawable.ic_ix_setting2
    val Filter = R.drawable.ic_ix_setting4
    val Refresh = R.drawable.ic_ix_refresh
    val Close = R.drawable.ic_ix_close_circle
    val ArrowLeft = R.drawable.ic_ix_arrow_left
    val ArrowRight = R.drawable.ic_ix_arrow_right2
    val GalleryAdd = R.drawable.ic_ix_gallery_add
    val Gallery = R.drawable.ic_ix_gallery
    val Eye = R.drawable.ic_ix_eye
    val Blur = R.drawable.ic_ix_blur
    val Info = R.drawable.ic_ix_info_circle
    val Document = R.drawable.ic_ix_document_text
    val Logout = R.drawable.ic_ix_logout
    val Open = R.drawable.ic_ix_export_square
    val ArrowUp = R.drawable.ic_ix_arrow_up
    val ArrowUpBold = R.drawable.ic_ix_arrow_up_bold
    val Flash = R.drawable.ic_ix_flash
    val FlashBold = R.drawable.ic_ix_flash_bold
    val Emoji = R.drawable.ic_ix_emoji_happy
    val EmojiBold = R.drawable.ic_ix_emoji_happy_bold
    val Star = R.drawable.ic_ix_star1
    val StarBold = R.drawable.ic_ix_star1_bold
    val PlayBold = R.drawable.ic_ix_play_bold
    val Global = R.drawable.ic_ix_global
    val Mention = R.drawable.ic_ix_sms
    val Feeds = R.drawable.ic_ix_category
    val Flag = R.drawable.ic_ix_flag
    val Forbidden = R.drawable.ic_ix_forbidden
    val VolumeSlash = R.drawable.ic_ix_volume_slash
    val Shield = R.drawable.ic_ix_shield_security
    val Translate = R.drawable.ic_ix_translate
    val Language = R.drawable.ic_ix_language_square
    val Bookmark = R.drawable.ic_ix_bookmark
    val BookmarkBold = R.drawable.ic_ix_bookmark_bold
    val Chart = R.drawable.ic_ix_chart
    val Key = R.drawable.ic_ix_key
    val Lock = R.drawable.ic_ix_lock
    val UserMinus = R.drawable.ic_ix_user_minus
    val Magic = R.drawable.ic_ix_magicpen
    val Danger = R.drawable.ic_ix_danger
    val Clock = R.drawable.ic_ix_clock
    val Copy = R.drawable.ic_ix_copy
    val Edit = R.drawable.ic_ix_edit2
    val Trash = R.drawable.ic_ix_trash
    val Messages = R.drawable.ic_ix_messages2
    val Link = R.drawable.ic_ix_link21
    val Tick = R.drawable.ic_ix_tick_circle
    val Add = R.drawable.ic_ix_add
    val Hashtag = R.drawable.ic_ix_hashtag
    val QuoteUp = R.drawable.ic_ix_quote_up
    val Server = R.drawable.ic_ix_driver
    val Note = R.drawable.ic_ix_note
    val People = R.drawable.ic_ix_people
    val EyeSlash = R.drawable.ic_ix_eye_slash
    val Video = R.drawable.ic_ix_video_play
    val ArrowDown = R.drawable.ic_ix_arrow_down
    val ChevronDown = R.drawable.ic_ix_arrow_down2
    val ChevronUp = R.drawable.ic_ix_arrow_up2
    val Minus = R.drawable.ic_ix_minus_circle
    val Brush = R.drawable.ic_ix_brush
    val Volume = R.drawable.ic_ix_volume_high
}

@Composable
fun Int.vec(): ImageVector = ImageVector.vectorResource(this)
