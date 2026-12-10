package shifa.doctor.ui.sevara

import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Before
import org.junit.Test
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.consultation.ConsultationRepository
import shifa.doctor.data.model.Patient
import shifa.doctor.data.model.PatientOption
import shifa.doctor.data.patients.PatientsRepository
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.sevaraAssignFailed
import shifa.doctor.generated.resources.sevaraDeleteRecordingFailed
import shifa.doctor.generated.resources.sevaraRetryFailed
import shifa.doctor.stopAll
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
class WaitingRecordingViewModelTest {
    private val created = mutableListOf<androidx.lifecycle.ViewModel>()

    // Each path answers with its next answer; a path without one answers 404.
    private val answers = ConcurrentHashMap<String, ConcurrentLinkedDeque<Pair<HttpStatusCode, String>>>()
    private val asked = CopyOnWriteArrayList<String>()
    private val client =
        createHttpClient(
            { null },
            MockEngine { req ->
                val path = req.url.encodedPath.substringAfter("/api/")
                asked += "${req.method.value} $path"
                val (status, body) = answers[path]?.pollFirst() ?: (HttpStatusCode.NotFound to NOT_FOUND)
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        )

    private fun answer(
        path: String,
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) {
        answers.getOrPut(path) { ConcurrentLinkedDeque() }.addLast(status to body)
    }

    private fun classToTest() =
        WaitingRecordingViewModel(
            7,
            ConsultationRepository { client },
            PatientsRepository({ client }),
            { Instant.fromEpochMilliseconds(0) },
        ).also { created += it }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        created.stopAll()
        Dispatchers.resetMain()
    }

    private fun settle(check: () -> Boolean) {
        repeat(300) {
            if (check()) return
            Thread.sleep(10)
        }
    }

    private val anvar = PatientOption(11, "Anvar Sobirov")

    /** The recording read and written down, its picker open with the doctor's patients. */
    private fun opened(): WaitingRecordingViewModel {
        val classToTest = classToTest()
        answer(RECORDING, READY)
        answer(PATIENTS, """{"content":[{"id":11,"name":"Anvar Sobirov"}],"last":true}""")
        classToTest.load()
        settle { classToTest.state.value.recording != null }
        classToTest.picking(true)
        settle { classToTest.state.value.patients != null }
        return classToTest
    }

    @Test
    fun `the recording opens with its transcript and asks whose visit it was`() {
        val classToTest = opened()

        val state = classToTest.state.value
        assertThat(state.recording?.transcript).isEqualTo("Tishim og'riyapti.")
        assertThat(state.canAssign).isTrue()
        assertThat(state.picking).isTrue()
        assertThat(state.patients).containsExactly(anvar)
        assertThat(asked).containsExactly("GET $RECORDING", "GET $PATIENTS").inOrder()
    }

    @Test
    fun `the chosen patient gets the recording and the page follows Sevara until the notes are there`() {
        val classToTest = opened()
        answer(ASSIGN, """{"appointmentId":55,"created":true,"startAt":"2026-12-08T09:00:00Z"}""")
        answer(STATUS, """{"status":"done","hasDocumentation":true,"hasScribeNote":true}""")

        classToTest.pick(anvar)
        settle { classToTest.state.value.notesReady }

        val state = classToTest.state.value
        assertThat(asked).containsExactly("GET $RECORDING", "GET $PATIENTS", "POST $ASSIGN", "GET $STATUS").inOrder()
        assertThat(state.filed).isEqualTo(SevaraWriting(55, "Anvar Sobirov"))
        assertThat(state.notesReady).isTrue()
        assertThat(state.picking).isFalse()
        assertThat(state.canAssign).isFalse()
        assertThat(state.canDelete).isFalse()

        // Filed once: a second pick and a delete do nothing.
        classToTest.pick(anvar)
        classToTest.askDelete(true)
        classToTest.delete()
        assertThat(classToTest.state.value.askDelete).isFalse()
        assertThat(asked.count { it == "POST $ASSIGN" }).isEqualTo(1)
        assertThat(asked).doesNotContain("DELETE $RECORDING")
    }

    @Test
    fun `a patient made from the picker gets the recording`() {
        val classToTest = opened()
        answer(ASSIGN, """{"appointmentId":55,"created":true}""")
        answer(STATUS, """{"status":"done","hasDocumentation":true,"hasScribeNote":true}""")

        classToTest.newPatient()
        assertThat(classToTest.state.value.creating).isNotNull()
        classToTest.patientCreated(Patient(id = 77, name = "Zarina Yusupova"))
        settle { classToTest.state.value.notesReady }

        assertThat(classToTest.state.value.creating).isNull()
        assertThat(classToTest.state.value.filed).isEqualTo(SevaraWriting(55, "Zarina Yusupova"))
    }

    @Test
    fun `a recording that could not be filed stays and goes to the patient on the next try`() {
        val classToTest = opened()
        answer(ASSIGN, """{"error":500,"message":"x","status":500}""", HttpStatusCode.InternalServerError)

        classToTest.pick(anvar)
        settle { classToTest.state.value.banner != null }

        assertThat(classToTest.state.value.filed).isNull()
        assertThat(classToTest.state.value.assigning).isFalse()
        assertThat(classToTest.state.value.banner?.text).isEqualTo(Res.string.sevaraAssignFailed)
        assertThat(classToTest.state.value.canAssign).isTrue()

        answer(ASSIGN, """{"appointmentId":55,"created":false}""")
        answer(STATUS, """{"status":"done","hasDocumentation":true,"hasScribeNote":true}""")
        classToTest.pick(anvar)
        settle { classToTest.state.value.notesReady }

        assertThat(classToTest.state.value.filed?.appointmentId).isEqualTo(55L)
        assertThat(asked.count { it == "POST $ASSIGN" }).isEqualTo(2)
    }

    @Test
    fun `a recording that is not written down cannot be filed, only deleted`() {
        val classToTest = classToTest()
        answer(RECORDING, """{"id":7,"recordedAt":"2026-12-08T09:00:00Z","status":"FAILED"}""")
        classToTest.load()
        settle { classToTest.state.value.recording != null }

        classToTest.picking(true)
        classToTest.pick(anvar)

        assertThat(classToTest.state.value.recording?.failed).isTrue()
        assertThat(classToTest.state.value.picking).isFalse()
        assertThat(asked).doesNotContain("POST $ASSIGN")

        answer(RECORDING, "", HttpStatusCode.NoContent)
        classToTest.askDelete(true)
        assertThat(classToTest.state.value.askDelete).isTrue()
        classToTest.delete()
        settle { classToTest.state.value.gone }

        assertThat(classToTest.state.value.gone).isTrue()
        assertThat(asked).contains("DELETE $RECORDING")
    }

    @Test
    fun `a recording Sevara could not write down is tried again and read until its text is there`() {
        val classToTest = classToTest()
        answer(RECORDING, FAILED_KEPT)
        classToTest.load()
        settle { classToTest.state.value.recording != null }

        assertThat(classToTest.state.value.canRetry).isTrue()
        assertThat(classToTest.state.value.canAssign).isFalse()

        answer(RETRY, """{"id":7,"recordedAt":"2026-12-08T09:00:00Z","status":"TRANSCRIBING"}""")
        answer(RECORDING, READY)
        classToTest.retry()
        settle { classToTest.state.value.recording?.ready == true }

        val state = classToTest.state.value
        assertThat(asked).containsExactly("GET $RECORDING", "POST $RETRY", "GET $RECORDING").inOrder()
        assertThat(state.retrying).isFalse()
        assertThat(state.recording?.transcript).isEqualTo("Tishim og'riyapti.")
        assertThat(state.canAssign).isTrue()
        assertThat(state.canRetry).isFalse()
    }

    @Test
    fun `a try that could not be started says so and leaves the recording as it was`() {
        val classToTest = classToTest()
        answer(RECORDING, FAILED_KEPT)
        classToTest.load()
        settle { classToTest.state.value.recording != null }
        answer(RETRY, """{"error":500,"message":"x","status":500}""", HttpStatusCode.InternalServerError)

        classToTest.retry()
        settle { classToTest.state.value.banner != null }

        assertThat(classToTest.state.value.banner?.text).isEqualTo(Res.string.sevaraRetryFailed)
        assertThat(classToTest.state.value.recording?.failed).isTrue()
        assertThat(classToTest.state.value.canRetry).isTrue()
        assertThat(classToTest.state.value.canDelete).isTrue()
    }

    @Test
    fun `a recording whose audio is gone cannot be tried again`() {
        val classToTest = classToTest()
        answer(RECORDING, """{"id":7,"recordedAt":"2026-12-08T09:00:00Z","status":"FAILED","canRetry":false}""")
        classToTest.load()
        settle { classToTest.state.value.recording != null }

        classToTest.retry()

        assertThat(classToTest.state.value.canRetry).isFalse()
        assertThat(asked).doesNotContain("POST $RETRY")
    }

    @Test
    fun `a visit's recording shows where it stands and leads on to its notes once they are written`() {
        val classToTest = classToTest()
        answer(RECORDING, OF_VISIT)
        classToTest.load()
        settle { classToTest.state.value.recording != null }

        val writing = classToTest.state.value
        assertThat(writing.recording?.writing).isTrue()
        assertThat(writing.recording?.patientName).isEqualTo("Anvar Sobirov")
        assertThat(writing.canAssign).isFalse()
        assertThat(writing.canRetry).isFalse()
        assertThat(writing.filed).isNull()

        // Its notes are written: it has left the list (404), and its visit is where to go next.
        classToTest.load()
        settle { classToTest.state.value.notesReady }

        assertThat(classToTest.state.value.filed).isEqualTo(SevaraWriting(55, "Anvar Sobirov"))
        assertThat(classToTest.state.value.notesReady).isTrue()
        assertThat(classToTest.state.value.error).isNull()
    }

    @Test
    fun `a delete that fails says so and keeps the page, one already gone closes it`() {
        val classToTest = opened()
        classToTest.picking(false)
        answer(RECORDING, """{"error":500,"message":"x","status":500}""", HttpStatusCode.InternalServerError)

        classToTest.delete()
        settle { classToTest.state.value.banner != null }

        assertThat(classToTest.state.value.gone).isFalse()
        assertThat(classToTest.state.value.banner?.text).isEqualTo(Res.string.sevaraDeleteRecordingFailed)

        // No answer left for the path: the mock says 404, as the backend does for a recording that is gone.
        classToTest.delete()
        settle { classToTest.state.value.gone }

        assertThat(classToTest.state.value.gone).isTrue()
    }

    @Test
    fun `a recording that cannot be read says so`() {
        val classToTest = classToTest()

        classToTest.load()
        settle { classToTest.state.value.error != null }

        assertThat(classToTest.state.value.recording).isNull()
        assertThat(classToTest.state.value.error).isNotNull()
    }

    private companion object {
        const val RECORDING = "consultations/recordings/7"
        const val ASSIGN = "consultations/recordings/7/assign"
        const val RETRY = "consultations/recordings/7/retry"
        const val FAILED_KEPT = """{"id":7,"recordedAt":"2026-12-08T09:00:00Z","status":"FAILED","canRetry":true}"""
        const val OF_VISIT =
            """{"id":7,"recordedAt":"2026-12-08T09:00:00Z","status":"WRITING","preview":"Tishim og'riyapti.",""" +
                """"transcript":"Tishim og'riyapti.","patientName":"Anvar Sobirov","appointmentId":55}"""
        const val PATIENTS = "patients/for-assignment"
        const val STATUS = "appointments/55/scribe-status"
        const val READY =
            """{"id":7,"recordedAt":"2026-12-08T09:00:00Z","status":"READY","durationSeconds":95,""" +
                """"preview":"Tishim og'riyapti.","transcript":"Tishim og'riyapti."}"""
        const val NOT_FOUND = """{"error":404,"message":"x","status":404}"""
    }
}
