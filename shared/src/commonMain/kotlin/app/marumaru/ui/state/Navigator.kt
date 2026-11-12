package app.marumaru

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList

/** What a screen is: a list (feeds, inbox, settings), a detail, or a modal (a dialog over everything on wide windows). */
enum class RouteRole { List, Detail, Modal }

val Route.role: RouteRole get() = when (this) {
    is Route.Compose, is Route.MediaOf, is Route.Watch, is Route.YouTube, is Route.SignUp -> RouteRole.Modal
    Route.Settings, Route.Accounts, Route.Feeds, Route.Moderation, Route.Messages, Route.Bookmarks, Route.AiSettings,
    is Route.ListsOf, is Route.FollowRequests, is Route.Servers -> RouteRole.List
    else -> RouteRole.Detail
}

/**
 * The screens opened over the tabs: one stack per tab, so switching tabs keeps each tab's open thread, profile and
 * scroll. Each entry has a stable id, so a screen keeps its state when a resize moves it between full screen and a
 * pane. [onOpen] hears every [push] (For you learns from what you open).
 */
class Navigator(private val onOpen: (Route) -> Unit = {}) {
    /** One open screen; [id] stays the same for as long as it's open. */
    class Entry(val id: Long, val route: Route)

    var tab by mutableStateOf(Tab.Home)
    private val stacks: Map<Tab, SnapshotStateList<Entry>> = Tab.entries.associateWith { mutableStateListOf() }
    private var nextId = 0L
    private val stack get() = stacks.getValue(tab)

    /** The current tab's open screens, oldest first (Compose state). */
    val open: List<Entry> get() = stack
    val entries: List<Route> get() = stack.map { it.route }
    val top: Route? get() = stack.lastOrNull()?.route

    fun push(r: Route) {
        onOpen(r)
        stack.add(Entry(nextId++, r))
    }

    fun pop(): Route? = stack.removeLastOrNull()?.route

    /** Puts [next] where [old] was opened last (same entry, so its place stays); false when [old] isn't open. */
    fun replace(old: Route, next: Route): Boolean {
        val i = stack.indexOfLast { it.route == old }
        if (i < 0) return false
        stack[i] = Entry(stack[i].id, next)
        return true
    }

    /** Closes the top screen when it's [r]. */
    fun popIf(r: Route) { if (stack.lastOrNull()?.route == r) stack.removeLast() }

    /** Closes every open screen on every tab (after onboarding, or when a notification opens the inbox). */
    fun clear() = stacks.values.forEach { it.clear() }
}
