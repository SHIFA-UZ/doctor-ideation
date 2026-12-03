package shifa.doctor.utils

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class JpegNameTest {
    @Test
    fun `a picked photo keeps its file name as JPEG, a capture without one is photo jpg`() {
        assertThat(jpegName("ECG_2026-12-01.png")).isEqualTo("ECG_2026-12-01.jpg")
        assertThat(jpegName("IMG_0042")).isEqualTo("IMG_0042.jpg") // iOS suggestedName has no extension
        assertThat(jpegName("x-ray.final.heic")).isEqualTo("x-ray.final.jpg")
        assertThat(jpegName("Screenshot 2026-12-01 at 10.15.32")).isEqualTo("Screenshot 2026-12-01 at 10.15.32.jpg")
        assertThat(jpegName("scan.JPEG")).isEqualTo("scan.jpg")
        assertThat(jpegName(null)).isEqualTo("photo.jpg")
        assertThat(jpegName("  ")).isEqualTo("photo.jpg")
        assertThat(jpegName(".jpg")).isEqualTo("photo.jpg")
    }
}
