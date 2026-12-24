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
import org.junit.Assert.assertNull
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
    fun observeTracksEmitsTracksInIndexOrder() = runBlocking {
        val dao = database.bookDao()
        val id = dao.insertBookWithTracks(
            Book(sourceUri = "content://tree", title = "Folder Book", createdAt = 1, sourceType = "FOLDER"),
            listOf(
                BookTrack(0, 2, "uri-3", "Third", 30_000),
                BookTrack(0, 0, "uri-1", "First", 10_000),
                BookTrack(0, 1, "uri-2", "Second", null),
            ),
        )

        val tracks = dao.observeTracks(id).first()
        assertEquals(listOf("First", "Second", "Third"), tracks.map { it.title })
        assertEquals(listOf(0, 1, 2), tracks.map { it.trackIndex })
    }

    @Test
    fun backfillRestoresProgressForExistingSingleFileBook() = runBlocking {
        val dao = database.bookDao()
        val id = dao.insert(Book(sourceUri = "content://audio/1", title = "Old", createdAt = 1, positionMs = 30_000))

        backfillBookDuration(dao, id) { 90_000L }

        val book = dao.findById(id)!!
        assertEquals(90_000L, book.durationMs)
        assertEquals(30_000L, book.elapsedBookTimeMs())
        assertEquals(1, dao.observeTrackCount(id).first())
    }

    @Test
    fun backfilledTrackDurationsCalculateProgressAtTheSavedTrackAndAfterPlaybackMoves() = runBlocking {
        val dao = database.bookDao()
        val id = dao.insertBookWithTracks(
            Book(sourceUri = "content://folder", title = "Old folder", createdAt = 1, sourceType = "FOLDER", trackIndex = 2, positionMs = 10_000),
            listOf(
                BookTrack(0, 0, "first", "First"),
                BookTrack(0, 1, "second", "Second"),
                BookTrack(0, 2, "third", "Third"),
            ),
        )
        backfillBookDuration(dao, id) { uri ->
            when (uri) {
                "first" -> 30_000L
                "second" -> 20_000L
                else -> 50_000L
            }
        }
        var book = dao.findById(id)!!
        assertEquals(100_000L, book.durationMs)
        assertEquals(60_000L, book.elapsedBookTimeMs())

        dao.savePlayback(id, 1, 5_000, 10, false, null, null)
        book = dao.findById(id)!!
        assertEquals(35_000L, book.elapsedBookTimeMs())
    }

    @Test
    fun incompleteTrackDurationsDoNotProduceMisleadingProgress() = runBlocking {
        val dao = database.bookDao()
        val id = dao.insertBookWithTracks(
            Book(sourceUri = "content://folder", title = "Folder", createdAt = 1, sourceType = "FOLDER"),
            listOf(BookTrack(0, 0, "first", "First"), BookTrack(0, 1, "second", "Second")),
        )
        backfillBookDuration(dao, id) { uri -> if (uri == "first") 30_000L else null }
        assertEquals(null, dao.findById(id)!!.durationMs)

        backfillBookDuration(dao, id) { 20_000L }
        assertEquals(50_000L, dao.findById(id)!!.durationMs)
    }

    @Test
    fun migrationFromVersion4PreservesProgressAndAllowsIndependentTitles() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "book-migration-v4-title-test.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name)
        path.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL(
                "CREATE TABLE books (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "sourceUri TEXT NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, lastPlayedAt INTEGER, " +
                    "positionMs INTEGER NOT NULL DEFAULT 0, isFinished INTEGER NOT NULL DEFAULT 0, " +
                    "sourceType TEXT NOT NULL DEFAULT 'FILE', trackIndex INTEGER NOT NULL DEFAULT 0, " +
                    "durationMs INTEGER, elapsedBeforeCurrentTrackMs INTEGER NOT NULL DEFAULT 0)",
            )
            db.execSQL(
                "CREATE TABLE book_tracks (bookId INTEGER NOT NULL, trackIndex INTEGER NOT NULL, " +
                    "uri TEXT NOT NULL, title TEXT NOT NULL, durationMs INTEGER, PRIMARY KEY(bookId, trackIndex), " +
                    "FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL("INSERT INTO books (sourceUri, title, createdAt, positionMs) VALUES ('content://audio/1', 'Original.mp3', 1, 12345)")
            db.execSQL("INSERT INTO books (sourceUri, title, createdAt) VALUES ('content://audio/1', 'Original.mp3', 2)")
            db.version = 4
        }
        val migrated = Room.databaseBuilder(context, BookDatabase::class.java, name)
            .addMigrations(BookDatabase.MIGRATION_4_5, BookDatabase.MIGRATION_5_6, BookDatabase.MIGRATION_6_7, BookDatabase.MIGRATION_7_8)
            .build()
        try {
            val dao = migrated.bookDao()
            val books = dao.observeBooks().first().sortedBy { it.id }
            assertEquals("Original", books[0].displayTitle())
            assertEquals(12345L, books[0].positionMs)
            assertEquals(1f, books[0].playbackSpeed, 0f)
            assertEquals(1, dao.renameBook(books[0].id, "New_title.mp3"))
            assertEquals("New_title.mp3", dao.findById(books[0].id)!!.displayTitle())
            assertEquals("Original", dao.findById(books[1].id)!!.displayTitle())
            assertEquals(12345L, dao.findById(books[0].id)!!.positionMs)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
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
            .addMigrations(
                BookDatabase.MIGRATION_1_2, BookDatabase.MIGRATION_2_3,
                BookDatabase.MIGRATION_3_4, BookDatabase.MIGRATION_4_5, BookDatabase.MIGRATION_5_6,
                BookDatabase.MIGRATION_6_7, BookDatabase.MIGRATION_7_8,
            )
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
        dao.savePlayback(first, 1, 1200, 100, false, null, null)

        assertEquals(listOf("Track 1", "Track 2"), dao.findTracks(first).map { it.title })
        assertEquals(2, dao.observeTrackCount(first).first())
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
            .addMigrations(
                BookDatabase.MIGRATION_2_3, BookDatabase.MIGRATION_3_4,
                BookDatabase.MIGRATION_4_5, BookDatabase.MIGRATION_5_6,
                BookDatabase.MIGRATION_6_7, BookDatabase.MIGRATION_7_8,
            )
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

    @Test
    fun migrationFromVersion6CreatesEmptyTagTablesAndPreservesLibrary() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "book-migration-v6-tags-test.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name)
        path.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL(
                "CREATE TABLE books (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "sourceUri TEXT NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, lastPlayedAt INTEGER, " +
                    "positionMs INTEGER NOT NULL DEFAULT 0, isFinished INTEGER NOT NULL DEFAULT 0, " +
                    "sourceType TEXT NOT NULL DEFAULT 'FILE', trackIndex INTEGER NOT NULL DEFAULT 0, " +
                    "durationMs INTEGER, elapsedBeforeCurrentTrackMs INTEGER NOT NULL DEFAULT 0, " +
                    "customTitle TEXT, playbackSpeed REAL NOT NULL DEFAULT 1.0)",
            )
            db.execSQL(
                "CREATE TABLE book_tracks (bookId INTEGER NOT NULL, trackIndex INTEGER NOT NULL, " +
                    "uri TEXT NOT NULL, title TEXT NOT NULL, durationMs INTEGER, PRIMARY KEY(bookId, trackIndex), " +
                    "FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            db.execSQL(
                "INSERT INTO books (sourceUri, title, createdAt, lastPlayedAt, positionMs, trackIndex, durationMs) " +
                    "VALUES ('content://folder/1', 'Folder', 1, 5, 2000, 1, 90000)",
            )
            db.execSQL(
                "INSERT INTO book_tracks (bookId, trackIndex, uri, title, durationMs) VALUES " +
                    "(1, 0, 'content://audio/1', 'Track 0', 40000)",
            )
            db.execSQL(
                "INSERT INTO book_tracks (bookId, trackIndex, uri, title, durationMs) VALUES " +
                    "(1, 1, 'content://audio/2', 'Track 1', 50000)",
            )
            db.version = 6
        }
        val migrated = Room.databaseBuilder(context, BookDatabase::class.java, name)
            .addMigrations(BookDatabase.MIGRATION_6_7, BookDatabase.MIGRATION_7_8)
            .build()
        try {
            val bookDao = migrated.bookDao()
            val tagDao = migrated.tagDao()
            val book = bookDao.observeBooks().first().single()
            assertEquals("Folder", book.title)
            assertEquals(1L, book.createdAt)
            assertEquals(2000L, book.positionMs)
            assertEquals(1, book.trackIndex)
            assertEquals(90_000L, book.durationMs)
            assertEquals(5L, book.lastPlayedAt)
            assertNull(book.startedAt)
            assertNull(book.completedAt)
            assertFalse(book.dateHistoryKnown)
            assertEquals(listOf("Track 0", "Track 1"), bookDao.findTracks(book.id).map { it.title })
            assertEquals(emptyList<TagWithCount>(), tagDao.observeTagsWithCounts().first())
            assertEquals(emptyList<Long>(), tagDao.findTagIdsForBook(book.id))
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun duplicateTagLabelsAreRejectedAndAssignmentsAreIdempotent() = runBlocking {
        val tagDao = database.tagDao()
        val bookDao = database.bookDao()
        val bookId = bookDao.insert(Book(sourceUri = "content://audio/1", title = "Tagged", createdAt = 1))

        val tagId = tagDao.insert(Tag(label = "favorites"))
        assertEquals(-1L, tagDao.insert(Tag(label = "favorites")))
        assertEquals(1L, tagDao.findByLabel("favorites")?.id)

        assertEquals(bookId, tagDao.assignTagToBook(BookTag(bookId, tagId)))
        assertEquals(-1L, tagDao.assignTagToBook(BookTag(bookId, tagId)))
        assertEquals(listOf(tagId), tagDao.findTagIdsForBook(bookId))
    }

    @Test
    fun tagCountsReflectAssignmentsAndOrderingIsCaseInsensitive() = runBlocking {
        val tagDao = database.tagDao()
        val bookDao = database.bookDao()
        val first = bookDao.insert(Book(sourceUri = "content://audio/1", title = "One", createdAt = 1))
        val second = bookDao.insert(Book(sourceUri = "content://audio/2", title = "Two", createdAt = 2))
        val alpha = tagDao.insert(Tag(label = "alpha"))
        val beta = tagDao.insert(Tag(label = "Beta"))
        val gamma = tagDao.insert(Tag(label = "gamma"))

        tagDao.assignTagToBook(BookTag(first, alpha))
        tagDao.assignTagToBook(BookTag(second, alpha))
        tagDao.assignTagToBook(BookTag(second, beta))

        val tags = tagDao.observeTagsWithCounts().first()
        assertEquals(listOf(alpha, beta, gamma), tags.map { it.id })
        assertEquals(listOf(2, 1, 0), tags.map { it.bookCount })
    }

    @Test
    fun renamingTagKeepsAssociationsAndDeletingTagRemovesOnlyAssociations() = runBlocking {
        val tagDao = database.tagDao()
        val bookDao = database.bookDao()
        val bookId = bookDao.insert(Book(sourceUri = "content://audio/1", title = "Tagged", createdAt = 1))
        val tagId = tagDao.insert(Tag(label = "old label"))
        tagDao.assignTagToBook(BookTag(bookId, tagId))

        assertEquals(1, tagDao.rename(tagId, "new label"))
        assertEquals("new label", tagDao.findByLabel("new label")?.label)
        assertEquals(listOf(tagId), tagDao.findTagIdsForBook(bookId))

        tagDao.deleteWithAssociations(tagId)
        assertEquals(null, tagDao.findByLabel("new label"))
        assertEquals(emptyList<Long>(), tagDao.findTagIdsForBook(bookId))
        assertEquals("Tagged", bookDao.findById(bookId)?.title)
    }

    @Test
    fun observeBookTagLabelsReturnsPairsAndReflectsAssignmentChanges() = runBlocking {
        val tagDao = database.tagDao()
        val bookDao = database.bookDao()
        val tagged = bookDao.insert(Book(sourceUri = "content://audio/1", title = "Tagged", createdAt = 1))
        val untagged = bookDao.insert(Book(sourceUri = "content://audio/2", title = "Plain", createdAt = 2))
        val alpha = tagDao.insert(Tag(label = "alpha"))
        val beta = tagDao.insert(Tag(label = "beta"))

        assertEquals(emptyList<BookTagLabel>(), tagDao.observeBookTagLabels().first())

        tagDao.assignTagToBook(BookTag(tagged, alpha))
        tagDao.assignTagToBook(BookTag(tagged, beta))
        assertEquals(
            listOf(BookTagLabel(tagged, "alpha"), BookTagLabel(tagged, "beta")),
            tagDao.observeBookTagLabels().first().sortedBy { it.label },
        )

        assertEquals(1, tagDao.unassignTagFromBook(tagged, alpha))
        assertEquals(listOf(BookTagLabel(tagged, "beta")), tagDao.observeBookTagLabels().first().filter { it.bookId == tagged })

        tagDao.deleteWithAssociations(beta)
        assertEquals(emptyList<BookTagLabel>(), tagDao.observeBookTagLabels())
        assertEquals("Tagged", bookDao.findById(tagged)?.title)
        assertEquals("Plain", bookDao.findById(untagged)?.title)
    }

    @Test
    fun unassigningTagRemovesOnlyTheSingleAssociation() = runBlocking {
        val tagDao = database.tagDao()
        val bookDao = database.bookDao()
        val first = bookDao.insert(Book(sourceUri = "content://audio/1", title = "One", createdAt = 1))
        val second = bookDao.insert(Book(sourceUri = "content://audio/2", title = "Two", createdAt = 2))
        val tagId = tagDao.insert(Tag(label = "shared"))
        tagDao.assignTagToBook(BookTag(first, tagId))
        tagDao.assignTagToBook(BookTag(second, tagId))

        assertEquals(1, tagDao.unassignTagFromBook(first, tagId))
        assertEquals(emptyList<Long>(), tagDao.findTagIdsForBook(first))
        assertEquals(listOf(tagId), tagDao.findTagIdsForBook(second))
    }


    @Test
    fun insertBulkImportsCreatesOneTrackFileBooksAndAppliesSharedTag() = runBlocking {
        val bookDao = database.bookDao()
        val tagDao = database.tagDao()
        val candidates = listOf(
            BulkImportCandidate(
                sourceUri = "content://tree/a.mp3",
                title = "a.mp3",
                sourceType = "FILE",
                folderUri = "content://tree",
                tags = emptyList(),
                tracks = listOf(BookTrack(0, 0, "content://tree/a.mp3", "a.mp3", 60_000)),
            ),
            BulkImportCandidate(
                sourceUri = "content://tree/b.flac",
                title = "b.flac",
                sourceType = "FILE",
                folderUri = "content://tree",
                tags = emptyList(),
                tracks = listOf(BookTrack(0, 0, "content://tree/b.flac", "b.flac", null)),
            ),
        )
        bookDao.insertBulkImports(
            candidates = candidates,
            useFolderTags = false,
            sharedTag = "  Singles  ",
            findTagByLabel = tagDao::findByLabel,
            insertTag = tagDao::insert,
            assignTag = { tagDao.assignTagToBook(it) },
        )

        val books = bookDao.observeBooks().first()
        assertEquals(2, books.size)
        assertEquals(listOf("FILE"), books.map { it.sourceType }.distinct())
        for (book in books) {
            assertEquals(1, bookDao.findTracks(book.id).size)
            assertEquals(listOf(BookTagLabel(book.id, "Singles")), tagDao.observeBookTagLabels().first().filter { it.bookId == book.id })
        }
        assertEquals(60_000L, bookDao.findById(books.first { it.title == "a.mp3" }.id)?.durationMs)
    }
}
