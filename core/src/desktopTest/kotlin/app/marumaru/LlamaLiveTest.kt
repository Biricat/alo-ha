package app.marumaru

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

/**
 * Runs real open models on sample posts and reports, per model: CPU-seconds per post (what drains a battery), wall
 * time, memory, and each description, to judge quality. Only when LLM_MODELS names a folder of GGUF files.
 */
class LlamaLiveTest {
    private val dir = System.getenv("LLM_MODELS")

    private val posts = listOf(
        "Third double shift this week. We had 2 nurses for 30 patients in the ICU last night. Management keeps saying it's temporary. It's been temporary for 2 years." to emptyList(),
        "Hot take: the new Zelda is the best open world game since Breath of the Wild and it's not close" to emptyList(),
        "Ich habe heute zum ersten Mal Sauerteigbrot gebacken und es ist komplett flach geworden. Was mache ich falsch?" to listOf("bread", "kitchen"),
        "Our city council just voted 7-2 to allow fourplexes on every residential lot. Here's what that means for renters 🧵" to emptyList(),
        "lmao my cat just knocked my coffee onto my keyboard during a standup" to emptyList(),
        "Oh great, another 'revolutionary' blockchain app that's just a database with extra steps. Can't wait." to emptyList(),
        "Golden hour at Lake Bled this evening. No filter." to listOf("lake", "mountain", "church", "sunset"),
        "New paper out! We show that a 2-layer transformer can learn modular addition via Fourier features. Preprint + code below." to emptyList(),
        "今日は新宿で友達とラーメンを食べた。最高だった！" to listOf("ramen", "restaurant"),
        "If you're struggling this holiday season, you're not alone. Please reach out — my DMs are open, no judgement." to emptyList(),
    )

    private fun cpuSeconds() = (java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).processCpuTime / 1e9

    private fun rssMb() = ProcessBuilder("ps", "-o", "rss=", "-p", ProcessHandle.current().pid().toString()).start().inputStream.bufferedReader().readText().trim().toLong() / 1024

    @Test fun compareModels() = runTest(timeout = 120.minutes) {
        val files = dir?.let { File(it).listFiles { f -> f.name.endsWith(".gguf") }?.sortedBy { it.length() } } ?: return@runTest
        check(LlamaNative.loaded)
        val report = StringBuilder()
        for (f in files) {
            val before = rssMb()
            val h = LlamaNative.load(f.path, 4, 2048)
            if (h == 0L) { report.append("\n## ${f.name}: didn't load\n"); continue }
            val prefill = OpenModels.all.firstOrNull { it.file == f.name }?.prefill.orEmpty()
            val model = object : Understand.Model {
                override val name = f.name
                override fun ready() = true
                override suspend fun answer(instructions: String, prompt: String, maxWords: Int) =
                    LlamaNative.answer(h, instructions, prompt, prefill, "", maxWords * 2)?.let(OpenModels::answerOnly)
            }
            Understand.only(model)
            report.append("\n## ${f.name} (${f.length() / 1048576} MB)\n")
            var cpu = 0.0; var wall = 0L
            posts.forEachIndexed { i, (text, pics) ->
                val c = cpuSeconds(); val t = System.currentTimeMillis()
                val about = Understand.about(Post("$i", Network.Mastodon, "A", "@a", null, Epoch, text, host = "x.social"), pics)
                cpu += cpuSeconds() - c; wall += System.currentTimeMillis() - t
                report.append("- $about\n")
            }
            report.append("CPU %.1f s/post, wall %.1f s/post, memory +%d MB\n".format(cpu / posts.size, wall / 1000.0 / posts.size, rssMb() - before))
            LlamaNative.free(h)
        }
        File(dir, "report.md").writeText(report.toString())
        println(report)
    }
}
