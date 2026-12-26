package app.marumaru.platform

import android.content.Context

/** The application context, set by HirobaApp before anything else runs; shared code reaches files and settings through it. */
object AppContext {
    lateinit var context: Context
}
