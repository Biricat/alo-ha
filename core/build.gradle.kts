// MaruMaru's core, without Compose UI: models, filters, blocks, networking, every network client, the databases,
// settings and the platform seams. The UI (`shared`) and, on iOS, the notification extension build on it.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("app.cash.sqldelight")
}

kotlin {
    android {
        namespace = "app.marumaru.core"
        compileSdk = 37
        minSdk = 26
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
    // A small static framework of its own for the iOS notification extension, which can't fit the whole UI (Shared).
    listOf(iosArm64(), iosSimulatorArm64()).forEach { it.binaries.framework { baseName = "Core"; isStatic = true } }

    sourceSets {
        commonMain.dependencies {
            // Compose's state (not its UI): server-software badges update as answers come in.
            implementation(compose.runtime)
            api("io.ktor:ktor-client-core:3.6.1")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            // Nostr signing (Schnorr over secp256k1), on Android and iOS.
            implementation("fr.acinq.secp256k1:secp256k1-kmp:0.24.0")
            api("app.cash.sqldelight:runtime:2.4.1")
            // Matrix: Trixnity's client with vodozemac (Olm and Megolm) and its Room store.
            implementation("de.connect2x.trixnity:trixnity-client:5.10.1")
            implementation("de.connect2x.trixnity:trixnity-client-cryptodriver-vodozemac:5.10.1")
            implementation("de.connect2x.trixnity:trixnity-client-repository-room:5.10.1")
            implementation("de.connect2x.trixnity:trixnity-client-media-okio:5.10.1")
            implementation("androidx.sqlite:sqlite-bundled:2.7.1")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
        }
        getByName("jvmSharedMain").dependencies {
            implementation("io.ktor:ktor-client-okhttp:3.6.1")
            api("com.squareup.okhttp3:okhttp:5.5.1")
        }
        getByName("desktopMain").dependencies {
            implementation("app.cash.sqldelight:sqlite-driver:2.4.1")
            // The system keychain (macOS Keychain, Windows Credential Manager, Linux Secret Service) holds the key to
            // the encrypted accounts file.
            implementation("com.github.javakeyring:java-keyring:1.0.4")
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-jvm:0.24.0")
        }
        androidMain.dependencies {
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-android:0.24.0")
            implementation("app.cash.sqldelight:android-driver:2.4.1")
            // Picture descriptions by Gemini Nano on phones that have it (AICore), as chosen for on-device AI.
            implementation("com.google.mlkit:genai-image-description:1.0.0-beta1")
            // Topics of posts in its own words, by Gemini Nano (the Prompt API).
            implementation("com.google.mlkit:genai-prompt:1.0.0-beta5")
        }
        getByName("desktopTest").dependencies {
            implementation("de.connect2x.trixnity:trixnity-vodozemac:5.10.1")
        }
        getByName("jvmSharedTest").dependencies {
            implementation("app.cash.sqldelight:sqlite-driver:2.4.1")
            // Nostr signing in tests on the computer.
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-jvm:0.24.0")
        }
        iosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:3.6.1")
            implementation("app.cash.sqldelight:native-driver:2.4.1")
        }
    }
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
