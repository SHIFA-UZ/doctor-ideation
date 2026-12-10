package shifa.doctor.ui.sevara

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import shifa.doctor.data.api.requestId
import shifa.doctor.data.api.toUserMessage
import shifa.doctor.data.consultation.ConsultationRepository
import shifa.doctor.data.consultation.consultationRepository
import shifa.doctor.data.model.ApiException
import shifa.doctor.data.model.Patient
import shifa.doctor.data.model.PatientOption
import shifa.doctor.data.model.WaitingRecording
import shifa.doctor.data.patients.PatientsRepository
import shifa.doctor.data.patients.patientsRepository
import shifa.doctor.data.profile.profileRepository
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.aiNotesNeedPro
import shifa.doctor.generated.resources.cancel
import shifa.doctor.generated.resources.delete
import shifa.doctor.generated.resources.durationMinutes
import shifa.doctor.generated.resources.failedToLoadPatients
import shifa.doctor.generated.resources.ic_user_16
import shifa.doctor.generated.resources.patient
import shifa.doctor.generated.resources.retry
import shifa.doctor.generated.resources.sevaraAssignFailed
import shifa.doctor.generated.resources.sevaraAssignedReady
import shifa.doctor.generated.resources.sevaraCheckNotes
import shifa.doctor.generated.resources.sevaraChoosePatient
import shifa.doctor.generated.resources.sevaraDeleteRecording
import shifa.doctor.generated.resources.sevaraDeleteRecordingBody
import shifa.doctor.generated.resources.sevaraDeleteRecordingFailed
import shifa.doctor.generated.resources.sevaraDeleteRecordingQuestion
import shifa.doctor.generated.resources.sevaraOpenVisit
import shifa.doctor.generated.resources.sevaraRecordingTitle
import shifa.doctor.generated.resources.sevaraRetryFailed
import shifa.doctor.generated.resources.sevaraStillWriting
import shifa.doctor.generated.resources.sevaraWaitingFailed
import shifa.doctor.generated.resources.sevaraWaitingFailedHint
import shifa.doctor.generated.resources.sevaraWaitingHint
import shifa.doctor.generated.resources.sevaraWaitingLoadFailed
import shifa.doctor.generated.resources.sevaraWaitingLostHint
import shifa.doctor.generated.resources.sevaraWaitingTitle
import shifa.doctor.generated.resources.sevaraWaitingTranscribing
import shifa.doctor.generated.resources.sevaraWaitingTranscribingHint
import shifa.doctor.generated.resources.sevaraWaitingTranscriptHint
import shifa.doctor.generated.resources.sevaraWhoseVisit
import shifa.doctor.generated.resources.sevaraWriting
import shifa.doctor.generated.resources.visitRecordTranscript
import shifa.doctor.ui.calendar.longDate
import shifa.doctor.ui.emailcode.CodeBanner
import shifa.doctor.ui.emailcode.codeBanner
import shifa.doctor.ui.patients.CreatePatientSheet
import shifa.doctor.ui.patients.PatientPickerSheet
import shifa.doctor.ui.patients.matching
import shifa.doctor.ui.profile.ProfileSheet
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaSpacing
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.widgets.DialogTone
import shifa.doctor.ui.widgets.ShifaDialogSheet
import shifa.doctor.ui.widgets.ShifaLoadError
import shifa.doctor.ui.widgets.ShifaPrimaryButton
import shifa.doctor.ui.widgets.ShifaSecondaryButton
import shifa.doctor.ui.widgets.ShifaSkeleton
import shifa.doctor.ui.widgets.ShifaSpinner
import shifa.doctor.ui.widgets.ShifaSubHeader
import shifa.doctor.ui.widgets.ShifaTertiaryButton
import shifa.doctor.ui.widgets.StatusBadge
import shifa.doctor.ui.widgets.StatusTone
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.currentInstant
import shifa.doctor.utils.displayTime
import shifa.doctor.utils.tr
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@Stable
data class WaitingRecordingUiState(
    // The recording with its transcript; null until read.
    val recording: WaitingRecording? = null,
    // It could not be read at all.
    val error: CodeBanner? = null,
    // Deleted: the page closes.
    val gone: Boolean = false,
    // Whose visit it was: the picker, its list, its error and its search; "New patient" opens the create sheet.
    val picking: Boolean = false,
    val patients: List<PatientOption>? = null,
    val patientsError: CodeBanner? = null,
    val query: String = "",
    val creating: Long? = null,
    val assigning: Boolean = false,
    // "Try again" on a recording Sevara's own tries could not write down (its audio is still kept).
    val retrying: Boolean = false,
    val askDelete: Boolean = false,
    val deleting: Boolean = false,
    // Filed: the visit Sevara writes the notes for now, and whether they are there.
    val filed: SevaraWriting? = null,
    val notesReady: Boolean = false,
    val banner: CodeBanner? = null,
) {
    /** The doctor can name the patient: the recording is written down and not filed yet. */
    val canAssign: Boolean get() = recording?.ready == true && filed == null && !assigning && !deleting

    /** A waiting recording can be deleted in any state, as long as it is not filed or on its way there. */
    val canDelete: Boolean get() = recording != null && filed == null && !assigning && !deleting && !retrying

    /** Sevara's own tries are used up and the audio is still kept: the doctor can start another. */
    val canRetry: Boolean get() = recording?.failed == true && recording.canRetry && !retrying && !deleting
}

/**
 * A recording that waits for its patient (SEVARA-03): made with Sevara and stopped with "Decide later". The doctor
 * reads what was said, then says whose visit it was (a patient from the list, or a new one) or deletes it. Naming the
 * patient files it: the backend uses or opens the visit of the day it was recorded and Sevara writes the notes and
 * the facts, which then wait under "To check" like any recorded visit.
 *
 * A recording is never given up: the backend keeps its audio until the text exists and tries again by itself; when
 * its own tries are used up the doctor gets "Try again" here. Only the doctor deletes a waiting recording.
 *
 * The same page shows a recording that already has its visit (made in a visit, or filed for a patient at once) for
 * as long as it has no notes: under the patient's name, while Sevara writes it down or writes its notes, and with
 * "Try again" when she could not. Nothing is asked there; when its notes exist the page leads on to checking them.
 */
class WaitingRecordingViewModel(
    private val recordingId: Long,
    private val consultation: ConsultationRepository = consultationRepository,
    private val patientsRepo: PatientsRepository = patientsRepository,
    private val now: () -> Instant = ::currentInstant,
) : ViewModel() {
    private val _state = MutableStateFlow(WaitingRecordingUiState())
    val state: StateFlow<WaitingRecordingUiState> = _state.asStateFlow()

    private var reading: Job? = null
    private var patientsLoad: Job? = null

    /**
     * The recording, read now and then every [POLL] while a step is still in work ([READS] reads at most), so the
     * transcript appears without leaving the page. A failed re-read keeps what shows. A recording of a visit that
     * was in work and is no longer found has its notes: it left the list, and the page leads on to checking them.
     */
    fun load() {
        reading?.cancel()
        _state.update { it.copy(error = null) }
        reading =
            viewModelScope.launch {
                var reads = 0
                do {
                    if (reads > 0) delay(POLL)
                    reads++
                    val read = consultation.waitingRecording(recordingId)
                    read.fold(
                        { recording -> _state.update { it.copy(recording = recording) } },
                        { e ->
                            val known = _state.value.recording
                            val visit = known?.appointmentId
                            if (e is ApiException.NotFound && known != null && visit != null) {
                                _state.update {
                                    it.copy(
                                        filed = it.filed ?: SevaraWriting(visit, known.patientName),
                                        notesReady = true,
                                    )
                                }
                            } else {
                                val banner =
                                    CodeBanner(
                                        e.toUserMessage(Res.string.sevaraWaitingLoadFailed),
                                        requestId = e.requestId,
                                    )
                                _state.update { s -> s.copy(error = banner.takeIf { s.recording == null }) }
                            }
                        },
                    )
                } while (read.getOrNull()?.inWork == true && reads < READS)
            }
    }

    /** "Choose the patient", or the picker closed without a choice. */
    fun picking(open: Boolean) {
        _state.update { it.copy(picking = open && it.canAssign, query = "") }
        if (_state.value.picking) loadPatients()
    }

    /** Everyone the doctor can book (the patient may be new to this doctor), read once. */
    fun loadPatients() {
        if (patientsLoad?.isActive == true || _state.value.patients != null) return
        _state.update { it.copy(patientsError = null) }
        patientsLoad =
            viewModelScope.launch {
                patientsRepo.forAssignment().fold(
                    { list -> _state.update { it.copy(patients = list) } },
                    { e ->
                        val banner =
                            CodeBanner(e.toUserMessage(Res.string.failedToLoadPatients), requestId = e.requestId)
                        _state.update { it.copy(patientsError = banner) }
                    },
                )
            }
    }

    fun query(text: String) = _state.update { it.copy(query = text) }

    /** "New patient" in the picker; the create sheet opens over it. */
    fun newPatient() = _state.update { if (it.canAssign) it.copy(creating = now().toEpochMilliseconds()) else it }

    fun closeCreating() = _state.update { it.copy(creating = null) }

    /** The patient made from the picker gets the recording. */
    fun patientCreated(patient: Patient) {
        _state.update { it.copy(creating = null) }
        pick(PatientOption(patient.id, patient.name, patient.photoUrl))
    }

    /**
     * The doctor's answer: the recording is filed for this patient. Sent again after a failure, the backend answers
     * with the same visit, so a second try never opens a second one.
     */
    fun pick(patient: PatientOption) {
        val patientId = patient.id ?: return
        if (!_state.value.canAssign) return
        _state.update { it.copy(assigning = true, picking = false, creating = null, query = "", banner = null) }
        viewModelScope.launch {
            consultation.assignRecording(recordingId, patientId).fold(
                { visit ->
                    _state.update {
                        it.copy(assigning = false, filed = SevaraWriting(visit.appointmentId, patient.name))
                    }
                    follow(visit.appointmentId)
                },
                { e ->
                    val text =
                        if (e is ApiException.Forbidden) Res.string.aiNotesNeedPro else Res.string.sevaraAssignFailed
                    _state.update { it.copy(assigning = false, banner = CodeBanner(text, requestId = e.requestId)) }
                },
            )
        }
    }

    /** The scribe is followed until its note is there ([WRITE_WAIT] at most); then the visit can be checked. */
    private fun follow(appointmentId: Long) {
        viewModelScope.launch {
            var ready = false
            consultation.scribeUpdates(appointmentId, POLL, WRITE_WAIT).collect {
                ready = it.getOrNull()?.hasScribeNote == true
            }
            _state.update {
                if (ready) {
                    it.copy(notesReady = true)
                } else {
                    it.copy(banner = CodeBanner(Res.string.sevaraStillWriting, error = false))
                }
            }
        }
    }

    /**
     * "Try again": the kept audio goes to the speech service once more, and the page waits for the text as after
     * the first send. A try that could not be started leaves everything as it was.
     */
    fun retry() {
        if (!_state.value.canRetry) return
        _state.update { it.copy(retrying = true, banner = null) }
        viewModelScope.launch {
            consultation.retryRecording(recordingId).fold(
                { recording ->
                    _state.update { it.copy(retrying = false, recording = recording) }
                    load()
                },
                { e ->
                    _state.update {
                        it.copy(
                            retrying = false,
                            banner = CodeBanner(Res.string.sevaraRetryFailed, requestId = e.requestId),
                        )
                    }
                },
            )
        }
    }

    fun askDelete(ask: Boolean) = _state.update { it.copy(askDelete = ask && it.canDelete) }

    /** The recording's text is deleted for good; one that is already gone counts as deleted. */
    fun delete() {
        if (!_state.value.canDelete) return
        _state.update { it.copy(deleting = true, askDelete = false, banner = null) }
        viewModelScope.launch {
            val result = consultation.deleteRecording(recordingId)
            val e = result.exceptionOrNull()
            _state.update {
                if (e == null || e is ApiException.NotFound) {
                    it.copy(deleting = false, gone = true)
                } else {
                    it.copy(
                        deleting = false,
                        banner = CodeBanner(Res.string.sevaraDeleteRecordingFailed, requestId = e.requestId),
                    )
                }
            }
        }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }
}

class WaitingRecordingActions(
    val retry: () -> Unit = {},
    val choose: () -> Unit = {},
    // "Try again" on a recording that could not be written down.
    val tryAgain: () -> Unit = {},
    val askDelete: () -> Unit = {},
    val dismissBanner: () -> Unit = {},
    // The filed recording's visit: its own screen while Sevara writes, its record page once the notes are there.
    val openVisit: (Long) -> Unit = {},
    val openCheck: (Long) -> Unit = {},
)

@Composable
fun WaitingRecordingScreen(
    recordingId: Long,
    onBack: () -> Unit,
    onOpenVisit: (Long) -> Unit,
    onOpenCheck: (Long) -> Unit,
    viewModel: WaitingRecordingViewModel =
        viewModel(key = "waiting-recording-$recordingId") { WaitingRecordingViewModel(recordingId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val me by profileRepository.me.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.load() }
    LaunchedEffect(state.gone) { if (state.gone) onBack() }
    WaitingRecordingContent(
        state,
        PracticeClock(me?.profile?.timeZone),
        onBack,
        WaitingRecordingActions(
            retry = viewModel::load,
            choose = { viewModel.picking(true) },
            tryAgain = viewModel::retry,
            askDelete = { viewModel.askDelete(true) },
            dismissBanner = viewModel::dismissBanner,
            openVisit = onOpenVisit,
            openCheck = onOpenCheck,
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
            // A walk-in who was never here is made from the picker, as in booking.
            onNew = viewModel::newPatient,
        )
    }
    state.creating?.let { opened ->
        CreatePatientSheet(opened, viewModel::patientCreated, viewModel::closeCreating)
    }
    if (state.askDelete) {
        val close = { viewModel.askDelete(false) }
        ProfileSheet(close) {
            ShifaDialogSheet(
                tr(Res.string.sevaraDeleteRecordingQuestion),
                tr(Res.string.delete),
                viewModel::delete,
                body = tr(Res.string.sevaraDeleteRecordingBody),
                tone = DialogTone.Destructive,
                cancelText = tr(Res.string.cancel),
                onCancel = close,
            )
        }
    }
}

/** The page without its ViewModel (previews and screenshot tests draw it). */
@Composable
internal fun WaitingRecordingContent(
    state: WaitingRecordingUiState,
    clock: PracticeClock,
    onBack: () -> Unit,
    actions: WaitingRecordingActions = WaitingRecordingActions(),
) = Column(Modifier.fillMaxSize().background(ShifaColors.Bg.Canvas)) {
    // A recording of a visit is not "without a patient": it has its own title.
    val ofVisit = state.recording?.appointmentId != null
    val title = if (ofVisit) Res.string.sevaraRecordingTitle else Res.string.sevaraWaitingTitle
    ShifaSubHeader(tr(title), Modifier.statusBarsPadding(), onBack = onBack)
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(ShifaSpacing.Inset.Md),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S12),
    ) {
        val recording = state.recording
        codeBanner(state.banner, actions.dismissBanner)?.invoke()
        when {
            state.error != null ->
                RecordingCard {
                    ShifaLoadError(
                        tr(state.error.text),
                        actions.retry,
                        requestId = state.error.requestId,
                        compact = true,
                    )
                }
            recording == null ->
                RecordingCard { repeat(3) { ShifaSkeleton(Modifier.fillMaxWidth().height(ShifaSize.S40)) } }
            else -> {
                RecordingLine(recording, clock)
                when {
                    state.filed != null -> Filed(state.filed, state.notesReady, actions)
                    recording.ready -> WhoseVisit(state, actions)
                    // It has its visit and Sevara is writing the notes: nothing to ask, only where it stands.
                    recording.writing && recording.appointmentId != null ->
                        Filed(SevaraWriting(recording.appointmentId, recording.patientName), false, actions)
                    recording.transcribing ->
                        RecordingCard {
                            WritingRow(tr(Res.string.sevaraWaitingTranscribingHint))
                            DeleteButton(state, actions)
                        }
                    else -> NotWrittenDown(state, recording, actions)
                }
                recording.transcript?.takeIf { it.isNotBlank() }?.let { transcript ->
                    RecordingCard {
                        RecordingHeading(
                            tr(Res.string.visitRecordTranscript),
                            tr(Res.string.sevaraWaitingTranscriptHint),
                        )
                        RecordingText(transcript)
                    }
                }
            }
        }
    }
}

/** When it was recorded and how long it is: "9 December · 14:32 · 4 min", and what it waits for. */
@Composable
private fun RecordingLine(
    recording: WaitingRecording,
    clock: PracticeClock,
) = RecordingCard {
    val made = PracticeClock.parseInstant(recording.recordedAt)?.let { clock.local(it) }
    val minutes = recording.durationSeconds?.takeIf { it > 0 }?.let { maxOf(1, (it + HALF_MINUTE) / MINUTE) }
    val line =
        listOfNotNull(
            made?.let { "${longDate(it.date)} · ${displayTime(it.time)}" },
            minutes?.let { tr(Res.string.durationMinutes, it) },
        ).joinToString(" · ")
    val patient = recording.patientName?.takeIf { it.isNotBlank() }
    patient?.let { Text(it, style = ShifaTextStyles.contextName(), color = ShifaColors.Text.Primary) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
        Text(
            line.ifEmpty { tr(Res.string.sevaraWaitingTitle) },
            Modifier.weight(1f),
            style = if (patient == null) ShifaTextStyles.contextName() else ShifaTextStyles.metaSmall(),
            color = if (patient == null) ShifaColors.Text.Primary else ShifaColors.Text.Secondary,
        )
        when {
            recording.ready || recording.writing -> Unit
            recording.transcribing -> StatusBadge(tr(Res.string.sevaraWaitingTranscribing), tone = StatusTone.Info)
            else -> StatusBadge(tr(Res.string.sevaraWaitingFailed), tone = StatusTone.Warn)
        }
    }
}

/** The question the recording waits for, with its two answers: a patient, or delete it. */
@Composable
private fun WhoseVisit(
    state: WaitingRecordingUiState,
    actions: WaitingRecordingActions,
) = RecordingCard {
    RecordingHeading(tr(Res.string.sevaraWhoseVisit), tr(Res.string.sevaraWaitingHint))
    ShifaPrimaryButton(
        tr(Res.string.sevaraChoosePatient),
        actions.choose,
        Modifier.fillMaxWidth(),
        icon = Res.drawable.ic_user_16,
        enabled = !state.deleting,
        loading = state.assigning,
    )
    DeleteButton(state, actions)
}

/**
 * Sevara's own tries could not write the recording down. Its audio is still kept, so the doctor can start another
 * try; only when the audio itself is gone is delete all that is left.
 */
@Composable
private fun NotWrittenDown(
    state: WaitingRecordingUiState,
    recording: WaitingRecording,
    actions: WaitingRecordingActions,
) = RecordingCard {
    if (recording.canRetry) {
        RecordingText(tr(Res.string.sevaraWaitingFailedHint))
        ShifaPrimaryButton(
            tr(Res.string.retry),
            actions.tryAgain,
            Modifier.fillMaxWidth(),
            enabled = state.canRetry || state.retrying,
            loading = state.retrying,
        )
    } else {
        RecordingText(tr(Res.string.sevaraWaitingLostHint))
    }
    DeleteButton(state, actions)
}

@Composable
private fun DeleteButton(
    state: WaitingRecordingUiState,
    actions: WaitingRecordingActions,
) = ShifaTertiaryButton(
    tr(Res.string.sevaraDeleteRecording),
    actions.askDelete,
    Modifier.fillMaxWidth(),
    enabled = state.canDelete,
    destructive = true,
)

/** Filed: Sevara writes the notes for the visit; once they are there the doctor goes on to check them. */
@Composable
private fun Filed(
    filed: SevaraWriting,
    notesReady: Boolean,
    actions: WaitingRecordingActions,
) = RecordingCard {
    val name = filed.patientName?.takeIf { it.isNotBlank() } ?: tr(Res.string.patient)
    if (notesReady) {
        RecordingText(tr(Res.string.sevaraAssignedReady, name))
        ShifaPrimaryButton(
            tr(Res.string.sevaraCheckNotes),
            { actions.openCheck(filed.appointmentId) },
            Modifier.fillMaxWidth(),
        )
    } else {
        WritingRow(tr(Res.string.sevaraWriting, name))
        ShifaSecondaryButton(
            tr(Res.string.sevaraOpenVisit),
            { actions.openVisit(filed.appointmentId) },
            Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WritingRow(text: String) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
        ShifaSpinner(ShifaColors.Text.BrandStrong)
        Text(text, Modifier.weight(1f), style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Primary)
    }

@Composable
private fun RecordingCard(content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth().background(ShifaColors.Bg.Surface, ShifaRadius.ControlLg).padding(ShifaSize.S14),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S10),
        content = content,
    )

@Composable
private fun RecordingHeading(
    title: String,
    hint: String,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
    Text(title, style = ShifaTextStyles.contextName(), color = ShifaColors.Text.Primary)
    Text(hint, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
}

@Composable
private fun RecordingText(text: String) =
    Text(text, style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Primary)

private val POLL = 5.seconds
private val WRITE_WAIT = 5.minutes

// Two minutes of waiting on the page for a recording to be written down; "Retry" or a new visit reads again.
private const val READS = 24
private const val HALF_MINUTE = 30
private const val MINUTE = 60
