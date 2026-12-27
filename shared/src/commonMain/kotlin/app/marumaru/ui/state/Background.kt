package app.marumaru.ui.state

import app.marumaru.model.Account

/**
 * Background checks the platform schedules: Android sets these in AlohaApp (WorkManager), iOS in stage C.
 * Plain hooks, so the view model needs nothing from the platform to turn them on or off.
 */
object Background {
    /** Installed only by builds that can wake the private inbox. */
    var push: ((Boolean) -> Unit)? = null
    var disconnectPush: (Account) -> Unit = {}
    /** The 15-minute inbox check, on or off. */
    var scheduleInbox: (Boolean) -> Unit = {}
    /** The comment-rules check, scheduled or cancelled from the saved rules. */
    var scheduleGuard: () -> Unit = {}
}
