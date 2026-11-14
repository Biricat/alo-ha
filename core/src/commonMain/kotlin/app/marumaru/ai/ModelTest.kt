package app.marumaru

/**
 * Measures the sentence encoder on this device: milliseconds and battery per post, and how many plain-word filters
 * pick the right sample post.
 */
object ModelTest {
    data class Result(
        val model: String,
        val msPerPost: Double,
        val cpuMsPerPost: Double,
        /** Battery used per 100 posts, where the system reports charge (Android) and the device is on battery. */
        val mAhPer100: Double?,
        val filtersRight: Int,
        val filters: Int,
    )

    private val posts = listOf(
        "Third double shift this week. We had 2 nurses for 30 patients in the ICU last night. Management keeps saying it's temporary. It's been temporary for 2 years.",
        "Hot take: the new Zelda is the best open world game since Breath of the Wild and it's not close",
        "Ich habe heute zum ersten Mal Sauerteigbrot gebacken und es ist komplett flach geworden. Was mache ich falsch?",
        "Our city council just voted 7-2 to allow fourplexes on every residential lot. Here's what that means for renters",
        "lmao my cat just knocked my coffee onto my keyboard during a standup",
        "Oh great, another 'revolutionary' blockchain app that's just a database with extra steps. Can't wait.",
        "Golden hour at Lake Bled this evening. No filter.",
        "New paper out! We show that a 2-layer transformer can learn modular addition via Fourier features. Preprint + code below.",
        "今日は新宿で友達とラーメンを食べた。最高だった！",
        "If you're struggling this holiday season, you're not alone. Please reach out, my DMs are open, no judgement.",
    )

    /** One filter per post above, in the same order. */
    private val filters = listOf(
        "people burnt out from understaffing at work", "video game opinions", "baking problems", "housing and zoning policy",
        "funny pet mishaps", "crypto hype", "travel photography", "machine learning research", "eating out with friends", "mental health support",
    )

    private fun embed(texts: List<String>): List<FloatArray>? = texts.map { Classify.embed(it) ?: return null }

    /** Reads the sample posts [rounds] times; null when the encoder isn't there. */
    suspend fun run(rounds: Int = 10): Result? {
        embed(posts.take(1)) ?: return null // loads the model, outside the timing
        val charge = batteryMicroAh()
        val cpu = processCpuSeconds()
        val start = nowMillis()
        var vectors: List<FloatArray>? = null
        repeat(rounds) { vectors = embed(posts) }
        val n = (rounds * posts.size).toDouble()
        val ms = (nowMillis() - start) / n
        val cpuMs = (processCpuSeconds() - cpu) * 1000 / n
        // Only a real drain counts: on charge, or where the battery isn't real (an emulator), there's nothing to report.
        val used = charge?.let { c -> batteryMicroAh()?.let { c - it } }?.takeIf { it > 0 && !charging() }
        val p = vectors ?: return null
        val f = embed(filters) ?: return null
        val right = f.indices.count { i -> p.indices.maxBy { k -> dot(f[i], p[k]) } == i }
        return Result(MODEL, ms, cpuMs, used?.let { it / 1000.0 / n * 100 }, right, filters.size)
    }

    private const val MODEL = "Universal Sentence Encoder"

    private fun dot(a: FloatArray, b: FloatArray) = a.indices.sumOf { (a[it] * b[it]).toDouble() }
}
