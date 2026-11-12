package app.marumaru

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.inMemoryDriver
import app.marumaru.db.cache.CacheDb
import app.marumaru.db.user.UserDb

actual fun memoryDrivers(): Pair<SqlDriver, SqlDriver> = inMemoryDriver(UserDb.Schema) to inMemoryDriver(CacheDb.Schema)

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun tempFolder(): String =
    joinPath(platform.Foundation.NSTemporaryDirectory(), "marumaru-" + kotlin.uuid.Uuid.random().toString()).also {
        platform.Foundation.NSFileManager.defaultManager.createDirectoryAtPath(it, true, null, null)
    }
