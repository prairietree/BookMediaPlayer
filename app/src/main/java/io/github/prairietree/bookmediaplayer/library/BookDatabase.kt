package io.github.prairietree.bookmediaplayer.library

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.ForeignKey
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
            "isFinished = :isFinished, elapsedBeforeCurrentTrackMs = COALESCE((SELECT SUM(durationMs) " +
            "FROM book_tracks WHERE bookId = :id AND book_tracks.trackIndex < :trackIndex), 0) WHERE id = :id",
    )
    suspend fun savePlayback(
        id: Long,
        trackIndex: Int,
        positionMs: Long,
        lastPlayedAt: Long,
        isFinished: Boolean,
    )

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        "UPDATE books SET trackIndex = 0, positionMs = 0, isFinished = 0, lastPlayedAt = NULL, " +
            "elapsedBeforeCurrentTrackMs = 0 WHERE id = :id",
    )
    suspend fun resetProgress(id: Long)
}

@Database(entities = [Book::class, BookTrack::class], version = 6, exportSchema = false)
abstract class BookDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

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

        fun getInstance(context: Context): BookDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BookDatabase::class.java,
                    "books.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build().also { instance = it }
            }
    }
}
