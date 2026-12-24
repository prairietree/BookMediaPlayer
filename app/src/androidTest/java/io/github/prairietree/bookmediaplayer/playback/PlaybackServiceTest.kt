package io.github.prairietree.bookmediaplayer.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.prairietree.bookmediaplayer.library.Book
import io.github.prairietree.bookmediaplayer.library.BookDatabase
import io.github.prairietree.bookmediaplayer.library.BookTrack
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackServiceTest {
    @Test
    fun sleepTimerPausesAndCanBeCancelledOrClearedBySwitchingBooks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = BookDatabase.getInstance(context).bookDao()
        val audio = File.createTempFile("sleep-test-", ".wav", context.cacheDir)
        writeSilentWav(audio)
        val uri = Uri.fromFile(audio).toString()
        val first = dao.insert(Book(sourceUri = uri, title = "Sleep first", createdAt = 1))
        val second = dao.insert(Book(sourceUri = uri, title = "Sleep second", createdAt = 2))
        val future = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        fun timer(bookId: Long, durationMs: Long): Int {
            val args = Bundle().apply {
                putLong(PlaybackService.ARG_BOOK_ID, bookId)
                putLong(PlaybackService.ARG_TIMER_DURATION_MS, durationMs)
            }
            return onMain {
                controller.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_SET_SLEEP_TIMER, Bundle.EMPTY), args)
            }.get(15, TimeUnit.SECONDS).resultCode
        }
        fun waitFor(condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 10_000
            while (!condition() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
            assertTrue(condition())
        }
        try {
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, first))
            waitFor { onMain { controller.isPlaying } }
            assertEquals(SessionResult.RESULT_ERROR_BAD_VALUE, timer(second, 1_000))
            assertEquals(SessionResult.RESULT_ERROR_BAD_VALUE, timer(first, -1))
            assertEquals(SessionResult.RESULT_SUCCESS, timer(first, 1_000))
            waitFor { onMain { controller.sessionExtras.getLong(PlaybackService.ARG_TIMER_DEADLINE) > 0 } }
            assertEquals(SessionResult.RESULT_SUCCESS, timer(first, 0))
            SystemClock.sleep(1_200)
            assertTrue(onMain { controller.isPlaying })
            assertEquals(SessionResult.RESULT_SUCCESS, timer(first, 1_000))
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, second))
            waitFor {
                onMain {
                    controller.currentMediaItem?.mediaId == second.toString() &&
                        controller.sessionExtras.getLong(PlaybackService.ARG_TIMER_DEADLINE) == 0L
                }
            }
            SystemClock.sleep(1_200)
            assertTrue(onMain { controller.isPlaying })
            assertEquals(SessionResult.RESULT_SUCCESS, timer(second, 500))
            waitFor { onMain { !controller.playWhenReady && controller.sessionExtras.getLong(PlaybackService.ARG_TIMER_DEADLINE) == 0L } }
        } finally {
            onMain { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            dao.delete(first)
            dao.delete(second)
            audio.delete()
        }
    }

    @Test
    fun playbackSpeedIsSavedPerBookAndRestoredWhenSwitching() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = BookDatabase.getInstance(context).bookDao()
        val audio = File.createTempFile("speed-test-", ".wav", context.cacheDir)
        writeSilentWav(audio)
        val uri = Uri.fromFile(audio).toString()
        val first = dao.insert(Book(sourceUri = uri, title = "First speed", createdAt = 1))
        val second = dao.insert(Book(sourceUri = uri, title = "Second speed", createdAt = 2))
        val future = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        fun setSpeed(bookId: Long, speed: Float): Int {
            val args = Bundle().apply {
                putLong(PlaybackService.ARG_BOOK_ID, bookId)
                putFloat(PlaybackService.ARG_SPEED, speed)
            }
            return onMain {
                controller.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_SET_SPEED, Bundle.EMPTY), args)
            }.get(15, TimeUnit.SECONDS).resultCode
        }
        try {
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, first))
            assertEquals(SessionResult.RESULT_SUCCESS, setSpeed(first, 1.5f))
            assertEquals(1.5f, dao.findById(first)!!.playbackSpeed, 0f)
            assertEquals(SessionResult.RESULT_ERROR_BAD_VALUE, setSpeed(first, Float.NaN))
            assertEquals(SessionResult.RESULT_ERROR_BAD_VALUE, setSpeed(second, 2f))
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, second))
            val secondDeadline = SystemClock.elapsedRealtime() + 5_000
            while (onMain { controller.currentMediaItem?.mediaId != second.toString() } &&
                SystemClock.elapsedRealtime() < secondDeadline
            ) {
                SystemClock.sleep(50)
            }
            assertEquals(1f, onMain { controller.playbackParameters.speed }, 0f)
            assertEquals(SessionResult.RESULT_SUCCESS, setSpeed(second, 0.75f))
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, first))
            val firstDeadline = SystemClock.elapsedRealtime() + 5_000
            while (onMain { controller.currentMediaItem?.mediaId != first.toString() } &&
                SystemClock.elapsedRealtime() < firstDeadline
            ) {
                SystemClock.sleep(50)
            }
            assertEquals(1.5f, onMain { controller.playbackParameters.speed }, 0f)
            assertEquals(0.75f, dao.findById(second)!!.playbackSpeed, 0f)
        } finally {
            onMain { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            dao.delete(first)
            dao.delete(second)
            audio.delete()
        }
    }

    @Test
    fun renamingPlayingMultiTrackBookUpdatesAllTrackMetadataWithoutRestarting() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = BookDatabase.getInstance(context)
        val audio = File.createTempFile("rename-playback-", ".wav", context.cacheDir)
        writeSilentWav(audio)
        val uri = Uri.fromFile(audio).toString()
        val book = database.bookDao().insertBookWithTracks(
            Book(sourceUri = "content://test/folder", title = "Original", createdAt = 1, sourceType = "FOLDER"),
            listOf(BookTrack(0, 0, uri, "First"), BookTrack(0, 1, uri, "Second")),
        )
        val future = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        try {
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, book))
            val playDeadline = SystemClock.elapsedRealtime() + 10_000
            while (onMain { !controller.isPlaying || controller.currentPosition < 500 } && SystemClock.elapsedRealtime() < playDeadline) {
                SystemClock.sleep(50)
            }
            assertTrue(onMain { controller.isPlaying && controller.currentPosition >= 500 })
            val position = onMain { controller.currentPosition }
            database.bookDao().renameBook(book, "Renamed_title.mp3")
            val titleDeadline = SystemClock.elapsedRealtime() + 5_000
            while (onMain {
                    controller.currentMediaItem?.mediaMetadata?.title?.toString() != "Renamed_title.mp3" ||
                        controller.getMediaItemAt(1).mediaMetadata.title?.toString() != "Renamed_title.mp3"
                } &&
                SystemClock.elapsedRealtime() < titleDeadline
            ) {
                SystemClock.sleep(50)
            }
            assertEquals("Renamed_title.mp3", onMain { controller.currentMediaItem?.mediaMetadata?.title?.toString() })
            assertTrue(onMain { controller.isPlaying && controller.currentPosition >= position })
            assertEquals("Renamed_title.mp3", onMain { controller.getMediaItemAt(1).mediaMetadata.title?.toString() })
            onMain { controller.seekToNextMediaItem() }
            val transitionDeadline = SystemClock.elapsedRealtime() + 5_000
            while (onMain { controller.currentMediaItemIndex != 1 } && SystemClock.elapsedRealtime() < transitionDeadline) {
                SystemClock.sleep(50)
            }
            assertEquals(1, onMain { controller.currentMediaItemIndex })
            assertEquals("Renamed_title.mp3", onMain { controller.currentMediaItem?.mediaMetadata?.title?.toString() })
            assertEquals("Second", onMain { controller.currentMediaItem?.mediaMetadata?.subtitle?.toString() })
        } finally {
            onMain { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            database.bookDao().delete(book)
            audio.delete()
        }
    }

    @Test
    fun startingPlaybackSavesLastPlayedWithoutWaitingForPeriodicSave() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = BookDatabase.getInstance(context).bookDao()
        val audio = File.createTempFile("playback-start-", ".wav", context.cacheDir)
        writeSilentWav(audio)
        val book = dao.insert(Book(sourceUri = Uri.fromFile(audio).toString(), title = "Start", createdAt = 1))
        val future = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        try {
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, book))
            val deadline = SystemClock.elapsedRealtime() + 5_000
            while (dao.findById(book)?.lastPlayedAt == null && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(50)
            }
            assertTrue("Starting playback did not save last played", dao.findById(book)?.lastPlayedAt != null)
            assertTrue("Starting playback did not save first start", dao.findById(book)?.startedAt != null)
        } finally {
            onMain { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            dao.delete(book)
            audio.delete()
        }
    }

    @Test
    fun firstPlaybackDatesAreStableAcrossReplayAndReset() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = BookDatabase.getInstance(context).bookDao()
        val audio = File.createTempFile("playback-dates-", ".wav", context.cacheDir)
        writeSilentWav(audio, 2)
        val book = dao.insert(Book(sourceUri = Uri.fromFile(audio).toString(), title = "Dates", createdAt = 1))
        val controller = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }.get(15, TimeUnit.SECONDS)

        suspend fun waitFor(condition: suspend () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 5_000
            while (!condition() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(25)
            assertTrue("Playback condition timed out", condition())
        }

        try {
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, book))
            waitFor { dao.findById(book)?.startedAt != null }
            val firstStartedAt = dao.findById(book)!!.startedAt
            onMain { controller.pause() }
            waitFor { !onMain { controller.isPlaying } }
            onMain { controller.play() }
            waitFor { onMain { controller.isPlaying } }
            assertEquals(firstStartedAt, dao.findById(book)!!.startedAt)

            onMain { controller.seekTo(1_900) }
            waitFor { onMain { controller.playbackState == Player.STATE_ENDED } }
            waitFor { dao.findById(book)?.completedAt != null }
            val firstCompletedAt = dao.findById(book)!!.completedAt

            val resetArgs = Bundle().apply { putLong(PlaybackService.ARG_BOOK_ID, book) }
            val resetResult = onMain {
                controller.sendCustomCommand(
                    SessionCommand(PlaybackService.COMMAND_RESET_PROGRESS, Bundle.EMPTY),
                    resetArgs,
                )
            }.get(10, TimeUnit.SECONDS)
            assertEquals(SessionResult.RESULT_SUCCESS, resetResult.resultCode)
            assertEquals(firstStartedAt, dao.findById(book)!!.startedAt)
            assertEquals(firstCompletedAt, dao.findById(book)!!.completedAt)

            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, book))
            waitFor { onMain { controller.isPlaying } }
            onMain { controller.seekTo(1_900) }
            waitFor { onMain { controller.playbackState == Player.STATE_ENDED } }
            assertEquals(firstCompletedAt, dao.findById(book)!!.completedAt)
        } finally {
            onMain { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            dao.delete(book)
            audio.delete()
        }
    }

    @Test
    fun switchingBooksSavesAndRestoresIndependentPositions() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = BookDatabase.getInstance(context)
        val audio = File.createTempFile("playback-test-", ".wav", context.cacheDir)
        writeSilentWav(audio)
        val uri = Uri.fromFile(audio).toString()
        val first = database.bookDao().insert(Book(sourceUri = uri, title = "First", createdAt = 1))
        val second = database.bookDao().insert(Book(sourceUri = uri, title = "Second", createdAt = 2))
        val controllerFuture = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }

        val controller = controllerFuture.get(15, TimeUnit.SECONDS)
        try {
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, first))
            val deadline = SystemClock.elapsedRealtime() + 15_000
            while (onMain { controller.currentPosition } < 1_500 && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(200)
            }
            assertTrue("First book did not play", onMain { controller.currentPosition } >= 1_500)

            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, second))
            val saved = database.bookDao().findById(first)!!
            assertTrue("First book position was not saved", saved.positionMs >= 1_500)

            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, first))
            assertTrue("First book did not resume", onMain { controller.currentPosition } >= saved.positionMs - 500)
        } finally {
            onMain { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id IN (?, ?)", arrayOf(first, second))
            audio.delete()
        }
    }

    private fun open(controller: MediaController, id: Long): Int {
        val args = Bundle().apply { putLong(PlaybackService.ARG_BOOK_ID, id) }
        return onMain {
            controller.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_OPEN, Bundle.EMPTY), args)
        }.get(15, TimeUnit.SECONDS).resultCode
    }

    @Test
    fun playlistPlaysInExplicitOrderRatherThanFilenameOrder() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = BookDatabase.getInstance(context)
        val firstAudio = File.createTempFile("playlist-a-", ".wav", context.cacheDir)
        val secondAudio = File.createTempFile("playlist-b-", ".wav", context.cacheDir)
        writeSilentWav(firstAudio, 20)
        writeSilentWav(secondAudio, 20)
        val playlist = database.bookDao().insertBookWithTracks(
            Book(sourceUri = "content://test/list.m3u", title = "Playlist", createdAt = 1, sourceType = "PLAYLIST"),
            listOf(
                BookTrack(0, 0, Uri.fromFile(secondAudio).toString(), "Second listed first"),
                BookTrack(0, 1, Uri.fromFile(firstAudio).toString(), "First listed second"),
            ),
        )
        val future = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        try {
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, playlist))
            assertEquals(2, onMain { controller.mediaItemCount })
            assertEquals(0, onMain { controller.currentMediaItemIndex })
            assertEquals("Second listed first", onMain { controller.currentMediaItem?.mediaMetadata?.subtitle?.toString() })
        } finally {
            onMain { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(playlist))
            firstAudio.delete()
            secondAudio.delete()
        }
    }

    @Test
    fun folderAdvancesTracksAndResumesOnTheCorrectTrack() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = BookDatabase.getInstance(context)
        val firstAudio = File.createTempFile("first-track-", ".wav", context.cacheDir)
        val secondAudio = File.createTempFile("second-track-", ".wav", context.cacheDir)
        writeSilentWav(firstAudio, 2)
        writeSilentWav(secondAudio, 20)
        val folder = database.bookDao().insertBookWithTracks(
            Book(sourceUri = "content://test/folder", title = "Folder", createdAt = 1, sourceType = "FOLDER"),
            listOf(
                BookTrack(0, 0, Uri.fromFile(firstAudio).toString(), "Track 1"),
                BookTrack(0, 1, Uri.fromFile(secondAudio).toString(), "Track 2"),
            ),
        )
        val other = database.bookDao().insert(
            Book(sourceUri = Uri.fromFile(secondAudio).toString(), title = "Other", createdAt = 2),
        )
        val future = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        try {
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, folder))
            val deadline = SystemClock.elapsedRealtime() + 15_000
            while (
                onMain { controller.currentMediaItemIndex != 1 || controller.currentPosition < 1_000 } &&
                SystemClock.elapsedRealtime() < deadline
            ) {
                SystemClock.sleep(200)
            }
            assertEquals("Player did not advance to track 2", 1, onMain { controller.currentMediaItemIndex })
            assertTrue(onMain { controller.currentPosition } >= 1_000)
            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, other))
            val saved = database.bookDao().findById(folder)!!
            assertEquals(1, saved.trackIndex)
            assertTrue(saved.positionMs >= 1_000)

            assertEquals(SessionResult.RESULT_SUCCESS, open(controller, folder))
            assertEquals(1, onMain { controller.currentMediaItemIndex })
            assertTrue(onMain { controller.currentPosition } >= saved.positionMs - 500)
        } finally {
            onMain { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id IN (?, ?)", arrayOf(folder, other))
            firstAudio.delete()
            secondAudio.delete()
        }
    }

    private fun writeSilentWav(file: File, seconds: Int = 20) {
        val dataSize = seconds * 8_000 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray(Charsets.US_ASCII))
            .putInt(36 + dataSize)
            .put("WAVEfmt ".toByteArray(Charsets.US_ASCII))
            .putInt(16).putShort(1).putShort(1).putInt(8_000)
            .putInt(16_000).putShort(2).putShort(16)
            .put("data".toByteArray(Charsets.US_ASCII)).putInt(dataSize)
        file.outputStream().use { output ->
            output.write(header.array())
            output.write(ByteArray(dataSize))
        }
    }

    private fun <T> onMain(block: () -> T): T {
        val result = AtomicReference<T>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result.set(block()) }
        return result.get()
    }
}
