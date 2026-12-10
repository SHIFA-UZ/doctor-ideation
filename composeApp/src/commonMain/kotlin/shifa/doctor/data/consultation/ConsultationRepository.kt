package shifa.doctor.data.consultation

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import shifa.doctor.data.api.ApiConfig
import shifa.doctor.data.api.apiCall
import shifa.doctor.data.api.fileTimeout
import shifa.doctor.data.api.httpClient
import shifa.doctor.data.api.rows
import shifa.doctor.data.api.usable
import shifa.doctor.data.model.ApiException
import shifa.doctor.data.model.CompleteRequest
import shifa.doctor.data.model.CompleteResult
import shifa.doctor.data.model.ConsultationNote
import shifa.doctor.data.model.DraftNote
import shifa.doctor.data.model.KeptRecording
import shifa.doctor.data.model.ScribeStatus
import shifa.doctor.data.model.VisitToCheck
import shifa.doctor.data.model.WaitingRecording
import shifa.doctor.data.model.WalkInRequest
import shifa.doctor.data.model.WalkInVisit
import shifa.doctor.data.storage.AppLanguage
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Serializable
private data class NotesBody(
    val body: String,
)

@Serializable
private data class DraftLink(
    val patientId: Long? = null,
    val appointmentId: Long? = null,
)

/**
 * A visit's notes and Shifa AI's part in them (AI-11, 02 §7.1): saved notes, pending drafts, completing the visit and
 * the scribe's status. Every failure is a failure (Flutter turned a non-200 into an empty list, so a failed read looked
 * like a visit without notes).
 */
class ConsultationRepository(
    private val client: () -> HttpClient = { httpClient },
) {
    suspend fun notes(appointmentId: Long): Result<List<ConsultationNote>> =
        apiCall<List<JsonElement>> { client().get(ApiConfig.Endpoints.consultationNotes(appointmentId)) }
            .map { it.rows(ConsultationNote.serializer(), "consultation notes") }

    /** `PUT …/consultation-notes {body}`, trimmed; blank text saves nothing (and succeeds). */
    suspend fun saveNotes(
        appointmentId: Long,
        text: String,
    ): Result<Unit> {
        val body = text.trim()
        if (body.isEmpty()) return Result.success(Unit)
        return apiCall<Unit> {
            client().put(ApiConfig.Endpoints.consultationNotes(appointmentId)) {
                contentType(ContentType.Application.Json)
                setBody(NotesBody(body))
            }
        }
    }

    suspend fun drafts(appointmentId: Long): Result<List<DraftNote>> =
        apiCall<List<JsonElement>> { client().get(ApiConfig.Endpoints.draftNotes(appointmentId)) }
            .map { it.rows(DraftNote.serializer(), "draft notes") }

    /** A draft saved as the visit's note (the backend then refreshes the visit summary). */
    suspend fun confirmDraft(
        draftId: String,
        patientId: Long?,
        appointmentId: Long?,
    ): Result<Unit> =
        apiCall<Unit> {
            client().post(ApiConfig.Endpoints.draftConfirm(draftId)) {
                contentType(ContentType.Application.Json)
                setBody(DraftLink(patientId, appointmentId))
            }
        }

    suspend fun discardDraft(draftId: String): Result<Unit> =
        apiCall<Unit> {
            client().post(ApiConfig.Endpoints.draftDiscard(draftId)) {
                contentType(ContentType.Application.Json)
                setBody(JsonObject(emptyMap()))
            }
        }

    /** `PUT …/complete`: blank notes are left out, `awaitingScribe` only when true. */
    suspend fun complete(
        appointmentId: Long,
        clinicId: Long? = null,
        doctorNotes: String? = null,
        awaitingScribe: Boolean = false,
    ): Result<CompleteResult> =
        apiCall<CompleteResult> {
            client().put(ApiConfig.Endpoints.appointmentComplete(appointmentId)) {
                contentType(ContentType.Application.Json)
                setBody(
                    CompleteRequest(
                        clinicId,
                        doctorNotes?.trim()?.ifEmpty { null },
                        awaitingScribe.takeIf { it },
                    ),
                )
            }
        }

    /**
     * `POST /consultations/upload-recording` (SCRIBE-01, 05 §2.2): the visit's recording for the AI scribe, as
     * `audio` (AAC `.m4a`) with the visit and the app's language. The backend answers 202 and makes the notes in the
     * background; 403 without `AI_NOTES` (PRO), 429 over the daily AI limit. A second recording for a visit whose notes
     * are already on their way is accepted and ignored by the backend.
     */
    suspend fun uploadRecording(
        appointmentId: Long,
        audio: ByteArray,
        language: AppLanguage,
        recordingId: String?,
    ): Result<Unit> =
        apiCall<Unit> {
            client().submitFormWithBinaryData(
                ApiConfig.Endpoints.SCRIBE_UPLOAD,
                formData {
                    append(
                        "audio",
                        audio,
                        Headers.build {
                            append(HttpHeaders.ContentType, "audio/mp4")
                            append(
                                HttpHeaders.ContentDisposition,
                                "filename=\"ai_notes_${recordingId ?: appointmentId}.m4a\"",
                            )
                        },
                    )
                    append("appointmentId", appointmentId.toString())
                    append("language", language.backendCode)
                },
            ) {
                fileTimeout()
            }
        }

    suspend fun scribeStatus(appointmentId: Long): Result<ScribeStatus> =
        apiCall<ScribeStatus> { client().get(ApiConfig.Endpoints.scribeStatus(appointmentId)) }

    /**
     * `POST /consultations/walk-in` (SEVARA-01): the visit a recording made without an appointment goes to, once the
     * doctor has said whose it was. Today's visit with that patient is used when there is one, else the backend opens a
     * walk-in visit now; either way it is in progress afterwards. 403 without `AI_NOTES`, 404 for an unknown patient.
     */
    suspend fun walkIn(patientId: Long): Result<WalkInVisit> =
        apiCall<WalkInVisit> {
            client().post(ApiConfig.Endpoints.WALK_IN_VISIT) {
                contentType(ContentType.Application.Json)
                setBody(WalkInRequest(patientId))
            }
        }.usable("walk-in visit") { v -> v.takeIf { it.appointmentId > 0 } }

    /** `GET /consultations/to-check` (SEVARA-01): the visits whose facts wait for this doctor's check, newest first. */
    suspend fun toCheck(): Result<List<VisitToCheck>> =
        apiCall<List<JsonElement>> { client().get(ApiConfig.Endpoints.VISITS_TO_CHECK) }
            .map { list ->
                list.rows(VisitToCheck.serializer(), "visits to check") { v -> v.takeIf { it.appointmentId > 0 } }
            }

    /**
     * `POST /consultations/recordings` (SEVARA-03, "Decide later"): a recording kept without a patient, as `audio`
     * with the app's language. The backend answers 202 with its id and writes it down in the background; it then
     * waits under "To check" until the doctor names the patient. 403 without `AI_NOTES`, 429 over the daily AI limit.
     */
    suspend fun keepRecording(
        audio: ByteArray,
        language: AppLanguage,
        recordingId: String?,
    ): Result<Long> =
        apiCall<KeptRecording> {
            client().submitFormWithBinaryData(
                ApiConfig.Endpoints.WAITING_RECORDINGS,
                formData {
                    append(
                        "audio",
                        audio,
                        Headers.build {
                            append(HttpHeaders.ContentType, "audio/mp4")
                            append(
                                HttpHeaders.ContentDisposition,
                                "filename=\"ai_notes_${recordingId ?: "later"}.m4a\"",
                            )
                        },
                    )
                    append("language", language.backendCode)
                },
            ) {
                fileTimeout()
            }
        }.usable("kept recording") { r -> r.id.takeIf { it > 0 } }

    /** `GET /consultations/recordings` (SEVARA-03): the recordings that wait for a patient, newest first. */
    suspend fun waitingRecordings(): Result<List<WaitingRecording>> =
        apiCall<List<JsonElement>> { client().get(ApiConfig.Endpoints.WAITING_RECORDINGS) }
            .map { list ->
                list.rows(WaitingRecording.serializer(), "waiting recordings") { r -> r.takeIf { it.id > 0 } }
            }

    /** `GET /consultations/recordings/{id}` (SEVARA-03): one waiting recording with its transcript. 404 once filed. */
    suspend fun waitingRecording(id: Long): Result<WaitingRecording> =
        apiCall<WaitingRecording> { client().get(ApiConfig.Endpoints.waitingRecording(id)) }
            .usable("waiting recording") { r -> r.takeIf { it.id > 0 } }

    /**
     * `POST /consultations/recordings/{id}/assign` (SEVARA-03): the doctor names the patient. The backend uses or opens
     * the visit of the day the recording was made and writes the notes and the facts from its text; the answer is
     * that visit. 409 while the recording is not written down yet or was filed for someone else, 404 for an unknown
     * recording or patient.
     */
    suspend fun assignRecording(
        id: Long,
        patientId: Long,
    ): Result<WalkInVisit> =
        apiCall<WalkInVisit> {
            client().post(ApiConfig.Endpoints.waitingRecordingAssign(id)) {
                contentType(ContentType.Application.Json)
                setBody(WalkInRequest(patientId))
            }
        }.usable("visit of a waiting recording") { v -> v.takeIf { it.appointmentId > 0 } }

    /**
     * `POST /consultations/recordings/{id}/retry` (SEVARA-03): "Try again" on a recording Sevara's own tries could
     * not write down; its kept audio goes to the speech service once more. The answer is the recording, being
     * written down again. 409 when it is not failed or its audio is gone.
     */
    suspend fun retryRecording(id: Long): Result<WaitingRecording> =
        apiCall<WaitingRecording> {
            client().post(ApiConfig.Endpoints.waitingRecordingRetry(id)) {
                contentType(ContentType.Application.Json)
                setBody(JsonObject(emptyMap()))
            }
        }.usable("retried recording") { r -> r.takeIf { it.id > 0 } }

    /** `DELETE /consultations/recordings/{id}` (SEVARA-03): a waiting recording deleted for good, audio and text. */
    suspend fun deleteRecording(id: Long): Result<Unit> =
        apiCall<Unit> { client().delete(ApiConfig.Endpoints.waitingRecording(id)) }

    /**
     * The scribe's status now, then every [every] until its note is there or [timeout] has passed since the start
     * (02 §7.1: 3 s, 120 s; a slow read counts too, and is cut at the deadline). Cancelled with its collector
     * (Flutter's wait couldn't be). Every read is emitted; a passing failure (no network, 5xx, 429) is tried again, a
     * lasting one ends it.
     */
    fun scribeUpdates(
        appointmentId: Long,
        every: Duration = SCRIBE_POLL,
        timeout: Duration = SCRIBE_TIMEOUT,
    ): Flow<Result<ScribeStatus>> =
        flow {
            val deadline = TimeSource.Monotonic.markNow() + timeout
            while (true) {
                val read = withTimeoutOrNull(-deadline.elapsedNow()) { scribeStatus(appointmentId) } ?: return@flow
                emit(read)
                val e = read.exceptionOrNull()
                val again =
                    if (e == null) {
                        !read.getOrThrow().hasScribeNote
                    } else {
                        e is ApiException.NetworkError || e is ApiException.ServerError || e is ApiException.RateLimit
                    }
                if (!again || -deadline.elapsedNow() <= every) return@flow
                delay(every)
            }
        }
}

// A long consultation is several MB over mobile data.

val SCRIBE_POLL = 3.seconds
val SCRIBE_TIMEOUT = 120.seconds

val consultationRepository by lazy { ConsultationRepository() }
