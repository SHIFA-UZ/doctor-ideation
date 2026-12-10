package shifa.doctor.data.model

import kotlinx.serialization.Serializable

/** `POST /consultations/walk-in`: the patient whose visit Sevara recorded without an appointment. */
@Serializable
data class WalkInRequest(
    val patientId: Long,
)

/**
 * The visit the recording goes to: today's visit with that patient, or one opened for it ([created]). The backend puts
 * it in progress, so the recording upload and the visit screen work on it as on any visit.
 */
@Serializable
data class WalkInVisit(
    val appointmentId: Long = 0,
    val created: Boolean = false,
    val startAt: String? = null,
)

/** `GET /consultations/to-check`: a visit whose facts Sevara found and the doctor has not checked yet. */
@Serializable
data class VisitToCheck(
    val appointmentId: Long = 0,
    val patientId: Long = 0,
    val patientName: String? = null,
    val startAt: String? = null,
    val factCount: Int = 0,
)

/** `POST /consultations/recordings` (SEVARA-03): the id of a recording kept without a patient. */
@Serializable
data class KeptRecording(
    val id: Long = 0,
)

/**
 * A visit recording that has no notes yet (SEVARA-03, `GET /consultations/recordings`). One stopped with "Decide
 * later" has no patient: the backend writes it down ([status] `TRANSCRIBING`, then `READY`) and it waits for the
 * doctor to name one. One made in a visit, or filed for a patient, has [patientName] and [appointmentId]: after its
 * text come its notes (`WRITING`), and when they exist it leaves this list (its visit is then under "To check").
 *
 * The backend gives no recording up: it keeps the audio until the text exists and the text until the notes exist,
 * and tries a failed step again by itself. Only after its last try is a recording `FAILED`, and with [canRetry] the
 * doctor can start another. [transcript] comes only when one recording is opened; the list has [preview]. Nothing
 * removes a recording without notes but the doctor.
 */
@Serializable
data class WaitingRecording(
    val id: Long = 0,
    val recordedAt: String? = null,
    val status: String? = null,
    val durationSeconds: Int? = null,
    val preview: String? = null,
    val transcript: String? = null,
    val canRetry: Boolean = false,
    val patientName: String? = null,
    val appointmentId: Long? = null,
) {
    /** Written down: it can be read and filed. */
    val ready: Boolean get() = status.equals("READY", ignoreCase = true)

    /** Still with the speech service. */
    val transcribing: Boolean get() = status.equals("TRANSCRIBING", ignoreCase = true)

    /** Its text and its visit are known: Sevara is writing the notes. */
    val writing: Boolean get() = status.equals("WRITING", ignoreCase = true)

    /** A step is running or will be tried again by itself: worth reading again in a moment. */
    val inWork: Boolean get() = transcribing || writing

    /** Sevara's own tries are used up (an unknown status counts as this too); see [canRetry]. */
    val failed: Boolean get() = !ready && !inWork
}
