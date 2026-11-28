package io.github.prairietree.bookmediaplayer.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookDatabaseTest {
    private lateinit var database: BookDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            BookDatabase::class.java,
        ).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun duplicateSourcesRemainIndependentAndBooksAreOrderedByRecentActivity() = runBlocking {
        val dao = database.bookDao()
        val older = dao.insert(Book(sourceUri = "content://audio/1", title = "First", createdAt = 1))
        val newer = dao.insert(Book(sourceUri = "content://audio/1", title = "Second", createdAt = 2))
        val played = dao.insert(
            Book(sourceUri = "content://audio/2", title = "Played", createdAt = 0, lastPlayedAt = 3),
        )

        assertEquals(listOf(played, newer, older), dao.observeBooks().first().map { it.id })
    }

    @Test
    fun migrationPreservesExistingBooksAndInitializesPlaybackState() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "book-migration-test.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name)
        path.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL(
                "CREATE TABLE books (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "sourceUri TEXT NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, lastPlayedAt INTEGER)",
            )
            db.execSQL("INSERT INTO books (sourceUri, title, createdAt) VALUES ('content://audio/1', 'Existing', 1)")
            db.version = 1
        }
        val migrated = Room.databaseBuilder(context, BookDatabase::class.java, name)
            .addMigrations(BookDatabase.MIGRATION_1_2, BookDatabase.MIGRATION_2_3)
            .build()
        try {
            val book = migrated.bookDao().observeBooks().first().single()
            assertEquals("Existing", book.title)
            assertEquals(0L, book.positionMs)
            assertFalse(book.isFinished)
            assertEquals("FILE", book.sourceType)
            assertEquals(0, book.trackIndex)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun folderTracksAreStoredInOrderAndIndependentForDuplicateSources() = runBlocking {
        val dao = database.bookDao()
        val book = Book(sourceUri = "content://folder/1", title = "Folder", createdAt = 1, sourceType = "FOLDER")
        val tracks = listOf(
            BookTrack(0, 0, "content://audio/1", "Track 1"),
            BookTrack(0, 1, "content://audio/2", "Track 2"),
        )
        val first = dao.insertBookWithTracks(book, tracks)
        val second = dao.insertBookWithTracks(book, tracks)
        dao.savePlayback(first, 1, 1200, 100, false, 0)

        assertEquals(listOf("Track 1", "Track 2"), dao.findTracks(first).map { it.title })
        assertEquals(1, dao.findById(first)!!.trackIndex)
        assertEquals(0, dao.findById(second)!!.trackIndex)
    }

    @Test
    fun migrationFromVersion2PreservesSavedPosition() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "book-migration-v2-test.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name)
        path.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL(
                "CREATE TABLE books (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "sourceUri TEXT NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, " +
                    "lastPlayedAt INTEGER, positionMs INTEGER NOT NULL DEFAULT 0, isFinished INTEGER NOT NULL DEFAULT 0)",
            )
            db.execSQL("INSERT INTO books (sourceUri, title, createdAt, lastPlayedAt, positionMs) VALUES ('content://audio/1', 'Saved', 1, 2, 12345)")
            db.version = 2
        }
        val migrated = Room.databaseBuilder(context, BookDatabase::class.java, name)
            .addMigrations(BookDatabase.MIGRATION_2_3)
            .build()
        try {
            val book = migrated.bookDao().observeBooks().first().single()
            assertEquals(12345L, book.positionMs)
            assertEquals(2L, book.lastPlayedAt)
            assertEquals("FILE", book.sourceType)
            assertEquals(0, book.trackIndex)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }
}
