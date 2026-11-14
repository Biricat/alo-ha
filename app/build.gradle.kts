import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "app.marumaru"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.marumaru"
        minSdk = 26
        targetSdk = 36
        versionCode = 17
        versionName = "0.4.1"
    }

    // Release key from keystore.properties (git-ignored; the .jks lives outside the repo). Without it, falls back to the debug key.
    val signing = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    signingConfigs {
        if (signing != null) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures { compose = true }

    // MediaPipe's text package also bundles its LLM runtime; only the embedder is used.
    packaging { jniLibs { excludes += "**/libmediapipe_tasks_textgenai_jni.so" } }

    // One APK per CPU type: the native ML libraries are large, and a phone only needs its own.
    // Not for the Play bundle: Play splits it per phone itself, and AGP refuses bundles with ABI splits on.
    splits {
        abi {
            isEnable = gradle.startParameter.taskNames.none { "bundle" in it.lowercase() }
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    // The embedding model is memory-mapped, so it must stay uncompressed in the APK.
    androidResources { noCompress += "tflite" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    compilerOptions {
        // Same opt-ins Mihon builds with, so its copied UI compiles unchanged.
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "androidx.compose.animation.ExperimentalAnimationApi",
        )
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom-beta:2026.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    implementation("io.coil-kt.coil3:coil-gif:3.6.3")
    // A video with no thumbnail shows its first frame as its still.
    implementation("io.coil-kt.coil3:coil-video:3.6.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("androidx.media3:media3-exoplayer:1.10.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.10.1")
    implementation("androidx.media3:media3-ui:1.10.1")
    // Code shared with the iOS app.
    implementation(project(":shared"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    // Push without Google: the person's UnifiedPush distributor (ntfy, or one built into the phone) wakes the app.
    implementation("org.unifiedpush.android:connector:3.3.5") {
        // Its Tink is the desktop build (full protobuf, which clashes with MediaPipe's protobuf-lite); the Android build has the same API.
        exclude(group = "com.google.crypto.tink", module = "tink")
    }
    implementation("com.google.crypto.tink:tink-android:1.23.0")
    // On-device ML, all open source. Text embeddings for For you (MediaPipe, Apache-2.0); LiteRT (Apache-2.0) runs the
    // picture models. Translation (Bergamot) and language ID (fastText) are native: see native/bergamot.
    implementation("com.google.mediapipe:tasks-text:1.2.2")
    implementation("com.google.ai.edge.litert:litert:2.3.2") {
        // Play's model delivery (closed source, pulls in Play services); only for Play-hosted models, which we don't use.
        exclude(group = "com.google.android.play", module = "ai-delivery")
    }
    // Nostr signing (Schnorr over secp256k1).
    implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-android:0.24.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("fr.acinq.secp256k1:secp256k1-kmp-jni-jvm:0.24.0")
}
