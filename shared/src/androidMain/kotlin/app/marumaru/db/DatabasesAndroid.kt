package app.marumaru

import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

// An absolute name puts the file there rather than in the databases folder. Write-ahead logging lets reads (often on
// the main thread) go on while a background write commits, instead of waiting for it.
actual fun sqlDriver(schema: SqlSchema<QueryResult.Value<Unit>>, path: String): SqlDriver = AndroidSqliteDriver(
    schema, AppContext.context, path,
    callback = object : AndroidSqliteDriver.Callback(schema) {
        override fun onConfigure(db: SupportSQLiteDatabase) {
            db.enableWriteAheadLogging()
        }
    },
)
