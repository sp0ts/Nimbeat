package app.nimbeat.library.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SourceEntity::class, InstanceEntity::class, AlbumEntity::class, ArtistEntity::class, TrackEntity::class,
        TrackArtistEntity::class, TrackFts::class],
    version = 1,
    exportSchema = true,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao

    companion object {
        fun open(context: Context): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db")
                // Mientras dure la fase 2, un cambio de esquema reconstruye el índice (se vuelve a escanear).
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
