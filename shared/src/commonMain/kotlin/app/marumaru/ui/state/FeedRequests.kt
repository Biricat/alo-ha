package app.marumaru.ui.state

import kotlinx.coroutines.Job

internal val deviceFollowTabs = listOf(FollowingTab, ForYouTab)

/** Ordinary pulls can share work. A change to a feed's sources must supersede every old page. */
internal class FeedRequests {
    private val refreshing = mutableMapOf<String, Job>()
    val paging = mutableMapOf<String, Job>()
    val widening = mutableMapOf<String, Job>()
    private val groups = listOf(refreshing, paging, widening)

    fun refresh(key: String, start: () -> Job) {
        // The header settles as soon as one source wins. Other sources still own live cursors.
        if (refreshing[key]?.isActive == true) return
        cancel(key)
        refreshing[key] = start()
    }

    // Keep a completed pass until refresh. Stop an unfinished pass when its page is
    // covered, and never let disposal of an old page cancel a newer visit.
    fun widen(key: String, start: () -> Job): () -> Unit {
        if (widening[key]?.isCancelled == false) return {}
        val work = start()
        widening[key] = work
        return {
            if (widening[key] === work && work.isActive) {
                widening.remove(key)
                work.cancel()
            }
        }
    }

    fun cancel(key: String) = groups.forEach { it.remove(key)?.cancel() }

    fun invalidate(key: String, previous: FeedState): FeedState {
        cancel(key)
        // Readers already in flight also compare versions before publishing.
        return FeedState(version = previous.version + 1)
    }

    fun clear() = groups.forEach { jobs ->
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }
}
