package app.marumaru.ui.state

import app.marumaru.model.Account

/**
 * Background checks the platform schedules: Android sets these in AlohaApp (WorkManager), iOS in stage C.
 * Plain hooks, so the view model needs nothing from the platform to turn them on or off.
 */
object Background {
    /** Installed only by builds that can wake the private inbox. */
    var push: ((Boolean) -> Unit)? = null
    var clearAlerts: (Account) -> Unit = {}
    var disconnectPush: (Account) -> Unit = {}
    /** One timed job per app. When both are on, inbox polling also checks comment rules. */
    var schedule: (inbox: Boolean, guardOnly: Boolean) -> Unit = { _, _ -> }
}
