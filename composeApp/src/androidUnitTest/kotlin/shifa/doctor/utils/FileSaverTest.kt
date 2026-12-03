package shifa.doctor.utils

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FileSaverTest {
    @Test
    fun `a saved file answers with its name, never the content URI`() {
        val saver = FileSaver().apply { setContext(RuntimeEnvironment.getApplication()) }
        assertThat(saver.saveFile("shifa-doctor-data.json", "{}".encodeToByteArray()).getOrThrow())
            .isEqualTo("shifa-doctor-data.json")
    }
}
