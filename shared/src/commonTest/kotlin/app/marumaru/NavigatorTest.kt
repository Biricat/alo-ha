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
        val id = nav.open.first().id
        nav.replace(Route.Settings, Route.Feeds)
        assertEquals(listOf<Route>(Route.Feeds, Route.Accounts), nav.entries)
        assertEquals(id, nav.open.first().id) // same entry, same place
        assertFalse(nav.replace(Route.Moderation, Route.Feeds))
        nav.popIf(Route.Feeds) // not on top: stays
        assertEquals(2, nav.entries.size)
        nav.popIf(Route.Accounts)
        assertEquals(Route.Feeds, nav.top)
        nav.clear()
        assertNull(nav.pop())
    }

    @Test fun eachTabKeepsItsOwnStack() {
        val nav = Navigator()
        nav.push(Route.Settings)
        nav.tab = Tab.Discover
        assertNull(nav.top)
        nav.push(Route.Feeds)
        nav.tab = Tab.Home
        assertEquals(Route.Settings, nav.top)
        nav.tab = Tab.Discover
        assertEquals(Route.Feeds, nav.top)
    }
}
