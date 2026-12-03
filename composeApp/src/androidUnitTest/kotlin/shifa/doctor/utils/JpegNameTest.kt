package shifa.doctor.utils

import com.google.common.truth.Truth.assertThat
import kotlinx.datetime.LocalDateTime
import org.junit.Test

class JpegNameTest {
    private val now = LocalDateTime(2026, 12, 3, 9, 30, 5)

    @Test
    fun `a picked photo keeps its file name as JPEG, one without a real name is photo and the time`() {
        assertThat(jpegName("ECG_2026-12-01.png")).isEqualTo("ECG_2026-12-01.jpg")
        assertThat(jpegName("IMG_0042")).isEqualTo("IMG_0042.jpg") // iOS suggestedName has no extension
        assertThat(jpegName("x-ray.final.heic")).isEqualTo("x-ray.final.jpg")
        assertThat(jpegName("Screenshot 2026-12-01 at 10.15.32")).isEqualTo("Screenshot 2026-12-01 at 10.15.32.jpg")
        assertThat(jpegName("scan.JPEG")).isEqualTo("scan.jpg")
        assertThat(jpegName(null, now)).isEqualTo("photo_20261203_093005.jpg")
        assertThat(jpegName("  ", now)).isEqualTo("photo_20261203_093005.jpg")
        assertThat(jpegName(".jpg", now)).isEqualTo("photo_20261203_093005.jpg")
        // Android's photo picker hides the file name and gives the media id.
        assertThat(jpegName("26", now)).isEqualTo("photo_20261203_093005.jpg")
        assertThat(jpegName("26.jpg", now)).isEqualTo("photo_20261203_093005.jpg")
    }
}
