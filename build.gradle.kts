buildscript {
    // AGP 9 has built-in Kotlin; pin the Kotlin version so the Compose compiler plugin matches it.
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") }
}

plugins {
    id("com.android.application") version "9.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
    // The logic shared by Android and iOS (:core).
    id("com.android.kotlin.multiplatform.library") version "9.5.0" apply false
    id("org.jetbrains.compose") version "1.13.0-beta02" apply false
}

// MediaPipe reports its usage to Google through these two libraries. Alo-ha leaves them out; the few classes MediaPipe
// still calls are do-nothing stand-ins in core (com.google.android.datatransport).
subprojects {
    configurations.configureEach {
        exclude(group = "com.google.android.datatransport", module = "transport-runtime")
        exclude(group = "com.google.android.datatransport", module = "transport-backend-cct")
    }
}
