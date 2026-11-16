buildscript {
    // AGP 9 has built-in Kotlin; pin the Kotlin version so the Compose compiler plugin matches it.
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") }
}

plugins {
    id("com.android.application") version "9.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
    // Shared Kotlin for Android and iOS (the :shared module).
    id("com.android.kotlin.multiplatform.library") version "9.5.0" apply false
    id("org.jetbrains.compose") version "1.12.2" apply false
    id("org.jetbrains.kotlin.jvm") version "2.4.21" apply false
}
