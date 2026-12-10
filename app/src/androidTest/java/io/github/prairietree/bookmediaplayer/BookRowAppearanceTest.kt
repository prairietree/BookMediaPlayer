package io.github.prairietree.bookmediaplayer

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.prairietree.bookmediaplayer.library.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookRowAppearanceTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun darkInactiveRowStandsOutFromBackground() {
        var background = Color.Unspecified
        showRow(dark = true, active = false) { background = it }
        val card = cardColor()
        val contrast = (card.luminance() + 0.05f) / (background.luminance() + 0.05f)
        assertTrue("Inactive dark card contrast was $contrast", contrast >= 1.5f)
    }

    @Test
    fun activeDarkRowKeepsItsColor() {
        var expected = Color.Unspecified
        showRow(dark = true, active = true) { expected = it }
        assertEquals(expected.toArgb(), cardColor().toArgb())
    }

    @Test
    fun inactiveLightRowKeepsDefaultColor() {
        var expected = Color.Unspecified
        showRow(dark = false, active = false) { expected = it }
        assertEquals(expected.toArgb(), cardColor().toArgb())
    }

    private fun showRow(dark: Boolean, active: Boolean, captureExpected: (Color) -> Unit) {
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val context = LocalContext.current
            val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            captureExpected(
                if (dark && !active) scheme.surface
                else if (active) scheme.secondaryContainer
                else scheme.surfaceContainerLow,
            )
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                MaterialTheme(colorScheme = scheme) {
                    Box(Modifier.width(300.dp).testTag("book-row")) {
                        BookRow(
                            book = Book(sourceUri = "content://appearance-test", title = "Appearance test", createdAt = 0),
                            isActive = active,
                            isPlaying = false,
                            enabled = true,
                            onActivate = {},
                            onOpenDetails = {},
                        )
                    }
                }
            }
        }
    }

    private fun cardColor(): Color {
        val pixels = compose.onNodeWithTag("book-row").captureToImage().toPixelMap()
        val density = compose.density.density
        return pixels[(8 * density).toInt(), (20 * density).toInt()]
    }
}
