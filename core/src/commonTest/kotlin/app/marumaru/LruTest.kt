package app.marumaru

import app.marumaru.platform.Lru
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LruTest {
    @Test fun dropsTheLeastRecentlyUsed() {
        val l = Lru<String, Int>(2)
        l["a"] = 1; l["b"] = 2
        l["a"] // a is now the most recent
        l["c"] = 3
        assertNull(l["b"])
        assertEquals(listOf("a", "c"), l.snapshot().keys.toList())
        assertEquals(1, l.putIfAbsent("a", 9))
        assertEquals(listOf("c", "a"), l.snapshot().keys.toList())
    }
}
