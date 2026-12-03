package shifa.doctor.ui.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.cancel
import shifa.doctor.registerComposeHost
import shifa.doctor.ui.theme.PreviewTheme

// Flow 01/19 §3: the shell's toast goes by itself, unless it carries a request id for support.
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShellNoticeToastTest {
    @Before
    fun registerHost() = registerComposeHost()

    @After
    fun clear() {
        ShellNotice.pending.value = null
    }

    private fun shownFor(
        notice: Notice,
        ms: Long,
    ): Notice? {
        var left: Notice? = null
        runComposeUiTest {
            mainClock.autoAdvance = false
            ShellNotice.pending.value = notice
            setContent { PreviewTheme { ShellNoticeToast() } }
            mainClock.advanceTimeBy(ms)
            left = ShellNotice.pending.value
        }
        return left
    }

    @Test
    fun `a success notice goes after four seconds`() {
        val saved = Notice(Res.string.cancel, success = true)
        assertThat(shownFor(saved, 3_800)).isEqualTo(saved)
        assertThat(shownFor(saved, 4_200)).isNull()
    }

    @Test
    fun `a warning stays six seconds`() {
        val warning = Notice(Res.string.cancel)
        assertThat(shownFor(warning, 5_800)).isEqualTo(warning)
        assertThat(shownFor(warning, 6_200)).isNull()
    }

    @Test
    fun `a notice with a request id stays until closed`() {
        val failed = Notice(Res.string.cancel, requestId = "req-1")
        assertThat(shownFor(failed, 30_000)).isEqualTo(failed)
    }
}
