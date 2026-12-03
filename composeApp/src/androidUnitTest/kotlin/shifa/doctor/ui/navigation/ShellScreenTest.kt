package shifa.doctor.ui.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import shifa.doctor.data.tracking.TrackScreen
import shifa.doctor.data.tracking.trackName
import shifa.doctor.ui.profile.ProfileSection

class ShellScreenTest {
    private fun on(
        tab: ShellTab,
        vararg pushed: ShellRoute,
    ) = ShellUiState(tab = tab, stacks = mapOf(tab to listOf(ShellRoute.Root(tab)) + pushed))

    @Test
    fun `each tab's root is the tab's screen`() {
        ShellTab.entries.forEach { assertThat(shellScreen(ShellUiState(tab = it))?.id).isEqualTo(it.key) }
    }

    @Test
    fun `the topmost screen counts, not More over it, nor the route's data`() {
        val patient = on(ShellTab.Patients, ShellRoute.Patient(7))
        assertThat(shellScreen(patient)).isEqualTo(TrackScreen.Patient)
        assertThat(shellScreen(patient.copy(moreOpen = true))).isEqualTo(TrackScreen.Patient)
        assertThat(shellScreen(on(ShellTab.Home, ShellRoute.Search(1)))).isEqualTo(TrackScreen.PatientSearch)
        assertThat(shellScreen(on(ShellTab.Profile, ShellRoute.Reports))).isEqualTo(TrackScreen.Reports)
    }

    @Test
    fun `Shifa Intelligence and a screen opened over it`() {
        val over = on(ShellTab.Patients, ShellRoute.Patient(7)).copy(intelligence = true)
        assertThat(shellScreen(over)).isEqualTo(TrackScreen.Intelligence)
        val document = over.copy(overIntelligence = listOf(ShellRoute.Document(7, 3, "Blood test")))
        assertThat(shellScreen(document)).isEqualTo(TrackScreen.Document)
    }

    @Test
    fun `each profile section has its own screen, the debug menu none`() {
        ProfileSection.entries.forEach {
            assertThat(
                shellScreen(on(ShellTab.Profile, ShellRoute.Profile(it)))?.id,
            ).isEqualTo("profile_${it.trackName()}")
        }
        assertThat(shellScreen(on(ShellTab.Profile, ShellRoute.Debug))).isNull()
    }

    @Test
    fun `a closed screen loses its saved state, a screen still on another tab's stack keeps it`() {
        val pushed = on(ShellTab.Profile, ShellRoute.Language)
        val elsewhere = ShellUiState(tab = ShellTab.Chat, stacks = pushed.stacks)
        // Profile → Language kept while Chat is shown (flow 01/16 §5).
        assertThat(pushed.liveKeys() - elsewhere.liveKeys()).isEmpty()
        // Back from Language: its state goes, so Language opened again starts at the top.
        assertThat(
            pushed.liveKeys() - on(ShellTab.Profile).liveKeys(),
        ).containsExactly("profile/2/${ShellRoute.Language}")
        val overIntelligence = pushed.copy(intelligence = true, overIntelligence = listOf(ShellRoute.Debug))
        assertThat(overIntelligence.liveKeys() - pushed.liveKeys())
            .containsExactly("intelligence", "intelligence/1/${ShellRoute.Debug}")
    }
}
