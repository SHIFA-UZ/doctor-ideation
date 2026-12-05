package shifa.doctor.ui.visit

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import shifa.doctor.data.api.requestId
import shifa.doctor.data.api.toFailureReason
import shifa.doctor.data.api.toUserMessage
import shifa.doctor.data.consultation.ConsultationRepository
import shifa.doctor.data.consultation.consultationRepository
import shifa.doctor.data.model.ConsultationNote
import shifa.doctor.data.model.DraftNote
import shifa.doctor.data.model.joinedManualNotes
import shifa.doctor.data.storage.ScribeFillStorage
import shifa.doctor.data.tracking.Tracker
import shifa.doctor.data.tracking.Tracking
import shifa.doctor.data.tracking.events.TrackEvent
import shifa.doctor.data.tracking.events.VisitEvents
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.couldNotLoadEarlierNotes
import shifa.doctor.generated.resources.notesSaveFailed
import shifa.doctor.ui.emailcode.CodeBanner
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The SOAP labels in the app's language at save time (they are written into the saved body, 05/05 §4). */
data class SoapLabels(
    val subjective: String = "Subjective",
    val objective: String = "Objective",
    val assessment: String = "Assessment",
    val plan: String = "Plan",
)

/**
 * The SOAP labels of the app's languages (strings `soapSubjective`, `soapObjective`, `soapAssessment`, `soapPlan`).
 * A note saved under one interface language is read back under another (the doctor switched, or a colleague opens
 * it), and its sections must still be found: read with only the current labels, a whole note fell into the free notes.
 */
val KNOWN_SOAP_LABELS: List<SoapLabels> =
    listOf(
        SoapLabels(),
        SoapLabels("Subyektiv", "Obyektiv", "Baholash", "Reja"),
        SoapLabels("Субъективно", "Объективно", "Оценка", "План"),
    )

/** What the doctor types in General mode: four optional SOAP fields and the free notes. */
data class SoapNotes(
    val subjective: String = "",
    val objective: String = "",
    val assessment: String = "",
    val plan: String = "",
    val free: String = "",
) {
    val blank: Boolean get() = listOf(subjective, objective, assessment, plan, free).all { it.isBlank() }

    /** [ai]'s sections put into the SOAP fields that are still empty; what the doctor wrote is never changed. */
    fun filledFrom(ai: SoapNotes): SoapNotes =
        copy(
            subjective = subjective.ifBlank { ai.subjective },
            objective = objective.ifBlank { ai.objective },
            assessment = assessment.ifBlank { ai.assessment },
            plan = plan.ifBlank { ai.plan },
        )

    /** The saved body: "Label\ntext" per filled SOAP field, then the free notes, blank lines between (Flutter's). */
    fun body(labels: SoapLabels): String =
        (
            listOf(
                labels.subjective to subjective,
                labels.objective to objective,
                labels.assessment to assessment,
                labels.plan to plan,
            ).filter { it.second.isNotBlank() }.map { (label, text) -> "$label\n${text.trim()}" } + free.trim()
        ).filter { it.isNotEmpty() }.joinToString("\n\n")

    companion object {
        /**
         * The inverse of [body], for a saved note read back: a line that is exactly a label, first or after a blank
         * line, in S-O-A-P order and once each, starts that field; text before the first label is the free notes. A
         * label counts in the app's language now ([labels]) and in the others it is saved in ([known]). With no label
         * (an AI note, an older note) it is all free notes, as before.
         *
         * ponytail: free notes saved after the last SOAP field read back inside that field (body() puts them last and
         * nothing marks where they start); nothing is lost or doubled. A marker in body() would end that.
         */
        fun parse(
            text: String,
            labels: SoapLabels,
            known: List<SoapLabels> = KNOWN_SOAP_LABELS,
        ): SoapNotes {
            val all = listOf(labels) + known
            val names =
                listOf(
                    all.map { it.subjective },
                    all.map { it.objective },
                    all.map { it.assessment },
                    all.map { it.plan },
                )
            val lines = text.lines()
            // 0-3 the SOAP fields, 4 the free notes before the first label.
            val parts = List(5) { mutableListOf<String>() }
            var at = 4
            var next = 0
            lines.forEachIndexed { i, line ->
                val k = names.indexOfFirst { line.trim() in it }
                if (k >= next && (i == 0 || lines[i - 1].isBlank())) {
                    at = k
                    next = k + 1
                } else {
                    parts[at] += line
                }
            }
            if (next == 0) return SoapNotes(free = text)

            fun part(i: Int) = parts[i].joinToString("\n").trim()
            return SoapNotes(part(0), part(1), part(2), part(3), part(4))
        }

        /**
         * The SOAP sections of Shifa AI's note of a recording, as the backend writes them ("SUBJECTIVE:",
         * "OBJECTIVE:", "ASSESSMENT:", "PLAN:": one recording gives all four); null when the text has none. Its own
         * recommendations and the transcript are left out: only what was said in the visit is offered for the fields.
         */
        fun fromScribe(text: String): SoapNotes? {
            val parts = List(SCRIBE_SECTIONS.size) { mutableListOf<String>() }
            var at = -1
            for (line in text.lines()) {
                val head = line.trim().uppercase()
                if (head == "TRANSCRIPT" || head.startsWith("TRANSCRIPT:")) break
                val k = SCRIBE_SECTIONS.indexOfFirst { head == it || head.startsWith("$it:") }
                if (head.startsWith("AI RECOMMENDATION")) {
                    at = -1
                } else if (k >= 0) {
                    at = k
                    val rest = line.trim().drop(SCRIBE_SECTIONS[k].length).removePrefix(":").trim()
                    if (rest.isNotEmpty()) parts[k] += rest
                } else if (at >= 0) {
                    parts[at] += line
                }
            }

            fun part(i: Int) = parts[i].joinToString("\n").trim()
            return SoapNotes(part(0), part(1), part(2), part(3)).takeUnless { it.blank }
        }

        private val SCRIBE_SECTIONS = listOf("SUBJECTIVE", "OBJECTIVE", "ASSESSMENT", "PLAN")
    }
}

/** What a Shifa AI note offers for the SOAP fields: its sections, else its separate fields (an older note). */
internal fun ConsultationNote.scribeSoap(): SoapNotes? =
    body?.let { SoapNotes.fromScribe(it) }
        ?: SoapNotes(
            subjective = subjective.orEmpty().trim(),
            assessment = assessment.orEmpty().trim(),
            plan = plan.orEmpty().trim(),
        ).takeUnless { it.blank }

data class VisitNotesState(
    val text: SoapNotes = SoapNotes(),
    // The visit's saved notes and Shifa AI's pending drafts; null until read.
    val notes: List<ConsultationNote>? = null,
    val drafts: List<DraftNote>? = null,
    // Earlier notes couldn't be read (05/05 §6: "Could not load earlier notes · Retry").
    val loadError: CodeBanner? = null,
    // The text changed since it was last saved; a failed autosave says so.
    val dirty: Boolean = false,
    val saving: Boolean = false,
    val saveError: CodeBanner? = null,
    // Drafts being saved as a note or dropped.
    val busy: Set<String> = emptySet(),
    val banner: CodeBanner? = null,
    // Shifa AI's note of the recording filled empty SOAP fields in this session: the doctor is told to check them.
    val aiFilled: Boolean = false,
)

/**
 * A visit's General-mode notes (APPT-03, spec 05 §2.2, flow 05/05), owned by the visit's ViewModel in its [scope].
 * The text is saved [debounce] after the last edit and when the screen leaves ([flush]); Flutter saved only on leave,
 * mode switch or End, so a crash lost the visit's notes. The backend keeps one manual note per visit and updates it,
 * and ignores blank text (so the notes can't be emptied). The doctor's earlier notes fill the fields once
 * ([SoapNotes.parse]), and only while everything is still empty. Shifa AI's drafts are saved as a note or dropped, then
 * both lists are read again.
 *
 * One recording fills the SOAP fields (the user's call, 2026-12-05, D-21): when Shifa AI's note of the recording is
 * read, its sections go into the fields that are still empty, once per note ([fills] remembers which), and are saved
 * like typed text. What the doctor wrote is never overwritten, and a completed visit ([locked]) is not touched. The AI
 * note itself never reaches the patient; the fields the doctor leaves as they are, or corrects, do.
 */
class VisitNotes(
    private val appointmentId: Long,
    private val patientId: () -> Long?,
    private val scope: CoroutineScope,
    private val repo: ConsultationRepository = consultationRepository,
    private val debounce: Duration = AUTOSAVE,
    private val tracker: Tracker = Tracking,
    // The visit is completed: its notes are read-only (05/04 §8), so nothing is changed or saved over the summary.
    private val locked: () -> Boolean = { false },
    private val fills: ScribeFillStorage = ScribeFillStorage(),
) {
    private val _state = MutableStateFlow(VisitNotesState())
    val state: StateFlow<VisitNotesState> = _state.asStateFlow()

    /** Set by the screen from its strings, so the saved body is in the app's language. */
    var labels = SoapLabels()

    private var hydrated = false

    // A failed autosave is tracked once until a save goes through again (offline, every pause would send one).
    private var saveFailing = false
    private val autosave = Autosave(scope, debounce) { save() }

    // Each read moves it on; only the newest may write the lists (an older one could bring back a draft just saved).
    private var reads = 0

    fun load() {
        scope.launch { read() }
    }

    /** The notes and drafts read now; returns when they are in [state] (or a newer read took over). */
    suspend fun read() {
        val read = ++reads
        _state.update { it.copy(loadError = null) }
        coroutineScope {
            val drafts = async { repo.drafts(appointmentId) }
            val notes = repo.notes(appointmentId)
            val draftList = drafts.await()
            if (read != reads) return@coroutineScope
            val failure = notes.exceptionOrNull() ?: draftList.exceptionOrNull()
            val manual = notes.getOrNull()?.let(::joinedManualNotes).orEmpty()
            val fill = !hydrated && manual.isNotEmpty() && _state.value.text.blank
            if (notes.isSuccess) hydrated = true
            // The newest Shifa AI note not yet offered to the fields; none on a completed visit.
            val unseen = { n: ConsultationNote -> n.fromAi && n.scribeSoap() != null && !fills.has(n.id) }
            val scribe = if (locked()) null else notes.getOrNull()?.lastOrNull(unseen)
            val offered = scribe?.scribeSoap()
            var filled = false
            _state.update { s ->
                val base = if (fill) SoapNotes.parse(manual, labels) else s.text
                val text = offered?.let { base.filledFrom(it) } ?: base
                filled = text != base
                s.copy(
                    notes = notes.getOrNull() ?: s.notes,
                    drafts = draftList.getOrNull() ?: s.drafts,
                    text = text,
                    dirty = s.dirty || filled,
                    aiFilled = s.aiFilled || filled,
                    loadError =
                        failure?.let {
                            CodeBanner(it.toUserMessage(Res.string.couldNotLoadEarlierNotes), requestId = it.requestId)
                        },
                )
            }
            scribe?.let { fills.add(it.id) }
            // Saved like typed text: the doctor's note then holds the sections, and End files what is in the fields.
            if (filled) autosave.changed()
        }
    }

    /** A change by the doctor; saved [debounce] after the last one. None once the visit is completed. */
    fun edit(change: (SoapNotes) -> SoapNotes) {
        if (locked()) return
        val before = _state.value.text
        val after = change(before)
        if (after == before) return
        // An edit before the earlier notes arrived means they must not fill the field over it.
        hydrated = true
        _state.update { it.copy(text = after, dirty = true, saveError = null) }
        autosave.changed()
    }

    /** Text from a helper (Shifa AI, the last 025-2) added to the free notes after a blank line. */
    fun append(text: String) {
        val add = text.trim().ifEmpty { return }
        edit { it.copy(free = listOf(it.free.trimEnd(), add).filter(String::isNotEmpty).joinToString("\n\n")) }
    }

    /**
     * Text the server already added to the visit's note (documented visit facts, AI-10), mirrored here as
     * [append] would add it, but not unsaved: the next save then sends a body that still holds it.
     */
    fun appendSaved(text: String) {
        val add = text.trim().ifEmpty { return }
        hydrated = true
        _state.update { s ->
            s.copy(
                text =
                    s.text.copy(
                        free = listOf(s.text.free.trimEnd(), add).filter(String::isNotEmpty).joinToString("\n\n"),
                    ),
            )
        }
    }

    /**
     * Saves now what's unsaved (leaving the screen, switching mode, ending the visit), after a save already running;
     * true when nothing is left.
     */
    suspend fun flush(): Boolean {
        autosave.flush()
        return !_state.value.dirty
    }

    private suspend fun save() {
        val s = _state.value
        if (!s.dirty) return
        val version = autosave.changes
        val body = s.text.body(labels)
        // Blank text isn't sent (the backend ignores it); nothing is left to save.
        if (body.isBlank()) return _state.update { it.copy(dirty = autosave.changes != version) }
        _state.update { it.copy(saving = true) }
        // A PUT that has left can't be called back: it runs to its answer (Autosave holds its lock meanwhile, so a
        // newer save never overtakes it on the server).
        val result =
            try {
                withContext(NonCancellable) { repo.saveNotes(appointmentId, body) }
            } finally {
                _state.update { it.copy(saving = false) }
            }
        result.exceptionOrNull()?.let {
            if (!saveFailing) tracker.track(VisitEvents.VisitNotesSaveFailed(it.toFailureReason()))
        }
        saveFailing = result.isFailure
        _state.update {
            it.copy(
                // An edit made while saving stays unsaved (its own timer saves it).
                dirty = autosave.changes != version || result.isFailure,
                saveError =
                    result.exceptionOrNull()?.let { e ->
                        CodeBanner(e.toUserMessage(Res.string.notesSaveFailed), requestId = e.requestId)
                    },
            )
        }
    }

    /**
     * A Shifa AI draft saved as the visit's note; the notes and drafts are read again. Not [locked] on purpose: a draft
     * that came after End is still saved (or discarded) on a completed visit, outside its filed summary (B68, BE-44).
     */
    fun confirm(draft: DraftNote) =
        act(
            draft,
            "confirm",
            VisitEvents.VisitAiDraftConfirmed,
        ) { repo.confirmDraft(draft.id, patientId(), appointmentId) }

    fun discard(draft: DraftNote) =
        act(
            draft,
            "discard",
            VisitEvents.VisitAiDraftDiscarded,
        ) { repo.discardDraft(draft.id) }

    private fun act(
        draft: DraftNote,
        action: String,
        done: TrackEvent,
        call: suspend () -> Result<Unit>,
    ) {
        if (draft.id in _state.value.busy) return
        _state.update { it.copy(busy = it.busy + draft.id, banner = null) }
        scope.launch {
            val result = call()
            tracker.track(
                result.exceptionOrNull()?.let { VisitEvents.VisitAiDraftFailed(action, it.toFailureReason()) } ?: done,
            )
            _state.update {
                it.copy(
                    busy = it.busy - draft.id,
                    banner =
                        result.exceptionOrNull()?.let { e ->
                            CodeBanner(e.toUserMessage(Res.string.notesSaveFailed), requestId = e.requestId)
                        },
                )
            }
            load()
        }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }
}

val AUTOSAVE = 2.seconds
