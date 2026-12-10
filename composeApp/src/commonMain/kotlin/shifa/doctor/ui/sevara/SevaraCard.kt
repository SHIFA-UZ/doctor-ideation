package shifa.doctor.ui.sevara

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import shifa.doctor.data.model.VisitToCheck
import shifa.doctor.data.model.WaitingRecording
import shifa.doctor.data.profile.profileRepository
import shifa.doctor.data.subscription.DoctorFeature
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.agentsWriting
import shifa.doctor.generated.resources.aiNotesNeedPro
import shifa.doctor.generated.resources.discard
import shifa.doctor.generated.resources.ic_chev_r_16
import shifa.doctor.generated.resources.ic_clipboard_18
import shifa.doctor.generated.resources.ic_lock_16
import shifa.doctor.generated.resources.ic_mic_16
import shifa.doctor.generated.resources.ic_mic_18
import shifa.doctor.generated.resources.ic_sparkles_18
import shifa.doctor.generated.resources.ic_user_16
import shifa.doctor.generated.resources.intelDiscardRecording
import shifa.doctor.generated.resources.keepRecording
import shifa.doctor.generated.resources.patient
import shifa.doctor.generated.resources.retry
import shifa.doctor.generated.resources.sevaraChoosePatient
import shifa.doctor.generated.resources.sevaraConsent
import shifa.doctor.generated.resources.sevaraDecideLater
import shifa.doctor.generated.resources.sevaraFiling
import shifa.doctor.generated.resources.sevaraKeeping
import shifa.doctor.generated.resources.sevaraKeptFor
import shifa.doctor.generated.resources.sevaraListening
import shifa.doctor.generated.resources.sevaraListeningHint
import shifa.doctor.generated.resources.sevaraOpenVisit
import shifa.doctor.generated.resources.sevaraRecordVisit
import shifa.doctor.generated.resources.sevaraStop
import shifa.doctor.generated.resources.sevaraSubtitle
import shifa.doctor.generated.resources.sevaraTitle
import shifa.doctor.generated.resources.sevaraToCheck
import shifa.doctor.generated.resources.sevaraToCheckFailed
import shifa.doctor.generated.resources.sevaraWaitingFailed
import shifa.doctor.generated.resources.sevaraWaitingTitle
import shifa.doctor.generated.resources.sevaraWaitingTranscribing
import shifa.doctor.generated.resources.sevaraWhoseVisit
import shifa.doctor.generated.resources.sevaraWhoseVisitHint
import shifa.doctor.generated.resources.sevaraWriting
import shifa.doctor.generated.resources.twinFactsToConfirm
import shifa.doctor.ui.calendar.longDate
import shifa.doctor.ui.emailcode.codeBanner
import shifa.doctor.ui.patients.CreatePatientSheet
import shifa.doctor.ui.patients.PatientPickerSheet
import shifa.doctor.ui.patients.matching
import shifa.doctor.ui.profile.ProfileSheet
import shifa.doctor.ui.speech.Wave
import shifa.doctor.ui.speech.rememberAllowed
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaShadow
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.widgets.DialogTone
import shifa.doctor.ui.widgets.PressVariant
import shifa.doctor.ui.widgets.ShifaCheckboxRow
import shifa.doctor.ui.widgets.ShifaDialogSheet
import shifa.doctor.ui.widgets.ShifaLink
import shifa.doctor.ui.widgets.ShifaLoadError
import shifa.doctor.ui.widgets.ShifaPrimaryButton
import shifa.doctor.ui.widgets.ShifaSecondaryButton
import shifa.doctor.ui.widgets.ShifaSpinner
import shifa.doctor.ui.widgets.ShifaTertiaryButton
import shifa.doctor.ui.widgets.pressable
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.VoiceRecorder
import shifa.doctor.utils.displayTime
import shifa.doctor.utils.rememberMicPermission
import shifa.doctor.utils.rememberVoiceRecorder
import shifa.doctor.utils.tr

/**
 * The shell's recorder for Sevara. It outlives Home, so a recording goes on while the doctor opens a record or the
 * calendar; without the shell (previews) the card makes its own.
 */
val LocalSevaraRecorder = staticCompositionLocalOf<VoiceRecorder?> { null }

class SevaraActions(
    val record: () -> Unit = {},
    val consent: (Boolean) -> Unit = {},
    val stop: () -> Unit = {},
    val askDiscard: () -> Unit = {},
    val choose: () -> Unit = {},
    // SEVARA-03: the recording is kept without a patient and named later.
    val later: () -> Unit = {},
    val retry: () -> Unit = {},
    val openVisit: (Long) -> Unit = {},
    // CHECK-01: a visit to check, on its record page (facts to confirm, notes, transcript).
    val openCheck: (Long) -> Unit = {},
    // SEVARA-03: a recording that waits for its patient, on its page (the transcript, choose the patient, delete).
    val openRecording: (Long) -> Unit = {},
    val refresh: () -> Unit = {},
    val dismissBanner: () -> Unit = {},
)

/**
 * Sevara on Home (SEVARA-01, design board "1 Home, your board, with Sevara added"): "Record a visit" without an
 * appointment, the question whose visit it was, and the visits whose facts wait for the doctor's check. Doctors only;
 * without the AI notes plan the button is locked, as in a visit.
 *
 * SEVARA-03: the question can be answered with a patient who is not in the list yet (the picker's "New patient") or
 * left for later ("Decide later", the board's third answer); a recording left for later is listed under "To check".
 */
@Composable
fun SevaraCard(
    onOpenVisit: (Long) -> Unit,
    // CHECK-01: a visit to check, by its id.
    onOpenCheck: (Long) -> Unit = onOpenVisit,
    // SEVARA-03: a recording that waits for its patient, by its id.
    onOpenRecording: (Long) -> Unit = {},
    viewModel: SevaraViewModel = viewModel { SevaraViewModel() },
) {
    val allowed = rememberAllowed(DoctorFeature.AiNotes)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recorder = LocalSevaraRecorder.current ?: rememberVoiceRecorder()
    val askMic = rememberMicPermission { granted -> if (granted) viewModel.start(recorder) else viewModel.denied() }
    val me by profileRepository.me.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel, allowed) {
        if (allowed) viewModel.refresh()
        onPauseOrDispose {}
    }
    SevaraCardContent(
        state,
        allowed,
        PracticeClock(me?.profile?.timeZone),
        SevaraActions(
            record = askMic,
            consent = viewModel::consent,
            stop = { viewModel.stop(recorder) },
            askDiscard = { viewModel.askDiscard(true) },
            choose = { viewModel.picking(true) },
            later = viewModel::later,
            retry = viewModel::retry,
            openVisit = onOpenVisit,
            openCheck = onOpenCheck,
            openRecording = onOpenRecording,
            refresh = viewModel::refresh,
            dismissBanner = viewModel::dismissBanner,
        ),
    )
    if (state.picking) {
        PatientPickerSheet(
            tr(Res.string.sevaraWhoseVisit),
            state.patients?.matching(state.query),
            state.patientsError,
            state.query,
            viewModel::query,
            viewModel::pick,
            viewModel::loadPatients,
            { viewModel.picking(false) },
            // SEVARA-03: a walk-in who was never here is made from the picker, as in booking.
            onNew = viewModel::newPatient,
        )
    }
    // The stateful create sheet lives here, over the picker; the new patient gets the recording at once.
    state.creating?.let { opened ->
        CreatePatientSheet(opened, viewModel::patientCreated, viewModel::closeCreating)
    }
    if (state.askDiscard) {
        val close = { viewModel.askDiscard(false) }
        ProfileSheet(close) {
            ShifaDialogSheet(
                tr(Res.string.intelDiscardRecording),
                tr(Res.string.discard),
                { viewModel.discard(recorder) },
                tone = DialogTone.Destructive,
                cancelText = tr(Res.string.keepRecording),
                onCancel = close,
            )
        }
    }
}

/** The card without its ViewModel (previews and screenshot tests draw it). */
@Composable
internal fun SevaraCardContent(
    state: SevaraUiState,
    allowed: Boolean,
    clock: PracticeClock,
    actions: SevaraActions,
) = Column(
    Modifier
        .fillMaxWidth()
        .dropShadow(ShifaRadius.ControlLg, ShifaShadow.Card)
        .background(ShifaColors.Bg.Surface, ShifaRadius.ControlLg)
        .padding(ShifaSize.S16),
    verticalArrangement = Arrangement.spacedBy(ShifaSize.S12),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S12)) {
        Box(
            Modifier.size(ShifaSize.S36).background(ShifaColors.Bg.SuccessSubtle, ShifaRadius.ControlMd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(Res.drawable.ic_sparkles_18), null, tint = ShifaColors.Text.BrandStrong)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ShifaSize.S2)) {
            Text(
                tr(Res.string.sevaraTitle),
                Modifier.semantics { heading() },
                style = ShifaTextStyles.sectionHeading(),
                color = ShifaColors.Text.Primary,
            )
            Text(
                tr(Res.string.sevaraSubtitle),
                style = ShifaTextStyles.metaSmall(),
                color = ShifaColors.Text.Secondary,
            )
        }
    }
    codeBanner(state.banner, actions.dismissBanner)?.invoke()
    when {
        !allowed ->
            ShifaSecondaryButton(
                tr(Res.string.aiNotesNeedPro),
                {},
                Modifier.fillMaxWidth(),
                icon = Res.drawable.ic_lock_16,
                enabled = false,
            )
        state.phase == SevaraPhase.Listening -> Listening(state, actions)
        state.phase == SevaraPhase.Naming -> Naming(state, actions)
        state.phase == SevaraPhase.Filing ->
            Working(
                state.patientName?.let { tr(Res.string.sevaraFiling, it) } ?: tr(Res.string.sevaraKeeping),
            )
        else ->
            ShifaPrimaryButton(
                tr(Res.string.sevaraRecordVisit),
                actions.record,
                Modifier.fillMaxWidth(),
                icon = Res.drawable.ic_mic_16,
            )
    }
    state.writing?.let { writing ->
        Working(tr(Res.string.sevaraWriting, writing.patientName ?: tr(Res.string.patient))) {
            ShifaLink(tr(Res.string.sevaraOpenVisit), { actions.openVisit(writing.appointmentId) })
        }
    }
    if (allowed) ToCheck(state, clock, actions)
}

/** The running recording: the microphone's wave and the time, the patient's agreement, stop or discard. */
@Composable
private fun Listening(
    state: SevaraUiState,
    actions: SevaraActions,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(ShifaColors.Bg.Canvas, ShifaRadius.ControlMd)
            .padding(horizontal = ShifaSize.S12, vertical = ShifaSize.S8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ShifaSize.S10),
    ) {
        Icon(painterResource(Res.drawable.ic_mic_18), null, tint = ShifaColors.Text.BrandStrong)
        Text(
            tr(Res.string.sevaraListening),
            style = ShifaTextStyles.buttonCompact(),
            color = ShifaColors.Text.Primary,
        )
        Wave(state.level, Modifier.weight(1f).height(ShifaSize.S28))
        Text(
            "${state.seconds / 60}:${(state.seconds % 60).toString().padStart(2, '0')}",
            style = ShifaTextStyles.metaSmall(),
            color = ShifaColors.Text.Secondary,
        )
    }
    ShifaCheckboxRow(
        tr(Res.string.sevaraConsent),
        if (state.consent) ToggleableState.On else ToggleableState.Off,
        { actions.consent(!state.consent) },
        Modifier.fillMaxWidth(),
    )
    ShifaPrimaryButton(
        tr(Res.string.sevaraStop),
        actions.stop,
        Modifier.fillMaxWidth(),
        enabled = state.canStop,
    )
    ShifaTertiaryButton(tr(Res.string.discard), actions.askDiscard, Modifier.fillMaxWidth(), destructive = true)
    Text(
        tr(Res.string.sevaraListeningHint),
        style = ShifaTextStyles.metaSmall(),
        color = ShifaColors.Text.Secondary,
    )
}

/** The finished recording waits for its patient; after a failed send, for another try with the patient chosen. */
@Composable
private fun Naming(
    state: SevaraUiState,
    actions: SevaraActions,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
    if (state.failed) {
        Text(
            tr(Res.string.sevaraKeptFor, state.patientName ?: tr(Res.string.patient)),
            style = ShifaTextStyles.dialogBody(),
            color = ShifaColors.Text.Primary,
        )
        ShifaPrimaryButton(tr(Res.string.retry), actions.retry, Modifier.fillMaxWidth())
    } else {
        Text(
            tr(Res.string.sevaraWhoseVisit),
            style = ShifaTextStyles.contextName(),
            color = ShifaColors.Text.Primary,
        )
        Text(
            tr(Res.string.sevaraWhoseVisitHint),
            style = ShifaTextStyles.metaSmall(),
            color = ShifaColors.Text.Secondary,
        )
        ShifaPrimaryButton(
            tr(Res.string.sevaraChoosePatient),
            actions.choose,
            Modifier.fillMaxWidth(),
            icon = Res.drawable.ic_user_16,
        )
        ShifaSecondaryButton(tr(Res.string.sevaraDecideLater), actions.later, Modifier.fillMaxWidth())
    }
    ShifaTertiaryButton(tr(Res.string.discard), actions.askDiscard, Modifier.fillMaxWidth(), destructive = true)
}

/** Something is on its way (the recording to the backend, the notes from the scribe), with an optional link. */
@Composable
private fun Working(
    text: String,
    trailing: (@Composable () -> Unit)? = null,
) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
    ShifaSpinner(ShifaColors.Text.BrandStrong)
    Text(text, Modifier.weight(1f), style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
    trailing?.invoke()
}

/**
 * "To check": the recordings that wait for their patient (SEVARA-03), then the visits whose facts Sevara found and the
 * doctor has not checked; nothing when there are none.
 */
@Composable
private fun ToCheck(
    state: SevaraUiState,
    clock: PracticeClock,
    actions: SevaraActions,
) {
    val visits = state.toCheck
    val waiting = state.waiting.orEmpty()
    when {
        visits == null && state.toCheckFailed && waiting.isEmpty() ->
            ShifaLoadError(tr(Res.string.sevaraToCheckFailed), actions.refresh, compact = true)
        visits.isNullOrEmpty() && waiting.isEmpty() -> Unit
        else ->
            Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
                Text(
                    tr(Res.string.sevaraToCheck),
                    Modifier.semantics { heading() },
                    style = ShifaTextStyles.legend(),
                    color = ShifaColors.Text.Secondary,
                )
                waiting.take(TO_CHECK_ROWS).forEach { recording ->
                    RecordingRow(recording, clock) { actions.openRecording(recording.id) }
                }
                visits.orEmpty().take(TO_CHECK_ROWS).forEach { visit ->
                    VisitRow(visit, clock) { actions.openCheck(visit.appointmentId) }
                }
            }
    }
}

@Composable
internal fun VisitRow(
    visit: VisitToCheck,
    clock: PracticeClock,
    onClick: () -> Unit,
) {
    val name = visit.patientName?.takeIf { it.isNotBlank() } ?: tr(Res.string.patient)
    val day = PracticeClock.parseInstant(visit.startAt)?.let { clock.local(it).date }
    val facts = tr(Res.string.twinFactsToConfirm, visit.factCount)
    val meta = day?.let { "$facts · ${longDate(it)}" } ?: facts
    CheckRow(Res.drawable.ic_clipboard_18, name, meta, onClick)
}

/**
 * SEVARA-03: a recording that has no notes yet: whose it is (a visit's recording has its patient; one stopped with
 * "Decide later" has none yet), when it was made and what it waits for ("Choose the patient", that Sevara is still
 * writing it down or writing its notes, or that she could not).
 */
@Composable
internal fun RecordingRow(
    recording: WaitingRecording,
    clock: PracticeClock,
    onClick: () -> Unit,
) {
    val made = PracticeClock.parseInstant(recording.recordedAt)?.let { clock.local(it) }
    val waitsFor =
        tr(
            when {
                recording.ready -> Res.string.sevaraChoosePatient
                recording.transcribing -> Res.string.sevaraWaitingTranscribing
                recording.writing -> Res.string.agentsWriting
                else -> Res.string.sevaraWaitingFailed
            },
        )
    val meta = made?.let { "${longDate(it.date)} · ${displayTime(it.time)} · $waitsFor" } ?: waitsFor
    val name = recording.patientName?.takeIf { it.isNotBlank() } ?: tr(Res.string.sevaraWaitingTitle)
    CheckRow(Res.drawable.ic_mic_18, name, meta, onClick)
}

/** One row of "To check": an icon, whose or what it is, and what waits there. */
@Composable
private fun CheckRow(
    icon: DrawableResource,
    name: String,
    meta: String,
    onClick: () -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .pressable(onClick, PressVariant.Tile)
        .clearAndSetSemantics { contentDescription = "$name, $meta" }
        .padding(ShifaSize.S12),
    horizontalArrangement = Arrangement.spacedBy(ShifaSize.S12),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(
        Modifier.size(ShifaSize.S36).background(ShifaColors.Bg.SuccessSubtle, ShifaRadius.ControlMd),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = ShifaColors.Text.BrandStrong)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ShifaSize.S2)) {
        Text(
            name,
            style = ShifaTextStyles.buttonCompact(),
            color = ShifaColors.Text.Primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            meta,
            style = ShifaTextStyles.metaSmall(),
            color = ShifaColors.Text.Secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Icon(painterResource(Res.drawable.ic_chev_r_16), null, tint = ShifaColors.Text.Tertiary)
}

internal const val TO_CHECK_ROWS = 5
