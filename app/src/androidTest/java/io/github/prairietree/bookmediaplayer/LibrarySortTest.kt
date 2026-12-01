package io.github.prairietree.bookmediaplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.prairietree.bookmediaplayer.library.Book
import io.github.prairietree.bookmediaplayer.library.BookDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibrarySortTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun changingSortShowsFirstBookInNewOrder() {
        val dao = BookDatabase.getInstance(compose.activity).bookDao()
        val ids = mutableListOf<Long>()
        try {
            runBlocking {
                repeat(30) { index ->
                    ids += dao.insert(
                        Book(
                            sourceUri = "content://sort-test/$index",
                            title = "0000 Sort Test ${index.toString().padStart(2, '0')}",
                            createdAt = index.toLong(),
                            lastPlayedAt = Long.MAX_VALUE - 30 + index,
                        ),
                    )
                }
            }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("0000 Sort Test 29").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Sort by: Last played").performClick()
            compose.onNodeWithText("Title").performClick()
            compose.onNodeWithText("0000 Sort Test 00").assertIsDisplayed()
        } finally {
            runBlocking { ids.forEach { dao.delete(it) } }
        }
    }
}
