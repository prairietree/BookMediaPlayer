package io.github.prairietree.bookmediaplayer.playback

import android.database.sqlite.SQLiteException
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.github.prairietree.bookmediaplayer.library.BookDatabase
import io.github.prairietree.bookmediaplayer.library.Book
import io.github.prairietree.bookmediaplayer.library.BookTrack
import io.github.prairietree.bookmediaplayer.library.displayTitle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class PlaybackService : MediaSessionService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saves = Channel<WriteRequest>(Channel.UNLIMITED)
    private val openMutex = Mutex()
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null
    private var bookId: Long? = null
    private var titleObserver: Job? = null
    private var sleepTimer: Job? = null
    private var hasPlayed = false
    private var lastPlayedAt: Long? = null
    private var finished = false
    private var startedAt: Long? = null
    private var completedAt: Long? = null
    private var dateHistoryKnown = false
    private var resettingProgress = false
    private var stoppingForRemoval = false

    private data class SaveRequest(
        val id: Long,
        val trackIndex: Int,
        val position: Long,
        val playedAt: Long,
        val finished: Boolean,
        val startedAt: Long?,
        val completedAt: Long?,
        val result: CompletableDeferred<Boolean>? = null,
    )

    // Reset requests travel through the same channel as saves so they are applied
    // after any already-queued progress save for the same book.
    private sealed interface WriteRequest {
        data class Save(val request: SaveRequest) : WriteRequest
        data class Reset(val id: Long, val result: CompletableDeferred<Int>) : WriteRequest
    }

    private lateinit var writer: Job

    override fun onCreate() {
        super.onCreate()
        writer = writerScope.launch {
            val dao = BookDatabase.getInstance(applicationContext).bookDao()
            for (write in saves) {
                when (write) {
                    is WriteRequest.Save -> {
                        val request = write.request
                        try {
                            dao.savePlayback(
                                request.id,
                                request.trackIndex,
                                request.position,
                                request.playedAt,
                                request.finished,
                                request.startedAt,
                                request.completedAt,
                            )
                            request.result?.complete(true)
                        } catch (error: SQLiteException) {
                            Log.e(TAG, "Failed to save playback position", error)
                            request.result?.complete(false)
                            Handler(Looper.getMainLooper()).post {
                                mediaSession?.broadcastCustomCommand(SessionCommand(COMMAND_SAVE_ERROR, Bundle.EMPTY), Bundle.EMPTY)
                            }
                        }
                    }
                    is WriteRequest.Reset -> try {
                        write.result.complete(dao.resetProgress(write.id))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.e(TAG, "Failed to reset book progress", error)
                        write.result.complete(-1)
                    }
                }
            }
        }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        player = ExoPlayer.Builder(this).setAudioAttributes(audioAttributes, true).build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (resettingProgress || stoppingForRemoval) return
                if (isPlaying) {
                    if (dateHistoryKnown && startedAt == null) startedAt = System.currentTimeMillis()
                    hasPlayed = true
                    finished = false
                    lastPlayedAt = System.currentTimeMillis()
                    enqueueSave()
                } else if (hasPlayed) {
                    lastPlayedAt = System.currentTimeMillis()
                    enqueueSave()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (resettingProgress || stoppingForRemoval) return
                if (playbackState == Player.STATE_ENDED && hasPlayed) {
                    if (dateHistoryKnown && completedAt == null) completedAt = System.currentTimeMillis()
                    finished = true
                    enqueueSave()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (resettingProgress || stoppingForRemoval) return
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && hasPlayed) {
                    if (player.isPlaying) lastPlayedAt = System.currentTimeMillis()
                    enqueueSave()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (resettingProgress || stoppingForRemoval) return
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    finished = false
                    enqueueSave(allowPreviouslyPlayed = true)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (resettingProgress || stoppingForRemoval) return
                if (playWhenReady && hasPlayed && !finished) {
                    val target = resumePosition(player.currentPosition, lastPlayedAt, System.currentTimeMillis())
                    if (target != player.currentPosition) player.seekTo(target)
                }
            }
        })
        mediaSession = MediaSession.Builder(this, player).setCallback(object : MediaSession.Callback {
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                if (controller.uid == applicationInfo.uid) {
                    commands.add(SessionCommand(COMMAND_OPEN, Bundle.EMPTY))
                    commands.add(SessionCommand(COMMAND_RESTORE, Bundle.EMPTY))
                    commands.add(SessionCommand(COMMAND_SET_SPEED, Bundle.EMPTY))
                    commands.add(SessionCommand(COMMAND_SET_SLEEP_TIMER, Bundle.EMPTY))
                    commands.add(SessionCommand(COMMAND_RESET_PROGRESS, Bundle.EMPTY))
                    commands.add(SessionCommand(COMMAND_STOP_FOR_REMOVAL, Bundle.EMPTY))
                }
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(commands.build())
                    .setAvailablePlayerCommands(
                        MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                            .remove(Player.COMMAND_SET_MEDIA_ITEM)
                            .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                            .build(),
                    )
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                if (controller.uid != applicationInfo.uid) {
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
                }
                return when (customCommand.customAction) {
                    COMMAND_OPEN -> {
                        val id = args.getLong(ARG_BOOK_ID, -1)
                        if (id <= 0) return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                        val result = SettableFuture.create<SessionResult>()
                        serviceScope.launch {
                            val code = openMutex.withLock { openBook(id) }
                            result.set(SessionResult(code))
                        }
                        result
                    }
                    COMMAND_RESTORE -> {
                        val result = SettableFuture.create<SessionResult>()
                        serviceScope.launch {
                            val code = openMutex.withLock { restoreLastBook() }
                            result.set(SessionResult(code))
                        }
                        result
                    }
                    COMMAND_SET_SPEED -> {
                        val id = args.getLong(ARG_BOOK_ID, -1)
                        val speed = args.getFloat(ARG_SPEED, Float.NaN)
                        if (id <= 0 || !speed.isFinite() || speed !in 0.5f..3f) {
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                        }
                        val result = SettableFuture.create<SessionResult>()
                        serviceScope.launch {
                            val code = openMutex.withLock { setBookSpeed(id, speed) }
                            result.set(SessionResult(code))
                        }
                        result
                    }
                    COMMAND_SET_SLEEP_TIMER -> {
                        val id = args.getLong(ARG_BOOK_ID, -1)
                        val durationMs = args.getLong(ARG_TIMER_DURATION_MS, -1)
                        if (id <= 0 || durationMs !in 0..MAX_SLEEP_TIMER_MS) {
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                        }
                        val result = SettableFuture.create<SessionResult>()
                        serviceScope.launch {
                            val code = openMutex.withLock {
                                if (bookId != id) SessionResult.RESULT_ERROR_BAD_VALUE
                                else {
                                    setSleepTimer(durationMs)
                                    SessionResult.RESULT_SUCCESS
                                }
                            }
                            result.set(SessionResult(code))
                        }
                        result
                    }
                    COMMAND_RESET_PROGRESS -> {
                        val id = args.getLong(ARG_BOOK_ID, -1)
                        if (id <= 0) return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                        val result = SettableFuture.create<SessionResult>()
                        serviceScope.launch {
                            val code = try {
                                openMutex.withLock { resetBookProgress(id) }
                            } catch (error: CancellationException) {
                                result.set(SessionResult(SessionResult.RESULT_ERROR_SESSION_DISCONNECTED))
                                throw error
                            }
                            result.set(SessionResult(code))
                        }
                        result
                    }
                    COMMAND_STOP_FOR_REMOVAL -> {
                        val id = args.getLong(ARG_BOOK_ID, -1)
                        if (id <= 0) return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                        val result = SettableFuture.create<SessionResult>()
                        serviceScope.launch {
                            val code = try {
                                openMutex.withLock { stopBookForRemoval(id) }
                            } catch (error: CancellationException) {
                                result.set(SessionResult(SessionResult.RESULT_ERROR_SESSION_DISCONNECTED))
                                throw error
                            }
                            result.set(SessionResult(code))
                        }
                        result
                    }
                    else -> Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
                }
            }
        }).build()
        serviceScope.launch {
            while (isActive) {
                delay(10_000)
                if (player.isPlaying) {
                    lastPlayedAt = System.currentTimeMillis()
                    enqueueSave()
                }
            }
        }
    }

    private suspend fun openBook(id: Long): Int {
        if (bookId == id) {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
            return SessionResult.RESULT_SUCCESS
        }
        player.pause()
        if (hasPlayed) {
            val saved = CompletableDeferred<Boolean>()
            enqueueSave(saved)
            if (!saved.await()) return SessionResult.RESULT_ERROR_IO
        }
        return loadBook(id, autoplay = true)
    }

    private suspend fun restoreLastBook(): Int {
        if (bookId != null) return SessionResult.RESULT_SUCCESS
        val id = try {
            withContext(Dispatchers.IO) {
                BookDatabase.getInstance(applicationContext).bookDao().findMostRecentlyPlayed()?.id
            }
        } catch (error: SQLiteException) {
            Log.e(TAG, "Failed to load most recently played book", error)
            return SessionResult.RESULT_ERROR_IO
        } ?: return SessionResult.RESULT_SUCCESS
        return loadBook(id, autoplay = false)
    }

    private suspend fun setBookSpeed(id: Long, speed: Float): Int {
        if (bookId != id) return SessionResult.RESULT_ERROR_BAD_VALUE
        val updated = try {
            withContext(Dispatchers.IO) {
                BookDatabase.getInstance(applicationContext).bookDao().setPlaybackSpeed(id, speed)
            }
        } catch (error: SQLiteException) {
            Log.e(TAG, "Failed to save playback speed", error)
            return SessionResult.RESULT_ERROR_IO
        }
        if (updated == 0) {
            Log.w(TAG, "Cannot set speed for missing book $id")
            return SessionResult.RESULT_ERROR_BAD_VALUE
        }
        player.setPlaybackSpeed(speed)
        return SessionResult.RESULT_SUCCESS
    }

    private fun setSleepTimer(durationMs: Long) {
        sleepTimer?.cancel()
        sleepTimer = null
        val deadline = if (durationMs == 0L) 0L else SystemClock.elapsedRealtime() + durationMs
        mediaSession?.setSessionExtras(Bundle().apply { putLong(ARG_TIMER_DEADLINE, deadline) })
        if (deadline != 0L) {
            sleepTimer = serviceScope.launch {
                var remaining = deadline - SystemClock.elapsedRealtime()
                while (remaining > 0) {
                    delay(remaining)
                    remaining = deadline - SystemClock.elapsedRealtime()
                }
                player.pause()
                sleepTimer = null
                mediaSession?.setSessionExtras(Bundle().apply { putLong(ARG_TIMER_DEADLINE, 0) })
            }
        }
    }

    private suspend fun loadBook(id: Long, autoplay: Boolean): Int {
        val bookAndTracks: Pair<Book, List<BookTrack>> = try {
            withContext(Dispatchers.IO) {
                val dao = BookDatabase.getInstance(applicationContext).bookDao()
                val book = dao.findById(id)
                if (book == null) null else book to if (book.sourceType != "FILE") dao.findTracks(id) else emptyList()
            }
        } catch (error: SQLiteException) {
            Log.e(TAG, "Failed to load book", error)
            return SessionResult.RESULT_ERROR_IO
        } ?: return SessionResult.RESULT_ERROR_BAD_VALUE
        val (book, tracks) = bookAndTracks
        if (book.sourceType !in setOf("FILE", "FOLDER", "PLAYLIST")) {
            Log.e(TAG, "Unrecognized book source type: ${book.sourceType}")
            return SessionResult.RESULT_ERROR_BAD_VALUE
        }
        val items = if (book.sourceType != "FILE") {
            tracks.map { track ->
                MediaItem.Builder()
                    .setMediaId(book.id.toString())
                    .setUri(track.uri)
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(book.displayTitle()).setSubtitle(track.title).build())
                    .build()
            }
        } else {
            listOf(
                MediaItem.Builder()
                    .setMediaId(book.id.toString())
                    .setUri(book.sourceUri)
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(book.displayTitle()).build())
                    .build(),
            )
        }
        val startIndex = if (book.isFinished) 0 else book.trackIndex
        if (startIndex !in items.indices) {
            Log.e(TAG, "Book has no playable saved track: $id")
            return SessionResult.RESULT_ERROR_BAD_VALUE
        }

        setSleepTimer(0)
        titleObserver?.cancel()
        bookId = book.id
        hasPlayed = false
        lastPlayedAt = book.lastPlayedAt
        finished = book.isFinished
        startedAt = book.startedAt
        completedAt = book.completedAt
        dateHistoryKnown = book.dateHistoryKnown
        val position = if (book.isFinished) 0 else resumePosition(book.positionMs, book.lastPlayedAt, System.currentTimeMillis())
        player.setMediaItems(items, startIndex, position)
        player.setPlaybackSpeed(book.playbackSpeed)
        player.prepare()
        titleObserver = serviceScope.launch {
            BookDatabase.getInstance(applicationContext).bookDao().observeBook(id)
                .map { it?.displayTitle() }
                .distinctUntilChanged()
                .catch { error ->
                    if (error !is SQLiteException) throw error
                    Log.e(TAG, "Failed to observe book title", error)
                    mediaSession?.broadcastCustomCommand(SessionCommand(COMMAND_METADATA_ERROR, Bundle.EMPTY), Bundle.EMPTY)
                }
                .collect { title ->
                    if (title != null && bookId == id && player.currentMediaItem?.mediaMetadata?.title?.toString() != title) {
                        for (index in 0 until player.mediaItemCount) {
                            val item = player.getMediaItemAt(index)
                            val metadata = item.mediaMetadata.buildUpon().setTitle(title).build()
                            player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(metadata).build())
                        }
                    }
                }
        }
        if (autoplay) player.play()
        return SessionResult.RESULT_SUCCESS
    }

    private suspend fun resetBookProgress(id: Long): Int {
        val active = bookId == id
        if (active) {
            // Pause under the guard first so no listener or periodic save can
            // enqueue a stale position before the reset is applied.
            resettingProgress = true
            try {
                player.pause()
                setSleepTimer(0)
            } finally {
                resettingProgress = false
            }
        }
        val updated = CompletableDeferred<Int>()
        if (saves.trySend(WriteRequest.Reset(id, updated)).isFailure) {
            Log.e(TAG, "Playback position queue is closed")
            return SessionResult.RESULT_ERROR_IO
        }
        val rows = try {
            withTimeoutOrNull(RESET_TIMEOUT_MS) { updated.await() }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Failed to reset book progress", error)
            return SessionResult.RESULT_ERROR_IO
        } ?: run {
            Log.e(TAG, "Timed out resetting progress for book $id")
            return SessionResult.RESULT_ERROR_IO
        }
        if (rows < 0) return SessionResult.RESULT_ERROR_IO
        if (rows == 0) {
            Log.w(TAG, "Cannot reset progress for missing book $id")
            return SessionResult.RESULT_ERROR_BAD_VALUE
        }
        if (active) {
            resettingProgress = true
            try {
                player.seekTo(0, 0)
                hasPlayed = false
                lastPlayedAt = null
                finished = false
            } finally {
                resettingProgress = false
            }
        }
        return SessionResult.RESULT_SUCCESS
    }

    private suspend fun stopBookForRemoval(id: Long): Int {
        if (bookId != id) return SessionResult.RESULT_SUCCESS
        stoppingForRemoval = true
        try {
            player.pause()
            setSleepTimer(0)
            titleObserver?.cancel()
            titleObserver = null
            hasPlayed = false
            lastPlayedAt = null
            finished = false
            startedAt = null
            completedAt = null
            dateHistoryKnown = false
            bookId = null
            player.clearMediaItems()
        } finally {
            stoppingForRemoval = false
        }
        return SessionResult.RESULT_SUCCESS
    }

    private fun enqueueSave(result: CompletableDeferred<Boolean>? = null, allowPreviouslyPlayed: Boolean = false) {
        val id = bookId
        val playedAt = lastPlayedAt
        if (id == null || playedAt == null || (!hasPlayed && !allowPreviouslyPlayed)) {
            result?.complete(true)
            return
        }
        val currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val request = SaveRequest(
            id,
            currentIndex,
            player.currentPosition.coerceAtLeast(0),
            playedAt,
            finished,
            startedAt.takeIf { dateHistoryKnown },
            completedAt.takeIf { dateHistoryKnown },
            result,
        )
        if (saves.trySend(WriteRequest.Save(request)).isFailure) {
            Log.e(TAG, "Playback position queue is closed")
            result?.complete(false)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        if (hasPlayed && !resettingProgress && !stoppingForRemoval) enqueueSave()
        serviceScope.cancel()
        saves.close()
        val saved = runBlocking { withTimeoutOrNull(2_000) { writer.join(); true } ?: false }
        if (!saved) Log.e(TAG, "Timed out waiting to save playback position")
        writerScope.cancel()
        mediaSession?.release()
        mediaSession = null
        player.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PlaybackService"
        const val COMMAND_OPEN = "io.github.prairietree.bookmediaplayer.OPEN_BOOK"
        const val COMMAND_RESTORE = "io.github.prairietree.bookmediaplayer.RESTORE_LAST_BOOK"
        const val COMMAND_SAVE_ERROR = "io.github.prairietree.bookmediaplayer.SAVE_ERROR"
        const val COMMAND_METADATA_ERROR = "io.github.prairietree.bookmediaplayer.METADATA_ERROR"
        const val COMMAND_SET_SPEED = "io.github.prairietree.bookmediaplayer.SET_SPEED"
        const val COMMAND_SET_SLEEP_TIMER = "io.github.prairietree.bookmediaplayer.SET_SLEEP_TIMER"
        const val COMMAND_RESET_PROGRESS = "io.github.prairietree.bookmediaplayer.RESET_PROGRESS"
        const val COMMAND_STOP_FOR_REMOVAL = "io.github.prairietree.bookmediaplayer.STOP_FOR_REMOVAL"
        const val ARG_BOOK_ID = "book_id"
        const val ARG_SPEED = "speed"
        const val ARG_TIMER_DURATION_MS = "timer_duration_ms"
        const val ARG_TIMER_DEADLINE = "timer_deadline"
        private const val MAX_SLEEP_TIMER_MS = 90 * 60 * 1_000L
        private const val RESET_TIMEOUT_MS = 5_000L
    }
}
