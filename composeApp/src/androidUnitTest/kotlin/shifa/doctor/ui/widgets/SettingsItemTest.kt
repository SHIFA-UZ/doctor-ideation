package shifa.doctor.ui.widgets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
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
class SettingsItemTest {
    @Before
    fun registerHost() = registerComposeHost()

    @Test
    fun `a switch row is one switch named by its title`() =
        runComposeUiTest {
            setContent {
                PreviewTheme {
                    var on by remember { mutableStateOf(false) }
                    ShifaSettingsItem("App lock", { on = !on }, subtitle = "Require a PIN", checked = on)
                }
            }
            // No second, nameless toggle inside the row.
            onAllNodes(isToggleable(), useUnmergedTree = true).assertCountEquals(1)
            val switch = onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            switch.assertTextContains("App lock").assertTextContains("Require a PIN").assertIsOff()
            onNodeWithText("App lock").performClick()
            switch.assertIsOn()
        }
}
