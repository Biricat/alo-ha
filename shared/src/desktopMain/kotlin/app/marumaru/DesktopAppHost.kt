package app.marumaru

/** What the view model needs from the desktop. */
class DesktopAppHost : AppHost {
    override val imageContext: coil3.PlatformContext get() = coil3.PlatformContext.INSTANCE
    override fun startOffline() {}
    // shortcut: the desktop checks while it's open (streaming, step 10); nothing runs in the background before then.
    override fun scheduleInbox(on: Boolean) {}
    override fun scheduleGuard() {}
}
