package cz.kinovna.mobile

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.kinovna.mobile.ui.ChoiceDialog
import cz.kinovna.mobile.ui.KinovnaDialog
import cz.kinovna.mobile.ui.KinovnaTheme
import cz.kinovna.mobile.ui.PrimaryButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** UI tests of shared phone components (custom dialogs, buttons). */
@RunWith(AndroidJUnit4::class)
class ComponentsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun dialogConfirmAndCancel() {
        var confirmed = false
        var dismissed = false
        compose.setContent {
            KinovnaTheme {
                KinovnaDialog(
                    title = "Sign out of device",
                    text = "Are you sure?",
                    confirmLabel = "Sign out",
                    onConfirm = { confirmed = true },
                    onDismiss = { dismissed = true },
                )
            }
        }
        compose.onNodeWithText("Sign out").performClick()
        assertTrue(confirmed)
        compose.onNodeWithText("Cancel", useUnmergedTree = true, substring = true, ignoreCase = true).performClick()
        assertTrue(dismissed)
    }

    @Test
    fun dialogChoiceReturnsValue() {
        var selected: String? = "cs"
        compose.setContent {
            KinovnaTheme {
                ChoiceDialog(
                    title = "Jazyk",
                    options = listOf("cs" to "Čeština", "sk" to "Slovenčina"),
                    selected = selected,
                    onSelect = { selected = it },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Slovenčina").performClick()
        assertEquals("sk", selected)
    }

    @Test
    fun buttonCannotBePressedWhileLoading() {
        compose.setContent {
            KinovnaTheme { PrimaryButton(text = "Connect", onClick = {}, loading = true) }
        }
        compose.onNodeWithText("Connect").assertDoesNotExist()
        compose.onNode(androidx.compose.ui.test.hasClickAction()).assertIsNotEnabled()
    }
}
