import java.util.Properties

buildscript {
    if (Brand(rootDir).fcm) {
        repositories { google(); mavenCentral() }
        dependencies { classpath("com.google.gms:google-services:4.4.4") }
    }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/** This app's settings: config/app.properties, and brand/app.properties in a fork. */
val brand = Brand(rootDir)
// For you also embeds text, even when the topic filters are disabled.
val includeTextModel = brand.on("feature.topics") || (brand.on("feature.forYou") && brand.networks.isNotEmpty())
val includePictureModels = brand.on("feature.pictureChecks")
if (brand.fcm) apply(plugin = "com.google.gms.google-services")

// A fork's app icon: brand/icon.png, square, on theme.icon.background.
val brandIcon = brand.folder.resolve("icon.png").takeIf { it.exists() }?.let { png ->
    tasks.register<BrandIcon>("brandIcon") { picture = png; background = brand.color("theme.icon.background").ifEmpty { "FFFFFF" } }
}
if (brandIcon != null) androidComponents { onVariants { v -> v.sources.res?.addGeneratedSourceDirectory(brandIcon, BrandIcon::into) } }

android {
    namespace = "app.marumaru"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = brand.id
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 26
        targetSdk = 36
        versionCode = brand.versionCode
        versionName = brand.version
        manifestPlaceholders += mapOf("appName" to brand.name, "appScheme" to brand.scheme, "appIcon" to if (brandIcon != null) "@mipmap/brand_launcher" else "@mipmap/ic_launcher")
    }

    // Isolate the fixture from every ordinary install, including locally signed debug builds.
    if (providers.gradleProperty("journeyTest").orNull == "true") {
        buildTypes.getByName("debug").applicationIdSuffix = ".journey"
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
            if (brand.androidAuthHost.isNotEmpty()) manifestPlaceholders["authHost"] = brand.androidAuthHost
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // CI signs the finished artifacts in a separate job without running project code.
            signingConfig = if (providers.gradleProperty("unsignedRelease").orNull == "true") null
                else signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures { compose = true }

    // MediaPipe's text package also bundles its LLM runtime; only the embedder is used.
    packaging {
        jniLibs {
            excludes += "**/libmediapipe_tasks_textgenai_jni.so"
            if (!brand.on("feature.translation")) excludes += "**/libmarumaru_bergamot.so"
            if (!includeTextModel) excludes += "**/libmediapipe_tasks_jni.so"
            if (!includePictureModels) excludes += setOf("**/libLiteRt.so", "**/liblitert_jni.so")
        }
    }

    // Build types come over main, so a fork's own resources (brand/android/res) replace the app's.
    sourceSets.getByName("main").kotlin.srcDir(if (brand.fcm) "src/fcm/kotlin" else "src/poll/kotlin")
    if (brand.androidAuthHost.isNotEmpty()) {
        sourceSets.getByName("release").manifest.srcFile("src/verified/AndroidManifest.xml")
    }
    buildTypes.configureEach {
        if (brand.fcm) sourceSets.getByName(name).manifest.srcFile("src/fcm/AndroidManifest.xml")
        val own = sourceSets.getByName(name).res
        brand.folder.resolve("android/res").takeIf { it.exists() }?.let { own.srcDir(it) }
    }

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
    androidResources {
        noCompress += "tflite"
        if (!includeTextModel) ignoreAssetsPatterns += "universal_sentence_encoder.tflite"
        if (!brand.on("feature.topics")) ignoreAssetsPatterns += "classifiers.json"
        if (!includePictureModels) {
            ignoreAssetsPatterns += listOf("nsfw_mobilenet.tflite", "efficientnet_lite0.tflite", "imagenet_labels.txt")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Compose compiler reports (skippable/restartable composables) with -PcomposeReports, to compare before and after moves.
composeCompiler {
    if (project.hasProperty("composeReports")) {
        reportsDestination = layout.buildDirectory.dir("compose_reports")
        metricsDestination = layout.buildDirectory.dir("compose_reports")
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

// Compose Multiplatform's Material 3 (shared) asks for graphics-shapes 1.1.0; the androidx Material 3 1.5.0-beta02 that
// runs on Android was built with 1.0.1, which the app has always shipped.
configurations.all { resolutionStrategy.force("androidx.graphics:graphics-shapes:1.0.1") }

// The native libraries aren't in the repository; without them the APK builds, but can't translate.
if (!file("src/main/jniLibs").exists()) logger.warn("No native libraries: run native/bergamot/build.sh, or this build can't translate or detect languages.")

dependencies {
    if (brand.fcm) implementation("com.google.firebase:firebase-messaging:26.0.3")
    implementation(platform("androidx.compose:compose-bom-beta:2026.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    implementation("io.coil-kt.coil3:coil-gif:3.6.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation(project(":shared"))
    implementation(project(":core"))
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("androidx.media3:media3-exoplayer:1.10.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.10.1")
    implementation("androidx.media3:media3-ui:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    // On-device ML, all open source. Text embeddings for For you (MediaPipe, Apache-2.0); LiteRT (Apache-2.0) runs the
    // picture models. Translation (Bergamot) and language ID (fastText) are native: see native/bergamot.
    implementation("com.google.mediapipe:tasks-text:1.2.2")
    implementation("com.google.ai.edge.litert:litert:2.3.2") {
        // Play's model delivery (closed source, pulls in Play services); only for Play-hosted models, which we don't use.
        exclude(group = "com.google.android.play", module = "ai-delivery")
    }
    // Nostr signing (Schnorr over secp256k1).
    implementation("fr.acinq.secp256k1:secp256k1-kmp-jni-android:0.24.0")

    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("junit:junit:4.13.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("fr.acinq.secp256k1:secp256k1-kmp-jni-jvm:0.24.0")
}
