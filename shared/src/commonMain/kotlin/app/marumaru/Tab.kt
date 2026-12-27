package app.marumaru

import androidx.compose.ui.graphics.vector.ImageVector
import app.marumaru.i18n.uiText
import app.marumaru.ui.theme.Ix

enum class Tab(val icon: ImageVector, val selectedIcon: ImageVector) {
    Home(Ix.Home, Ix.HomeBold),
    Discover(Ix.Search, Ix.SearchBold),
    Compose(Ix.Edit, Ix.Edit),
    Inbox(Ix.Notification, Ix.NotificationBold),
    Settings(Ix.Setting, Ix.Setting);

    val label get() = when (this) {
        Home -> uiText.home
        Discover -> uiText.discover
        Compose -> uiText.post
        Inbox -> uiText.inbox
        Settings -> uiText.settings
    }

    val longPress get() = when (this) {
        Home -> uiText.filterAndDisplay
        Discover -> uiText.search
        Compose -> uiText.newPost
        Inbox -> uiText.filterNotifications
        Settings -> uiText.settings
    }
}
