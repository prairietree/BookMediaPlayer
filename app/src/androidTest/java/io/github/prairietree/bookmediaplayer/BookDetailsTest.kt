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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.prairietree.bookmediaplayer.library.Book
import io.github.prairietree.bookmediaplayer.library.BookDatabase
import io.github.prairietree.bookmediaplayer.library.BookTag
import io.github.prairietree.bookmediaplayer.library.BookTrack
import io.github.prairietree.bookmediaplayer.library.Tag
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
                dao.insertBookWithTracks(
                    Book(sourceUri = Uri.fromFile(audio).toString(), title = "Details Test Other", createdAt = 2, lastPlayedAt = Long.MAX_VALUE - 1, positionMs = 12_000, durationMs = 120_000, sourceType = "FOLDER", dateHistoryKnown = false),
                    listOf(
                        BookTrack(0, 0, Uri.fromFile(audio).toString(), "First", 60_000),
                        BookTrack(0, 1, Uri.fromFile(audio).toString(), "Second", 60_000),
                    ),
                ),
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
            compose.onAllNodesWithText("Renamed_book.mp3").onFirst().assertIsDisplayed()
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
            compose.onNodeWithText("Saved progress: 0:00:12 / 0:02:00").assertIsDisplayed()
            compose.onNodeWithText("Started: Unknown").assertIsDisplayed()
            compose.onNodeWithText("Completed: Unknown").assertIsDisplayed()
            compose.onNodeWithText("Total duration: 0:02:00").assertIsDisplayed()
            compose.onNodeWithText("Tracks: 2 tracks").assertIsDisplayed()
            compose.onNodeWithText("Play").assertDoesNotExist()
            val detailsControls = hasAnyAncestor(hasTestTag("details-transport"))
            compose.onNode(hasTestTag("mini-player")).assertIsDisplayed()
            val progress = compose.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo) and
                    hasAnyAncestor(hasTestTag("details-player-card")),
            ).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            assertEquals(0.1f, progress, 0.001f)
            compose.onNode(hasContentDescription("Rewind 15 seconds") and detailsControls).assertIsNotEnabled()
            compose.onNode(hasContentDescription("Next track") and detailsControls).assertIsNotEnabled()
            compose.onNodeWithText("Speed: 1×").assertIsNotEnabled()
            compose.onNodeWithText("Sleep").assertIsNotEnabled()
            compose.onNode(hasContentDescription("Play") and detailsControls).performClick()
            compose.waitUntil(10_000) {
                var active = false
                compose.runOnIdle { active = controller.isPlaying && controller.currentMediaItem?.mediaId == ids[1].toString() }
                active
            }
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasContentDescription("Pause") and detailsControls and isEnabled())
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasContentDescription("Pause") and detailsControls).performClick()
            compose.waitUntil(5_000) {
                var paused = false
                compose.runOnIdle { paused = !controller.isPlaying }
                paused
            }
            var beforeSeek = 0L
            compose.runOnIdle { beforeSeek = controller.currentPosition }
            compose.onNode(hasContentDescription("Fast forward 15 seconds") and detailsControls).performClick()
            compose.waitUntil(5_000) {
                var moved = false
                compose.runOnIdle { moved = controller.currentPosition >= beforeSeek + 14_000 }
                moved
            }
            compose.onNode(hasContentDescription("Next track") and detailsControls).performClick()
            compose.waitUntil(5_000) {
                var next = false
                compose.runOnIdle { next = controller.currentMediaItemIndex == 1 }
                next
            }
            compose.onNode(hasContentDescription("Previous track") and detailsControls).performClick()
            compose.waitUntil(5_000) {
                var previous = false
                compose.runOnIdle { previous = controller.currentMediaItemIndex == 0 }
                previous
            }
            compose.onNode(hasContentDescription("Next track") and detailsControls).performClick()
            compose.waitUntil(5_000) {
                var next = false
                compose.runOnIdle { next = controller.currentMediaItemIndex == 1 }
                next
            }
            compose.onNode(hasContentDescription("Fast forward 15 seconds") and detailsControls).performClick()
            compose.waitUntil(5_000) {
                var moved = false
                compose.runOnIdle { moved = controller.currentPosition >= 14_000 }
                moved
            }
            compose.onNode(hasContentDescription("Previous track") and detailsControls).performClick()
            compose.waitUntil(5_000) {
                var restarted = false
                compose.runOnIdle { restarted = controller.currentMediaItemIndex == 1 && controller.currentPosition == 0L }
                restarted
            }
            compose.onNodeWithText("Speed: 1×").performClick()
            compose.onNodeWithText("1.5×").performClick()
            compose.waitUntil(5_000) {
                var speedChanged = false
                compose.runOnIdle { speedChanged = controller.playbackParameters.speed == 1.5f }
                speedChanged
            }
            assertEquals(1.5f, runBlocking { dao.findById(ids[1])!!.playbackSpeed }, 0f)
            compose.onNodeWithText("Sleep").performClick()
            compose.onNodeWithText("30 minutes").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Sleep: 30m")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Sleep: 30m").performClick()
            compose.onNodeWithText("Off").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Sleep")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Sleep").performClick()
            compose.onNodeWithText("15 minutes").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Sleep: 15m")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasContentDescription("Back to library")).performClick()
            compose.onNodeWithText("My Books").assertIsDisplayed()
            compose.onNode(
                hasClickAction() and hasAnyDescendant(hasText("Renamed_book.mp3")) and
                    hasAnyDescendant(hasContentDescription("Book details")),
                useUnmergedTree = true,
            ).performClick()
            compose.waitUntil(10_000) {
                var playing = false
                compose.runOnIdle { playing = controller.isPlaying && controller.currentMediaItem?.mediaId == ids[0].toString() }
                playing
            }
            compose.onNode(
                hasContentDescription("Book details") and
                    hasAnyAncestor(hasAnyChild(hasText("Details Test Other"))),
                useUnmergedTree = true,
            ).performClick()
            compose.onNodeWithText("Reset progress").performScrollTo().performClick()
            compose.onNodeWithText("Reset this book's progress?").assertIsDisplayed()
            compose.onNode(hasText("Cancel") and hasAnyAncestor(isDialog())).performClick()
            compose.onNodeWithText("Details Test Other").assertIsDisplayed()
            compose.onNodeWithText("Reset progress").performScrollTo().performClick()
            compose.onNode(hasText("Reset progress") and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Saved progress: 0:00:00 / 0:02:00"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Remove book").performScrollTo().performClick()
            compose.onNodeWithText("Remove this book?").assertIsDisplayed()
            compose.onNode(hasText("Cancel") and hasAnyAncestor(isDialog())).performClick()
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

    @Test
    fun resettingAndRemovingActiveBookStopsPlaybackBeforeChanges() {
        val context = compose.activity
        val dao = BookDatabase.getInstance(context).bookDao()
        val audio = File.createTempFile("details-active-test-", ".wav", context.cacheDir)
        val dataSize = 60 * 8_000 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray(Charsets.US_ASCII))
            .putInt(36 + dataSize)
            .put("WAVEfmt ".toByteArray(Charsets.US_ASCII))
            .putInt(16).putShort(1).putShort(1).putInt(8_000)
            .putInt(16_000).putShort(2).putShort(16)
            .put("data".toByteArray(Charsets.US_ASCII)).putInt(dataSize)
        audio.outputStream().use { it.write(header.array()); it.write(ByteArray(dataSize)) }
        val bookId = runBlocking {
            dao.insert(Book(sourceUri = Uri.fromFile(audio).toString(), title = "Details Active Test", createdAt = 1, lastPlayedAt = Long.MAX_VALUE))
        }
        lateinit var future: com.google.common.util.concurrent.ListenableFuture<MediaController>
        compose.runOnIdle {
            future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        val controller = future.get(15, TimeUnit.SECONDS)
        try {
            val bookRow = hasClickAction() and
                hasAnyDescendant(hasText("Details Active Test")) and
                hasAnyDescendant(hasContentDescription("Book details"))
            compose.waitUntil(10_000) {
                compose.onAllNodes(bookRow and isEnabled(), useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(bookRow, useUnmergedTree = true).performClick()
            compose.waitUntil(10_000) {
                var playing = false
                compose.runOnIdle { playing = controller.isPlaying && controller.currentMediaItem?.mediaId == bookId.toString() }
                playing
            }
            compose.onNode(
                hasContentDescription("Book details") and
                    hasAnyAncestor(hasAnyChild(hasText("Details Active Test"))),
                useUnmergedTree = true,
            ).performClick()
            // Reset the active book: playback must stop at position 0 and never autoplay.
            compose.onNodeWithText("Reset progress").performScrollTo().performClick()
            compose.onNode(hasText("Reset progress") and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(5_000) {
                var reset = false
                compose.runOnIdle { reset = !controller.isPlaying && controller.currentPosition == 0L }
                reset
            }
            compose.runOnIdle {
                assertEquals(0L, runBlocking { dao.findById(bookId)!!.positionMs })
            }
            compose.waitUntil(2_000) {
                var stillStopped = false
                compose.runOnIdle { stillStopped = !controller.isPlaying }
                stillStopped
            }
            // Remove the active book: playback must be cleared before the row is deleted.
            compose.onNodeWithText("Remove book").performScrollTo().performClick()
            compose.onNode(hasText("Remove book") and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(5_000) {
                var removed = false
                compose.runOnIdle { removed = controller.mediaItemCount == 0 && runBlocking { dao.findById(bookId) } == null }
                removed
            }
            compose.onNodeWithText("My Books").assertIsDisplayed()
        } finally {
            compose.runOnIdle { controller.pause(); controller.release() }
            context.stopService(Intent(context, PlaybackService::class.java))
            runBlocking { dao.delete(bookId) }
            audio.delete()
        }
    }

    @Test
    fun detailsTagsSectionAssignsAndUnassignsExistingTags() {
        val context = compose.activity
        val database = BookDatabase.getInstance(context)
        val bookDao = database.bookDao()
        val tagDao = database.tagDao()
        val audio = File.createTempFile("details-tags-test-", ".wav", context.cacheDir)
        val dataSize = 60 * 8_000 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray(Charsets.US_ASCII))
            .putInt(36 + dataSize)
            .put("WAVEfmt ".toByteArray(Charsets.US_ASCII))
            .putInt(16).putShort(1).putShort(1).putInt(8_000)
            .putInt(16_000).putShort(2).putShort(16)
            .put("data".toByteArray(Charsets.US_ASCII)).putInt(dataSize)
        audio.outputStream().use { it.write(header.array()); it.write(ByteArray(dataSize)) }
        // Unique labels avoid colliding with the unique index on tags.label.
        val suffix = System.nanoTime()
        val fictionLabel = "DetailsTest Fiction $suffix"
        val classicsLabel = "DetailsTest Classics $suffix"
        var bookId = 0L
        var fictionId = 0L
        var classicsId = 0L
        try {
            bookId = runBlocking {
                val book = bookDao.insert(
                    Book(sourceUri = Uri.fromFile(audio).toString(), title = "Details Tags Test", createdAt = 1, lastPlayedAt = Long.MAX_VALUE),
                )
                fictionId = tagDao.insert(Tag(label = fictionLabel))
                classicsId = tagDao.insert(Tag(label = classicsLabel))
                tagDao.assignTagToBook(BookTag(book, fictionId))
                book
            }
            compose.onNode(
                hasClickAction() and hasAnyDescendant(hasText("Details Tags Test")) and
                    hasAnyDescendant(hasContentDescription("Book details")),
                useUnmergedTree = true,
            ).performClick()
            compose.onNodeWithText("Tags").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Book information").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Added:", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Started: Not started").assertIsDisplayed()
            compose.onNodeWithText("Completed: Unknown").assertDoesNotExist()
            compose.onNode(
                hasText("Saved progress: 0:00:00 / --:--:--") and
                    hasAnyAncestor(hasTestTag("book-information-section")),
            ).assertIsDisplayed()
            compose.onNodeWithText("Total duration: --:--:--").assertIsDisplayed()
            compose.onNodeWithText("Tracks: 1 track").assertIsDisplayed()
            val tagsTop = compose.onNodeWithText("Tags").fetchSemanticsNode().boundsInRoot.top
            val informationTop = compose.onNodeWithText("Book information").fetchSemanticsNode().boundsInRoot.top
            val dangerZoneTop = compose.onNodeWithText("Danger zone").fetchSemanticsNode().boundsInRoot.top
            assertTrue(tagsTop < informationTop && informationTop < dangerZoneTop)
            compose.onNodeWithText(fictionLabel).performScrollTo().assertIsDisplayed()
            compose.onNode(hasContentDescription("Remove $fictionLabel from this book")).performScrollTo().performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("No tags assigned")).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(emptyList<Long>(), runBlocking { tagDao.findTagIdsForBook(bookId) })
            compose.onNodeWithText("Add tag").performScrollTo().performClick()
            compose.onNodeWithText(classicsLabel).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasContentDescription("Remove $classicsLabel from this book"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(listOf(classicsId), runBlocking { tagDao.findTagIdsForBook(bookId) })
            compose.onNode(hasContentDescription("Remove $classicsLabel from this book")).performScrollTo().performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("No tags assigned")).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(emptyList<Long>(), runBlocking { tagDao.findTagIdsForBook(bookId) })
        } finally {
            runBlocking {
                if (bookId != 0L) {
                    tagDao.findTagIdsForBook(bookId).forEach { tagId -> tagDao.unassignTagFromBook(bookId, tagId) }
                    bookDao.delete(bookId)
                }
                if (fictionId != 0L) tagDao.delete(fictionId)
                if (classicsId != 0L) tagDao.delete(classicsId)
            }
            audio.delete()
        }
    }

    @Test
    fun detailsTracksSectionPreviewsSevenTracksAndShowAllOpensFullList() {
        val context = compose.activity
        val bookDao = BookDatabase.getInstance(context).bookDao()
        var folderBookId = 0L
        var fileBookId = 0L
        try {
            runBlocking {
                folderBookId = bookDao.insertBookWithTracks(
                    Book(sourceUri = "content://tree/primary%3ATracksTest", title = "Details Tracks Folder", createdAt = 1, sourceType = "FOLDER"),
                    (0 until 9).map { index ->
                        BookTrack(
                            0,
                            index,
                            "content://com.android.externalstorage.documents/tree/primary%3ATracksTest/document/primary%3ATracksTest%2Ftrack%20$index.mp3",
                            "Folder Track $index",
                            (index + 1) * 60_000L,
                        )
                    },
                )
                fileBookId = bookDao.insert(
                    Book(sourceUri = "content://media/document/primary%3ASingle.mp3", title = "Details Tracks File", createdAt = 2),
                )
            }
            compose.onNode(
                hasClickAction() and hasAnyDescendant(hasText("Details Tracks Folder")) and
                    hasAnyDescendant(hasContentDescription("Book details")),
                useUnmergedTree = true,
            ).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Details Tracks Folder").fetchSemanticsNodes().isNotEmpty()
            }
            val section = compose.onNode(hasTestTag("book-tracks-section"))
            section.performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("1. Folder Track 0").assertIsDisplayed()
            compose.onNodeWithText("7. Folder Track 6").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("8. Folder Track 7").assertDoesNotExist()
            val showAll = compose.onNode(hasTestTag("show-all-tracks"))
            showAll.performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Show all 9 tracks").assertIsDisplayed()
            showAll.performClick()
            compose.onNodeWithText("All tracks").assertIsDisplayed()
            val list = compose.onNode(hasTestTag("all-tracks-list"))
            list.assertIsDisplayed()
            // Assert first-row location lines before scrolling; after scrolling to the last item
            // row 1 may be out of the viewport (and out of composition) on shorter screens.
            compose.onNodeWithText("File: track 0.mp3").assertIsDisplayed()
            // Every row renders the same folder line, so match the first occurrence only.
            compose.onAllNodesWithText("Folder: TracksTest").onFirst().assertIsDisplayed()
            list.performScrollToNode(hasText("9. Folder Track 8"))
            compose.onNodeWithText("9. Folder Track 8").assertIsDisplayed()
            compose.onNodeWithText("File: track 8.mp3").assertIsDisplayed()
            // First back leaves the all-tracks screen, second back leaves the details screen.
            pressBack()
            pressBack()
            compose.onNode(hasTestTag("book-tracks-section")).assertDoesNotExist()
            compose.onNode(
                hasClickAction() and hasAnyDescendant(hasText("Details Tracks File")) and
                    hasAnyDescendant(hasContentDescription("Book details")),
                useUnmergedTree = true,
            ).performClick()
            compose.onNodeWithText("1. Details Tracks File").performScrollTo().assertIsDisplayed()
            compose.onNode(hasTestTag("show-all-tracks")).assertDoesNotExist()
        } finally {
            runBlocking {
                if (folderBookId != 0L) bookDao.delete(folderBookId)
                if (fileBookId != 0L) bookDao.delete(fileBookId)
            }
        }
    }
}
