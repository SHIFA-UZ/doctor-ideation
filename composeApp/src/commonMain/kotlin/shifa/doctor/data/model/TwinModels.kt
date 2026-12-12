package shifa.doctor.data.model

import kotlinx.serialization.Serializable

/**
 * `GET patients/{id}/twin` (TWIN-01): the patient as one model. What is always relevant, the status of every place
 * in the body (TWIN-03: the groups of the figure's five views), and one history of confirmed facts (from every
 * doctor), the viewer's own facts still to confirm, the documents he may open and booked visits. Instants are
 * ISO-8601 in UTC.
 */
@Serializable
data class PatientTwin(
    val patientId: Long = 0,
    val alwaysRelevant: List<TwinEntry> = emptyList(),
    val regions: List<TwinRegion> = emptyList(),
    val entries: List<TwinEntry> = emptyList(),
    // TWIN-09: FEMALE or MALE, the body to draw; null when the patient's record says neither.
    val figure: String? = null,
) {
    /** TWIN-09: whether the figure is the female body; every other patient gets the first figure (the male one). */
    val female: Boolean get() = figure == FEMALE

    fun region(key: String): TwinRegion? = regions.firstOrNull { it.region == key }

    /** The entries of one region, newest first as the backend sent them. */
    fun entriesOf(key: String): List<TwinEntry> = entries.filter { it.region == key }

    companion object {
        const val FEMALE = "FEMALE"
    }
}

@Serializable
data class TwinEntry(
    val key: String = "",
    val kind: String = "",
    val region: String = TwinRegion.GENERAL,
    // The fact type or the document's category.
    val type: String? = null,
    val title: String = "",
    val quote: String? = null,
    // FDI number, when the fact names a tooth.
    val tooth: Int? = null,
    val at: String = "",
    val doctorId: Long? = null,
    val doctorName: String? = null,
    val appointmentId: Long? = null,
    val documentId: Long? = null,
    // TWIN-03: LEFT, RIGHT or BOTH, when the fact names a side of the body.
    val side: String? = null,
    // TWIN-04: every visit that confirmed this fact, oldest first, when more than one did (an allergy or a regular
    // medicine two doctors documented is one entry); empty for a fact confirmed once.
    val confirmedBy: List<TwinConfirmation> = emptyList(),
) {
    /** Who confirmed it, each doctor once, the first to do so first. */
    val confirmers: List<String>
        get() =
            confirmedBy
                .mapNotNull { it.doctorName?.trim()?.takeIf { name -> name.isNotEmpty() } }
                .distinct()
                .ifEmpty { listOfNotNull(doctorName?.trim()?.takeIf { it.isNotEmpty() }) }

    /**
     * The visit of [doctor] behind this entry, or null: his own (latest) confirmation when several visits confirmed
     * the fact, else the entry's visit when it is his.
     */
    fun visitOf(doctor: Long?): Long? {
        if (doctor == null) return null
        val own = confirmedBy.lastOrNull { it.doctorId == doctor }
        return if (own != null) own.appointmentId else appointmentId.takeIf { doctorId == doctor }
    }

    val isFact: Boolean get() = kind == FACT
    val isDraft: Boolean get() = kind == DRAFT_FACT
    val isDocument: Boolean get() = kind == DOCUMENT
    val isPlanned: Boolean get() = kind == PLANNED_VISIT

    companion object {
        const val FACT = "FACT"
        const val DRAFT_FACT = "DRAFT_FACT"
        const val DOCUMENT = "DOCUMENT"
        const val PLANNED_VISIT = "PLANNED_VISIT"
        const val LEFT = "LEFT"
        const val RIGHT = "RIGHT"
        const val BOTH = "BOTH"
    }
}

/** One doctor's confirmation of a fact at one visit (TWIN-04). */
@Serializable
data class TwinConfirmation(
    val doctorId: Long? = null,
    val doctorName: String? = null,
    val at: String = "",
    val appointmentId: Long? = null,
)

@Serializable
data class TwinRegion(
    val region: String = "",
    val status: String = NONE,
    val factCount: Int = 0,
    val lastAt: String? = null,
    val attentionReason: String? = null,
    val attentionCount: Int? = null,
    val attentionAt: String? = null,
) {
    val needsAttention: Boolean get() = status == ATTENTION
    val hasInformation: Boolean get() = status == INFO

    companion object {
        const val GENERAL = "GENERAL"
        const val ATTENTION = "ATTENTION"
        const val INFO = "INFO"
        const val NONE = "NONE"
        const val TO_CONFIRM = "TO_CONFIRM"
        const val VISIT_PLANNED = "VISIT_PLANNED"
    }
}

/** `POST ai/twin-briefing/{patientId}` (TWIN-02): what to brief on (nothing: the whole patient) and the language. */
@Serializable
data class TwinBriefingRequest(
    val region: String? = null,
    // FDI number.
    val tooth: Int? = null,
    val language: String,
)

/**
 * A few sentences written from the twin's confirmed facts; [factCount] says from how many. [steps] is the same
 * briefing as it is told (TWIN-10); a backend that sends none still has its text.
 */
@Serializable
data class TwinBriefing(
    val briefing: String = "",
    val factCount: Int = 0,
    val region: String? = null,
    val tooth: Int? = null,
    val steps: List<TwinBriefingStep> = emptyList(),
) {
    /** What Sevara tells, step by step: the backend's steps, else the whole text as one step that names no entry. */
    val story: List<TwinBriefingStep>
        get() = steps.filter { it.text.isNotBlank() }.ifEmpty { listOf(TwinBriefingStep(briefing)) }
}

/** One step of the told briefing (TWIN-10): what is said, and the keys of the twin entries it is about. */
@Serializable
data class TwinBriefingStep(
    val text: String = "",
    val entries: List<String> = emptyList(),
)

/**
 * `POST ai/twin-briefing/{patientId}/ask` (TWIN-12): a question the doctor asks during the briefing, with the earlier
 * questions and answers of the same briefing (for a follow-up) and the language.
 */
@Serializable
data class TwinQuestionRequest(
    val question: String,
    val language: String,
    val earlier: List<TwinQuestionTurn> = emptyList(),
)

@Serializable
data class TwinQuestionTurn(
    val question: String = "",
    val answer: String = "",
)

/** Sevara's answer from the confirmed facts, and the twin entries (their keys) it rests on. */
@Serializable
data class TwinAnswer(
    val answer: String = "",
    val entries: List<String> = emptyList(),
)
