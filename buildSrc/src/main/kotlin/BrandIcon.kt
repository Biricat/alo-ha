import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** A fork's square picture as an Android app icon, on a plain [background] (RRGGBB). */
abstract class BrandIcon : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val picture: RegularFileProperty
    @get:Input abstract val background: Property<String>
    @get:OutputDirectory abstract val into: DirectoryProperty

    @TaskAction fun make() {
        val dir = into.get().asFile.apply { deleteRecursively() }
        picture.get().asFile.copyTo(dir.resolve("drawable-nodpi/brand_icon.png"))
        // Only the middle two thirds of an adaptive icon always show, so the picture sits inside them.
        dir.resolve("mipmap-anydpi-v26/brand_launcher.xml").apply { parentFile.mkdirs() }.writeText(
            """
            |<?xml version="1.0" encoding="utf-8"?>
            |<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
            |    <background><color android:color="#${background.get()}" /></background>
            |    <foreground><inset android:drawable="@drawable/brand_icon" android:inset="16.7%" /></foreground>
            |</adaptive-icon>
            |""".trimMargin().trimStart(),
        )
    }
}
