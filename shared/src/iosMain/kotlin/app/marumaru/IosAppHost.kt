package app.marumaru

/** What the view model needs from iOS. */
class IosAppHost : AppHost {
    override val imageContext: coil3.PlatformContext get() = coil3.PlatformContext.INSTANCE
    // Language detection runs through the AppleIntelligence bridge, installed at app start; nothing to start here.
    override fun startOffline() {}
    // shortcut: background checks (BGTaskScheduler) and comment rules in the background come with push (step 10).
    override fun scheduleInbox(on: Boolean) {}
    override fun scheduleGuard() {}
}
