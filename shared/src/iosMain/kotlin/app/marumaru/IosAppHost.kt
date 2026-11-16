package app.marumaru

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** What the view model needs from iOS. */
class IosAppHost : AppHost {
    override val imageContext: coil3.PlatformContext get() = coil3.PlatformContext.INSTANCE
    // Language detection runs through the AppleIntelligence bridge, installed at app start; nothing to start here.
    override fun startOffline() {}

    /** Notifications on: the timed check (as often as iOS allows). */
    override fun scheduleInbox(on: Boolean) {
        if (on) IosBackground.schedule()
    }

    // shortcut: comment rules in the background run with the inbox check (InboxCheck runs CommentGuard); no separate task.
    override fun scheduleGuard() {}
}
