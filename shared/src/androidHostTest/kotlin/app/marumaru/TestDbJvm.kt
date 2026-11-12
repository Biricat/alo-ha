package app.marumaru

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.marumaru.db.cache.CacheDb
import app.marumaru.db.user.UserDb

actual fun memoryDrivers(): Pair<SqlDriver, SqlDriver> =
    JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { UserDb.Schema.create(it) } to
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { CacheDb.Schema.create(it) }

actual fun tempFolder(): String = kotlin.io.path.createTempDirectory("marumaru").toString()
