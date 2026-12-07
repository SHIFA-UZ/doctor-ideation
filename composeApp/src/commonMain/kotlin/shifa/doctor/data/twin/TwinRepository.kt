package shifa.doctor.data.twin

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import shifa.doctor.data.api.ApiConfig
import shifa.doctor.data.api.apiCall
import shifa.doctor.data.api.httpClient
import shifa.doctor.data.model.PatientTwin

/** The patient twin (TWIN-01). Doctors only: the backend answers clinic staff with 403. */
class TwinRepository(
    private val client: () -> HttpClient = { httpClient },
) {
    suspend fun twin(patientId: Long): Result<PatientTwin> =
        apiCall<PatientTwin> { client().get(ApiConfig.Endpoints.patientTwin(patientId)) }
}

val twinRepository by lazy { TwinRepository() }
