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
 * What the view model needs from the desktop. While the app runs (window or tray), notifications come through each
 * account's stream where its server has one (Mastodon, Misskey) and a check every 15 minutes for the rest.
 * [notify] shows one in the system's notification list; [inbox] tells the open app to take new ones in.
 */
class DesktopAppHost(
    private val notify: (title: String, text: String) -> Unit = { _, _ -> },
    private val inbox: () -> Unit = {},
) : AppHost {
    override val imageContext: coil3.PlatformContext get() = coil3.PlatformContext.INSTANCE
    /** Open models through llama.cpp: the computer has no built-in model. */
    override fun startOffline() { Understand.install(LlamaModel) }
    override fun scheduleGuard() {}

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running: Job? = null

    override fun scheduleInbox(on: Boolean) {
        running?.cancel()
        if (!on) return
        running = scope.launch {
            val accounts = Session.store?.accounts?.value.orEmpty()
            accounts.filter { it.network.client.stream != null }.forEach { a ->
                launch {
                    var wait = 5_000L
                    while (isActive) {
                        runCatching { a.network.client.stream!!.notices(a) { deliver(a); wait = 5_000L } }
                        // Dropped (sleep, network change): back again soon, then less often while the server is away.
                        delay(wait)
                        wait = (wait * 2).coerceAtMost(5 * 60_000L)
                    }
                }
            }
            while (isActive) {
                accounts.filter { it.network.client.stream == null }.forEach { a -> runCatching { deliver(a) } }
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
