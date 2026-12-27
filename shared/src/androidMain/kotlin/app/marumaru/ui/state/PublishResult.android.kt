package app.marumaru.ui.state

internal actual fun failedToConnect(error: Exception): Boolean =
    error is java.net.UnknownHostException || error is java.net.ConnectException || error is java.net.NoRouteToHostException
