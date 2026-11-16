package app.marumaru

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * What the view model needs from the desktop. While the app runs (window or tray), each account's notifications are
 * checked every 15 minutes, as on phones.
 * [notify] shows one in the system's notification list; [inbox] tells the open app to take new ones in.
 */
class DesktopAppHost(
    private val notify: (title: String, text: String) -> Unit = { _, _ -> },
    private val inbox: () -> Unit = {},
) : AppHost {
    override val imageContext: coil3.PlatformContext get() = coil3.PlatformContext.INSTANCE
    override fun startOffline() {}
    override fun scheduleGuard() {}

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running: Job? = null

    override fun scheduleInbox(on: Boolean) {
        running?.cancel()
        if (!on) return
        running = scope.launch {
            while (isActive) {
                Session.store?.accounts?.value.orEmpty().forEach { a -> runCatching { deliver(a) } }
                delay(15 * 60_000L)
            }
        }
    }

    private suspend fun deliver(a: Account) {
        val fresh = InboxCheck.fresh(a)
        if (fresh.isEmpty()) return
        fresh.take(5).forEach { n -> notify(n.who?.name ?: a.network.label, n.text.ifBlank { a.handle }) }
        inbox()
    }
}
