package io.github.prairietree.bookmediaplayer.playback

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.prairietree.bookmediaplayer.R
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackState(
    val isConnected: Boolean = false,
    val isOpening: Boolean = false,
    val bookId: Long? = null,
    val title: String? = null,
    val trackTitle: String? = null,
    val trackIndex: Int = 0,
    val trackCount: Int = 0,
    val isPlaying: Boolean = false,
    val isFinished: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long? = null,
    @StringRes val error: Int? = null,
)

class PlaybackViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(PlaybackState())
    val state = _state.asStateFlow()
    private val executor = ContextCompat.getMainExecutor(application)
    private var controller: MediaController? = null
    private var cleared = false
    private val controllerFuture: ListenableFuture<MediaController>
    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = updatePlayerState(player)
        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "Playback failed", error)
            _state.update { it.copy(error = R.string.playback_error) }
        }
    }

    init {
        val token = SessionToken(application, ComponentName(application, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(application, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    _state.update { it.copy(isConnected = false, error = R.string.playback_connection_error) }
                }

                override fun onCustomCommand(
                    controller: MediaController,
                    command: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (command.customAction == PlaybackService.COMMAND_SAVE_ERROR) {
                        _state.update { it.copy(error = R.string.playback_save_error) }
                    } else if (command.customAction == PlaybackService.COMMAND_METADATA_ERROR) {
                        _state.update { it.copy(error = R.string.playback_metadata_error) }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }).buildAsync()
        controllerFuture.addListener({
            if (cleared) return@addListener
            try {
                controller = controllerFuture.get().also {
                    it.addListener(playerListener)
                    updatePlayerState(it)
                    it.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_RESTORE, Bundle.EMPTY), Bundle.EMPTY)
                }
                _state.update { it.copy(isConnected = true) }
            } catch (error: ExecutionException) {
                Log.e(TAG, "Failed to connect to playback service", error)
                _state.update { it.copy(error = R.string.playback_connection_error) }
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.e(TAG, "Playback connection interrupted", error)
                _state.update { it.copy(error = R.string.playback_connection_error) }
            }
        }, executor)
        viewModelScope.launch {
            while (isActive) {
                controller?.let { updatePlayerState(it) }
                delay(1_000)
            }
        }
    }

    fun openBook(id: Long) {
        val currentController = controller ?: return
        if (_state.value.isOpening) return
        _state.update { it.copy(isOpening = true, error = null) }
        val args = Bundle().apply { putLong(PlaybackService.ARG_BOOK_ID, id) }
        val result = currentController.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_OPEN, Bundle.EMPTY), args)
        result.addListener({
            try {
                if (result.get().resultCode != SessionResult.RESULT_SUCCESS) {
                    _state.update { it.copy(error = R.string.playback_open_error) }
                }
            } catch (error: ExecutionException) {
                Log.e(TAG, "Failed to open book", error)
                _state.update { it.copy(error = R.string.playback_open_error) }
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.e(TAG, "Opening book interrupted", error)
                _state.update { it.copy(error = R.string.playback_open_error) }
            } finally {
                _state.update { it.copy(isOpening = false) }
            }
        }, executor)
    }

    fun togglePlayback() {
        controller?.let {
            if (it.playWhenReady && it.playbackState != Player.STATE_ENDED && it.playerError == null) {
                it.pause()
            } else {
                if (it.playerError != null || it.playbackState == Player.STATE_IDLE) {
                    _state.update { state -> state.copy(error = null) }
                    it.prepare()
                }
                if (it.playbackState == Player.STATE_ENDED) it.seekTo(0, 0)
                it.play()
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        val player = controller ?: return
        val duration = player.duration.takeUnless { it == C.TIME_UNSET || it < 0 }
        var target = player.currentPosition + deltaMs
        if (target < 0) target = 0
        if (duration != null && target > duration) target = duration
        player.seekTo(target)
    }

    private fun updatePlayerState(player: Player) {
        _state.update {
            it.copy(
                title = player.currentMediaItem?.mediaMetadata?.title?.toString(),
                trackTitle = player.currentMediaItem?.mediaMetadata?.subtitle?.toString(),
                trackIndex = player.currentMediaItemIndex,
                trackCount = player.mediaItemCount,
                bookId = player.currentMediaItem?.mediaId?.toLongOrNull(),
                isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null,
                isFinished = player.playbackState == Player.STATE_ENDED,
                positionMs = player.currentPosition.coerceAtLeast(0),
                durationMs = player.duration.takeUnless { duration -> duration == C.TIME_UNSET || duration < 0 },
            )
        }
    }

    override fun onCleared() {
        cleared = true
        controller?.removeListener(playerListener)
        MediaController.releaseFuture(controllerFuture)
        super.onCleared()
    }

    private companion object {
        const val TAG = "PlaybackViewModel"
    }
}
