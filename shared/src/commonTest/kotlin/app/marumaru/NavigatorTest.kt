package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class NavigatorTest {
    @Test fun pushPopReplaceAndListener() {
        val opened = mutableListOf<Route>()
        val nav = Navigator { opened += it }
        nav.push(Route.Settings)
        nav.push(Route.Accounts)
        assertEquals(listOf<Route>(Route.Settings, Route.Accounts), opened)
        assertEquals(Route.Accounts, nav.top)
        nav.replace(Route.Settings, Route.Feeds)
        assertEquals(listOf<Route>(Route.Feeds, Route.Accounts), nav.entries.toList())
        assertFalse(nav.replace(Route.Moderation, Route.Feeds))
        nav.popIf(Route.Feeds) // not on top: stays
        assertEquals(2, nav.entries.size)
        nav.popIf(Route.Accounts)
        assertEquals(Route.Feeds, nav.top)
        nav.clear()
        assertNull(nav.pop())
    }
}
