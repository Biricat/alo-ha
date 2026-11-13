package app.marumaru

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Real embedding models from [OpenModels] on sample posts: speed, and whether plain-word filters pick the right post.
 * Only when LLM_MODELS names a folder holding their downloaded files (hundreds of MB).
 */
class LlamaLiveTest {
    @Test fun embeddingModelsMatchFilters() = runTest(timeout = 30.minutes) {
        val dir = System.getenv("LLM_MODELS") ?: return@runTest
        check(LlamaNative.loaded)
        for (e in OpenModels.all) {
            val f = File(dir, e.file).takeIf { it.exists() } ?: continue
            File(e.path).parentFile.mkdirs()
            File(e.path).delete()
            java.nio.file.Files.createSymbolicLink(File(e.path).toPath(), f.toPath())
            OpenModels.chosen = e
            Understand.only(LlamaEmbedder)
            val r = ModelTest.run(rounds = 3)!!
            println("${e.name}: ${r.msPerPost.toInt()} ms per post, ${r.cpuMsPerPost.toInt()} ms CPU, filters ${r.filtersRight}/${r.filters}")
            assertTrue(r.filtersRight >= 9, "${e.name} matched ${r.filtersRight} of ${r.filters}")
        }
    }
}
