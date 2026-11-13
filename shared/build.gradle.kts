// Hiroba's shared UI (Compose Multiplatform) for Android, iOS and desktop, on top of `core`.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    compilerOptions {
        // Same opt-ins Mihon builds with, so its copied UI compiles unchanged.
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "androidx.compose.animation.ExperimentalAnimationApi",
            "androidx.compose.ui.ExperimentalComposeUiApi",
        )
    }
    android {
        namespace = "app.marumaru.shared"
        compileSdk = 37
        minSdk = 26
        // Compose resources (the icons) are packed into the app only with Android resources on.
        androidResources { enable = true }
        // commonTest also runs on the JVM, beside the app's unit tests.
        withHostTest {}
    }
    // The desktop app (macOS, Windows, Linux) on the JVM.
    jvm("desktop")
    // Android and desktop share JVM-only UI code in jvmSharedMain.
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
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        // The databases (core) need the system SQLite in every iOS binary, tests included.
        target.binaries.all { linkerOpts("-lsqlite3") }
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            export(project(":core"))
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            // The app's icons (Iconsax, network logos) as Compose resources, for Android and iOS alike.
            api(compose.components.resources)
            // Pictures (AsyncImage) on every platform; each platform plugs in its own network fetcher.
            api("io.coil-kt.coil3:coil-compose:3.6.3")
            // Material icons for the components from Mihon (the last multiplatform release of the icon set).
            api("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            // The view model (and its scope) on every platform.
            api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
            api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
            // Window size classes: compact, medium, expanded.
            implementation("org.jetbrains.compose.material3.adaptive:adaptive:1.3.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("desktopMain").dependencies {
            // Video through each system's own player (AVFoundation, Media Foundation, GStreamer); MIT.
            implementation("io.github.kdroidfilter:composemediaplayer:0.11.4")
            implementation(compose.desktop.common)
            implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.13.0")
            implementation("androidx.media3:media3-exoplayer:1.10.1")
            implementation("androidx.media3:media3-exoplayer-hls:1.10.1")
            implementation("androidx.media3:media3-ui:1.10.1")
        }
        iosMain.dependencies {
            implementation("io.coil-kt.coil3:coil-network-ktor3:3.6.3")
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "app.marumaru.res"
    generateResClass = always
}
