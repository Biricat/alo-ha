// Alo-ha's logic, moved out of the app file by file without being rewritten: Android and iOS compile the same lines
// (commonMain); what needs Android stays Android (androidMain). No UI here.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// This app's settings (config/app.properties, and brand/app.properties in a fork) as Kotlin.
val brandCode = tasks.register<WriteText>("brandCode") {
    texts.put("Brand.kt", Brand(rootDir).kotlin())
    into = layout.buildDirectory.dir("generated/brand")
}

val interfaceStrings = tasks.register<WriteText>("interfaceStrings") {
    val folder = file("src/commonMain/strings")
    inputs.dir(folder)
    val preview = providers.gradleProperty("pseudoLocale").orNull == "true"
    texts.put("UiStrings.kt", InterfaceStrings.generate(folder, preview))
    into = layout.buildDirectory.dir("generated/strings")
}

kotlin {
    android {
        namespace = "app.marumaru.core"
        compileSdk = 37
        minSdk = 26
        withHostTest {}
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        // What the shared logic needs on every platform. Compose runtime/ui-text resolve to the same androidx
        // artifacts on Android (Markdown builds styled text).
        commonMain {
            kotlin.srcDir(brandCode)
            kotlin.srcDir(interfaceStrings)
        }
        commonMain.dependencies {
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            api("fr.acinq.secp256k1:secp256k1-kmp:0.24.0")
            api("org.jetbrains.compose.runtime:runtime:1.13.0-beta02")
            api("org.jetbrains.compose.ui:ui-text:1.13.0-beta02")
        }
        // iOS networking: Ktor on Apple's URLSession (Android keeps OkHttp).
        iosMain.dependencies {
            api("io.ktor:ktor-client-core:3.6.1")
            api("io.ktor:ktor-client-darwin:3.6.1")
            api("io.ktor:ktor-client-websockets:3.6.1")
        }
        // The app's own libraries, the same versions: the logic moved here unchanged and still uses them.
        androidMain.dependencies {
            api("com.squareup.okhttp3:okhttp:5.5.1")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
            api(project.dependencies.platform("androidx.compose:compose-bom-beta:2026.10.01"))
            api("androidx.compose.runtime:runtime")
            // Markdown is built as styled text (plain text for search and filters comes from it).
            api("androidx.compose.ui:ui-text")
            api("androidx.core:core-ktx:1.19.0")
            api("androidx.work:work-runtime-ktx:2.12.0")
            api("io.coil-kt.coil3:coil:3.6.3")
            api("com.google.mediapipe:tasks-text:1.2.2")
            api("com.google.ai.edge.litert:litert:2.3.2") {
                exclude(group = "com.google.android.play", module = "ai-delivery")
            }
            api("fr.acinq.secp256k1:secp256k1-kmp-jni-android:0.24.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        // The logic's unit tests, moved from the app with it (JUnit 4, on the computer).
        getByName("androidHostTest").dependencies {
            implementation("junit:junit:4.13.2")
            implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-jvm:0.24.0")
        }
    }
}
