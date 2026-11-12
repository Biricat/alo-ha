package app.marumaru

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.marumaru.db.cache.CacheDb
import app.marumaru.db.user.UserDb

/** Opens the SQLite database at [path] (created with [schema] when new). */
expect fun sqlDriver(schema: SqlSchema<QueryResult.Value<Unit>>, path: String): SqlDriver

/**
 * The two databases: [user] in the app's own folder (never evicted), [cache] in the cache folder (safe to lose).
 * [open] can be given other drivers (tests).
 */
object Databases {
    private var userDb: UserDb? = null
    private var cacheDb: CacheDb? = null
    private val lock = Lock()

    val user: UserDb get() = lock.withLock { userDb ?: UserDb(sqlDriver(UserDb.Schema, joinPath(filesDir(), "user.db"))).also { userDb = it } }

    /** A cache database that fails to open (corrupt, or cleared mid-run) is deleted and made again: it's only a cache. */
    val cache: CacheDb get() = lock.withLock {
        cacheDb ?: run {
            val path = joinPath(cacheDir(), "cache.db")
            runCatching { CacheDb(sqlDriver(CacheDb.Schema, path)).also { it.cacheQueries.notices(1).executeAsList() } }
                .getOrElse { deleteFile(path); CacheDb(sqlDriver(CacheDb.Schema, path)) }
        }.also { cacheDb = it }
    }

    fun open(user: SqlDriver, cache: SqlDriver) = lock.withLock {
        userDb = UserDb(user)
        cacheDb = CacheDb(cache)
    }

    /** Keeps both databases to size: labels 20,000 and translations 10,000 by last use, seen posts 50,000. Run after the first frame. */
    fun evict() {
        runCatching {
            val u = user.userQueries
            u.trimLabels(AppConfig.LABELS_KEEP.toLong())
            u.trimTranslations(AppConfig.TRANSLATIONS_KEEP.toLong())
            u.trimSeen(AppConfig.SEEN_KEEP.toLong())
            u.trimProgress(AppConfig.VIDEO_PROGRESS_KEEP.toLong())
        }
        runCatching { cache.cacheQueries.dropLoosePosts(nowMillis() - AppConfig.LOOSE_POST_DAYS * 24 * 3_600_000L) }
    }
}
