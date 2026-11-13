package app.marumaru

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import de.connect2x.trixnity.client.store.repository.room.TrixnityRoomDatabase
import de.connect2x.trixnity.client.store.repository.room.TrixnityRoomDatabaseConstructor

actual fun matrixDatabase(path: String): RoomDatabase.Builder<TrixnityRoomDatabase> =
    Room.databaseBuilder(AppContext.context, path) { TrixnityRoomDatabaseConstructor.initialize() }.setDriver(BundledSQLiteDriver())
