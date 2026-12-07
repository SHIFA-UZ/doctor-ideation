package shifa.doctor.ui.visitrecord

import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import shifa.doctor.data.ai.AiRepository
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.appointments.AppointmentsRepository
import shifa.doctor.data.consultation.ConsultationRepository
import shifa.doctor.data.model.TwinEntry
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.visitRecordConfirmFailed
import shifa.doctor.generated.resources.visitRecordConfirmed
import shifa.doctor.generated.resources.visitRecordLoadFailed
import shifa.doctor.stopAll
import shifa.doctor.ui.twin.visitOpener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
class VisitRecordViewModelTest {
    private val created = mutableListOf<androidx.lifecycle.ViewModel>()

    // Each path answers with what is set for it; a path without an answer answers 404.
    private val answers = ConcurrentHashMap<String, Pair<HttpStatusCode, String>>()
    private val asked = CopyOnWriteArrayList<String>()
    private val sent = ConcurrentHashMap<String, String>()
    private val client =
        createHttpClient(
            { null },
            MockEngine { req ->
                val path = req.url.encodedPath.substringAfter("/api/")
                asked += path
                (req.body as? TextContent)?.let { sent[path] = it.text }
                val (status, body) = answers[path] ?: (HttpStatusCode.NotFound to NOT_FOUND)
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        )

    private fun classToTest() =
        VisitRecordViewModel(
            55,
            AppointmentsRepository { client },
            ConsultationRepository { client },
            AiRepository { client },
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

    private fun fact(
        id: Int,
        status: String,
        kept: Boolean = true,
    ) = """{"id":$id,"patientId":11,"factType":"DIAGNOSIS","text":"Fact $id","status":"$status",""" +
        """"appointmentId":55,"quote":"said $id","reflectionKept":$kept}"""

    @Test
    fun `a finished visit shows its notes, sevara's note, the facts that stand and the transcript`() {
        answers[VISIT] = HttpStatusCode.OK to
            """{"id":55,"patientId":11,"patientName":"Anvar Sobirov","status":"COMPLETED"}"""
        answers[NOTES] = HttpStatusCode.OK to
            """[{"id":1,"body":"Subjective\nHeadache","source":"MANUAL"},""" +
            """{"id":2,"source":"AI_DRAFT",""" +
            """"body":"Headache for three days.\n\nTRANSCRIPT:\nDoctor: What brings you here?"},""" +
            """{"id":3,"body":"  ","source":"MANUAL"}]"""
        val facts = listOf(fact(1, "COMMITTED"), fact(2, "DRAFT"), fact(3, "DROPPED"), fact(4, "DRAFT", false))
        answers[FACTS] = HttpStatusCode.OK to """{"facts":[${facts.joinToString(",")}]}"""
        val classToTest = classToTest()

        classToTest.load()
        settle { classToTest.state.value.notes != null }

        val state = classToTest.state.value
        assertThat(asked).containsExactly(VISIT, NOTES, FACTS)
        assertThat(state.error).isNull()
        assertThat(state.visit?.patientName).isEqualTo("Anvar Sobirov")
        assertThat(state.written.map { it.id }).containsExactly(1L)
        assertThat(state.fromSevara.map { it.displayText }).containsExactly("Headache for three days.")
        assertThat(state.transcripts).containsExactly("Doctor: What brings you here?")
        assertThat(state.confirmedFacts.map { it.id }).containsExactly(1L)
        // Still to confirm: the draft Sevara kept; the ones she dropped herself are not offered.
        assertThat(state.toConfirm.map { it.id }).containsExactly(2L)
    }

    @Test
    fun `the doctor's yes confirms the facts he kept and rejects the ones he marked, in one call`() {
        answers[NOTES] = HttpStatusCode.OK to """[{"id":1,"body":"Check-up","source":"MANUAL"}]"""
        answers[FACTS] = HttpStatusCode.OK to """{"facts":[${fact(1, "DRAFT")},${fact(2, "DRAFT")}]}"""
        val classToTest = classToTest()
        classToTest.load()
        settle { classToTest.state.value.facts != null }

        classToTest.toggle(2)
        classToTest.toggle(1)
        classToTest.toggle(1)
        assertThat(classToTest.state.value.rejected).containsExactly(2L)
        assertThat(classToTest.state.value.keeping).isEqualTo(1)

        answers[COMMIT] = HttpStatusCode.OK to """{"committedFacts":[${fact(1, "COMMITTED")}],"createdTaskIds":[]}"""
        answers[FACTS] = HttpStatusCode.OK to """{"facts":[${fact(1, "COMMITTED")},${fact(2, "REJECTED")}]}"""
        classToTest.confirm()
        settle { classToTest.state.value.banner != null }

        val state = classToTest.state.value
        assertThat(sent[COMMIT]).contains(""""acceptFactIds":[1]""")
        assertThat(sent[COMMIT]).contains(""""rejectFactIds":[2]""")
        assertThat(state.banner?.text).isEqualTo(Res.string.visitRecordConfirmed)
        assertThat(state.confirming).isFalse()
        assertThat(state.toConfirm).isEmpty()
        assertThat(state.confirmedFacts.map { it.id }).containsExactly(1L)
        assertThat(state.rejected).isEmpty()
    }

    @Test
    fun `a confirm that fails keeps the doctor's marks for another try`() {
        answers[NOTES] = HttpStatusCode.OK to """[{"id":1,"body":"Check-up","source":"MANUAL"}]"""
        answers[FACTS] = HttpStatusCode.OK to """{"facts":[${fact(1, "DRAFT")},${fact(2, "DRAFT")}]}"""
        answers[COMMIT] = HttpStatusCode.InternalServerError to """{"error":500,"message":"x","status":500}"""
        val classToTest = classToTest()
        classToTest.load()
        settle { classToTest.state.value.facts != null }
        classToTest.toggle(2)

        classToTest.confirm()
        settle { classToTest.state.value.banner != null }

        assertThat(classToTest.state.value.banner?.text).isEqualTo(Res.string.visitRecordConfirmFailed)
        assertThat(classToTest.state.value.rejected).containsExactly(2L)
        assertThat(classToTest.state.value.toConfirm).hasSize(2)
    }

    @Test
    fun `without the facts and the visit's line the notes still show`() {
        answers[NOTES] = HttpStatusCode.OK to """[{"id":1,"body":"Check-up","source":"MANUAL"}]"""
        answers[FACTS] = HttpStatusCode.Forbidden to """{"error":403,"message":"x","status":403}"""
        val classToTest = classToTest()

        classToTest.load()
        settle { classToTest.state.value.notes != null }

        val state = classToTest.state.value
        assertThat(state.error).isNull()
        assertThat(state.visit).isNull()
        assertThat(state.facts).isNull()
        assertThat(state.written).hasSize(1)
        assertThat(state.transcripts).isEmpty()
    }

    @Test
    fun `notes that cannot be read say so, and a failed re-read keeps what shows`() {
        val classToTest = classToTest()

        classToTest.load()
        settle { classToTest.state.value.error != null }
        assertThat(classToTest.state.value.error?.text).isEqualTo(Res.string.visitRecordLoadFailed)
        assertThat(classToTest.state.value.notes).isNull()

        answers[NOTES] = HttpStatusCode.OK to """[{"id":1,"body":"Check-up","source":"MANUAL"}]"""
        classToTest.load()
        settle { classToTest.state.value.notes != null }
        assertThat(classToTest.state.value.error).isNull()

        answers[NOTES] = HttpStatusCode.InternalServerError to """{"error":500,"message":"x","status":500}"""
        classToTest.load()
        settle { asked.count { it == NOTES } == 3 }
        Thread.sleep(50)
        assertThat(classToTest.state.value.error).isNull()
        assertThat(classToTest.state.value.written).hasSize(1)
    }

    @Test
    fun `a twin entry opens the record of the doctor's own visit only`() {
        val opened = mutableListOf<Long>()
        val own = TwinEntry(kind = TwinEntry.FACT, doctorId = 7, appointmentId = 55)

        visitOpener(own, 7) { opened += it }?.invoke()
        visitOpener(own.copy(kind = TwinEntry.DRAFT_FACT, appointmentId = 56), 7) { opened += it }?.invoke()

        assertThat(opened).containsExactly(55L, 56L).inOrder()
        // Another doctor's visit, a visit that is only booked, a fact without a visit, no profile yet.
        assertThat(visitOpener(own, 8) { opened += it }).isNull()
        assertThat(visitOpener(own.copy(kind = TwinEntry.PLANNED_VISIT), 7) { opened += it }).isNull()
        assertThat(visitOpener(own.copy(appointmentId = null), 7) { opened += it }).isNull()
        assertThat(visitOpener(own, null) { opened += it }).isNull()
    }

    private companion object {
        const val VISIT = "appointments/55"
        const val NOTES = "appointments/55/consultation-notes"
        const val FACTS = "ai/visit-facts/appointment/55"
        const val COMMIT = "ai/visit-facts/commit"
        const val NOT_FOUND = """{"error":404,"message":"x","status":404}"""
    }
}
