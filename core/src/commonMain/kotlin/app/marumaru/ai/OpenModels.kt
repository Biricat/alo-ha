package app.marumaru

/**
 * Open language models that run on the device through llama.cpp, for phones and computers without a built-in model.
 * Each file is pinned to a Hugging Face commit and checked against its SHA-256 after download.
 */
object OpenModels {
    data class Entry(
        val id: String, val name: String, val license: String, val repo: String, val commit: String, val file: String,
        val sha256: String, val bytes: Long,
        /** How the model's answer starts: an empty thinking block keeps models that think first from spending the post on it. */
        val prefill: String = "",
    ) {
        val url get() = "https://huggingface.co/$repo/resolve/$commit/$file"
        val path get() = "${filesDir()}/models/$file"
    }

    private const val NO_THINKING = "<think>\n\n</think>\n\n"

    // Picked by reading their descriptions of sample posts (LlamaLiveTest, 2026-11-13): Qwen3.5 0.8B reads tone and names
    // specifics well at the smallest size and an open licence; Qwen3.5 2B adds detail where memory allows; LFM3 reads
    // tone best but gets facts wrong more often; LFM2.5 costs least but is vaguer.
    val all = listOf(
        Entry("qwen3.5-0.8b", "Qwen3.5 0.8B", "Apache 2.0", "unsloth/Qwen3.5-0.8B-GGUF", "6ab461498e2023f6e3c1baea90a8f0fe38ab64d0",
            "Qwen3.5-0.8B-Q4_K_M.gguf", "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517", 532_517_120, prefill = NO_THINKING),
        Entry("lfm3-1.7b", "LFM3 1.7B", "LFM Open License 1.0", "LiquidAI/LFM3-1.7B-GGUF", "cd0c74c575b5c416f3011b5b4c298077f26ca8c2",
            "LFM3-1.7B-Q4_K_M.gguf", "3793e1e6e2266919d6e015287221b41100175a98eddaba92e111aed3b05c93c4", 1_099_627_808, prefill = NO_THINKING),
        Entry("qwen3.5-2b", "Qwen3.5 2B", "Apache 2.0", "unsloth/Qwen3.5-2B-GGUF", "f6d5376be1edb4d416d56da11e5397a961aca8ae",
            "Qwen3.5-2B-Q4_K_M.gguf", "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223", 1_280_835_840, prefill = NO_THINKING),
        Entry("lfm2.5-1.2b", "LFM2.5 1.2B", "LFM Open License 1.0", "LiquidAI/LFM2.5-1.2B-Instruct-GGUF", "8ed288026e23958ad9dfa92d53ed773a8eee7125",
            "LFM2.5-1.2B-Instruct-Q4_K_M.gguf", "b1b3de114215d9507409a662a501a631095a479a419584e8a2ded6304b19b4f5", 730_895_168),
    )

    val default get() = all.first()

    private val settings by lazy { keyValues("ai") }

    /** The open model picked in settings (the default until one is picked). */
    var chosen: Entry
        get() = all.firstOrNull { it.id == settings.getString("openModel", null) } ?: default
        set(v) { settings.edit { putString("openModel", v.id) } }

    fun downloaded(e: Entry) = fileExists(e.path)

    /** This build runs open models (llama.cpp is linked in). */
    val runs: Boolean get() = openModelsRun()

    /** Downloads [e] (checked against its SHA-256); [progress] gets 0..1. */
    suspend fun download(e: Entry, progress: (Float) -> Unit) = downloadOpenModel(e, progress)

    fun delete(e: Entry) = deleteFile(e.path)

    /** Thinking blocks some models write before answering, removed. */
    fun answerOnly(s: String) = s.replace(Regex("(?s)<think>.*?</think>"), "").trim()
}

/** Whether this platform runs open models through llama.cpp. */
expect fun openModelsRun(): Boolean

expect suspend fun downloadOpenModel(e: OpenModels.Entry, progress: (Float) -> Unit)
