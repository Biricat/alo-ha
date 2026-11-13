package app.marumaru

/**
 * Measures the language model in use on this device over sample posts: CPU time and battery per post, and the
 * descriptions it writes, so a model can be picked by what it costs and how well it reads.
 */
object ModelTest {
    data class Result(
        val model: String,
        val cpuSecondsPerPost: Double,
        val secondsPerPost: Double,
        /** Battery used per 100 posts, where the system reports charge (Android); measured, not estimated. */
        val mAhPer100: Double?,
        val samples: List<Pair<String, String?>>,
    )

    val posts = listOf(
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

    /** Sample posts belong to no network in particular; only their words are read. */
    private val ANY_NETWORK = Network.entries.first()

    /** Runs [rounds] passes over [posts] with the model in use; null when there is none. */
    suspend fun run(rounds: Int = 3): Result? {
        val m = Understand.model ?: return null
        val charge = batteryMicroAh()
        val cpu = processCpuSeconds()
        val start = nowMillis()
        var samples = emptyList<Pair<String, String?>>()
        repeat(rounds) { round ->
            val out = posts.mapIndexed { i, (text, pics) -> text to Understand.about(Post("test$i", ANY_NETWORK, "A", "@a", null, Epoch, text, host = "test"), pics) }
            if (round == 0) samples = out
        }
        val n = (rounds * posts.size).toDouble()
        // Only a real drain counts: on charge, or where the battery isn't real (an emulator), there's nothing to report.
        val used = charge?.let { c -> batteryMicroAh()?.let { c - it } }?.takeIf { it > 0 && !charging() }
        return Result(m.name, (processCpuSeconds() - cpu) / n, (nowMillis() - start) / 1000.0 / n, used?.let { it / 1000.0 / n * 100 }, samples)
    }
}
