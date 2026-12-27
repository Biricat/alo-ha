package app.marumaru.ui.screens

import app.marumaru.i18n.uiText

enum class AutoplayMode {
    Always, Wifi, Never;

    val label get() = when (this) {
        Always -> uiText.always
        Wifi -> uiText.onWiFiOnly
        Never -> uiText.never
    }
}
