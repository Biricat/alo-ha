// Hiroba's logic, moved out of the app file by file without being rewritten: Android and the desktop JVM compile the
// same lines (jvmSharedMain); what needs Android stays Android (androidMain). No UI here.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    android {
        namespace = "app.marumaru.core"
        compileSdk = 37
        minSdk = 26
        withHostTest {}
    }
    // A plain JVM target: proves the shared files need nothing from Android, and runs their tests on the computer.
    jvm("desktop")
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("jvmShared") {
                withCompilations { c ->
                    c.platformType == org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.androidJvm ||
                        c.platformType == org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm
                }
            }
        }
    }

    sourceSets {
        getByName("jvmSharedMain").dependencies {
            api("com.squareup.okhttp3:okhttp:5.5.1")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
