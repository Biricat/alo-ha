package app.marumaru

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import app.marumaru.res.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource

/**
 * Iconsax icons (Linear, plus Bold for "active" states), converted from iconsax-react 0.0.8 (MIT)
 * into composeResources/drawable/ic_ix_*.xml. Use as `Ix.Heart.vec()`.
 */
object Ix {
    val Home = Res.drawable.ic_ix_home2
    val HomeBold = Res.drawable.ic_ix_home2_bold
    val Search = Res.drawable.ic_ix_search_normal1
    val SearchBold = Res.drawable.ic_ix_search_normal1_bold
    val AddSquare = Res.drawable.ic_ix_add_square
    val AddSquareBold = Res.drawable.ic_ix_add_square_bold
    val Notification = Res.drawable.ic_ix_notification
    val NotificationBold = Res.drawable.ic_ix_notification_bold
    val User = Res.drawable.ic_ix_user
    val UserBold = Res.drawable.ic_ix_user_bold
    val UserAdd = Res.drawable.ic_ix_user_add
    val Accounts = Res.drawable.ic_ix_profile2_user
    val Heart = Res.drawable.ic_ix_heart
    val HeartBold = Res.drawable.ic_ix_heart_bold
    val Message = Res.drawable.ic_ix_message
    val Repeat = Res.drawable.ic_ix_repeat
    val RepeatBold = Res.drawable.ic_ix_repeat_bold
    val Send = Res.drawable.ic_ix_send2
    val More = Res.drawable.ic_ix_more
    val PictureFrame = Res.drawable.ic_ix_pip
    val Maximize = Res.drawable.ic_ix_maximize
    val Setting = Res.drawable.ic_ix_setting2
    val Filter = Res.drawable.ic_ix_setting4
    val Refresh = Res.drawable.ic_ix_refresh
    val Close = Res.drawable.ic_ix_close_circle
    val ArrowLeft = Res.drawable.ic_ix_arrow_left
    val ArrowRight = Res.drawable.ic_ix_arrow_right2
    val GalleryAdd = Res.drawable.ic_ix_gallery_add
    val Gallery = Res.drawable.ic_ix_gallery
    val Eye = Res.drawable.ic_ix_eye
    val Blur = Res.drawable.ic_ix_blur
    val Info = Res.drawable.ic_ix_info_circle
    val Document = Res.drawable.ic_ix_document_text
    val Logout = Res.drawable.ic_ix_logout
    val Open = Res.drawable.ic_ix_export_square
    val ArrowUp = Res.drawable.ic_ix_arrow_up
    val ArrowUpBold = Res.drawable.ic_ix_arrow_up_bold
    val Flash = Res.drawable.ic_ix_flash
    val FlashBold = Res.drawable.ic_ix_flash_bold
    val Emoji = Res.drawable.ic_ix_emoji_happy
    val EmojiBold = Res.drawable.ic_ix_emoji_happy_bold
    val Star = Res.drawable.ic_ix_star1
    val StarBold = Res.drawable.ic_ix_star1_bold
    val PlayBold = Res.drawable.ic_ix_play_bold
    val Play = Res.drawable.ic_ix_play
    val Pause = Res.drawable.ic_ix_pause
    val Global = Res.drawable.ic_ix_global
    val Mention = Res.drawable.ic_ix_sms
    val Feeds = Res.drawable.ic_ix_category
    val Flag = Res.drawable.ic_ix_flag
    val Forbidden = Res.drawable.ic_ix_forbidden
    val VolumeSlash = Res.drawable.ic_ix_volume_slash
    val Shield = Res.drawable.ic_ix_shield_security
    val Translate = Res.drawable.ic_ix_translate
    val Language = Res.drawable.ic_ix_language_square
    val Bookmark = Res.drawable.ic_ix_bookmark
    val BookmarkBold = Res.drawable.ic_ix_bookmark_bold
    val Chart = Res.drawable.ic_ix_chart
    val Key = Res.drawable.ic_ix_key
    val Lock = Res.drawable.ic_ix_lock
    val UserMinus = Res.drawable.ic_ix_user_minus
    val Magic = Res.drawable.ic_ix_magicpen
    val Danger = Res.drawable.ic_ix_danger
    val Clock = Res.drawable.ic_ix_clock
    val Copy = Res.drawable.ic_ix_copy
    val Edit = Res.drawable.ic_ix_edit2
    val Trash = Res.drawable.ic_ix_trash
    val Messages = Res.drawable.ic_ix_messages2
    val MessagesBold = Res.drawable.ic_ix_messages2_bold
    val Link = Res.drawable.ic_ix_link21
    val Tick = Res.drawable.ic_ix_tick_circle
    val Add = Res.drawable.ic_ix_add
    val Hashtag = Res.drawable.ic_ix_hashtag
    val QuoteUp = Res.drawable.ic_ix_quote_up
    val Server = Res.drawable.ic_ix_driver
    val Note = Res.drawable.ic_ix_note
    val People = Res.drawable.ic_ix_people
    val EyeSlash = Res.drawable.ic_ix_eye_slash
    val Video = Res.drawable.ic_ix_video_play
    val ArrowDown = Res.drawable.ic_ix_arrow_down
    val ChevronDown = Res.drawable.ic_ix_arrow_down2
    val ChevronUp = Res.drawable.ic_ix_arrow_up2
    val Minus = Res.drawable.ic_ix_minus_circle
    val Brush = Res.drawable.ic_ix_brush
    val Volume = Res.drawable.ic_ix_volume_high
}

@Composable
fun DrawableResource.vec(): ImageVector = vectorResource(this)
