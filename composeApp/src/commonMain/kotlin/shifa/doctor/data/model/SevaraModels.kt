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
