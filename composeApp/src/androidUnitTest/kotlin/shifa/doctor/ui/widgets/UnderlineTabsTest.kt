package shifa.doctor.ui.widgets

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import shifa.doctor.registerComposeHost
import shifa.doctor.ui.theme.PreviewTheme
import shifa.doctor.ui.theme.ShifaSize

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UnderlineTabsTest {
    @Before
    fun registerHost() = registerComposeHost()

    private val tabs = listOf("Overview", "Medical info", "Documents", "Forms", "Plans", "Activity").map { TabItem(it) }

    @Test
    fun `a tab picked at the edge slides into view, clear of the fade`() =
        runComposeUiTest {
            var selected by mutableIntStateOf(0)
            setContent { PreviewTheme { UnderlineTabs(tabs, selected, { selected = it }, Modifier.width(240.dp)) } }
            selected = 4
            waitForIdle()
            assertThat(onNodeWithText("Plans").getBoundsInRoot().right.value).isAtMost(240f - ShifaSize.S40.value)
        }

    @Test
    fun `a record opened on a far tab shows it`() =
        runComposeUiTest {
            setContent { PreviewTheme { UnderlineTabs(tabs, 4, {}, Modifier.width(240.dp)) } }
            waitForIdle()
            assertThat(onNodeWithText("Plans").getBoundsInRoot().right.value).isAtMost(240f - ShifaSize.S40.value)
        }
}
