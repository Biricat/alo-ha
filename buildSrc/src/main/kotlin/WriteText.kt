import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/** Writes generated sources: file name to content. */
abstract class WriteText : DefaultTask() {
    @get:Input abstract val texts: MapProperty<String, String>
    @get:OutputDirectory abstract val into: DirectoryProperty

    @TaskAction fun write() {
        val dir = into.get().asFile.apply { deleteRecursively() }
        texts.get().forEach { (name, text) -> dir.resolve(name).apply { parentFile.mkdirs() }.writeText(text) }
    }
}
