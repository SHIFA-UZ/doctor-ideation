package shifa.doctor.data.briefingtrial

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import shifa.doctor.data.api.ApiConfig
import shifa.doctor.data.api.apiCall
import shifa.doctor.data.api.httpClient
import shifa.doctor.data.model.TrialOpenCase
import shifa.doctor.data.model.TrialScoreRequest

/**
 * TRIAL-01 (ideation only): the briefing trial. A made-up patient of the trial has one briefing per model, written
 * once from the same confirmed facts and shown as A and B in an order fixed per doctor; the doctor scores each from
 * 1 to 10.
 */
class BriefingTrialRepository(
    private val client: () -> HttpClient = { httpClient },
) {
    /**
     * The patient's facts and briefings; 404 for a patient who is not in the trial. The first opening writes the
     * briefings (one model after the other), so it can take minutes; a model that can't be reached leaves fewer
     * briefings than `expected`.
     */
    suspend fun open(patientId: Long): Result<TrialOpenCase> =
        apiCall<TrialOpenCase> {
            client().post(ApiConfig.Endpoints.briefingTrialOpen(patientId)) {
                timeout {
                    requestTimeoutMillis = OPEN_TIMEOUT_MS
                    socketTimeoutMillis = OPEN_TIMEOUT_MS
                }
            }
        }

    /** This doctor's score (1 to 10) and note for one briefing; a second call replaces the first. */
    suspend fun score(
        briefingId: Long,
        score: Int,
        comment: String?,
    ): Result<Unit> =
        apiCall<Unit> {
            client().put(ApiConfig.Endpoints.briefingTrialScore(briefingId)) {
                contentType(ContentType.Application.Json)
                setBody(TrialScoreRequest(score, comment?.trim()?.takeIf { it.isNotEmpty() }))
            }
        }

    private companion object {
        // Two models write in turn, each allowed 180 s by the backend.
        const val OPEN_TIMEOUT_MS = 400_000L
    }
}

val briefingTrialRepository by lazy { BriefingTrialRepository() }
