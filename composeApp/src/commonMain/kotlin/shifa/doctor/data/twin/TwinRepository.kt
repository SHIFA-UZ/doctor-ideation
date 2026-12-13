package shifa.doctor.data.twin

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import shifa.doctor.data.RecentReads
import shifa.doctor.data.ai.aiCode
import shifa.doctor.data.api.ApiConfig
import shifa.doctor.data.api.apiCall
import shifa.doctor.data.api.httpClient
import shifa.doctor.data.api.usable
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.TwinAnswer
import shifa.doctor.data.model.TwinBriefing
import shifa.doctor.data.model.TwinBriefingRequest
import shifa.doctor.data.model.TwinQuestionRequest
import shifa.doctor.data.model.TwinQuestionTurn
import shifa.doctor.data.storage.AppLanguage

/** The patient twin (TWIN-01) and the briefing written from it (TWIN-02). */
class TwinRepository(
    private val client: () -> HttpClient = { httpClient },
) {
    private val recent = RecentReads<Long, PatientTwin>()

    suspend fun twin(patientId: Long): Result<PatientTwin> =
        recent.reading(patientId) { apiCall<PatientTwin> { client().get(ApiConfig.Endpoints.patientTwin(patientId)) } }

    /** The twin as it was last read in this session, to show while it is read again. */
    fun remembered(patientId: Long): PatientTwin? = recent[patientId]

    /** The end of a session: nothing of its patients stays. */
    fun clear() = recent.clear()

    /**
     * A few sentences from the confirmed facts of the whole patient, of [region] or of [tooth] (FDI), in the app's
     * language. 400 when nothing is confirmed there, 403 without the briefing plan, 429 over the daily AI limit.
     */
    suspend fun briefing(
        patientId: Long,
        region: String?,
        tooth: Int?,
        language: AppLanguage,
    ): Result<TwinBriefing> =
        apiCall<TwinBriefing> {
            client().post(ApiConfig.Endpoints.twinBriefing(patientId)) {
                contentType(ContentType.Application.Json)
                setBody(TwinBriefingRequest(region, tooth, language.aiCode))
                timeout {
                    requestTimeoutMillis = BRIEFING_TIMEOUT_MS
                    socketTimeoutMillis = BRIEFING_TIMEOUT_MS
                }
            }
        }.usable("twin briefing") { b -> b.takeIf { it.briefing.isNotBlank() } }

    /**
     * TWIN-12: [question] answered from the whole patient's confirmed facts, with the entries the answer rests on;
     * [earlier] are this briefing's questions so far. Same refusals as the briefing.
     */
    suspend fun ask(
        patientId: Long,
        question: String,
        earlier: List<TwinQuestionTurn>,
        language: AppLanguage,
    ): Result<TwinAnswer> =
        apiCall<TwinAnswer> {
            client().post(ApiConfig.Endpoints.twinBriefingAsk(patientId)) {
                contentType(ContentType.Application.Json)
                setBody(TwinQuestionRequest(question, language.aiCode, earlier))
                timeout {
                    requestTimeoutMillis = BRIEFING_TIMEOUT_MS
                    socketTimeoutMillis = BRIEFING_TIMEOUT_MS
                }
            }
        }.usable("twin answer") { a -> a.takeIf { it.answer.isNotBlank() } }

    private companion object {
        // The model's answer can take longer than an ordinary call (as the patient briefing's).
        const val BRIEFING_TIMEOUT_MS = 60_000L
    }
}

val twinRepository by lazy { TwinRepository() }
