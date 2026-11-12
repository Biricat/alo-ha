// MaruMaru's shared code: Kotlin Multiplatform for Android and iOS, with Compose Multiplatform screens.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("app.cash.sqldelight")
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
    // Android and desktop share the JVM-only code (locks, files, crypto, OkHttp) in jvmSharedMain.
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
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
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
            api("io.ktor:ktor-client-core:3.6.1")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            // Nostr signing (Schnorr over secp256k1), on Android and iOS.
            implementation("fr.acinq.secp256k1:secp256k1-kmp:0.24.0")
            implementation("app.cash.sqldelight:runtime:2.4.1")
            // The view model (and its scope) on every platform.
            api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
            api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("jvmSharedMain").dependencies {
            implementation("io.ktor:ktor-client-okhttp:3.6.1")
            implementation("com.squareup.okhttp3:okhttp:5.5.1")
        }
        getByName("desktopMain").dependencies {
            implementation(compose.desktop.common)
            implementation("app.cash.sqldelight:sqlite-driver:2.4.1")
            implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-jvm:0.24.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.13.0")
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-android:0.24.0")
            implementation("app.cash.sqldelight:android-driver:2.4.1")
        }
        getByName("jvmSharedTest").dependencies {
            implementation("app.cash.sqldelight:sqlite-driver:2.4.1")
        }
        iosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:3.6.1")
            implementation("io.coil-kt.coil3:coil-network-ktor3:3.6.3")
            implementation("app.cash.sqldelight:native-driver:2.4.1")
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "app.marumaru.res"
    generateResClass = always
}

sqldelight {
    databases {
        // App data the OS never evicts: drafts, seen posts, translations, labels, languages, video progress.
        create("UserDb") {
            packageName.set("app.marumaru.db.user")
            srcDirs.setFrom("src/commonMain/sqldelight/user")
        }
        // Safe to lose (the OS cache folder): posts, feeds, cursors, notifications, cached lookups.
        create("CacheDb") {
            packageName.set("app.marumaru.db.cache")
            srcDirs.setFrom("src/commonMain/sqldelight/cache")
        }
    }
    linkSqlite.set(true)
}
