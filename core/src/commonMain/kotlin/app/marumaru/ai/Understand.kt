package app.marumaru

import kotlin.concurrent.Volatile

/**
 * Understanding posts with a language model on the device: in its own words, what each post is really about (its
 * subject, angle, stance and what kind of post it is), so For you learns meaning rather than words, and filters
 * written in plain words can be checked. Nothing leaves the device.
 *
 * Models, best first: the phone's own (Apple Intelligence, Gemini Nano), then an open model through llama.cpp.
 */
object Understand {
    /** A language model on this device. */
    interface Model {
        /** Short name for settings ("Apple Intelligence", "Qwen3 0.6B"). */
        val name: String

        /** Ready to answer now (downloaded, turned on). */
        fun ready(): Boolean

        /** The model's answer to [prompt] after [instructions], at most [maxWords] words; null when it couldn't. */
        suspend fun answer(instructions: String, prompt: String, maxWords: Int): String?
    }

    @Volatile private var models: List<Model> = emptyList()

    /** Each platform adds the models it has, best first. */
    fun install(m: Model) { models = models + m }

    /** Tests: exactly these models. */
    internal fun only(vararg m: Model) { models = m.toList() }

    /** The model in use, or null when this device has none ready. */
    val model: Model? get() = models.firstOrNull { runCatching { it.ready() }.getOrDefault(false) }

    private const val ABOUT_WORDS = 40

    private const val INSTRUCTIONS = "You describe social media posts for a feed that learns what each person likes. You never repeat or translate the post."

    /** The question comes after the post: small models follow the last thing they read. */
    private const val TASK = "In one or two English sentences, say what this post is really about: the specific subject (name people, places, " +
        "works and events), the point or angle, the stance or feeling, and what kind of post it is (news, opinion, personal story, joke, " +
        "question, art, advice, promotion...). Don't quote the post. Write only the description."
    private const val REMINDER = "Now describe this post in one or two sentences, without quoting it."

    /** What [p] is about, or null without a model or for posts with nothing to say. [pictured] names what's in its pictures. */
    suspend fun about(p: Post, pictured: List<String>): String? {
        val m = model ?: return null
        val text = listOfNotNull(p.title, p.cw?.let { "Content warning: $it" }, p.text, p.card?.title, p.community?.let { "Posted in $it" }).joinToString("\n").trim()
        val words = text.split(Regex("\\s+")).count { w -> w.any { it.isLetter() } }
        if (words < 3 && pictured.isEmpty()) return null
        // The task first, the same for every post, so a model that keeps its context reads it once; a short reminder last,
        // since small models follow what they read last.
        val prompt = buildString {
            append(TASK).append("\n\nPost:\n\"\"\"\n").append(text.take(1500)).append("\n\"\"\"\n")
            if (pictured.isNotEmpty()) append("Its pictures show: ").append(pictured.joinToString(", ")).append('\n')
            p.quoted?.text?.takeIf { it.isNotBlank() }?.let { append("It quotes: \"").append(it.take(400)).append("\"\n") }
            append('\n').append(REMINDER)
        }
        return m.answer(INSTRUCTIONS, prompt, ABOUT_WORDS)?.let(::clean)
    }

    /** Whether a post described as [about] is what [filter] (the person's own words) asks to hide; null without a model. */
    suspend fun judge(about: String, filter: String): Boolean? {
        val m = model ?: return null
        val prompt = "Post: $about\n\nSomeone asked to hide posts about: \"$filter\"\n\nShould this post be hidden for them? Answer yes or no."
        return m.answer("You check posts against a person's own filter. Answer only yes or no.", prompt, 3)
            ?.let(OpenModels::answerOnly)?.trim()?.lowercase()?.let { it.startsWith("yes") }
    }

    /** The answer as one tidy line: models sometimes add a label, quotes or line breaks. */
    internal fun clean(s: String) = s.trim().removePrefix("Description:").trim().trim('"').replace(Regex("\\s+"), " ").take(400).ifBlank { null }
}
