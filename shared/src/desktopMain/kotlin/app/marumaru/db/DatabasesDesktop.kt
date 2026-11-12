package app.marumaru

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver

actual fun sqlDriver(schema: SqlSchema<QueryResult.Value<Unit>>, path: String): SqlDriver {
    java.io.File(path).parentFile?.mkdirs()
    // Creates the tables in a new file, and migrates an older one by its user_version.
    return JdbcSqliteDriver("jdbc:sqlite:$path", java.util.Properties().apply { put("journal_mode", "WAL") }, schema)
}
