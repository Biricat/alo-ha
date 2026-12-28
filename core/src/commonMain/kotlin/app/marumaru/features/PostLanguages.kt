package app.marumaru.features

import app.marumaru.model.Post
import app.marumaru.platform.Lru

/** Share one bounded text cache between feed preparation and visible rows. Never cache drafts. */
internal class PostLanguages(
    capacity: Int,
    private val wordsOf: (String) -> String,
    private val identify: (String) -> String?,
) {
    private data class Check(val hasWords: Boolean, val checked: Boolean, val code: String?)
    private val recent = Lru<String, Check>(capacity)

    private fun source(post: Post) = post.title?.let { "$it\n${post.text}" } ?: post.text

    fun hasWords(post: Post): Boolean {
        val text = source(post)
        recent[text]?.let { return it.hasWords }
        val letters = wordsOf(text).count { it.isLetter() }
        // A concurrent detection may have finished during the regex pass.
        recent.putIfAbsent(text, Check(letters >= 2, letters < 3, null))
        return letters >= 2
    }

    fun detect(post: Post): String? {
        val text = source(post)
        recent[text]?.let { if (it.checked) return it.code }
        val words = wordsOf(text)
        val letters = words.count { it.isLetter() }
        val code = if (letters >= 3) identify(words) else null
        recent[text] = Check(letters >= 2, true, code)
        return code
    }
}
