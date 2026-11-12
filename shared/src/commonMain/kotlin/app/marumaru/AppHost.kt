package app.marumaru

/** What the view model needs from the platform it runs on. */
interface AppHost {
    /** Coil's context, for downloading pictures ahead of time. */
    val imageContext: coil3.PlatformContext

    /** Starts the on-device language and translation models (in the background). */
    fun startOffline()

    /** Checks for new notifications in the background, or stops checking. */
    fun scheduleInbox(on: Boolean)

    /** Enforces comment rules in the background while they're set to remove (Android: every 15 minutes). */
    fun scheduleGuard()
}
