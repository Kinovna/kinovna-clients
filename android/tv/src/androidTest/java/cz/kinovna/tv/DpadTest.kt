package cz.kinovna.tv

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.kinovna.tv.ui.TvButton
import cz.kinovna.tv.ui.TvChoiceDialog
import cz.kinovna.tv.ui.TvTheme
import cz.kinovna.tv.ui.rememberInitialFocus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** D-pad control: initial focus, moving with arrows, OK. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DpadTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rightArrowMovesFocusAndOkClicks() {
        val clicked = mutableListOf<String>()
        compose.setContent {
            TvTheme {
                Row {
                    val focus = rememberInitialFocus()
                    TvButton("Play", { clicked += "play" }, Modifier.focusRequester(focus).testTag("play"))
                    TvButton("Subtitles", { clicked += "subtitles" }, Modifier.testTag("subtitles"))
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("play").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithTag("subtitles").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf("subtitles"), clicked)
    }

    @Test
    fun choiceDialogStartsOnSelectedOption() {
        var selected: String? = null
        compose.setContent {
            TvTheme {
                TvChoiceDialog(
                    title = "Subtitles",
                    options = listOf<Pair<String?, String>>(null to "Off", "cs" to "Čeština", "en" to "English"),
                    selected = "cs",
                    onSelect = { selected = it ?: "off" },
                    onDismiss = {},
                )
            }
        }
        compose.waitForIdle()
        // Focus is on the chosen option; the down arrow and OK select the next one.
        // (The dialog is a separate window: keys are sent to its node, not to the app root.)
        compose.onNodeWithText("Čeština").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText("Čeština").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals("en", selected)
    }
}
