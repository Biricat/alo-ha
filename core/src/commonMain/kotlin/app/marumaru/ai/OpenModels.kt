package app.marumaru

/**
 * Embedding models that run on the device through llama.cpp: a meaning vector per post in tens of milliseconds.
 * Each file is pinned to a Hugging Face commit and checked against its SHA-256 after download.
 */
object OpenModels {
    data class Entry(
        val id: String, val name: String, val license: String, val repo: String, val commit: String, val file: String,
        val sha256: String, val bytes: Long,
        /** What the model card asks to put before the person's filter words, and before a post. */
        val queryPrefix: String = "", val docPrefix: String = "",
    ) {
        val url get() = "https://huggingface.co/$repo/resolve/$commit/$file"
        val path get() = "${filesDir()}/models/$file"
    }

    // Picked by measuring on sample posts and plain-word filters (2026-11-13): EmbeddingGemma 300M matched 10/10 at
    // about 74 ms a post on one thread; EmbeddingGemma 2 also 10/10, a little slower, under an open licence.
    val all = listOf(
        Entry("embeddinggemma-300m", "EmbeddingGemma 300M", "Gemma Terms of Use", "ggml-org/embeddinggemma-300M-GGUF", "0f741b5a6585bd53aeb15cd1372c56f2a0f65e12",
            "embeddinggemma-300M-Q8_0.gguf", "b5ce9d77a3fc4b3b39ccb5643c36777911cc4eb46a66962eadfa3f5f60490d63", 333_590_944,
            queryPrefix = "task: search result | query: ", docPrefix = "title: none | text: "),
        Entry("embeddinggemma-2", "EmbeddingGemma 2", "Apache 2.0", "ggml-org/embeddinggemma-2-GGUF", "6ea3e3a309d12a4779cfda98b8c19800d2d5da71",
            "embeddinggemma-2-Q8_0.gguf", "2188ac1deca4b77dffefd603c2776a9d76d9d74ec01841392982ebb840b09135", 309_855_456,
            queryPrefix = "task: search result | query: ", docPrefix = "title: none | text: "),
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
}

/** Whether this platform runs open models through llama.cpp. */
expect fun openModelsRun(): Boolean

expect suspend fun downloadOpenModel(e: OpenModels.Entry, progress: (Float) -> Unit)
