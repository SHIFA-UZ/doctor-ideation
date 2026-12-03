package shifa.doctor.ui.widgets

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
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
class DropdownLabelTest {
    @Before
    fun registerHost() = registerComposeHost()

    @Test
    fun `a dropdown with a value keeps its label, on screen and read aloud`() =
        runComposeUiTest {
            setContent {
                PreviewTheme { ShifaDropdown("Gender", listOf("Male", "Female"), "Male", {}, false, {}) }
            }
            onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
                .assertTextEquals("Gender", "Male")
        }
}
