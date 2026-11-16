package app.marumaru

import android.app.Application

class MaruMaruApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.init(this)
        installUserText()
        Classify.install(AndroidClassifier(this))
    }

    /** Low on memory, or out of sight: translation models let go (they load again on the next translation). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_RUNNING_LOW) Bergamot.release()
    }

}
