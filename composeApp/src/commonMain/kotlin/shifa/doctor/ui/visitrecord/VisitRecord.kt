package shifa.doctor.ui.visitrecord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.font.FontStyle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import shifa.doctor.data.ai.AiRepository
import shifa.doctor.data.ai.aiRepository
import shifa.doctor.data.api.requestId
import shifa.doctor.data.api.toUserMessage
import shifa.doctor.data.appointments.AppointmentsRepository
import shifa.doctor.data.appointments.appointmentsRepository
import shifa.doctor.data.consultation.ConsultationRepository
import shifa.doctor.data.consultation.consultationRepository
import shifa.doctor.data.model.AppointmentDetail
import shifa.doctor.data.model.CommitVisitFactsRequest
import shifa.doctor.data.model.ConsultationNote
import shifa.doctor.data.model.VisitFact
import shifa.doctor.data.profile.profileRepository
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.notes
import shifa.doctor.generated.resources.reject
import shifa.doctor.generated.resources.undo
import shifa.doctor.generated.resources.visitRecordConfirm
import shifa.doctor.generated.resources.visitRecordConfirmFailed
import shifa.doctor.generated.resources.visitRecordConfirmed
import shifa.doctor.generated.resources.visitRecordFacts
import shifa.doctor.generated.resources.visitRecordFactsHint
import shifa.doctor.generated.resources.visitRecordLoadFailed
import shifa.doctor.generated.resources.visitRecordNoFacts
import shifa.doctor.generated.resources.visitRecordNoNotes
import shifa.doctor.generated.resources.visitRecordNoTranscript
import shifa.doctor.generated.resources.visitRecordOpenVisit
import shifa.doctor.generated.resources.visitRecordRejectAll
import shifa.doctor.generated.resources.visitRecordRejected
import shifa.doctor.generated.resources.visitRecordSevaraNote
import shifa.doctor.generated.resources.visitRecordSevaraNoteHint
import shifa.doctor.generated.resources.visitRecordTaskHint
import shifa.doctor.generated.resources.visitRecordTitle
import shifa.doctor.generated.resources.visitRecordToConfirm
import shifa.doctor.generated.resources.visitRecordToConfirmHint
import shifa.doctor.generated.resources.visitRecordTranscript
import shifa.doctor.generated.resources.visitRecordTranscriptHint
import shifa.doctor.ui.calendar.longDate
import shifa.doctor.ui.calendar.status
import shifa.doctor.ui.emailcode.CodeBanner
import shifa.doctor.ui.emailcode.codeBanner
import shifa.doctor.ui.profile.ProfileChip
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaSpacing
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.visit.factTypeLabel
import shifa.doctor.ui.widgets.ShifaButtonSize
import shifa.doctor.ui.widgets.ShifaLoadError
import shifa.doctor.ui.widgets.ShifaPrimaryButton
import shifa.doctor.ui.widgets.ShifaSecondaryButton
import shifa.doctor.ui.widgets.ShifaSkeleton
import shifa.doctor.ui.widgets.ShifaSubHeader
import shifa.doctor.ui.widgets.ShifaTertiaryButton
import shifa.doctor.ui.widgets.StatusBadge
import shifa.doctor.ui.widgets.StatusTone
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.displayTimeRange
import shifa.doctor.utils.tr

@Stable
data class VisitRecordUiState(
    val visit: AppointmentDetail? = null,
    // Every note saved for the visit (the doctor's and Sevara's); null until read.
    val notes: List<ConsultationNote>? = null,
    // Null when they could not be read (no AI notes plan, a failed read): the section is left out.
    val facts: List<VisitFact>? = null,
    val error: CodeBanner? = null,
    // CHECK-01: the facts still to confirm that the doctor marked as wrong, the confirming in work and how it went.
    val rejected: Set<Long> = emptySet(),
    val confirming: Boolean = false,
    val banner: CodeBanner? = null,
) {
    /** What the doctor wrote or accepted. */
    val written: List<ConsultationNote> get() = notes.orEmpty().filter { !it.fromAi && it.displayText.isNotBlank() }

    /** Sevara's note of the recording, without its transcript. */
    val fromSevara: List<ConsultationNote> get() = notes.orEmpty().filter { it.fromAi && it.displayText.isNotBlank() }

    /** The recording's text, one per recording. */
    val transcripts: List<String> get() = notes.orEmpty().mapNotNull { n -> n.transcript?.takeIf { it.isNotBlank() } }

    /** The facts the doctor confirmed. */
    val confirmedFacts: List<VisitFact> get() = facts.orEmpty().filter { it.isCommitted }

    /** The facts Sevara found that wait for the doctor's check; the ones she dropped herself are left out. */
    val toConfirm: List<VisitFact> get() = facts.orEmpty().filter { it.isDraft && !it.isDropped }

    /** How many of [toConfirm] a confirm would keep. */
    val keeping: Int get() = toConfirm.count { it.id !in rejected }

    /** The visit is still open: its notes can be edited and it can be ended in the visit's own screen. */
    val open: Boolean get() = visit != null && !visit.completed && visit.status.equals("IN_PROGRESS", ignoreCase = true)
}

/**
 * A finished visit to read (VISIT-REC-01): its notes, the facts found in its recording and the recording's full
 * transcript. Nothing can be changed here. The notes decide whether the page shows; the visit's line and the facts are
 * shown when they could be read.
 */
class VisitRecordViewModel(
    private val appointmentId: Long,
    private val appointments: AppointmentsRepository = appointmentsRepository,
    private val consultation: ConsultationRepository = consultationRepository,
    private val ai: AiRepository = aiRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(VisitRecordUiState())
    val state: StateFlow<VisitRecordUiState> = _state.asStateFlow()

    private var reading: Job? = null

    /** CHECK-01: a fact to confirm marked as wrong, or taken back. */
    fun toggle(factId: Long) =
        _state.update { it.copy(rejected = if (factId in it.rejected) it.rejected - factId else it.rejected + factId) }

    /**
     * CHECK-01: the doctor's yes. The facts he kept are confirmed (they reach the patient's twin; a medicine becomes
     * a draft task), the ones he marked are rejected, in one call: the backend rejects whatever is not named.
     */
    fun confirm() {
        val s = _state.value
        val drafts = s.toConfirm
        if (s.confirming || drafts.isEmpty()) return
        _state.update { it.copy(confirming = true, banner = null) }
        viewModelScope.launch {
            val kept = drafts.map { it.id }.filter { it !in s.rejected }
            val result = ai.commit(CommitVisitFactsRequest(appointmentId, kept, s.rejected.toList()))
            // What stands now, read again: the confirmed facts leave "To confirm".
            val facts = if (result.isSuccess) ai.visitFacts(appointmentId).getOrNull()?.facts else null
            _state.update {
                it.copy(
                    confirming = false,
                    facts = facts ?: it.facts,
                    rejected = if (result.isSuccess) emptySet() else it.rejected,
                    banner =
                        result.fold(
                            { CodeBanner(Res.string.visitRecordConfirmed, error = false) },
                            { e -> CodeBanner(Res.string.visitRecordConfirmFailed, requestId = e.requestId) },
                        ),
                )
            }
        }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }

    fun load() {
        reading?.cancel()
        _state.update { it.copy(error = null) }
        reading =
            viewModelScope.launch {
                val visit = async { appointments.detail(appointmentId) }
                val notes = async { consultation.notes(appointmentId) }
                val facts = async { ai.visitFacts(appointmentId) }
                val readVisit = visit.await().getOrNull()
                val readNotes = notes.await()
                val readFacts = facts.await().getOrNull()?.facts
                val banner =
                    readNotes.exceptionOrNull()?.let { e ->
                        CodeBanner(e.toUserMessage(Res.string.visitRecordLoadFailed), requestId = e.requestId)
                    }
                _state.update { s ->
                    s.copy(
                        visit = readVisit ?: s.visit,
                        notes = readNotes.getOrNull() ?: s.notes,
                        facts = readFacts ?: s.facts,
                        // A failed re-read keeps what shows.
                        error = banner.takeIf { s.notes == null },
                    )
                }
            }
    }
}

@Composable
fun VisitRecordScreen(
    appointmentId: Long,
    onBack: () -> Unit,
    // CHECK-01: the visit's own screen, for a visit that is still open (its notes are edited and it is ended there).
    onOpenVisit: ((Long) -> Unit)? = null,
    viewModel: VisitRecordViewModel =
        viewModel(key = "visit-record-$appointmentId") { VisitRecordViewModel(appointmentId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val me by profileRepository.me.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.load() }
    VisitRecordContent(
        state,
        PracticeClock(me?.profile?.timeZone),
        onBack,
        viewModel::load,
        VisitCheckActions(
            toggle = viewModel::toggle,
            confirm = viewModel::confirm,
            dismissBanner = viewModel::dismissBanner,
            openVisit = onOpenVisit?.let { open -> { open(appointmentId) } },
        ),
    )
}

/** CHECK-01: what the doctor can do with the facts still to confirm. */
class VisitCheckActions(
    val toggle: (Long) -> Unit = {},
    val confirm: () -> Unit = {},
    val dismissBanner: () -> Unit = {},
    val openVisit: (() -> Unit)? = null,
)

/** The page without its ViewModel (previews and screenshot tests draw it). */
@Composable
internal fun VisitRecordContent(
    state: VisitRecordUiState,
    clock: PracticeClock,
    onBack: () -> Unit,
    retry: () -> Unit,
    check: VisitCheckActions = VisitCheckActions(),
) = Column(Modifier.fillMaxSize().background(ShifaColors.Bg.Canvas)) {
    ShifaSubHeader(tr(Res.string.visitRecordTitle), Modifier.statusBarsPadding(), onBack = onBack)
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(ShifaSpacing.Inset.Md),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S12),
    ) {
        state.visit?.let { VisitLine(it, clock) }
        codeBanner(state.banner, check.dismissBanner)?.invoke()
        when {
            state.error != null ->
                Card { ShifaLoadError(tr(state.error.text), retry, requestId = state.error.requestId, compact = true) }
            state.notes == null -> Card { repeat(4) { ShifaSkeleton(Modifier.fillMaxWidth().height(ShifaSize.S40)) } }
            else -> {
                if (state.toConfirm.isNotEmpty()) ToConfirm(state, check)
                Card {
                    Heading(tr(Res.string.notes), null)
                    if (state.written.isEmpty()) Empty(tr(Res.string.visitRecordNoNotes))
                    state.written.forEach { Body(it.displayText) }
                }
                if (state.fromSevara.isNotEmpty()) {
                    Card {
                        Heading(tr(Res.string.visitRecordSevaraNote), tr(Res.string.visitRecordSevaraNoteHint))
                        state.fromSevara.forEach { Body(it.displayText) }
                    }
                }
                state.facts?.let {
                    Card {
                        Heading(tr(Res.string.visitRecordFacts), tr(Res.string.visitRecordFactsHint))
                        if (state.confirmedFacts.isEmpty()) Empty(tr(Res.string.visitRecordNoFacts))
                        state.confirmedFacts.forEach { fact -> Fact(fact) }
                    }
                }
                Card {
                    Heading(tr(Res.string.visitRecordTranscript), tr(Res.string.visitRecordTranscriptHint))
                    if (state.transcripts.isEmpty()) Empty(tr(Res.string.visitRecordNoTranscript))
                    state.transcripts.forEach { Body(it) }
                }
            }
        }
    }
}

/**
 * CHECK-01 (Sevara design canvas board 3, "To check"): the facts Sevara found, each with its quote and a Reject that
 * can be taken back, then one Confirm for the ones kept. Nothing is confirmed fact by fact: the backend takes the
 * doctor's decision on all of them in one call.
 */
@Composable
private fun ToConfirm(
    state: VisitRecordUiState,
    check: VisitCheckActions,
) = Card {
    Heading(tr(Res.string.visitRecordToConfirm), tr(Res.string.visitRecordToConfirmHint))
    state.toConfirm.forEach { fact ->
        val rejected = fact.id in state.rejected
        Fact(fact, rejected) {
            ShifaTertiaryButton(
                tr(if (rejected) Res.string.undo else Res.string.reject),
                { check.toggle(fact.id) },
                destructive = !rejected,
                enabled = !state.confirming,
                size = ShifaButtonSize.Compact,
            )
        }
    }
    Text(tr(Res.string.visitRecordTaskHint), style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
    ShifaPrimaryButton(
        if (state.keeping == 0) {
            tr(Res.string.visitRecordRejectAll)
        } else {
            tr(Res.string.visitRecordConfirm, state.keeping)
        },
        check.confirm,
        Modifier.fillMaxWidth(),
        loading = state.confirming,
        destructive = state.keeping == 0,
    )
    if (state.open) {
        check.openVisit?.let {
            ShifaSecondaryButton(tr(Res.string.visitRecordOpenVisit), it, Modifier.fillMaxWidth())
        }
    }
}

/** Whose visit and when: the patient, "8 December 2026 · 09:00–09:30", the place, the status. */
@Composable
private fun VisitLine(
    visit: AppointmentDetail,
    clock: PracticeClock,
) = Card {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
        Text(
            visit.patientName.orEmpty(),
            Modifier.weight(1f),
            style = ShifaTextStyles.contextName(),
            color = ShifaColors.Text.Primary,
        )
        status(visit.status)?.let { (label, bg, ink) -> ProfileChip(label, bg, ink) }
    }
    val start = visit.start?.let { clock.local(it) }
    val end = visit.end?.let { clock.local(it) }
    val time =
        when {
            start != null && end != null -> "${longDate(start.date)} · ${displayTimeRange(start.time, end.time)}"
            start != null -> longDate(start.date)
            else -> null
        }
    val line = listOfNotNull(time, visit.location?.takeIf { it.isNotBlank() }).joinToString(" · ")
    if (line.isNotEmpty()) Text(line, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
}

/** One fact: its kind, what it says, and the words of the recording it comes from. */
@Composable
private fun Fact(
    fact: VisitFact,
    // CHECK-01: marked as wrong by the doctor (not sent yet).
    rejected: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) = Column(
    Modifier
        .fillMaxWidth()
        .background(ShifaColors.Bg.Canvas, ShifaRadius.ControlMd)
        .padding(ShifaSize.S10),
    verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ShifaSize.S6),
    ) {
        StatusBadge(
            factTypeLabel(fact.factType),
            tone = if (fact.factType == "ALLERGY") StatusTone.Err else StatusTone.Brand,
        )
        if (rejected) StatusBadge(tr(Res.string.visitRecordRejected), tone = StatusTone.Warn)
        Spacer(Modifier.weight(1f))
        action?.invoke()
    }
    Text(
        fact.text,
        style = ShifaTextStyles.chipSlot(),
        color = if (rejected) ShifaColors.Text.Tertiary else ShifaColors.Text.Primary,
    )
    fact.quote?.takeIf { it.isNotBlank() }?.let {
        Text(
            "“$it”",
            style = ShifaTextStyles.metaSmall().copy(fontStyle = FontStyle.Italic),
            color = ShifaColors.Text.Secondary,
        )
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth().background(ShifaColors.Bg.Surface, ShifaRadius.ControlLg).padding(ShifaSize.S14),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S10),
        content = content,
    )

@Composable
private fun Heading(
    title: String,
    hint: String?,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
    Text(title, style = ShifaTextStyles.contextName(), color = ShifaColors.Text.Primary)
    hint?.let { Text(it, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary) }
}

@Composable
private fun Body(text: String) = Text(text, style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Primary)

@Composable
private fun Empty(text: String) = Text(text, style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Secondary)
