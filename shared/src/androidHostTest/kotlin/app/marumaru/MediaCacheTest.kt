package app.marumaru

import app.marumaru.ui.platform.imageDiskCache
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MediaCacheTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun evictsLeastRecentlyUsedImagesAndClearsDisk() {
        val cache = imageDiskCache(files.newFolder().toOkioPath(), limit = 9000)
        fun put(key: String) {
            val editor = checkNotNull(cache.openEditor(key))
            cache.fileSystem.write(editor.data) { write(ByteArray(4096)) }
            editor.commit()
        }
        try {
            put("first")
            put("second")
            checkNotNull(cache.openSnapshot("first")).close()
            put("last")
            // Coil trims on a background dispatcher after the write.
            val deadline = System.nanoTime() + 3_000_000_000L
            while (cache.size > cache.maxSize && System.nanoTime() < deadline) Thread.sleep(10)
            assertTrue(cache.size <= cache.maxSize)
            assertNull(cache.openSnapshot("second"))
            checkNotNull(cache.openSnapshot("first")).close()
            checkNotNull(cache.openSnapshot("last")).close()
            cache.clear()
            assertEquals(0L, cache.size)
            assertNull(cache.openSnapshot("last"))
        } finally {
            cache.shutdown()
        }
    }
}
