package app.marumaru

import android.app.Application
import app.marumaru.platform.AppContext
import app.marumaru.ui.state.Background

/** Hands the application context and the background-check hooks to shared code before anything starts. No disk work here. */
class AlohaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.context = applicationContext
        DevicePush.install(this)
        // Assignments only: the view model turns the background checks on and off through these.
        Background.schedule = { inbox, guardOnly ->
            InboxWorker.schedule(this, inbox)
            CommentGuard.schedule(this, guardOnly)
        }
    }
}
