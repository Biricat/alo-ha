package app.marumaru.shared

import androidx.compose.ui.window.ComposeUIViewController

/** What the iOS app shows: the shared Compose UI in a UIKit view controller. */
fun MainViewController() = ComposeUIViewController { MaruMaruApp() }
