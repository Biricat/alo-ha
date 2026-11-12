package app.marumaru

import android.content.Context

/** The application context, set once at start (`MaruMaruApp`) so shared code can reach settings and files. */
object AppContext {
    lateinit var context: Context
        private set

    fun init(ctx: Context) { context = ctx.applicationContext }
}

actual fun keyValues(name: String): KeyValues = AndroidKeyValues(AppContext.context.getSharedPreferences(name, Context.MODE_PRIVATE))

actual fun filesDir(): String = AppContext.context.filesDir.path
actual fun cacheDir(): String = AppContext.context.cacheDir.path
