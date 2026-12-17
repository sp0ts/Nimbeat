package app.nimbeat.library.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SourceEntity::class, InstanceEntity::class, AlbumEntity::class, ArtistEntity::class, TrackEntity::class,
        TrackArtistEntity::class, TrackFts::class, OfflineEntity::class, PlayEntity::class, LikeEntity::class, ArtistImageEntity::class, PlaylistEntity::class, PlaylistItemEntity::class,
        TidalChangeEntity::class, TidalPinEntity::class, TidalKeptEntity::class, LyricsEntity::class, AnalysisEntity::class],
    version = 14,
    exportSchema = true,
    // 2: descargas sin conexión (fase 2c). Las migraciones conservan la biblioteca: no hay que volver a escanear.
    // 3: opciones por fuente (D-122) e historial de escucha (fase 3d). 4: Me gusta (D-127). 5: imagen de los artistas (D-129).
    // 6: playlists (fase 6) y nombre propio de cada biblioteca. 7: playlists por enlace (D-131). 8: Tidal (D-132).
    // 9: letras (D-133). 10: análisis MQA (D-140). 11: Tidal agregado sin me gusta (D-143).
    // 12: copia que suena por playlist y copia fijada por canción (D-147), calidad de descarga por playlist (D-148).
    // 13: calidad y formato de cada descarga (D-148). 14: color estable de cada fuente (D-175).
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11), AutoMigration(from = 11, to = 12), AutoMigration(from = 12, to = 13), AutoMigration(from = 13, to = 14)],
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao

    companion object {
        fun open(context: Context): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db")
                // Solo si no hay migración (volver a una versión anterior): se reconstruye el índice y se vuelve a escanear.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
