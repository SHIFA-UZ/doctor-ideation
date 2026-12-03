package shifa.doctor.ui.widgets

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import shifa.doctor.registerComposeHost
import shifa.doctor.ui.theme.PreviewTheme

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class InputFieldFocusTest {
    @Before
    fun registerHost() = registerComposeHost()

    @Test
    fun `Tab from a filled field goes to the next field, not to its clear button`() =
        runComposeUiTest {
            var email by mutableStateOf("doctor@shifa.uz")
            val first = FocusRequester()
            lateinit var focus: FocusManager
            setContent {
                focus = LocalFocusManager.current
                PreviewTheme {
                    Column {
                        ShifaInputField(email, { email = it }, "Email", fieldModifier = Modifier.focusRequester(first))
                        var password by remember { mutableStateOf("") }
                        ShifaInputField(password, { password = it }, "Password")
                    }
                }
            }
            runOnIdle { first.requestFocus() }
            runOnIdle { focus.moveFocus(FocusDirection.Next) }
            onNodeWithText("Password").assertIsFocused()
            assertThat(email).isEqualTo("doctor@shifa.uz")
        }
}
