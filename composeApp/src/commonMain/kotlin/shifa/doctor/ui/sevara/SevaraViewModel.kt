package shifa.doctor.ui.sevara

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import shifa.doctor.data.model.VisitToCheck
import shifa.doctor.data.model.WaitingRecording
import shifa.doctor.data.patients.PatientsRepository
import shifa.doctor.data.patients.patientsRepository
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.data.storage.languageStorage
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.aiDailyLimitReached
import shifa.doctor.generated.resources.aiNotesNeedPro
import shifa.doctor.generated.resources.errorRecordingVoice
import shifa.doctor.generated.resources.failedToLoadPatients
import shifa.doctor.generated.resources.microphonePermissionDenied
import shifa.doctor.generated.resources.scribeUploadFailed
import shifa.doctor.generated.resources.sevaraKeptLater
import shifa.doctor.generated.resources.sevaraNotesReady
import shifa.doctor.generated.resources.sevaraStillWriting
import shifa.doctor.ui.emailcode.CodeBanner
import shifa.doctor.utils.VoiceRecorder
import shifa.doctor.utils.currentInstant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Where a recording without an appointment is: none, running, waiting for its patient, on its way to the backend. */
enum class SevaraPhase {
    Idle,
    Listening,
    Naming,
    Filing,
}

/** The visit whose notes Sevara is writing now. */
data class SevaraWriting(
    val appointmentId: Long,
    val patientName: String?,
)

@Stable
data class SevaraUiState(
    val phase: SevaraPhase = SevaraPhase.Idle,
    val seconds: Int = 0,
    val level: Float = 0f,
    // "The patient agreed to this recording": without it the recording can't be sent.
    val consent: Boolean = false,
    val askDiscard: Boolean = false,
    // Whose visit it was: the picker, its list, its error and its search.
    val picking: Boolean = false,
    val patients: List<PatientOption>? = null,
    val patientsError: CodeBanner? = null,
    val query: String = "",
    // SEVARA-03: "New patient" in the picker (a walk-in who was never here): the create sheet's key; null while closed.
    val creating: Long? = null,
    // The chosen patient, while the recording is sent and after a failed try (kept for "Retry"); null while a
    // recording is sent without one ("Decide later").
    val patientName: String? = null,
    val failed: Boolean = false,
    val writing: SevaraWriting? = null,
    // The visits whose facts wait for the doctor's check; null until read.
    val toCheck: List<VisitToCheck>? = null,
    val toCheckFailed: Boolean = false,
    // SEVARA-03: the recordings kept without a patient ("Decide later"), newest first; null until read.
    val waiting: List<WaitingRecording>? = null,
    val banner: CodeBanner? = null,
) {
    val canStop: Boolean get() = phase == SevaraPhase.Listening && consent
}

/**
 * Sevara's recording without an appointment (SEVARA-01): the doctor records the visit from Home, says afterwards whose
 * it was, and the recording goes to today's visit with that patient or to a walk-in visit the backend opens. The
 * scribe then writes the notes and the facts as for any recording, and the visit shows under "To check" until the
 * doctor has checked them. The recorder belongs to the shell (it outlives Home), so it is handed in with each call.
 *
 * SEVARA-03: the patient may be new (the picker's "New patient" makes one and files the recording with them), and the
 * doctor may leave the question for later: "Decide later" sends the recording without a patient, the backend writes
 * it down, and it waits under "To check" until he opens it and names the patient (`WaitingRecordingScreen`).
 */
class SevaraViewModel(
    private val consultation: ConsultationRepository = consultationRepository,
    private val patientsRepo: PatientsRepository = patientsRepository,
    private val language: () -> AppLanguage = { languageStorage.language.value },
    private val now: () -> Instant = ::currentInstant,
) : ViewModel() {
    private val _state = MutableStateFlow(SevaraUiState())
    val state: StateFlow<SevaraUiState> = _state.asStateFlow()

    private var ticking: Job? = null
    private var following: Job? = null
    private var patientsLoad: Job? = null
    private var watching: Job? = null

    // The finished recording and its id, kept until it is with the backend or the doctor discards it.
    private var kept: Pair<ByteArray, String?>? = null
    private var chosen: PatientOption? = null

    /**
     * The visits to check and the recordings that wait for a patient, read again (Home opened or returned to); a
     * failed re-read keeps what shows.
     */
    fun refresh() {
        viewModelScope.launch {
            consultation.toCheck().fold(
                { rows -> _state.update { it.copy(toCheck = rows, toCheckFailed = false) } },
                { _ -> _state.update { it.copy(toCheckFailed = it.toCheck == null) } },
            )
        }
        watchWaiting()
    }

    /**
     * SEVARA-03: the recordings without notes, read now and then every [WRITE_POLL] while one is still in work
     * ([WAITING_READS] reads at most), so its row turns to "Choose the patient", or leaves the list when its notes are
     * written, without leaving the page. When one has left, the visits to check are read again: its visit is there
     * now. One watch at a time; a failed read keeps what shows.
     */
    private fun watchWaiting() {
        watching?.cancel()
        watching =
            viewModelScope.launch {
                var reads = 0
                var inWork = emptySet<Long>()
                do {
                    if (reads > 0) delay(WRITE_POLL)
                    reads++
                    val rows = consultation.waitingRecordings().getOrNull()
                    if (rows != null) {
                        _state.update { it.copy(waiting = rows) }
                        val listed = rows.map { it.id }.toSet()
                        if (inWork.any { it !in listed }) {
                            consultation.toCheck().getOrNull()?.let { visits ->
                                _state.update { it.copy(toCheck = visits, toCheckFailed = false) }
                            }
                        }
                        inWork = rows.filter { it.inWork }.map { it.id }.toSet()
                    }
                } while (rows?.any { it.inWork } == true && reads < WAITING_READS)
            }
    }

    /** The microphone was refused. */
    fun denied() = _state.update { it.copy(banner = CodeBanner(Res.string.microphonePermissionDenied)) }

    /** "Record a visit" (the microphone is allowed). */
    fun start(recorder: VoiceRecorder) {
        if (_state.value.phase != SevaraPhase.Idle) return
        if (!recorder.start()) return _state.update { it.copy(banner = CodeBanner(Res.string.errorRecordingVoice)) }
        val started = now()
        _state.update { idle(it).copy(phase = SevaraPhase.Listening, banner = null) }
        ticking =
            viewModelScope.launch {
                while (true) {
                    _state.update {
                        it.copy(level = recorder.level(), seconds = (now() - started).inWholeSeconds.toInt())
                    }
                    delay(TICK)
                }
            }
    }

    fun consent(given: Boolean) = _state.update { it.copy(consent = given) }

    fun askDiscard(ask: Boolean) = _state.update { it.copy(askDiscard = ask) }

    /** The recording, running or finished, is dropped: nothing is sent. */
    fun discard(recorder: VoiceRecorder) {
        ticking?.cancel()
        if (_state.value.phase == SevaraPhase.Listening) recorder.cancel()
        kept = null
        chosen = null
        _state.update { idle(it).copy(banner = null) }
    }

    /** "Stop and write the notes": the recording ends and the doctor is asked whose visit it was. */
    fun stop(recorder: VoiceRecorder) {
        if (!_state.value.canStop) return
        ticking?.cancel()
        val id = recorder.recordingId
        _state.update { it.copy(phase = SevaraPhase.Naming, level = 0f, query = "") }
        viewModelScope.launch {
            val audio = recorder.stop()
            // Discarded while the recorder handed the audio over (a moment on the web).
            if (_state.value.phase != SevaraPhase.Naming) return@launch
            if (audio == null) {
                return@launch _state.update { idle(it).copy(banner = CodeBanner(Res.string.errorRecordingVoice)) }
            }
            kept = audio to id
            _state.update { it.copy(picking = true) }
            loadPatients()
        }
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

    /** The picker opened again ("Choose the patient") or closed without a choice: the recording waits. */
    fun picking(open: Boolean) {
        _state.update { it.copy(picking = open && it.phase == SevaraPhase.Naming) }
        if (open) loadPatients()
    }

    fun pick(patient: PatientOption) {
        if (patient.id == null || kept == null || _state.value.phase != SevaraPhase.Naming) return
        chosen = patient
        file()
    }

    /** SEVARA-03: "New patient" in the picker; the create sheet opens over it. */
    fun newPatient() =
        _state.update { if (it.phase == SevaraPhase.Naming) it.copy(creating = now().toEpochMilliseconds()) else it }

    /** The create sheet closed without a patient: the picker is still there. */
    fun closeCreating() = _state.update { it.copy(creating = null) }

    /** SEVARA-03: the patient made from the picker joins its list and gets the recording. */
    fun patientCreated(patient: Patient) {
        val option = PatientOption(patient.id, patient.name, patient.photoUrl)
        _state.update { s ->
            s.copy(
                creating = null,
                patients =
                    s.patients?.let { list ->
                        (list.filter { it.id != option.id } + option).sortedBy { it.name.orEmpty().lowercase() }
                    },
            )
        }
        pick(option)
    }

    /**
     * SEVARA-03, "Decide later": the recording goes to the backend without a patient. It is written down there and
     * waits under "To check" until the doctor opens it and says whose visit it was. A failed send keeps the recording
     * here, as before the tap.
     */
    fun later() {
        val (audio, id) = kept ?: return
        if (_state.value.phase != SevaraPhase.Naming) return
        chosen = null
        _state.update {
            it.copy(
                phase = SevaraPhase.Filing,
                picking = false,
                creating = null,
                failed = false,
                banner = null,
                patientName = null,
            )
        }
        viewModelScope.launch {
            consultation.keepRecording(audio, language(), id).fold(
                { _ ->
                    kept = null
                    _state.update { idle(it).copy(banner = CodeBanner(Res.string.sevaraKeptLater, error = false)) }
                    watchWaiting()
                },
                { e ->
                    _state.update {
                        it.copy(
                            phase = SevaraPhase.Naming,
                            banner = CodeBanner(uploadError(e), requestId = e.requestId),
                        )
                    }
                },
            )
        }
    }

    /** The kept recording sent again for the patient already chosen. */
    fun retry() {
        if (_state.value.phase == SevaraPhase.Naming && _state.value.failed) file()
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }

    /**
     * The visit first, then the recording to it. Sent again after a failure, the backend answers with the same visit
     * (today's visit with that patient that has no recording yet), so a second try never opens a second visit.
     */
    private fun file() {
        val patient = chosen ?: return
        val patientId = patient.id ?: return
        val (audio, id) = kept ?: return
        _state.update {
            it.copy(
                phase = SevaraPhase.Filing,
                picking = false,
                failed = false,
                banner = null,
                patientName = patient.name,
            )
        }
        viewModelScope.launch {
            val sent =
                consultation.walkIn(patientId).fold(
                    { visit ->
                        consultation.uploadRecording(visit.appointmentId, audio, language(), id)
                            .map { visit.appointmentId }
                    },
                    { Result.failure<Long>(it) },
                )
            sent.fold(
                { appointmentId ->
                    kept = null
                    chosen = null
                    _state.update { idle(it).copy(writing = SevaraWriting(appointmentId, patient.name)) }
                    follow(appointmentId)
                },
                { e ->
                    _state.update {
                        it.copy(
                            phase = SevaraPhase.Naming,
                            failed = true,
                            banner = CodeBanner(uploadError(e), requestId = e.requestId),
                        )
                    }
                },
            )
        }
    }

    /**
     * The scribe is followed until its note is there ([WRITE_WAIT] at most), then the visits to check are read until
     * this one is among them (its facts are stored with the note). A newer recording takes the follow over; the older
     * visit still shows under "To check" at the next read.
     */
    private fun follow(appointmentId: Long) {
        following?.cancel()
        following =
            viewModelScope.launch {
                var ready = false
                consultation.scribeUpdates(appointmentId, WRITE_POLL, WRITE_WAIT).collect {
                    ready = it.getOrNull()?.hasScribeNote == true
                }
                var listed = false
                var reads = 0
                while (!listed && reads < FACT_READS) {
                    if (reads > 0) delay(WRITE_POLL)
                    reads++
                    val rows = consultation.toCheck().getOrNull()
                    if (rows != null) _state.update { it.copy(toCheck = rows, toCheckFailed = false) }
                    listed = rows?.any { it.appointmentId == appointmentId } == true
                }
                val text = if (ready || listed) Res.string.sevaraNotesReady else Res.string.sevaraStillWriting
                _state.update { it.copy(writing = null, banner = CodeBanner(text, error = false)) }
            }
    }

    /** Why a recording could not be sent, for the doctor: the daily limit, the plan, or "try again". */
    private fun uploadError(e: Throwable) =
        when (e) {
            is ApiException.RateLimit -> Res.string.aiDailyLimitReached
            is ApiException.Forbidden -> Res.string.aiNotesNeedPro
            else -> Res.string.scribeUploadFailed
        }

    /**
     * No recording: everything about one is cleared; what Sevara is writing, the visits to check and the recordings
     * that wait for a patient stay.
     */
    private fun idle(s: SevaraUiState) =
        s.copy(
            phase = SevaraPhase.Idle,
            seconds = 0,
            level = 0f,
            consent = false,
            askDiscard = false,
            picking = false,
            query = "",
            creating = null,
            patientName = null,
            failed = false,
        )
}

private val TICK = 120.milliseconds
private val WRITE_POLL = 5.seconds
private val WRITE_WAIT = 5.minutes
private const val FACT_READS = 3

// Two minutes of watching a recording being written down; after that the next visit to Home reads again.
private const val WAITING_READS = 24
