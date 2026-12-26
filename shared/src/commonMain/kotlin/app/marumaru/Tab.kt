package app.marumaru

import app.marumaru.ui.theme.Ix
import androidx.compose.ui.graphics.vector.ImageVector

enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector, val longPress: String) {
    Home("Home", Ix.Home, Ix.HomeBold, "Filter and display"),
    Discover("Discover", Ix.Search, Ix.SearchBold, "Search"),
    Compose("Post", Ix.AddSquare, Ix.AddSquareBold, "New post"),
    Inbox("Inbox", Ix.Notification, Ix.NotificationBold, "Filter notifications"),
    Settings("Settings", Ix.Setting, Ix.Setting, "Settings"),
}
