package app.marumaru

/** What the view model needs from the desktop. */
class DesktopAppHost : AppHost {
    override val imageContext: coil3.PlatformContext get() = coil3.PlatformContext.INSTANCE
    /** Open models through llama.cpp: the computer has no built-in model. */
    override fun startOffline() { Understand.install(LlamaModel) }
    // shortcut: the desktop checks while it's open (streaming, step 10); nothing runs in the background before then.
    override fun scheduleInbox(on: Boolean) {}
    override fun scheduleGuard() {}
}
