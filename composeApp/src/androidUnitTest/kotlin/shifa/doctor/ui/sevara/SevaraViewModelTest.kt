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
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.errorRecordingVoice
import shifa.doctor.generated.resources.scribeUploadFailed
import shifa.doctor.generated.resources.sevaraKeptLater
import shifa.doctor.generated.resources.sevaraNotesReady
import shifa.doctor.stopAll
import shifa.doctor.utils.VoiceRecorder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
class SevaraViewModelTest {
    private class FakeRecorder(
        private val starts: Boolean = true,
        private val audio: ByteArray? = byteArrayOf(1, 2, 3),
    ) : VoiceRecorder {
        var cancelled = false
        var stopped = false

        override fun start() = starts

        override suspend fun stop(): ByteArray? {
            stopped = true
            return audio
        }

        override fun cancel() {
            cancelled = true
        }

        override fun level() = 0.5f

        override val recordingId: String? = "rec-test"
        override val lastDurationSeconds: Int = 0
    }

    private val created = mutableListOf<androidx.lifecycle.ViewModel>()

    // Each path answers with its next answer; a path without one answers 404.
    private val answers = ConcurrentHashMap<String, ConcurrentLinkedDeque<Pair<HttpStatusCode, String>>>()
    private val asked = CopyOnWriteArrayList<String>()
    private val client =
        createHttpClient(
            { null },
            MockEngine { req ->
                val path = req.url.encodedPath.substringAfter("/api/")
                asked += path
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
        SevaraViewModel(
            ConsultationRepository { client },
            PatientsRepository({ client }),
            { AppLanguage.English },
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

    /** A recording stopped with the patient's agreement, waiting for its patient. */
    private fun recorded(
        classToTest: SevaraViewModel,
        recorder: FakeRecorder,
    ) {
        answer(PATIENTS, """{"content":[{"id":11,"name":"Anvar Sobirov"}],"last":true}""")
        classToTest.start(recorder)
        classToTest.consent(true)
        classToTest.stop(recorder)
        settle { classToTest.state.value.patients != null }
    }

    @Test
    fun `a recording is stopped only with the patient's agreement, then asks whose visit it was`() {
        val recorder = FakeRecorder()
        val classToTest = classToTest()
        answer(PATIENTS, """{"content":[{"id":11,"name":"Anvar Sobirov"}],"last":true}""")

        classToTest.start(recorder)
        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Listening)
        classToTest.stop(recorder)
        assertThat(recorder.stopped).isFalse()
        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Listening)

        classToTest.consent(true)
        classToTest.stop(recorder)
        settle { classToTest.state.value.patients != null }

        val state = classToTest.state.value
        assertThat(recorder.stopped).isTrue()
        assertThat(state.phase).isEqualTo(SevaraPhase.Naming)
        assertThat(state.picking).isTrue()
        assertThat(state.patients).containsExactly(anvar)
        assertThat(asked).containsExactly(PATIENTS)
    }

    @Test
    fun `the chosen patient's recording goes to a walk-in visit and shows under to check`() {
        val recorder = FakeRecorder()
        val classToTest = classToTest()
        recorded(classToTest, recorder)
        answer(WALK_IN, """{"appointmentId":55,"created":true,"startAt":"2026-12-07T09:00:00Z"}""")
        answer(UPLOAD, """{"message":"Recording uploaded","jobId":"x"}""", HttpStatusCode.Accepted)
        answer(STATUS, """{"status":"done","hasDocumentation":true,"hasScribeNote":true}""")
        answer(TO_CHECK, """[{"appointmentId":55,"patientId":11,"patientName":"Anvar Sobirov","factCount":4}]""")

        classToTest.pick(anvar)
        settle { classToTest.state.value.toCheck != null && classToTest.state.value.writing == null }

        val state = classToTest.state.value
        assertThat(asked).containsExactly(PATIENTS, WALK_IN, UPLOAD, STATUS, TO_CHECK).inOrder()
        assertThat(state.phase).isEqualTo(SevaraPhase.Idle)
        assertThat(state.writing).isNull()
        assertThat(state.toCheck?.map { it.appointmentId to it.factCount }).containsExactly(55L to 4)
        assertThat(state.banner?.text).isEqualTo(Res.string.sevaraNotesReady)
        assertThat(state.banner?.error).isFalse()
    }

    @Test
    fun `a recording that could not be sent is kept and goes to the same patient on retry`() {
        val recorder = FakeRecorder()
        val classToTest = classToTest()
        recorded(classToTest, recorder)
        answer(WALK_IN, """{"appointmentId":55,"created":true}""")
        answer(UPLOAD, """{"error":500,"message":"x","status":500}""", HttpStatusCode.InternalServerError)

        classToTest.pick(anvar)
        settle { classToTest.state.value.failed }

        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Naming)
        assertThat(classToTest.state.value.patientName).isEqualTo("Anvar Sobirov")
        assertThat(classToTest.state.value.banner?.text).isEqualTo(Res.string.scribeUploadFailed)

        answer(WALK_IN, """{"appointmentId":55,"created":false}""")
        answer(UPLOAD, """{"message":"Recording uploaded","jobId":"x"}""", HttpStatusCode.Accepted)
        answer(STATUS, """{"status":"done","hasDocumentation":true,"hasScribeNote":true}""")
        answer(TO_CHECK, """[{"appointmentId":55,"patientId":11,"patientName":"Anvar Sobirov","factCount":4}]""")
        classToTest.retry()
        settle { classToTest.state.value.toCheck != null && classToTest.state.value.writing == null }

        assertThat(asked.count { it == WALK_IN }).isEqualTo(2)
        assertThat(asked.count { it == UPLOAD }).isEqualTo(2)
        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Idle)
        assertThat(classToTest.state.value.failed).isFalse()
    }

    @Test
    fun `discard drops a running recording and a finished one`() {
        val running = FakeRecorder()
        val classToTest = classToTest()

        classToTest.start(running)
        classToTest.askDiscard(true)
        classToTest.discard(running)

        assertThat(running.cancelled).isTrue()
        assertThat(classToTest.state.value).isEqualTo(SevaraUiState())

        val finished = FakeRecorder()
        recorded(classToTest, finished)
        classToTest.discard(finished)
        classToTest.pick(anvar)

        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Idle)
        assertThat(asked).doesNotContain(WALK_IN)
    }

    @Test
    fun `a recorder that cannot start or gives nothing back says so`() {
        val classToTest = classToTest()

        classToTest.start(FakeRecorder(starts = false))

        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Idle)
        assertThat(classToTest.state.value.banner?.text).isEqualTo(Res.string.errorRecordingVoice)

        val empty = FakeRecorder(audio = null)
        classToTest.dismissBanner()
        classToTest.start(empty)
        classToTest.consent(true)
        classToTest.stop(empty)
        settle { classToTest.state.value.banner != null }

        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Idle)
        assertThat(classToTest.state.value.banner?.text).isEqualTo(Res.string.errorRecordingVoice)
        assertThat(asked).isEmpty()
    }

    @Test
    fun `the visits to check are read, and a failed first read says so`() {
        val classToTest = classToTest()

        classToTest.refresh()
        settle { classToTest.state.value.toCheckFailed }
        assertThat(classToTest.state.value.toCheckFailed).isTrue()

        answer(TO_CHECK, """[{"appointmentId":55,"patientId":11,"factCount":2},{"patientId":12}]""")
        classToTest.refresh()
        settle { classToTest.state.value.toCheck != null }

        // A row without a visit is dropped; the list still shows.
        assertThat(classToTest.state.value.toCheck?.map { it.appointmentId }).containsExactly(55L)
        assertThat(classToTest.state.value.toCheckFailed).isFalse()
    }

    @Test
    fun `a patient made from the picker joins its list and gets the recording`() {
        val recorder = FakeRecorder()
        val classToTest = classToTest()
        recorded(classToTest, recorder)
        answer(WALK_IN, """{"appointmentId":55,"created":true,"startAt":"2026-12-09T09:00:00Z"}""")
        answer(UPLOAD, """{"message":"Recording uploaded","jobId":"x"}""", HttpStatusCode.Accepted)
        answer(STATUS, """{"status":"done","hasDocumentation":true,"hasScribeNote":true}""")
        answer(TO_CHECK, """[{"appointmentId":55,"patientId":77,"patientName":"Zarina Yusupova","factCount":1}]""")

        classToTest.newPatient()
        assertThat(classToTest.state.value.creating).isNotNull()
        assertThat(classToTest.state.value.picking).isTrue()

        classToTest.patientCreated(Patient(id = 77, name = "Zarina Yusupova"))
        settle { classToTest.state.value.toCheck != null && classToTest.state.value.writing == null }

        val state = classToTest.state.value
        assertThat(asked).containsExactly(PATIENTS, WALK_IN, UPLOAD, STATUS, TO_CHECK).inOrder()
        assertThat(state.creating).isNull()
        assertThat(state.phase).isEqualTo(SevaraPhase.Idle)
        assertThat(state.patients?.map { it.id }).containsExactly(11L, 77L).inOrder()
        assertThat(state.toCheck?.map { it.patientName }).containsExactly("Zarina Yusupova")
    }

    @Test
    fun `the create sheet closed without a patient leaves the recording waiting for its answer`() {
        val recorder = FakeRecorder()
        val classToTest = classToTest()
        recorded(classToTest, recorder)

        classToTest.newPatient()
        classToTest.closeCreating()

        assertThat(classToTest.state.value.creating).isNull()
        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Naming)
        assertThat(asked).containsExactly(PATIENTS)
    }

    @Test
    fun `decide later keeps the recording without a patient and lists it as waiting`() {
        val recorder = FakeRecorder()
        val classToTest = classToTest()
        recorded(classToTest, recorder)
        answer(RECORDINGS, """{"id":7}""", HttpStatusCode.Accepted)
        answer(RECORDINGS, """[{"id":7,"recordedAt":"2026-12-09T09:00:00Z","status":"READY","preview":"Salom"}]""")

        classToTest.later()
        settle { classToTest.state.value.waiting != null }

        val state = classToTest.state.value
        assertThat(asked).containsExactly(PATIENTS, RECORDINGS, RECORDINGS).inOrder()
        assertThat(state.phase).isEqualTo(SevaraPhase.Idle)
        assertThat(state.picking).isFalse()
        assertThat(state.waiting?.map { it.id }).containsExactly(7L)
        assertThat(state.waiting?.single()?.ready).isTrue()
        assertThat(state.banner?.text).isEqualTo(Res.string.sevaraKeptLater)
        assertThat(state.banner?.error).isFalse()

        // Nothing is left here to send: a patient picked now starts nothing.
        classToTest.pick(anvar)
        assertThat(asked).doesNotContain(WALK_IN)
    }

    @Test
    fun `a recording that could not be kept for later stays here and can still go to a patient`() {
        val recorder = FakeRecorder()
        val classToTest = classToTest()
        recorded(classToTest, recorder)
        answer(RECORDINGS, """{"error":500,"message":"x","status":500}""", HttpStatusCode.InternalServerError)

        classToTest.later()
        settle { classToTest.state.value.banner != null }

        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Naming)
        assertThat(classToTest.state.value.failed).isFalse()
        assertThat(classToTest.state.value.banner?.text).isEqualTo(Res.string.scribeUploadFailed)

        answer(WALK_IN, """{"appointmentId":55,"created":true}""")
        answer(UPLOAD, """{"message":"Recording uploaded","jobId":"x"}""", HttpStatusCode.Accepted)
        answer(STATUS, """{"status":"done","hasDocumentation":true,"hasScribeNote":true}""")
        answer(TO_CHECK, """[{"appointmentId":55,"patientId":11,"patientName":"Anvar Sobirov","factCount":4}]""")
        classToTest.pick(anvar)
        settle { classToTest.state.value.toCheck != null && classToTest.state.value.writing == null }

        assertThat(asked).containsAtLeast(WALK_IN, UPLOAD).inOrder()
        assertThat(classToTest.state.value.phase).isEqualTo(SevaraPhase.Idle)
    }

    @Test
    fun `the recordings that wait for a patient are read with the visits to check`() {
        val classToTest = classToTest()
        answer(TO_CHECK, """[{"appointmentId":55,"patientId":11,"factCount":2}]""")
        answer(RECORDINGS, """[{"id":9,"status":"FAILED"},{"id":8,"status":"READY"},{"status":"READY"}]""")

        classToTest.refresh()
        settle { classToTest.state.value.waiting != null && classToTest.state.value.toCheck != null }

        // A row without an id is dropped; a failed one is listed, so the doctor can delete it.
        assertThat(classToTest.state.value.waiting?.map { it.id }).containsExactly(9L, 8L).inOrder()
        assertThat(classToTest.state.value.waiting?.first()?.failed).isTrue()
        assertThat(classToTest.state.value.toCheck?.map { it.appointmentId }).containsExactly(55L)
    }

    private companion object {
        const val PATIENTS = "patients/for-assignment"
        const val RECORDINGS = "consultations/recordings"
        const val WALK_IN = "consultations/walk-in"
        const val UPLOAD = "consultations/upload-recording"
        const val STATUS = "appointments/55/scribe-status"
        const val TO_CHECK = "consultations/to-check"
        const val NOT_FOUND = """{"error":404,"message":"x","status":404}"""
    }
}
