package app.marumaru

import androidx.room3.RoomDatabase
import de.connect2x.trixnity.client.store.repository.room.TrixnityRoomDatabase

/** Trixnity's Room database at [path] (the platforms build it differently: Android needs its context). */
expect fun matrixDatabase(path: String): RoomDatabase.Builder<TrixnityRoomDatabase>
