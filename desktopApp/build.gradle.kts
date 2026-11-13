// MaruMaru for desktop (macOS, Windows, Linux): the shared Compose UI in a window.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
}

compose.desktop {
    application {
        mainClass = "app.marumaru.desktop.MainKt"
        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb,
            )
            packageName = "MaruMaru"
            packageVersion = "1.0.0"
            description = "The open social web in one app"
            vendor = "2D2Cat"
            // The JVM modules the app needs at run time (keychain over JNA, SQLite, the desktop and networking).
            modules("java.sql", "java.naming", "jdk.unsupported", "java.net.http")
            macOS { bundleID = "app.marumaru" }
        }
    }
}
