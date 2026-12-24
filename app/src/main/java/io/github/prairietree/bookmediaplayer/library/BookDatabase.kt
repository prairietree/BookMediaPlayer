package io.github.prairietree.bookmediaplayer.library

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.ColumnInfo
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "books")
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUri: String,
    val title: String,
    val createdAt: Long,
    val lastPlayedAt: Long? = null,
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val dateHistoryKnown: Boolean = true,
    @ColumnInfo(defaultValue = "0") val positionMs: Long = 0,
    @ColumnInfo(defaultValue = "0") val isFinished: Boolean = false,
    @ColumnInfo(defaultValue = "'FILE'") val sourceType: String = "FILE",
    @ColumnInfo(defaultValue = "0") val trackIndex: Int = 0,
    val durationMs: Long? = null,
    @ColumnInfo(defaultValue = "0") val elapsedBeforeCurrentTrackMs: Long = 0,
    val customTitle: String? = null,
    @ColumnInfo(defaultValue = "1.0") val playbackSpeed: Float = 1f,
)

@Entity(
    tableName = "book_tracks",
    primaryKeys = ["bookId", "trackIndex"],
    foreignKeys = [ForeignKey(
        entity = Book::class,
        parentColumns = ["id"],
        childColumns = ["bookId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class BookTrack(
    val bookId: Long,
    val trackIndex: Int,
    val uri: String,
    val title: String,
    val durationMs: Long? = null,
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["label"], unique = true, name = "index_tags_label_unique")],
)
data class Tag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
)

@Entity(
    tableName = "book_tags",
    primaryKeys = ["bookId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = Book::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tagId")],
)
data class BookTag(
    val bookId: Long,
    val tagId: Long,
)

data class TagWithCount(
    val id: Long,
    val label: String,
    val bookCount: Int,
)

data class BookTagLabel(
    val bookId: Long,
    val label: String,
)

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY lastPlayedAt DESC, createdAt DESC, id DESC")
    fun observeBooks(): Flow<List<Book>>

    @Insert
    suspend fun insert(book: Book): Long

    @Insert
    suspend fun insertTracks(tracks: List<BookTrack>)

    @Transaction
    suspend fun insertBookWithTracks(book: Book, tracks: List<BookTrack>): Long {
        val id = insert(book)
        insertTracks(tracks.map { it.copy(bookId = id) })
        return id
    }

    @Query("SELECT sourceUri FROM books")
    suspend fun findAllSourceUris(): List<String>

    @Query("SELECT uri FROM book_tracks")
    suspend fun findAllTrackUris(): List<String>

    @Transaction
    suspend fun insertBulkImports(
        candidates: List<BulkImportCandidate>,
        useFolderTags: Boolean,
        sharedTag: String?,
        findTagByLabel: suspend (String) -> Tag?,
        insertTag: suspend (Tag) -> Long,
        assignTag: suspend (BookTag) -> Unit,
    ) {
        val createdAt = System.currentTimeMillis()
        val sharedLabel = sharedTag?.trim()?.takeIf { it.isNotEmpty() }
        val sharedTagId = sharedLabel?.let { label ->
            findTagByLabel(label)?.id ?: insertTag(Tag(label = label))
        }
        for ((index, candidate) in candidates.withIndex()) {
            val bookId = insertBookWithTracks(
                Book(
                    sourceUri = candidate.sourceUri,
                    title = candidate.title,
                    createdAt = createdAt + index,
                    sourceType = candidate.sourceType,
                    durationMs = totalDurationMs(candidate.tracks.map { it.durationMs }),
                ),
                candidate.tracks,
            )
            val assigned = mutableSetOf<String>()
            if (sharedTagId != null) {
                assigned += sharedLabel!!.lowercase()
                assignTag(BookTag(bookId = bookId, tagId = sharedTagId))
            }
            if (!useFolderTags) continue
            for (rawLabel in candidate.tags) {
                val label = rawLabel.trim()
                if (label.isEmpty() || !assigned.add(label.lowercase())) continue
                val tagId = findTagByLabel(label)?.id ?: insertTag(Tag(label = label))
                assignTag(BookTag(bookId = bookId, tagId = tagId))
            }
        }
    }

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun findById(id: Long): Book?

    @Query("SELECT * FROM books WHERE id = :id")
    fun observeBook(id: Long): Flow<Book?>

    @Query("UPDATE books SET customTitle = :title WHERE id = :id")
    suspend fun renameBook(id: Long, title: String): Int

    @Query("UPDATE books SET playbackSpeed = :speed WHERE id = :id")
    suspend fun setPlaybackSpeed(id: Long, speed: Float): Int

    @Query("SELECT * FROM books WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun findMostRecentlyPlayed(): Book?

    @Query("SELECT * FROM book_tracks WHERE bookId = :bookId ORDER BY trackIndex")
    suspend fun findTracks(bookId: Long): List<BookTrack>

    @Query("SELECT * FROM book_tracks WHERE bookId = :bookId ORDER BY trackIndex")
    fun observeTracks(bookId: Long): Flow<List<BookTrack>>

    @Query(
        "SELECT CASE WHEN sourceType = 'FILE' THEN 1 ELSE " +
            "(SELECT COUNT(*) FROM book_tracks WHERE bookId = books.id) END " +
            "FROM books WHERE id = :bookId",
    )
    fun observeTrackCount(bookId: Long): Flow<Int>

    @Query("UPDATE books SET durationMs = :durationMs WHERE id = :id AND (durationMs IS NULL OR durationMs <= 0)")
    suspend fun updateFileDuration(id: Long, durationMs: Long)

    @Query(
        "UPDATE book_tracks SET durationMs = :durationMs " +
            "WHERE bookId = :bookId AND trackIndex = :trackIndex AND (durationMs IS NULL OR durationMs <= 0)",
    )
    suspend fun updateTrackDuration(bookId: Long, trackIndex: Int, durationMs: Long)

    @Query(
        "UPDATE books SET durationMs = (SELECT SUM(durationMs) FROM book_tracks WHERE bookId = :id), " +
            "elapsedBeforeCurrentTrackMs = COALESCE((SELECT SUM(durationMs) FROM book_tracks " +
            "WHERE bookId = :id AND book_tracks.trackIndex < books.trackIndex), 0) " +
            "WHERE id = :id AND (durationMs IS NULL OR durationMs <= 0) " +
            "AND EXISTS (SELECT 1 FROM book_tracks WHERE bookId = :id) " +
            "AND NOT EXISTS (SELECT 1 FROM book_tracks WHERE bookId = :id AND (durationMs IS NULL OR durationMs <= 0))",
    )
    suspend fun updateTotalDuration(id: Long)

    @Transaction
    suspend fun updateTrackDurations(bookId: Long, durations: Map<Int, Long>) {
        durations.forEach { (index, duration) -> updateTrackDuration(bookId, index, duration) }
        updateTotalDuration(bookId)
    }

    @Query(
        "UPDATE books SET trackIndex = :trackIndex, positionMs = :positionMs, lastPlayedAt = :lastPlayedAt, " +
            "isFinished = :isFinished, startedAt = COALESCE(startedAt, :startedAt), " +
            "completedAt = COALESCE(completedAt, :completedAt), elapsedBeforeCurrentTrackMs = COALESCE((SELECT SUM(durationMs) " +
            "FROM book_tracks WHERE bookId = :id AND book_tracks.trackIndex < :trackIndex), 0) WHERE id = :id",
    )
    suspend fun savePlayback(
        id: Long,
        trackIndex: Int,
        positionMs: Long,
        lastPlayedAt: Long,
        isFinished: Boolean,
        startedAt: Long?,
        completedAt: Long?,
    )

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        "UPDATE books SET trackIndex = 0, positionMs = 0, isFinished = 0, lastPlayedAt = NULL, " +
            "elapsedBeforeCurrentTrackMs = 0 WHERE id = :id",
    )
    suspend fun resetProgress(id: Long): Int
}

@Dao
interface TagDao {
    @Query(
        "SELECT tags.id AS id, tags.label AS label, " +
            "(SELECT COUNT(*) FROM book_tags WHERE book_tags.tagId = tags.id) AS bookCount " +
            "FROM tags ORDER BY tags.label COLLATE NOCASE",
    )
    fun observeTagsWithCounts(): Flow<List<TagWithCount>>

    @Query("SELECT * FROM tags WHERE label = :label LIMIT 1")
    suspend fun findByLabel(label: String): Tag?

    @Query("SELECT * FROM tags WHERE label = :label COLLATE NOCASE ORDER BY id LIMIT 1")
    suspend fun findByLabelIgnoreCase(label: String): Tag?

    @Insert
    suspend fun insert(tag: Tag): Long

    @Query("UPDATE tags SET label = :label WHERE id = :id")
    suspend fun rename(id: Long, label: String): Int

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun delete(id: Long)

    @Transaction
    suspend fun deleteWithAssociations(id: Long) {
        delete(id)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun assignTagToBook(relationship: BookTag): Long

    @Query("DELETE FROM book_tags WHERE bookId = :bookId AND tagId = :tagId")
    suspend fun unassignTagFromBook(bookId: Long, tagId: Long): Int

    @Query("SELECT tagId FROM book_tags WHERE bookId = :bookId")
    suspend fun findTagIdsForBook(bookId: Long): List<Long>

    @Query(
        "SELECT book_tags.bookId AS bookId, tags.label AS label " +
            "FROM book_tags INNER JOIN tags ON tags.id = book_tags.tagId",
    )
    fun observeBookTagLabels(): Flow<List<BookTagLabel>>
}

@Database(entities = [Book::class, BookTrack::class, Tag::class, BookTag::class], version = 8, exportSchema = false)
abstract class BookDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun tagDao(): TagDao

    companion object {
        @Volatile private var instance: BookDatabase? = null
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN positionMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN isFinished INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN sourceType TEXT NOT NULL DEFAULT 'FILE'")
                db.execSQL("ALTER TABLE books ADD COLUMN trackIndex INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS book_tracks (bookId INTEGER NOT NULL, trackIndex INTEGER NOT NULL, " +
                        "uri TEXT NOT NULL, title TEXT NOT NULL, PRIMARY KEY(bookId, trackIndex), " +
                        "FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN durationMs INTEGER")
                db.execSQL("ALTER TABLE books ADD COLUMN elapsedBeforeCurrentTrackMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE book_tracks ADD COLUMN durationMs INTEGER")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN customTitle TEXT")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN playbackSpeed REAL NOT NULL DEFAULT 1.0")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS tags (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, label TEXT NOT NULL)")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_tags_label_unique ON tags (label)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS book_tags (bookId INTEGER NOT NULL, tagId INTEGER NOT NULL, " +
                        "PRIMARY KEY(bookId, tagId), FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION " +
                        "ON DELETE CASCADE, FOREIGN KEY(tagId) REFERENCES tags(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_book_tags_tagId ON book_tags (tagId)")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN startedAt INTEGER")
                db.execSQL("ALTER TABLE books ADD COLUMN completedAt INTEGER")
                db.execSQL("ALTER TABLE books ADD COLUMN dateHistoryKnown INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): BookDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BookDatabase::class.java,
                    "books.db",
                ).addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                    MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
                )
                    .build().also { instance = it }
            }
    }
}
