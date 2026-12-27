package app.marumaru.ui.state

import app.marumaru.features.DraftPoll
import app.marumaru.model.Account
import app.marumaru.model.Post
import app.marumaru.model.Showcase
import kotlinx.serialization.Serializable

/** References only. A picker may revoke access between composing and reopening. */
@Serializable
data class DraftPhoto(val ref: String, val alt: String = "")

@Serializable
data class SavedDraft(
    val text: String,
    val cw: String = "",
    val title: String = "",
    val community: String = "",
    val savedAt: Long = 0,
    val parts: List<String> = emptyList(),
    val audiences: Map<String, String> = emptyMap(),
    val selected: Set<String>? = null,
    val only: Set<String>? = null,
    val replyTo: Post? = null,
    val quote: Post? = null,
    val group: Showcase? = null,
    val photos: List<DraftPhoto> = emptyList(),
    val video: String? = null,
    val poll: DraftPoll? = null,
    val language: String? = null,
    // Keep a draft scoped even if the author deselects every destination.
    val owners: Set<String> = emptySet(),
    /** Includes requests in flight if the process stopped before a response arrived. */
    val review: Set<String> = emptySet(),
) {
    val hasMedia get() = photos.isNotEmpty() || video != null || poll != null
    val hasContent get() = hasMedia || text.isNotBlank() || title.isNotBlank() || cw.isNotBlank() || parts.any { it.isNotBlank() }

    fun involves(key: String) = key in owners || key in selected.orEmpty() || key in audiences ||
        key in only.orEmpty() || key in review || replyTo?.via == key || quote?.via == key

    fun availableTo(accounts: List<Account>): Boolean {
        val keys = accounts.mapTo(mutableSetOf()) { it.key }
        return keys.containsAll(review) && listOfNotNull(replyTo?.via, quote?.via).all { it in keys } &&
            keys.containsAll(owners) && keys.containsAll(selected.orEmpty()) && keys.containsAll(audiences.keys) && keys.containsAll(only.orEmpty())
    }

    fun answers(post: Post) = replyTo?.let { it.network == post.network && it.host == post.host && it.id == post.id } == true
}

/** Editing a saved draft replaces only that draft. Equal text can have different audiences. */
internal fun List<SavedDraft>.updated(draft: SavedDraft): List<SavedDraft> {
    val rest = filterNot { it.savedAt == draft.savedAt }
    return if (draft.hasContent) (listOf(draft) + rest).take(30) else rest
}
