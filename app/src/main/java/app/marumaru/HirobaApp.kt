package app.marumaru

import android.app.Application
import app.marumaru.platform.AppContext

/** Hands the application context to shared code before the activity or a worker starts. No disk work here. */
class HirobaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.context = applicationContext
    }
}
