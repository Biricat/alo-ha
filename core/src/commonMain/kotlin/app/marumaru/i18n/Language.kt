package app.marumaru.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.marumaru.platform.deviceLanguage

var uiText by mutableStateOf(stringsFor(if (previewStrings) "en-XA" else deviceLanguage()))
    private set

/** Called by the host when the system or per-app interface language changes. */
fun useInterfaceLanguage(tag: String) {
    uiText = stringsFor(if (previewStrings) "en-XA" else tag)
}
