package app.marumaru

import android.app.Application

class MaruMaruApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.init(this)
        installUserText()
        Classify.install(AndroidClassifier(this))
    }

}
