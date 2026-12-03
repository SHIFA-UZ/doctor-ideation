package shifa.doctor.ui.widgets

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import shifa.doctor.ui.theme.PreviewTheme

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DialogSheetTest {
    @Before
    fun registerHostActivity() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    }

    @Test
    fun `a destructive question gets Cancel when the caller names no label`() =
        runComposeUiTest {
            setContent {
                PreviewTheme { ShifaDialogSheet("Delete service?", "Delete", {}, tone = DialogTone.Destructive) }
            }
            onNodeWithText("Cancel").assertExists()
        }

    @Test
    fun `a plain notice keeps its single button`() =
        runComposeUiTest {
            setContent { PreviewTheme { ShifaDialogSheet("Saved", "OK", {}) } }
            onNodeWithText("Cancel").assertDoesNotExist()
        }

    @Test
    fun `keyboard focus entering a destructive question lands on the safe button`() =
        runComposeUiTest {
            var discarded = false
            lateinit var focus: FocusManager
            setContent {
                focus = LocalFocusManager.current
                PreviewTheme {
                    ShifaDialogSheet(
                        "Discard changes?",
                        "Discard",
                        { discarded = true },
                        tone = DialogTone.Destructive,
                        cancelText = "Keep editing",
                    )
                }
            }
            runOnIdle { focus.moveFocus(FocusDirection.Next) }
            onNodeWithText("Keep editing").assertIsFocused()
            onNodeWithText("Keep editing").performKeyInput { pressKey(Key.Spacebar) }
            assertThat(discarded).isFalse()
        }
}
