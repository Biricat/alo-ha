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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Notifications on: the timed check, and push where the relay is set up (the app delegate asks iOS for the APNs
     * token at launch and hands it to [IosPush.deviceToken]); accounts added later are subscribed here.
     */
    override fun scheduleInbox(on: Boolean) {
        if (!on) return
        IosBackground.schedule()
        if (!IosPush.enabled) return
        scope.launch { runCatching { IosPush.subscribe(Session.store?.accounts?.value.orEmpty()) } }
    }

    // shortcut: comment rules in the background run with the inbox check (InboxCheck runs CommentGuard); no separate task.
    override fun scheduleGuard() {}
}
