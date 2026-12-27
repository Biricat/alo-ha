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
    /** A confirmed send still needs attention. On relaunch it is only offered for manual review. */
    val pendingSend: Boolean = false,
) {
    val hasMedia get() = photos.isNotEmpty() || video != null || poll != null
    val hasContent get() = hasMedia || text.isNotBlank() || title.isNotBlank() || cw.isNotBlank() || parts.any { it.isNotBlank() }

    fun involves(key: String) = key in owners || key in selected.orEmpty() || key in audiences ||
        key in only.orEmpty() || key in review || replyTo?.via == key || quote?.via == key

    fun availableTo(accounts: List<Account>): Boolean {
        val keys = accounts.mapTo(mutableSetOf()) { it.key }
        return availableTo(keys::contains)
    }

    internal fun availableTo(signedIn: (String) -> Boolean) =
        review.all(signedIn) && listOfNotNull(replyTo?.via, quote?.via).all(signedIn) &&
            owners.all(signedIn) && selected.orEmpty().all(signedIn) && audiences.keys.all(signedIn) && only.orEmpty().all(signedIn)

    fun answers(post: Post) = replyTo?.let { it.network == post.network && it.host == post.host && it.id == post.id } == true
}

/** Temporarily deselecting a destination must not reset its visibility on an uncertain retry. */
internal fun Map<String, String>.draftAudiences(selected: Set<String>, review: Set<String>) =
    filterKeys { it in selected || it in review }

/** Editing a saved draft replaces only that draft. Equal text can have different audiences. */
internal fun List<SavedDraft>.updated(draft: SavedDraft): List<SavedDraft> {
    val rest = filterNot { it.savedAt == draft.savedAt }
    if (!draft.hasContent) return rest
    // New drafts must never evict the recovery record for a send in progress.
    var ordinary = 0
    return (listOf(draft) + rest).filter { it.pendingSend || ++ordinary <= 30 }
}
