package shifa.doctor.data.model

import kotlinx.serialization.Serializable

/**
 * `GET patients/{id}/twin` (TWIN-01): the patient as one model. What is always relevant, the status of every body
 * region, and one history of confirmed facts (from every doctor), the viewer's own facts still to confirm, the
 * documents he may open and booked visits. Instants are ISO-8601 in UTC.
 */
@Serializable
data class PatientTwin(
    val patientId: Long = 0,
    val alwaysRelevant: List<TwinEntry> = emptyList(),
    val regions: List<TwinRegion> = emptyList(),
    val entries: List<TwinEntry> = emptyList(),
) {
    fun region(key: String): TwinRegion? = regions.firstOrNull { it.region == key }

    /** The entries of one region, newest first as the backend sent them. */
    fun entriesOf(key: String): List<TwinEntry> = entries.filter { it.region == key }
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
) {
    val isFact: Boolean get() = kind == FACT
    val isDraft: Boolean get() = kind == DRAFT_FACT
    val isDocument: Boolean get() = kind == DOCUMENT
    val isPlanned: Boolean get() = kind == PLANNED_VISIT

    companion object {
        const val FACT = "FACT"
        const val DRAFT_FACT = "DRAFT_FACT"
        const val DOCUMENT = "DOCUMENT"
        const val PLANNED_VISIT = "PLANNED_VISIT"
    }
}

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
