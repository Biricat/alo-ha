// Hiroba's core, without Compose UI: models, filters, blocks, networking, every network client, the databases,
// settings and the platform seams. The UI (`shared`) and, on iOS, the notification extension build on it.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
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
            // URLs and query parameters (ktor-http) and upload streams (ktor-io); requests themselves are per platform.
            api("io.ktor:ktor-http:3.6.1")
            api("io.ktor:ktor-io:3.6.1")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            // Nostr signing (Schnorr over secp256k1), on Android and iOS.
            implementation("fr.acinq.secp256k1:secp256k1-kmp:0.24.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
        }
        getByName("jvmSharedMain").dependencies {
            api("com.squareup.okhttp3:okhttp:5.5.1")
        }
        getByName("desktopMain").dependencies {
            // The system keychain (macOS Keychain, Windows Credential Manager, Linux Secret Service) holds the key to
            // the encrypted accounts file.
            implementation("com.github.javakeyring:java-keyring:1.0.4")
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-jvm:0.24.0")
        }
        androidMain.dependencies {
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-android:0.24.0")
            // Picture descriptions by Gemini Nano on phones that have it (AICore), as chosen for on-device AI.
            implementation("com.google.mlkit:genai-image-description:1.0.0-beta1")
        }
        getByName("jvmSharedTest").dependencies {
            // Nostr signing in tests on the computer.
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-jvm:0.24.0")
        }
        iosMain.dependencies {
            // Requests and relay WebSockets on iOS; Android and computers use OkHttp directly.
            api("io.ktor:ktor-client-core:3.6.1")
            implementation("io.ktor:ktor-client-darwin:3.6.1")
        }
    }
}

