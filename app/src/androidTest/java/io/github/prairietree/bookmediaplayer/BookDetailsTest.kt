package io.github.prairietree.bookmediaplayer

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.prairietree.bookmediaplayer.library.Book
import io.github.prairietree.bookmediaplayer.library.BookDatabase
import io.github.prairietree.bookmediaplayer.playback.PlaybackService
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookDetailsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun clickingPlayingBookPausesAndResumesAndOtherDetailsDoesNotChangePlayback() {
        val context = compose.activity
        val dao = BookDatabase.getInstance(context).bookDao()
        val audio = File.createTempFile("details-test-", ".wav", context.cacheDir)
        val dataSize = 60 * 8_000 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray(Charsets.US_ASCII))
            .putInt(36 + dataSize)
            .put("WAVEfmt ".toByteArray(Charsets.US_ASCII))
            .putInt(16).putShort(1).putShort(1).putInt(8_000)
            .putInt(16_000).putShort(2).putShort(16)
            .put("data".toByteArray(Charsets.US_ASCII)).putInt(dataSize)
        audio.outputStream().use { it.write(header.array()); it.write(ByteArray(dataSize)) }
        val ids = runBlocking {
            listOf(
                dao.insert(Book(sourceUri = Uri.fromFile(audio).toString(), title = "Details Test Playing", createdAt = 1, lastPlayedAt = Long.MAX_VALUE)),
                dao.insert(Book(sourceUri = Uri.fromFile(audio).toString(), title = "Details Test Other", createdAt = 2, lastPlayedAt = Long.MAX_VALUE - 1, positionMs = 12_000, durationMs = 60_000)),
            )
        }
        lateinit var future: com.google.common.util.concurrent.ListenableFuture<MediaController>
        compose.runOnIdle {
            future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        try {
            val playingBook = hasClickAction() and
                hasAnyDescendant(hasText("Details Test Playing")) and
                hasAnyDescendant(hasContentDescription("Book details"))
            compose.waitUntil(10_000) {
                compose.onAllNodes(playingBook and isEnabled(), useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(playingBook, useUnmergedTree = true).performClick()
            compose.waitUntil(10_000) {
                var playing = false
                compose.runOnIdle { playing = controller.isPlaying && controller.currentMediaItem?.mediaId == ids[0].toString() }
                playing
            }
            compose.onNode(playingBook, useUnmergedTree = true).performClick()
            compose.waitUntil(5_000) {
                var paused = false
                compose.runOnIdle { paused = !controller.isPlaying && controller.currentMediaItem?.mediaId == ids[0].toString() }
                paused
            }
            compose.onNode(playingBook, useUnmergedTree = true).performClick()
            compose.waitUntil(5_000) {
                var playing = false
                compose.runOnIdle { playing = controller.isPlaying && controller.currentMediaItem?.mediaId == ids[0].toString() }
                playing
            }
            compose.onNode(
                hasContentDescription("Book details") and
                    hasAnyAncestor(hasAnyChild(hasText("Details Test Playing"))),
                useUnmergedTree = true,
            ).performClick()
            compose.onNode(hasContentDescription("Edit title")).performClick()
            compose.onNode(hasSetTextAction()).performTextClearance()
            compose.onNodeWithText("Save").assertIsNotEnabled()
            compose.onNode(hasSetTextAction()).performTextInput("Renamed_book.mp3")
            var positionBeforeRename = 0L
            compose.runOnIdle { positionBeforeRename = controller.currentPosition }
            compose.onNodeWithText("Save").performClick()
            compose.waitUntil(5_000) {
                var renamed = false
                compose.runOnIdle { renamed = controller.currentMediaItem?.mediaMetadata?.title?.toString() == "Renamed_book.mp3" }
                renamed
            }
            compose.onNodeWithText("Renamed_book.mp3").assertIsDisplayed()
            compose.runOnIdle {
                assertTrue(controller.isPlaying)
                assertTrue(controller.currentPosition >= positionBeforeRename)
            }
            compose.onNode(hasContentDescription("Back to library")).performClick()
            compose.onNode(
                hasContentDescription("Book details") and
                    hasAnyAncestor(hasAnyChild(hasText("Details Test Other"))),
                useUnmergedTree = true,
            ).performClick()
            compose.onNodeWithText("Details Test Other").assertIsDisplayed()
            compose.onNodeWithText("Saved progress: 0:00:12 / 0:01:00").assertIsDisplayed()
            compose.onNodeWithText("Play").assertDoesNotExist()
            compose.onNode(hasContentDescription("Back to library")).performClick()
            compose.onNodeWithText("My Books").assertIsDisplayed()
            compose.onNode(
                hasContentDescription("Book details") and
                    hasAnyAncestor(hasAnyChild(hasText("Details Test Other"))),
                useUnmergedTree = true,
            ).performClick()
            compose.onNodeWithText("Reset progress").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Saved progress: 0:00:00 / 0:01:00"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Remove book").performClick()
            compose.onNodeWithText("Remove this book?").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Details Test Other").assertIsDisplayed()
            compose.onNodeWithText("Remove book").performClick()
            compose.onNode(hasText("Remove book") and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("My Books")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Details Test Other").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(ids[0].toString(), controller.currentMediaItem?.mediaId)
                assertTrue(controller.isPlaying)
            }
            compose.onNode(hasContentDescription("Currently playing")).assertIsDisplayed()
        } finally {
            compose.runOnIdle { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            runBlocking { ids.forEach { dao.delete(it) } }
            audio.delete()
        }
    }
}
