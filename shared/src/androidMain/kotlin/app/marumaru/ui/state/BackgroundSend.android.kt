package app.marumaru.ui.state

// The Android worker stays in the app's process. A lost process leaves a draft for review.
internal actual fun beginBackgroundSend(expire: () -> Unit): () -> Unit = {}
