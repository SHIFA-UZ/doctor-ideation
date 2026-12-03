package shifa.doctor.ui.profile

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AboutTest {
    @Test
    fun `diagnostics carry the build and environment only`() {
        assertThat(diagnostics("1.0.1 (12)", "android release", "production", "uz-Cyrl", "Asia/Tashkent"))
            .isEqualTo("Shifa Doctor 1.0.1 (12) · android release · production · uz-Cyrl · Asia/Tashkent")
        assertThat(diagnostics("1.0.1 (4)", "ios debug", "demo", "en", null))
            .isEqualTo("Shifa Doctor 1.0.1 (4) · ios debug · demo · en · -")
        assertThat(PRIVACY_URL).isEqualTo("https://shifa.uz/#privacy")
    }

    @Test
    fun `legal pages on shifa_uz open in the app's language, before the fragment`() {
        assertThat(legalUrl(PRIVACY_URL, "en")).isEqualTo("https://shifa.uz/?lang=en#privacy")
        assertThat(legalUrl("https://shifa.uz#terms", "ru")).isEqualTo("https://shifa.uz/?lang=ru#terms")
        assertThat(legalUrl("https://www.shifa.uz/legal?v=2#terms", "uz"))
            .isEqualTo("https://www.shifa.uz/legal?v=2&lang=uz#terms")
        // Already in a language, or another host: as it is.
        assertThat(legalUrl("https://shifa.uz/?lang=ru#privacy", "en")).isEqualTo("https://shifa.uz/?lang=ru#privacy")
        assertThat(legalUrl("https://example.com/licences#x", "en")).isEqualTo("https://example.com/licences#x")
        assertThat(legalUrl("https://notshifa.uz/#privacy", "en")).isEqualTo("https://notshifa.uz/#privacy")
    }
}
