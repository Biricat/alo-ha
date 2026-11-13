package app.marumaru

import kotlin.concurrent.Volatile

/**
 * Understanding posts on the device in milliseconds: an embedding model turns each post into a meaning vector in one
 * pass (no text is written), so For you compares meanings with what you liked, and filters in your own words match
 * posts by meaning. Nothing leaves the device.
 */
object Understand {
    /** An embedding model on this device. */
    interface Embedder {
        val name: String

        /** Downloaded and loadable now. */
        fun ready(): Boolean

        /** Unit-length vectors for [texts]: posts, or with [query] the person's own filter words. Null when it couldn't. */
        suspend fun embed(texts: List<String>, query: Boolean): List<FloatArray>?
    }

    @Volatile private var embedders: List<Embedder> = emptyList()

    /** Each platform adds what it has. */
    fun install(e: Embedder) { embedders = embedders + e }

    /** Tests: exactly these. */
    internal fun only(vararg e: Embedder) { embedders = e.toList() }

    val embedder: Embedder? get() = embedders.firstOrNull { runCatching { it.ready() }.getOrDefault(false) }

    /** What a post says, for its vector: title, content warning, text, linked page's title, quoted text. */
    fun textOf(p: Post) = listOfNotNull(p.title, p.cw, p.text, p.card?.title, p.quoted?.text).joinToString("\n").trim().take(1500)
}
