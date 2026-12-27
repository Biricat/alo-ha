package app.marumaru

import app.marumaru.net.Paged
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class TimelinePositionTest {
    @Test fun mastodonEncodesTheServerIdAndKeepsDirectionsSeparate() {
        assertNull(Paged.timelineParameter(null, null))
        assertEquals("max_id=200", Paged.timelineParameter("200", null))
        assertEquals("since_id=300%26max_id%3D2", Paged.timelineParameter(null, "300&max_id=2"))
        assertFailsWith<IllegalArgumentException> { Paged.timelineParameter("200", "300") }
    }

    @Test fun misskeyKeepsTheTimelineOptionsOnBothDirections() {
        val base = buildJsonObject { put("limit", 30) }
        val newer = Paged.timelineBody(base, null, "note3")
        val older = Paged.timelineBody(base, "note2", null)
        assertEquals(buildJsonObject { put("limit", 30); put("sinceId", "note3") }, newer)
        assertEquals(buildJsonObject { put("limit", 30); put("untilId", "note2") }, older)
        assertEquals(base, Paged.timelineBody(base, null, null))
        assertFailsWith<IllegalArgumentException> { Paged.timelineBody(base, "note2", "note3") }
    }
}
