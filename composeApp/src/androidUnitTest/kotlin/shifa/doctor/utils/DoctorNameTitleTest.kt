package shifa.doctor.utils

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import shifa.doctor.registerComposeHost
import shifa.doctor.ui.theme.PreviewTheme

// UIT B147: Ўзбекча showed "Др. мед. Jasur Rakhimov" while every other language keeps the title as written.
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DoctorNameTitleTest {
    @Before
    fun registerHost() = registerComposeHost()

    @Test
    fun `the title is not transliterated in Uzbek Cyrillic`() =
        runComposeUiTest {
            var name = ""
            setContent {
                PreviewTheme {
                    CompositionLocalProvider(LocalUzbekCyrillic provides true) {
                        name = doctorDisplayName("Jasur", "Rakhimov")
                    }
                }
            }
            waitForIdle()
            assertThat(name).isEqualTo("Dr. med. Jasur Rakhimov")
        }
}
