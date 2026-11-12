package app.marumaru

import android.app.Application

class MaruMaruApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.init(this)
        installUserText()
        Classify.install(AndroidClassifier(this))
        // Older versions' files and settings move into the databases, once; the first reads wait for it (Migration.done).
        Thread { runCatching { Migration.run() } }.start()
    }
}
