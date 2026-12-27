package app.marumaru.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.marumaru.features.Thread
import app.marumaru.features.updated
import app.marumaru.i18n.uiText
import app.marumaru.model.Post
import app.marumaru.net.friendly
import app.marumaru.ui.components.TextButton
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.appendReplyPage
import app.marumaru.ui.state.retainReplyTail
import kotlinx.coroutines.CancellationException

/** Stop automatic reads after two pages without a visible row, even if the server keeps issuing cursors. */
internal class ReplyBudget {
    private var previous = -1
    private var empty = 0

    private fun stalled(count: Int) = if (count <= previous) empty + 1 else 0
    fun needsTap(count: Int) = stalled(count) >= 2

    fun accepted(countBeforePage: Int, manual: Boolean) {
        empty = if (manual) 0 else stalled(countBeforePage)
        previous = countBeforePage
    }
}

internal class Conversation(private val vm: FeedViewModel) {
    var result by mutableStateOf<Result<Thread>?>(null)
        private set
    var attempt by mutableIntStateOf(0)
        private set
    private val consumed = mutableSetOf<String>()
    val budget = ReplyBudget()
    var failure by mutableStateOf<String?>(null)
        private set

    fun retry() {
        result = null
        attempt++
    }

    suspend fun reload(post: Post) {
        val fresh = try {
            vm.thread(post)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // A failed refresh should leave the reader where they were.
            if (result?.isSuccess != true) result = Result.failure(error)
            return
        }
        val previous = result?.getOrNull()
        val thread = fresh.retainReplyTail(previous.takeIf { consumed.isNotEmpty() }, vm.deleted)
        if (thread.next != previous?.next) failure = null
        result = Result.success(thread)
        // Always apply checks to the latest rows. A page may arrive during either suspension.
        val labels = vm.labelled(fresh)
        result = result?.map { it.updated(labels) }
        val checked = result?.getOrNull()?.let { vm.picturesChecked(it) }.orEmpty()
        if (checked.isNotEmpty()) result = result?.map { it.updated(checked) }
    }

    suspend fun more(thread: Thread, count: Int, manual: Boolean) {
        failure = null
        val page = try {
            vm.moreReplies(thread)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (result?.getOrNull()?.next == thread.next) failure = error.friendly
            return
        }
        val current = result?.getOrNull() ?: return
        val merged = current.appendReplyPage(page, consumed, vm.deleted)
        if (merged === current) return
        consumed += page.cursor
        budget.accepted(count, manual)
        result = Result.success(merged)
    }
}

@Composable
internal fun rememberConversation(vm: FeedViewModel, post: Post): Conversation {
    val paging = remember(vm, vm.feedGeneration, post.network, post.host, post.id, post.via) { Conversation(vm) }
    LaunchedEffect(paging, paging.attempt, vm.threadChanges) { paging.reload(post) }
    return paging
}

@Composable
internal fun NextReplies(paging: Conversation, thread: Thread, count: Int) {
    var requested by remember(paging, thread.next) { mutableIntStateOf(0) }
    val paused = paging.budget.needsTap(count) && requested == 0
    val reason = paging.failure
    LaunchedEffect(paging, thread.next, requested, paused) {
        if (!paused && (reason == null || requested > 0)) paging.more(thread, count, requested > 0)
    }
    when {
        reason != null -> RepliesFailed(reason) { requested++ }
        paused -> TextButton(onClick = { requested++ }) { Text(uiText.loadOlderReplies) }
        else -> Loading()
    }
}
