package shifa.doctor.ui.sevara

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import shifa.doctor.data.profile.profileRepository
import shifa.doctor.data.subscription.DoctorFeature
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.agentsAfter
import shifa.doctor.generated.resources.agentsAfterHint
import shifa.doctor.generated.resources.agentsBefore
import shifa.doctor.generated.resources.agentsBeforeHint
import shifa.doctor.generated.resources.agentsBilling
import shifa.doctor.generated.resources.agentsBillingHint
import shifa.doctor.generated.resources.agentsDuring
import shifa.doctor.generated.resources.agentsDuringHint
import shifa.doctor.generated.resources.agentsImaging
import shifa.doctor.generated.resources.agentsImagingHint
import shifa.doctor.generated.resources.agentsInPart
import shifa.doctor.generated.resources.agentsLater
import shifa.doctor.generated.resources.agentsLaterHint
import shifa.doctor.generated.resources.agentsLive
import shifa.doctor.generated.resources.agentsNothingToCheck
import shifa.doctor.generated.resources.agentsReady
import shifa.doctor.generated.resources.agentsReceptionist
import shifa.doctor.generated.resources.agentsReceptionistHint
import shifa.doctor.generated.resources.agentsSevaraRole
import shifa.doctor.generated.resources.agentsSubtitle
import shifa.doctor.generated.resources.agentsTitle
import shifa.doctor.generated.resources.agentsVitals
import shifa.doctor.generated.resources.agentsVitalsHint
import shifa.doctor.generated.resources.agentsWriting
import shifa.doctor.generated.resources.ic_activity_18
import shifa.doctor.generated.resources.ic_image_20
import shifa.doctor.generated.resources.ic_phone_20
import shifa.doctor.generated.resources.ic_sparkles_22
import shifa.doctor.generated.resources.ic_wallet_18
import shifa.doctor.generated.resources.sevaraListening
import shifa.doctor.generated.resources.sevaraTitle
import shifa.doctor.generated.resources.sevaraToCheck
import shifa.doctor.generated.resources.sevaraToCheckFailed
import shifa.doctor.ui.speech.rememberAllowed
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.widgets.ShifaLoadError
import shifa.doctor.ui.widgets.StatusBadge
import shifa.doctor.ui.widgets.StatusTone
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.tr

/**
 * The agents on Shifa Intelligence (AGENTS-01, Sevara design canvas board 4, "home of the agents"): Sevara with her
 * three jobs around the visit and how far each is built, what waits for the doctor's check, and the agents that come
 * later. It shares Home's [SevaraViewModel], so a recording started on Home shows here as "Listening".
 *
 * Not on the board as drawn: the board has a switch per job. Nothing stores such a setting yet, and a switch that
 * does nothing would mislead, so each job shows its state instead.
 */
@Composable
fun AgentsSection(
    onOpenCheck: (Long) -> Unit,
    // SEVARA-03: a recording that waits for its patient, by its id.
    onOpenRecording: (Long) -> Unit = {},
    viewModel: SevaraViewModel = viewModel { SevaraViewModel() },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val me by profileRepository.me.collectAsStateWithLifecycle()
    val allowed = rememberAllowed(DoctorFeature.AiNotes)
    LifecycleResumeEffect(viewModel, allowed) {
        if (allowed) viewModel.refresh()
        onPauseOrDispose {}
    }
    AgentsContent(state, PracticeClock(me?.profile?.timeZone), onOpenCheck, viewModel::refresh, onOpenRecording)
}

/** The section without its ViewModel (previews and screenshot tests draw it). */
@Composable
internal fun AgentsContent(
    state: SevaraUiState,
    clock: PracticeClock,
    onOpenCheck: (Long) -> Unit,
    retry: () -> Unit,
    onOpenRecording: (Long) -> Unit = {},
) = Column(
    Modifier.fillMaxWidth().padding(bottom = ShifaSize.S16),
    verticalArrangement = Arrangement.spacedBy(ShifaSize.S12),
) {
    Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S2)) {
        Text(
            tr(Res.string.agentsTitle),
            Modifier.semantics { heading() },
            style = ShifaTextStyles.sectionHeading(),
            color = ShifaColors.Text.Primary,
        )
        Text(tr(Res.string.agentsSubtitle), style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(ShifaColors.Bg.Surface, ShifaRadius.ControlMd)
            .border(ShifaSize.S2, ShifaColors.Border.Brand, ShifaRadius.ControlMd)
            .padding(ShifaSize.S16),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S12),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ShifaSize.S12),
        ) {
            Box(
                Modifier.size(ShifaSize.S48).background(ShifaColors.Bg.SuccessSubtle, ShifaRadius.Full),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(Res.drawable.ic_sparkles_22), null, tint = ShifaColors.Text.BrandStrong)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
                Text(
                    tr(Res.string.sevaraTitle),
                    Modifier.semantics { heading() },
                    style = ShifaTextStyles.contextName(),
                    color = ShifaColors.Text.Primary,
                )
                Text(
                    tr(Res.string.agentsSevaraRole),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
            }
            StatusBadge(tr(sevaraStatus(state)), tone = StatusTone.Brand)
        }
        SevaraJob(Res.string.agentsBefore, Res.string.agentsBeforeHint, live = true)
        SevaraJob(Res.string.agentsDuring, Res.string.agentsDuringHint, live = true)
        SevaraJob(Res.string.agentsAfter, Res.string.agentsAfterHint, live = false)
        HorizontalDivider(color = ShifaColors.Border.Default)
        Text(
            tr(Res.string.sevaraToCheck),
            Modifier.semantics { heading() },
            style = ShifaTextStyles.legend(),
            color = ShifaColors.Text.Secondary,
        )
        val visits = state.toCheck
        // SEVARA-03: the recordings kept without a patient ("Decide later") wait here too, before the visits.
        val waiting = state.waiting.orEmpty()
        when {
            visits == null && state.toCheckFailed && waiting.isEmpty() ->
                ShifaLoadError(tr(Res.string.sevaraToCheckFailed), retry, compact = true)
            visits.isNullOrEmpty() && waiting.isEmpty() ->
                Text(
                    tr(Res.string.agentsNothingToCheck),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
            else -> {
                waiting.take(TO_CHECK_ROWS).forEach { recording ->
                    RecordingRow(recording, clock) { onOpenRecording(recording.id) }
                }
                visits.orEmpty().take(TO_CHECK_ROWS).forEach { visit ->
                    VisitRow(visit, clock) { onOpenCheck(visit.appointmentId) }
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S2)) {
        Text(tr(Res.string.agentsLater), style = ShifaTextStyles.buttonCompact(), color = ShifaColors.Text.Primary)
        Text(tr(Res.string.agentsLaterHint), style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
    }
    LATER_AGENTS.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(ShifaSize.S12)) {
            pair.forEach { agent -> LaterAgent(agent, Modifier.weight(1f)) }
        }
    }
}

/** What Sevara is doing now, in a word. */
private fun sevaraStatus(state: SevaraUiState): StringResource =
    when {
        state.phase == SevaraPhase.Listening -> Res.string.sevaraListening
        state.writing != null || state.phase == SevaraPhase.Filing -> Res.string.agentsWriting
        else -> Res.string.agentsReady
    }

/** One of Sevara's jobs: what she does there, and whether all of it is built ([live]) or a part. */
@Composable
private fun SevaraJob(
    title: StringResource,
    hint: StringResource,
    live: Boolean,
) {
    HorizontalDivider(color = ShifaColors.Border.Default)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S12)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
            Text(tr(title), style = ShifaTextStyles.buttonCompact(), color = ShifaColors.Text.Primary)
            Text(tr(hint), style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
        }
        StatusBadge(
            tr(if (live) Res.string.agentsLive else Res.string.agentsInPart),
            tone = if (live) StatusTone.Brand else StatusTone.Warn,
        )
    }
}

private class LaterAgentInfo(
    val name: StringResource,
    val hint: StringResource,
    val icon: DrawableResource,
)

private val LATER_AGENTS =
    listOf(
        LaterAgentInfo(Res.string.agentsReceptionist, Res.string.agentsReceptionistHint, Res.drawable.ic_phone_20),
        LaterAgentInfo(Res.string.agentsBilling, Res.string.agentsBillingHint, Res.drawable.ic_wallet_18),
        LaterAgentInfo(Res.string.agentsImaging, Res.string.agentsImagingHint, Res.drawable.ic_image_20),
        LaterAgentInfo(Res.string.agentsVitals, Res.string.agentsVitalsHint, Res.drawable.ic_activity_18),
    )

/** An agent that does not exist yet: named, greyed, not tappable. */
@Composable
private fun LaterAgent(
    agent: LaterAgentInfo,
    modifier: Modifier = Modifier,
) = Row(
    modifier
        .background(ShifaColors.Bg.Canvas, ShifaRadius.ControlMd)
        .border(ShifaSize.S2, ShifaColors.Border.Default, ShifaRadius.ControlMd)
        .padding(ShifaSize.S12),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(ShifaSize.S10),
) {
    Icon(painterResource(agent.icon), null, tint = ShifaColors.Icon.Disabled)
    Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S2)) {
        Text(tr(agent.name), style = ShifaTextStyles.buttonCompact(), color = ShifaColors.Text.Secondary)
        Text(tr(agent.hint), style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Tertiary)
    }
}
