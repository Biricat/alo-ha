package app.marumaru.ui.state

internal actual fun failedToConnect(error: Exception): Boolean =
    false // A generic Darwin transport error can also follow a successful upload.
