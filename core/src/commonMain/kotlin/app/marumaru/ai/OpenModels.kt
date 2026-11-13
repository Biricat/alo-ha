package app.marumaru

/**
 * Open language models that run on the device through llama.cpp, for phones and computers without a built-in model.
 * Each file is pinned to a Hugging Face commit and checked against its SHA-256 after download.
 */
object OpenModels {
    data class Entry(
        val id: String, val name: String, val license: String, val repo: String, val commit: String, val file: String,
        val sha256: String, val bytes: Long,
        /** Words the model's own chat format needs to answer without thinking out loud first (Qwen3). */
        val noThinking: String = "",
    ) {
        val url get() = "https://huggingface.co/$repo/resolve/$commit/$file"
        val path get() = "${filesDir()}/models/$file"
    }

    val all = listOf(
        Entry("qwen3-0.6b", "Qwen3 0.6B", "Apache 2.0", "unsloth/Qwen3-0.6B-GGUF", "50968a4468ef4233ed78cd7c3de230dd1d61a56b",
            "Qwen3-0.6B-Q4_K_M.gguf", "ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a", 396_705_472, noThinking = " /no_think"),
        Entry("smollm2-360m", "SmolLM2 360M", "Apache 2.0", "HuggingFaceTB/SmolLM2-360M-Instruct-GGUF", "593b5a2e04c8f3e4ee880263f93e0bd2901ad47f",
            "smollm2-360m-instruct-q8_0.gguf", "48ab3034d0dd401fbc721eb1df3217902fee7dab9078992d66431f09b7750201", 386_404_992),
        Entry("qwen3-1.7b", "Qwen3 1.7B", "Apache 2.0", "unsloth/Qwen3-1.7B-GGUF", "d7f544eead698dbd1f15126ef60b45a1e1933222",
            "Qwen3-1.7B-Q4_K_M.gguf", "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897", 1_107_409_472, noThinking = " /no_think"),
        Entry("gemma3-1b", "Gemma 3 1B", "Gemma Terms of Use", "unsloth/gemma-3-1b-it-GGUF", "f0b45be0aac41bd6a100a4b5734cad5f67255bfb",
            "gemma-3-1b-it-Q4_K_M.gguf", "8270790f3ab69fdfe860b7b64008d9a19986d8df7e407bb018184caa08798ebd", 806_058_272),
        Entry("llama3.2-1b", "Llama 3.2 1B", "Llama 3.2 Community License", "bartowski/Llama-3.2-1B-Instruct-GGUF", "067b946cf014b7c697f3654f621d577a3e3afd1c",
            "Llama-3.2-1B-Instruct-Q4_K_M.gguf", "6f85a640a97cf2bf5b8e764087b1e83da0fdb51d7c9fab7d0fece9385611df83", 807_694_464),
        Entry("phi4-mini", "Phi-4 mini", "MIT", "unsloth/Phi-4-mini-instruct-GGUF", "78eb92a46fc37e6b524df991ed9aca9bc6aa7b80",
            "Phi-4-mini-instruct-Q4_K_M.gguf", "88c00229914083cd112853aab84ed51b87bdf6b9ce42f532d8c85c7c63b1730a", 2_491_874_272),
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
