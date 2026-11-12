package app.marumaru

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun sqlDriver(schema: SqlSchema<QueryResult.Value<Unit>>, path: String): SqlDriver {
    platform.Foundation.NSFileManager.defaultManager.createDirectoryAtPath(path.substringBeforeLast('/'), true, null, null)
    return NativeSqliteDriver(schema, path.substringAfterLast('/'), onConfiguration = { c ->
        c.copy(extendedConfig = DatabaseConfiguration.Extended(basePath = path.substringBeforeLast('/')))
    })
}
