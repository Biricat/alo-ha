package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MigrationTest {
    @Test fun oldFilesAndSettingsMoveIntoTheDatabasesAndAreDeleted() {
        val (u, c) = memoryDrivers()
        Databases.open(u, c)
        val files = tempFolder()
        val cache = tempFolder()
        writeFileText(joinPath(files, "seen.txt"), "a\nb\nc")
        writeFileText(joinPath(files, "translations.json"), """{"p1|en":"Hello","p2|de":"Hallo"}""")
        writeFileText(joinPath(files, "labels.json"), """{"p1true":{"topics":["cats"],"nudity":false}}""")
        writeFileText(joinPath(files, "languages.json"), """{"p1":"ja","p2":""}""")
        writeFileText(joinPath(files, "software.json"), """{"misskey.io":"Misskey"}""")
        writeFileText(joinPath(cache, "feeds/123.json"), "[]")
        val home = MemoryKeyValues().apply { m["drafts"] = """[{"text":"draft one","savedAt":42}]""" }
        val settings = MemoryKeyValues().apply { m["videoProgress"] = """{"https://v/1":[10,100]}""" }

        Migration.run(home, settings, files, cache)

        val q = Databases.user.userQueries
        assertEquals(listOf("c", "b", "a"), q.seenIds(10).executeAsList()) // newest (last line) first
        assertEquals("Hello", q.translation("p1", "en").executeAsOne())
        assertEquals("Hallo", q.translation("p2", "de").executeAsOne())
        assertTrue("cats" in q.label("p1true").executeAsOne())
        assertEquals("ja", q.lang("p1").executeAsOne())
        assertEquals("", q.lang("p2").executeAsOne())
        assertEquals("Misskey", Databases.cache.cacheQueries.cached("", "software|misskey.io").executeAsOne().json)
        assertEquals("42", q.drafts().executeAsList().single().id)
        assertEquals("[10,100]", q.progress("https://v/1").executeAsOne())

        listOf("seen.txt", "translations.json", "labels.json", "languages.json", "software.json").forEach { assertNull(readFileText(joinPath(files, it)), it) }
        assertNull(readFileText(joinPath(cache, "feeds/123.json")))
        assertFalse(home.contains("drafts"))
        assertFalse(settings.contains("videoProgress"))
    }

    @Test fun aBrokenFileStaysForTheNextLaunch() {
        val (u, c) = memoryDrivers()
        Databases.open(u, c)
        val files = tempFolder()
        writeFileText(joinPath(files, "translations.json"), "not json")
        Migration.run(MemoryKeyValues(), MemoryKeyValues(), files, tempFolder())
        assertEquals("not json", readFileText(joinPath(files, "translations.json")))
    }

    @Test fun feedsKeepOrderAndForgettingAnAccountDropsItsRows() {
        val (u, c) = memoryDrivers()
        Databases.open(u, c)
        fun post(id: String, via: String) = Post(id, Network.Mastodon, "A", "@a", null, kotlin.time.Instant.fromEpochMilliseconds(5), "hi", host = "x.org", via = via)
        FeedCache.save("following", listOf(post("1", "acct1"), post("2", "acct2"), post("3", "acct1")))
        assertEquals(listOf("1", "2", "3"), FeedCache.load("following", 10).map { it.id })
        FeedCache.forget("acct1")
        assertEquals(listOf("2"), FeedCache.load("following", 10).map { it.id })
    }
}
