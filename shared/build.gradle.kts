// Alo-ha's screens (Compose Multiplatform) for Android and iOS, on top of `core`. Moved from the app file by file.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Compose compiler reports with -PcomposeReports, as in the app.
composeCompiler {
    if (project.hasProperty("composeReports")) {
        reportsDestination = layout.buildDirectory.dir("compose_reports")
        metricsDestination = layout.buildDirectory.dir("compose_reports")
    }
}

// A fork's own icons (brand/icons) as Kotlin, and its refresh animation: its own (brand/refresh/Refresh.kt), else its logo
// moving, else Alo-ha's flower.
val brandIcons = tasks.register<WriteText>("brandIcons") {
    val names = Regex("""val (\w+): ImageVector""").findAll(file("src/commonMain/kotlin/app/marumaru/ui/theme/Icons.kt").readText()).map { it.groupValues[1] }.toSet()
    val brand = Brand(rootDir).folder
    val icons = brand.resolve("icons")
    val custom = brand.resolve("refresh/Refresh.kt")
    val refresh = when {
        custom.isFile -> custom
        icons.resolve("Mark.svg").isFile -> file("src/refresh/Logo.kt")
        else -> file("src/refresh/Flower.kt")
    }
    texts.put("BrandIcons.kt", SvgIcons.kotlin(icons, names))
    texts.put("Refresh.kt", refresh.readText())
    into = layout.buildDirectory.dir("generated/brand")
}

kotlin {
    compilerOptions {
        // The same opt-ins as the app, so moved screens compile unchanged.
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "androidx.compose.animation.ExperimentalAnimationApi",
        )
    }
    android {
        namespace = "app.marumaru.shared"
        // 37.2, as the app: the androidx Compose libraries require it.
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 26
        // Android resources (the player layouts) are packed into the app.
        androidResources { enable = true }
        // The screens' unit tests, on the computer (JUnit 4), moved here from the app with the screens.
        withHostTest {}
    }
    // The iOS app links one static framework, Shared, which also carries core.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            export(project(":core"))
        }
    }

    sourceSets {
        commonMain { kotlin.srcDir(brandIcons) }
        commonMain.dependencies {
            api(project(":core"))
            // 1.13.0-beta02: the same androidx Compose (1.13.0-beta02) and Material 3 (1.5.0-beta02) the app runs on Android.
            api("org.jetbrains.compose.runtime:runtime:1.13.0-beta02")
            api("org.jetbrains.compose.foundation:foundation:1.13.0-beta02")
            api("org.jetbrains.compose.material3:material3:1.13.0-beta02")
            api("org.jetbrains.compose.ui:ui:1.13.0-beta02")
            // Pictures (AsyncImage) on every platform; each platform plugs in its own network fetcher.
            api("io.coil-kt.coil3:coil-compose:3.6.3")
            api("io.coil-kt.coil3:coil-network-cache-control:3.6.3")
            // Material icons for the settings components (the last multiplatform release of the icon set).
            api("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
            api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
        }
        androidMain.dependencies {
            // The same androidx versions as the app (the BOM wins over what Compose Multiplatform asks for).
            api(project.dependencies.platform("androidx.compose:compose-bom-beta:2026.10.01"))
            implementation("androidx.activity:activity-compose:1.13.0")
            implementation("androidx.media3:media3-exoplayer:1.10.1")
            implementation("androidx.media3:media3-exoplayer-hls:1.10.1")
            implementation("androidx.media3:media3-ui:1.10.1")
        }
        iosMain.dependencies {
            implementation("io.coil-kt.coil3:coil-network-ktor3:3.6.3")
        }
        getByName("androidHostTest").dependencies {
            implementation("junit:junit:4.13.2")
        }
    }
}
