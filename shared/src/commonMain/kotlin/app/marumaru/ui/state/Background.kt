package app.marumaru.ui.state

/**
 * Background checks the platform schedules: Android sets these in HirobaApp (WorkManager), iOS in stage C.
 * Plain hooks, so the view model needs nothing from the platform to turn them on or off.
 */
object Background {
    /** The 15-minute inbox check, on or off. */
    var scheduleInbox: (Boolean) -> Unit = {}
    /** The comment-rules check, scheduled or cancelled from the saved rules. */
    var scheduleGuard: () -> Unit = {}
}
