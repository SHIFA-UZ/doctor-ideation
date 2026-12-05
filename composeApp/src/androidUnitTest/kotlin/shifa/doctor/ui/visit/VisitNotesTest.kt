@file:Suppress("ktlint:standard:max-line-length")

package shifa.doctor.ui.visit

import com.google.common.truth.Truth.assertThat
import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Test
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.consultation.ConsultationRepository
import shifa.doctor.data.storage.ScribeFillStorage
import shifa.doctor.data.tracking.RecordingTracker
import shifa.doctor.data.tracking.events.VisitEvents
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.notesSaveFailed

class VisitNotesTest {
    private val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
    private var notes = """[{"id":1,"body":"Earlier notes","source":"MANUAL"},{"id":2,"body":"AI SOAP","source":"AI_DRAFT"}]"""
    private var drafts = """[{"id":"d1","body":"Draft SOAP"}]"""
    private var saveStatus = HttpStatusCode.OK
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val engine =
        MockEngine { req ->
            val path = req.url.encodedPath.removePrefix("/api/")
            val body = req.body.toByteArray().decodeToString()
            calls += "${req.method.value} $path $body".trim()
            when {
                path.endsWith("consultation-notes") && req.method.value == "PUT" ->
                    respond("""{"status":${saveStatus.value}}""", saveStatus, json)
                path.endsWith("consultation-notes") -> respond(notes, HttpStatusCode.OK, json)
                path.endsWith("draft-notes") -> respond(drafts, HttpStatusCode.OK, json)
                else -> respond("""{"success":true}""", HttpStatusCode.OK, json)
            }
        }
    private val scheduler = TestCoroutineScheduler()
    private val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(scheduler))

    @After fun tearDown() = scope.cancel()

    private fun settle(check: () -> Boolean) {
        repeat(300) {
            if (check()) return
            Thread.sleep(10)
        }
    }

    private fun opened(
        store: MapSettings = MapSettings(),
        locked: Boolean = false,
    ): VisitNotes =
        VisitNotes(
            7,
            { 14 },
            scope,
            ConsultationRepository({ createHttpClient({ null }, engine) }),
            locked = { locked },
            fills = ScribeFillStorage { store },
        ).also {
            it.labels = SoapLabels("S:", "O:", "A:", "P:")
            it.load()
            settle { it.state.value.notes != null }
        }

    private val scribeNote =
        """[{"id":2,"body":"SUBJECTIVE:\nToothache\n\nOBJECTIVE:\nDeep caries on 46\n\nASSESSMENT:\nCaries\n\nPLAN:\nFilling\n\nAI RECOMMENDATIONS (not spoken in the visit):\n[AI recommendation] X-ray\n\nTRANSCRIPT:\nDoctor: open wide","source":"AI_DRAFT"}]"""

    @Test
    fun `one recording fills the empty SOAP fields, never over the doctor's text, and is saved like typed text`() {
        notes = "[]"
        val store = MapSettings()
        val classToTest = opened(store)
        classToTest.edit { it.copy(assessment = "Pulpitis") }
        // Shifa AI's note arrives while the visit is open.
        notes = scribeNote
        classToTest.load()
        settle { classToTest.state.value.aiFilled }
        assertThat(classToTest.state.value.text)
            .isEqualTo(SoapNotes("Toothache", "Deep caries on 46", "Pulpitis", "Filling"))
        assertThat(classToTest.state.value.dirty).isTrue()
        assertThat(runBlocking { classToTest.flush() }).isTrue()
        assertThat(puts().single()).isEqualTo(
            """PUT appointments/7/consultation-notes {"body":"S:\nToothache\n\nO:\nDeep caries on 46\n\nA:\nPulpitis\n\nP:\nFilling"}""",
        )
        // Opened again on this device: the note was offered once, so an emptied field stays empty.
        val again = opened(store)
        assertThat(again.state.value.text.blank).isTrue()
        assertThat(again.state.value.aiFilled).isFalse()
    }

    @Test
    fun `a completed visit is not filled from Shifa AI's note`() {
        notes = scribeNote
        val classToTest = opened(locked = true)
        assertThat(classToTest.state.value.text.blank).isTrue()
        assertThat(classToTest.state.value.aiFilled).isFalse()
        assertThat(classToTest.state.value.dirty).isFalse()
    }

    @Test
    fun `the scribe's sections are read without its recommendations and transcript`() {
        val text = "SUBJECTIVE:\nPain at night\n\nPLAN: Filling\nReview in a week\n\nAI RECOMMENDATIONS:\nX-ray\n\nTRANSCRIPT:\nPLAN:\nnot this"
        assertThat(SoapNotes.fromScribe(text))
            .isEqualTo(SoapNotes(subjective = "Pain at night", plan = "Filling\nReview in a week"))
        // No section: nothing to offer (an AI answer in free text stays under From Shifa AI).
        assertThat(SoapNotes.fromScribe("AI SOAP")).isNull()
        // An older AI note has its sections as separate fields.
        val older =
            shifa.doctor.data.model.ConsultationNote(
                3,
                subjective = "Cough",
                plan = "Rest",
                source = "AI_DRAFT",
            )
        assertThat(older.scribeSoap()).isEqualTo(SoapNotes(subjective = "Cough", plan = "Rest"))
        // Only the empty fields are filled.
        assertThat(SoapNotes(plan = "Mine").filledFrom(SoapNotes("S", "O", "A", "P")))
            .isEqualTo(SoapNotes("S", "O", "A", "Mine"))
    }

    private fun puts() = calls.filter { it.startsWith("PUT") }

    @Test
    fun `the doctor's earlier notes fill the empty free notes once, never over typed text`() {
        val classToTest = opened()
        assertThat(classToTest.state.value.text.free).isEqualTo("Earlier notes")
        assertThat(classToTest.state.value.dirty).isFalse()
        assertThat(classToTest.state.value.drafts?.single()?.id).isEqualTo("d1")
        classToTest.edit { it.copy(free = "") }
        notes = """[{"id":1,"body":"Changed elsewhere","source":"MANUAL"}]"""
        classToTest.load()
        settle { classToTest.state.value.notes?.size == 1 }
        assertThat(classToTest.state.value.text.free).isEmpty()
    }

    @Test
    fun `a saved SOAP note reads back into its fields, so editing one doesn't double its heading`() {
        notes = """[{"id":1,"body":"S:\nPain\n\nA:\nCaries\nDeep\n\nCalm","source":"MANUAL"}]"""
        val classToTest = opened()
        val text = classToTest.state.value.text
        assertThat(text).isEqualTo(SoapNotes(subjective = "Pain", assessment = "Caries\nDeep\n\nCalm"))
        assertThat(text.body(classToTest.labels)).isEqualTo("S:\nPain\n\nA:\nCaries\nDeep\n\nCalm")
        classToTest.edit { it.copy(subjective = "Pain, worse at night") }
        assertThat(runBlocking { classToTest.flush() }).isTrue()
        assertThat(puts().single()).isEqualTo(
            """PUT appointments/7/consultation-notes {"body":"S:\nPain, worse at night\n\nA:\nCaries\nDeep\n\nCalm"}""",
        )
        // Text before the first label is the free notes; no label at all (another language) stays free notes.
        assertThat(SoapNotes.parse("Intro\n\nP:\nReview", classToTest.labels))
            .isEqualTo(SoapNotes(plan = "Review", free = "Intro"))
        assertThat(SoapNotes.parse("Жалобы\nБоль", classToTest.labels)).isEqualTo(SoapNotes(free = "Жалобы\nБоль"))
    }

    @Test
    fun `a note saved under another interface language keeps its SOAP sections`() {
        val uzbek = SoapLabels("Subyektiv", "Obyektiv", "Baholash", "Reja")
        // Saved in English and Russian, read with the app in Uzbek: the sections are found, not left as free notes.
        assertThat(SoapNotes.parse("Subjective\nPain\n\nОбъективно\nCaries", uzbek))
            .isEqualTo(SoapNotes(subjective = "Pain", objective = "Caries"))
        assertThat(SoapNotes.parse("Intro\n\nSubyektiv\nOg'riq\n\nPlan\nReview", SoapLabels()))
            .isEqualTo(SoapNotes(subjective = "Og'riq", plan = "Review", free = "Intro"))
        // Saved again, it carries the labels of the language the app is in now.
        assertThat(SoapNotes.parse("Subjective\nPain", uzbek).body(uzbek)).isEqualTo("Subyektiv\nPain")
    }

    @Test
    fun `edits are saved once, 2 s after the last, as one body with the SOAP labels`() {
        notes = "[]"
        val classToTest = opened()
        classToTest.edit { it.copy(subjective = "Pain") }
        scheduler.advanceTimeBy(1_500)
        classToTest.edit { it.copy(plan = "Review", free = "Calm") }
        scheduler.advanceTimeBy(1_900)
        assertThat(puts()).isEmpty()
        scheduler.advanceTimeBy(200)
        settle { !classToTest.state.value.dirty }
        assertThat(puts()).containsExactly(
            """PUT appointments/7/consultation-notes {"body":"S:\nPain\n\nP:\nReview\n\nCalm"}""",
        )
    }

    @Test
    fun `leaving saves at once, a failure keeps the text unsaved, and blank text isn't sent`() {
        notes = "[]"
        val classToTest = opened()
        classToTest.edit { it.copy(free = "  ") }
        assertThat(runBlocking { classToTest.flush() }).isTrue()
        assertThat(puts()).isEmpty()
        saveStatus = HttpStatusCode.InternalServerError
        classToTest.append("From Shifa AI")
        assertThat(runBlocking { classToTest.flush() }).isFalse()
        assertThat(classToTest.state.value.saveError?.text).isEqualTo(Res.string.notesSaveFailed)
        saveStatus = HttpStatusCode.OK
        classToTest.append("Second")
        assertThat(classToTest.state.value.text.free).isEqualTo("From Shifa AI\n\nSecond")
        assertThat(runBlocking { classToTest.flush() }).isTrue()
        assertThat(classToTest.state.value.saveError).isNull()
        // The pending 2 s timer was cancelled by the flush: nothing more is sent.
        scheduler.advanceTimeBy(5_000)
        assertThat(puts()).hasSize(2)
    }

    @Test
    fun `a draft saved as a note reads the notes and drafts again`() {
        val classToTest = opened()
        drafts = "[]"
        classToTest.confirm(classToTest.state.value.drafts!!.single())
        settle { classToTest.state.value.drafts?.isEmpty() == true }
        assertThat(calls).contains("""POST ai/draft/d1/confirm {"patientId":14,"appointmentId":7}""")
        assertThat(classToTest.state.value.busy).isEmpty()
    }

    @Test
    fun `an edit during a save doesn't cancel it and is saved after it, in order`() {
        notes = "[]"
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow =
            MockEngine { req ->
                val path = req.url.encodedPath.removePrefix("/api/")
                val body = req.body.toByteArray().decodeToString()
                calls += "${req.method.value} $path $body".trim()
                when {
                    path.endsWith("consultation-notes") && req.method.value == "PUT" -> {
                        if (calls.count { it.startsWith("PUT") } == 1) gate.await()
                        respond("", HttpStatusCode.OK, json)
                    }
                    path.endsWith("consultation-notes") -> respond(notes, HttpStatusCode.OK, json)
                    else -> respond(drafts, HttpStatusCode.OK, json)
                }
            }
        val classToTest = VisitNotes(7, { 14 }, scope, ConsultationRepository({ createHttpClient({ null }, slow) }))
        classToTest.edit { it.copy(free = "First") }
        scheduler.advanceTimeBy(2_100)
        settle { classToTest.state.value.saving }
        classToTest.edit { it.copy(free = "") }
        classToTest.edit { it.copy(free = "Second") }
        scheduler.advanceTimeBy(2_100)
        gate.complete(Unit)
        settle { puts().size == 2 && !classToTest.state.value.saving && !classToTest.state.value.dirty }
        assertThat(puts().map { it.substringAfter("{") }).containsExactly(
            """"body":"First"}""",
            """"body":"Second"}""",
        ).inOrder()
        assertThat(classToTest.state.value.saving).isFalse()
    }

    @Test
    fun `text the server already appended is held, not unsaved, and the next save keeps it`() {
        val classToTest = opened()
        classToTest.appendSaved(" Ibuprofen 400 mg\nPain in 36 ")
        assertThat(classToTest.state.value.text.free).isEqualTo("Earlier notes\n\nIbuprofen 400 mg\nPain in 36")
        assertThat(classToTest.state.value.dirty).isFalse()
        // A later read doesn't put the old note back over it.
        classToTest.load()
        settle { calls.count { it.startsWith("GET") && it.contains("consultation-notes") } == 2 }
        assertThat(classToTest.state.value.text.free).contains("Ibuprofen")
        classToTest.edit { it.copy(subjective = "Better today") }
        scheduler.advanceTimeBy(2_100)
        settle { puts().isNotEmpty() }
        assertThat(puts().single()).contains("Ibuprofen 400 mg")
    }

    @Test
    fun `a failing autosave is tracked once until a save goes through, a confirmed draft by its outcome`() {
        notes = "[]"
        val tracker = RecordingTracker()
        val classToTest =
            VisitNotes(
                7,
                { 14 },
                scope,
                ConsultationRepository({ createHttpClient({ null }, engine) }),
                tracker = tracker,
            )
        classToTest.load()
        settle { classToTest.state.value.notes != null }
        saveStatus = HttpStatusCode.InternalServerError
        classToTest.append("One")
        runBlocking { classToTest.flush() }
        classToTest.append("Two")
        runBlocking { classToTest.flush() }
        saveStatus = HttpStatusCode.OK
        classToTest.append("Three")
        runBlocking { classToTest.flush() }
        classToTest.confirm(classToTest.state.value.drafts!!.single())
        settle { classToTest.state.value.busy.isEmpty() && tracker.events.size == 2 }
        assertThat(tracker.events)
            .containsExactly(VisitEvents.VisitNotesSaveFailed("server"), VisitEvents.VisitAiDraftConfirmed)
            .inOrder()
    }
}
