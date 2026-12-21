package app.nimbeat.library

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** D-175: la migración 13→14 agrega colorIndex con −1 y no pierde la biblioteca; el arranque lo asigna. */
@RunWith(RobolectricTestRunner::class)
class SourceColorsMigrationTest {
    @get:Rule val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(), LibraryDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun migration13To14KeepsSourcesWithUnassignedColor() {
        helper.createDatabase("source-colors.db", 13).apply {
            execSQL("INSERT INTO sources (kind, name, root, account, lastScanAt, organizeBy, coverFrom) VALUES ('DROPBOX', 'Dropbox', '/M', 'a', 5, 'TAGS', 'FOLDER')")
            close()
        }
        helper.runMigrationsAndValidate("source-colors.db", 14, true).apply {
            query("SELECT kind, colorIndex FROM sources").use {
                it.moveToFirst()
                assertEquals("DROPBOX", it.getString(0))
                assertEquals(-1, it.getInt(1))
                it.close()
            }
            close()
        }
    }

    @Test fun ensurePersistsColorsForMigratedAndNewSources() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.dao()
            dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox", root = "/"))
            dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Phone", root = "/"))
            dao.insertSource(SourceEntity(kind = SourceKind.SMB, name = "NAS", root = "smb://nas"))
            SourceColors.ensure(dao)
            assertEquals(listOf(0, 2, 1), dao.sources().sortedBy { it.id }.map { it.colorIndex })
            val before = dao.sources().associate { it.id to it.colorIndex }
            dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox 2", root = "/"))
            SourceColors.ensure(dao)
            val after = dao.sources().associate { it.id to it.colorIndex }
            assertEquals(before, after.filterKeys { it in before })
            assertEquals(5, after.getValue(dao.sources().maxBy { it.id }.id))
        } finally { db.close() }
    }
}
