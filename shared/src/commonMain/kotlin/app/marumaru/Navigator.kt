package app.marumaru

import androidx.compose.runtime.mutableStateListOf

/**
 * The screens opened over the tabs, one stack, newest last. [onOpen] hears every [push] (For you learns from what
 * you open). Step 7 gives each tab its own stack behind this same interface.
 */
class Navigator(private val onOpen: (Route) -> Unit = {}) {
    private val stack = mutableStateListOf<Route>()

    /** The open screens, oldest first (Compose state). */
    val entries: List<Route> get() = stack
    val top: Route? get() = stack.lastOrNull()

    fun push(r: Route) {
        onOpen(r)
        stack.add(r)
    }

    fun pop(): Route? = stack.removeLastOrNull()

    /** Puts [next] where [old] was opened last; false when [old] isn't open. */
    fun replace(old: Route, next: Route): Boolean {
        val i = stack.lastIndexOf(old)
        if (i < 0) return false
        stack[i] = next
        return true
    }

    /** Closes the top screen when it's [r]. */
    fun popIf(r: Route) { if (stack.lastOrNull() == r) stack.removeLast() }

    fun clear() = stack.clear()
}
