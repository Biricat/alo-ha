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
        // Older versions' downloaded language models (0.4.0's Qwen: half a gigabyte); nothing uses them now.
        Thread { java.io.File(filesDir, "models").deleteRecursively() }.start()
    }

    /** Low on memory, or out of sight: translation models let go (they load again on the next translation). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_RUNNING_LOW) Bergamot.release()
    }

}
