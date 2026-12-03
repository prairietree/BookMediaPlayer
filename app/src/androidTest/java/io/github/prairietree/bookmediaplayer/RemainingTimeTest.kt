package io.github.prairietree.bookmediaplayer

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RemainingTimeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun remainingTimeOmitsSecondsAndZeroHours() {
        compose.setContent {
            Column {
                Text(formatTimeRemaining(0))
                Text(formatTimeRemaining(59_000))
                Text(formatTimeRemaining(3_599_000))
                Text(formatTimeRemaining(3_600_000))
                Text(formatTimeRemaining(7_399_000))
            }
        }
        compose.onAllNodesWithText("0m left").assertCountEquals(2)
        compose.onNodeWithText("59m left").assertIsDisplayed()
        compose.onNodeWithText("1h 0m left").assertIsDisplayed()
        compose.onNodeWithText("2h 3m left").assertIsDisplayed()
    }
}
