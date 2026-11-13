package app.marumaru

import android.content.Context

class AndroidAppHost(ctx: Context) : AppHost {
    private val app = ctx.applicationContext
    override val imageContext: coil3.PlatformContext get() = app
    override fun startOffline() { FastText.init(app); Bergamot.init(app); GeminiNano.check(); GeminiNanoText.check(); Understand.install(GeminiNanoText); Understand.install(LlamaModel) }
    override fun scheduleInbox(on: Boolean) = InboxWorker.schedule(app, on)
    override fun scheduleGuard() = CommentGuard.schedule(app)
}
