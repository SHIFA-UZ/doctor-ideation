package shifa.doctor.ui.twin

import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import shifa.doctor.data.api.apiJson
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.SpokenAudio
import shifa.doctor.data.model.TwinBriefingStep
import shifa.doctor.data.model.TwinConfirmation
import shifa.doctor.data.model.TwinEntry
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.data.twin.TwinRepository
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.twinAskFailed
import shifa.doctor.generated.resources.twinBriefingFailed
import shifa.doctor.stopAll
import shifa.doctor.ui.patients.RecordTab
import shifa.doctor.ui.patients.recordTabs
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.SpeechPlayer

@OptIn(ExperimentalCoroutinesApi::class)
class PatientTwinViewModelTest {
    private companion object {
        // A label's height as a part of the stage's (ShifaDimens.TwinLabelHeight / TwinStageHeight).
        const val MIN_LABEL_STEP = 0.055f
    }

    private val created = mutableListOf<androidx.lifecycle.ViewModel>()

    // Each twin request takes the next answer.
    private val answers = ArrayDeque<Pair<HttpStatusCode, String>>()
    private val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val sent = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val client =
        createHttpClient(
            { null },
            MockEngine { req ->
                val path = req.url.encodedPath.substringAfter("/api/")
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                asked += path
                sent += (req.body as? io.ktor.http.content.TextContent)?.text.orEmpty()
                val (status, body) = answers.removeFirst()
                respond(body, status, json)
            },
        )

    // TWIN-10: Sevara's voice. Each asked text is noted; [voice] says whether a clip comes back.
    private val spoken = java.util.concurrent.CopyOnWriteArrayList<String>()
    private var voice = true
    private val player = FakeSpeechPlayer()

    private class FakeSpeechPlayer : SpeechPlayer {
        val played = java.util.concurrent.CopyOnWriteArrayList<Int>()
        var stops = 0

        // False: a clip plays to its end at once. True: it plays until it is stopped.
        var hold = false
        private var playing: CompletableDeferred<Boolean>? = null

        override suspend fun play(audio: ByteArray): Boolean {
            played += audio.size
            if (!hold) return true
            return CompletableDeferred<Boolean>().also { playing = it }.await()
        }

        override fun stop() {
            stops++
            playing?.complete(false)
        }
    }

    private fun classToTest() =
        PatientTwinViewModel(
            11,
            TwinRepository { client },
            { AppLanguage.English },
            speak = { text, _ ->
                spoken += text
                // A clip as long as its text, so the test can tell the clips apart.
                if (voice) {
                    Result.success(
                        SpokenAudio(ByteArray(text.length), "audio/mpeg"),
                    )
                } else {
                    Result.failure(Exception())
                }
            },
            player = { player },
        ).also { created += it }

    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() {
        created.stopAll()
        Dispatchers.resetMain()
    }

    private fun settle(check: () -> Boolean) {
        repeat(300) {
            // TWIN-10: the pauses of the told briefing pass at once.
            dispatcher.scheduler.advanceUntilIdle()
            if (check()) return
            Thread.sleep(10)
        }
    }

    private fun region(
        name: String,
        status: String,
    ) = """{"region":"$name","status":"$status","factCount":1}"""

    private fun twin(vararg regions: String) =
        """{"patientId":11,"alwaysRelevant":[],"regions":[${regions.joinToString(",")}],"entries":[]}"""

    private val failure = HttpStatusCode.InternalServerError to """{"error":500,"message":"x","status":500}"""

    @Test
    fun `the twin is read and opens on the region that needs attention`() {
        answers += HttpStatusCode.OK to
            twin(region("HEART_CIRCULATION", "INFO"), region("TEETH_MOUTH", "ATTENTION"), region("LUNGS", "NONE"))
        val classToTest = classToTest()

        classToTest.load()
        settle { classToTest.state.value.twin != null }

        val state = classToTest.state.value
        assertThat(asked).containsExactly("patients/11/twin")
        assertThat(state.region).isEqualTo("TEETH_MOUTH")
        // TWIN-04: the organs' view, where the twin opens, offers the teeth too; each view counts what it offers.
        assertThat(state.layer).isEqualTo(TwinLayer.Organs)
        assertThat(state.count(TwinLayer.Skeleton)).isEqualTo(1)
        assertThat(state.count(TwinLayer.Organs)).isEqualTo(3)
        assertThat(state.count(TwinLayer.Skin)).isEqualTo(0)
        assertThat(state.statusOf("HEART_CIRCULATION")).isEqualTo("INFO")
        assertThat(state.statusOf("SKIN")).isEqualTo("NONE")
        assertThat(state.error).isNull()
    }

    @Test
    fun `without attention a body region with information opens before the general one`() {
        answers += HttpStatusCode.OK to twin(region("GENERAL", "INFO"), region("LUNGS", "INFO"))
        val classToTest = classToTest()

        classToTest.load()
        settle { classToTest.state.value.twin != null }

        assertThat(classToTest.state.value.region).isEqualTo("LUNGS")
    }

    @Test
    fun `a failed first read shows the error and a failed re-read keeps the twin`() {
        answers += failure
        answers += HttpStatusCode.OK to twin(region("LUNGS", "INFO"))
        answers += failure
        val classToTest = classToTest()

        classToTest.load()
        settle { classToTest.state.value.error != null }
        assertThat(classToTest.state.value.twin).isNull()
        assertThat(classToTest.state.value.error).isNotNull()

        classToTest.load()
        settle { classToTest.state.value.twin != null }
        assertThat(classToTest.state.value.error).isNull()

        classToTest.load()
        settle { asked.size == 3 && answers.isEmpty() }
        Thread.sleep(50)
        assertThat(classToTest.state.value.twin).isNotNull()
        assertThat(classToTest.state.value.error).isNull()
    }

    @Test
    fun `the chosen region and layer are kept across a re-read`() {
        answers += HttpStatusCode.OK to twin(region("TEETH_MOUTH", "ATTENTION"))
        answers += HttpStatusCode.OK to twin(region("TEETH_MOUTH", "ATTENTION"))
        val classToTest = classToTest()
        classToTest.load()
        settle { classToTest.state.value.twin != null }

        classToTest.show(TwinLayer.Vessels)
        classToTest.select("AORTA")
        classToTest.load()
        settle { asked.size == 2 && answers.isEmpty() }
        Thread.sleep(50)

        assertThat(classToTest.state.value.region).isEqualTo("AORTA")
        assertThat(classToTest.state.value.layer).isEqualTo(TwinLayer.Vessels)
    }

    @Test
    fun `each view offers its own groups and opens on what it holds`() {
        answers += HttpStatusCode.OK to
            twin(
                region("GENERAL", "INFO"),
                region("TEETH_MOUTH", "ATTENTION"),
                region("THIGH_KNEE_SHIN", "INFO"),
                region("MUSCLES_UPPER_ARM", "INFO"),
            )
        val classToTest = classToTest()
        classToTest.load()
        settle { classToTest.state.value.twin != null }

        // TWIN-04: the teeth are offered in the organs' view too, after the head's organs, so the twin opens there.
        assertThat(classToTest.state.value.layer).isEqualTo(TwinLayer.Organs)
        assertThat(classToTest.state.value.region).isEqualTo("TEETH_MOUTH")
        assertThat(classToTest.state.value.groups.map { it.key })
            .containsAtLeast("GENERAL", "EARS_NOSE_THROAT", "TEETH_MOUTH", "LUNGS")
            .inOrder()
        assertThat(classToTest.state.value.groups.map { it.key }).doesNotContain("THIGH_KNEE_SHIN")

        // They stay chosen in the skeleton view, their own, with the bones.
        classToTest.show(TwinLayer.Skeleton)
        assertThat(classToTest.state.value.region).isEqualTo("TEETH_MOUTH")
        assertThat(classToTest.state.value.groups.map { it.key })
            .containsAtLeast("GENERAL", "TEETH_MOUTH", "SPINE", "THIGH_KNEE_SHIN")
        assertThat(classToTest.state.value.groups.map { it.key }).doesNotContain("MUSCLES_UPPER_ARM")

        // Another view opens on its own group that holds something.
        classToTest.show(TwinLayer.Muscles)
        assertThat(classToTest.state.value.region).isEqualTo("MUSCLES_UPPER_ARM")
        assertThat(classToTest.state.value.groups.map { it.key }).contains("MUSCLES_THIGH")

        // A view with nothing on file opens on no group; General stays chosen across views.
        classToTest.show(TwinLayer.Skin)
        assertThat(classToTest.state.value.region).isNull()
        classToTest.select("GENERAL")
        classToTest.show(TwinLayer.Organs)
        assertThat(classToTest.state.value.region).isEqualTo("GENERAL")

        // Choosing a place the view shown offers keeps the view; one it doesn't offer brings its own.
        classToTest.select("TEETH_MOUTH")
        assertThat(classToTest.state.value.layer).isEqualTo(TwinLayer.Organs)
        classToTest.select("SPINE")
        assertThat(classToTest.state.value.layer).isEqualTo(TwinLayer.Skeleton)
        classToTest.select("TEETH_MOUTH")
        assertThat(classToTest.state.value.layer).isEqualTo(TwinLayer.Skeleton)
    }

    @Test
    fun `the teeth have their label on the figure in both views, on the free side`() {
        assertThat(BodyRegion.onFigure(TwinLayer.Organs)).contains(BodyRegion.TeethMouth)
        assertThat(BodyRegion.onFigure(TwinLayer.Skeleton)).contains(BodyRegion.TeethMouth)
        assertThat(BodyRegion.onFigure(TwinLayer.Muscles)).doesNotContain(BodyRegion.TeethMouth)
        assertThat(BodyRegion.TeethMouth.spotIn(TwinLayer.Organs)!!.left).isTrue()
        assertThat(BodyRegion.TeethMouth.spotIn(TwinLayer.Skeleton)!!.left).isFalse()
    }

    @Test
    fun `a fact several doctors confirmed names them once each and opens the viewer's own visit`() {
        val once = TwinEntry(key = "fact-1", kind = TwinEntry.FACT, doctorId = 4, doctorName = " Dilnoza Karimova ")
        assertThat(once.confirmers).containsExactly("Dilnoza Karimova")
        assertThat(once.copy(appointmentId = 10).visitOf(4)).isEqualTo(10)
        assertThat(once.copy(appointmentId = 10).visitOf(9)).isNull()
        assertThat(once.copy(appointmentId = 10).visitOf(null)).isNull()

        val shared =
            once.copy(
                appointmentId = 10,
                confirmedBy =
                    listOf(
                        TwinConfirmation(4, "Dilnoza Karimova", "2026-11-20T10:00:00Z", 10),
                        TwinConfirmation(9, "Rustam Aliyev", "2026-12-01T10:00:00Z", 30),
                        TwinConfirmation(9, "Rustam Aliyev", "2026-12-07T10:00:00Z", 31),
                    ),
            )
        assertThat(shared.confirmers).containsExactly("Dilnoza Karimova", "Rustam Aliyev").inOrder()
        assertThat(shared.visitOf(4)).isEqualTo(10)
        assertThat(shared.visitOf(9)).isEqualTo(31)
        assertThat(shared.visitOf(5)).isNull()
        assertThat(visitOpener(shared, 9) {}).isNotNull()
        assertThat(visitOpener(shared, 5) {}).isNull()
    }

    @Test
    fun `a twin opened again shows what was read last at once, and reads it again`() {
        answers += HttpStatusCode.OK to twin(region("LUNGS", "ATTENTION"))
        answers += HttpStatusCode.OK to twin(region("LUNGS", "ATTENTION"), region("LIVER", "INFO"))
        val repo = TwinRepository { client }
        val first = PatientTwinViewModel(11, repo, { AppLanguage.English }).also { created += it }
        first.load()
        settle { first.state.value.twin != null }

        val classToTest = PatientTwinViewModel(11, repo, { AppLanguage.English }).also { created += it }
        // Before anything is read: the last twin, opened on what needs attention.
        assertThat(classToTest.state.value.twin?.regions).hasSize(1)
        assertThat(classToTest.state.value.region).isEqualTo("LUNGS")

        classToTest.load()
        settle { classToTest.state.value.twin?.regions?.size == 2 }
        assertThat(classToTest.state.value.region).isEqualTo("LUNGS")
        // Another patient, and the same one after the session ended, start empty.
        assertThat(
            PatientTwinViewModel(12, repo, { AppLanguage.English }).also { created += it }.state.value.twin,
        ).isNull()
        repo.clear()
        assertThat(
            PatientTwinViewModel(11, repo, { AppLanguage.English }).also { created += it }.state.value.twin,
        ).isNull()
    }

    @Test
    fun `every backend place is a group of one view and the pictured ones have their label`() {
        assertThat(BodyRegion.entries.map { it.key }).containsNoDuplicates()
        assertThat(BodyRegion.entries.filter { it.view == null }).containsExactly(BodyRegion.General)
        // TWIN-04: the organs' view has the teeth as its eighth pictured group.
        assertThat(TwinLayer.entries.map { BodyRegion.onFigure(it).size }).containsExactly(8, 9, 10, 7, 4).inOrder()
        assertThat(BodyRegion.entries.filter { (it.picture == null) != (it.spot == null) }).isEmpty()
        // No two labels of a view's side overlap: their centres are at least a label's height apart on the stage.
        TwinLayer.entries.forEach { layer ->
            BodyRegion.onFigure(layer).mapNotNull { it.spotIn(layer) }.groupBy { it.left }.values.forEach { side ->
                val ys = side.map { it.chipY }.sorted()
                assertThat(ys.zipWithNext { a, b -> b - a }.all { it >= MIN_LABEL_STEP }).isTrue()
            }
        }
    }

    @Test
    fun `a briefing is written for the chosen tooth, and one that fails says so`() {
        answers += HttpStatusCode.OK to
            """{"patientId":11,"regions":[],"entries":[
              {"key":"fact-1","kind":"FACT","region":"TEETH_MOUTH","tooth":46,"at":"2026-12-07T05:00:00Z"},
              {"key":"fact-2","kind":"FACT","region":"TEETH_MOUTH","tooth":36,"at":"2026-12-07T05:00:00Z"},
              {"key":"fact-3","kind":"DRAFT_FACT","region":"LUNGS","at":"2026-12-07T05:00:00Z"}]}"""
        answers += HttpStatusCode.OK to
            """{"briefing":"Tooth 46 was filled.","factCount":1,"region":"TEETH_MOUTH","tooth":46}"""
        answers += failure
        val classToTest = classToTest()
        classToTest.load()
        settle { classToTest.state.value.twin != null }

        classToTest.select("TEETH_MOUTH")
        classToTest.tooth(46)
        assertThat(classToTest.state.value.teeth).containsExactly(36, 46).inOrder()
        // TWIN-05: the history follows the chosen place and tooth.
        assertThat(classToTest.state.value.tooth).isEqualTo(46)
        assertThat(classToTest.state.value.whole).isFalse()
        assertThat(classToTest.state.value.briefable("TEETH_MOUTH", 46)).isTrue()
        // A fact still to confirm is not briefed on.
        assertThat(classToTest.state.value.briefable("LUNGS")).isFalse()

        classToTest.brief("TEETH_MOUTH", 46)
        settle { classToTest.state.value.briefing?.text != null }
        assertThat(asked.last()).isEqualTo("ai/twin-briefing/11")
        assertThat(classToTest.state.value.briefing?.text).isEqualTo("Tooth 46 was filled.")
        assertThat(classToTest.state.value.briefing?.factCount).isEqualTo(1)

        classToTest.brief(null)
        settle { classToTest.state.value.briefing?.error != null }
        assertThat(classToTest.state.value.briefing?.error?.text).isEqualTo(Res.string.twinBriefingFailed)
        assertThat(classToTest.state.value.briefing?.tooth).isNull()

        classToTest.closeBriefing()
        assertThat(classToTest.state.value.briefing).isNull()
        // Another region drops the chosen tooth.
        classToTest.select("LUNGS")
        assertThat(classToTest.state.value.tooth).isNull()
    }

    private val story =
        """{"briefing":"One. Two. Three.","factCount":3,"steps":[
          {"text":"One.","entries":["fact-1"]},{"text":"Two two.","entries":["fact-2","fact-3"]},
          {"text":"Three three three.","entries":[]}]}"""

    private fun briefed(answer: String = story): PatientTwinViewModel {
        answers += HttpStatusCode.OK to answer
        return classToTest().also { it.brief(null) }
    }

    @Test
    fun `Sevara tells the briefing step by step aloud, to its end`() {
        val classToTest = briefed()

        settle { classToTest.state.value.briefing?.finished == true }

        val told = classToTest.state.value.briefing!!
        assertThat(told.steps.map { it.text }).containsExactly("One.", "Two two.", "Three three three.").inOrder()
        assertThat(spoken).containsExactly("One.", "Two two.", "Three three three.").inOrder()
        assertThat(player.played).containsExactly(4, 8, 18).inOrder()
        assertThat(told.step).isEqualTo(2)
        assertThat(told.playing).isFalse()
        assertThat(told.voiceFailed).isFalse()
        assertThat(told.told).containsExactly("fact-1", "fact-2", "fact-3")
    }

    @Test
    fun `while a step is spoken the next one's voice is fetched, and the entries told so far are known`() {
        player.hold = true
        val classToTest = briefed()

        settle { classToTest.state.value.briefing?.speaking == true }

        val now = classToTest.state.value.briefing!!
        assertThat(now.step).isEqualTo(0)
        assertThat(now.playing).isTrue()
        assertThat(spoken).containsExactly("One.", "Two two.").inOrder()
        assertThat(now.told).containsExactly("fact-1")
        assertThat(now.telling).containsExactly("fact-1")
    }

    @Test
    fun `without the voice the briefing goes on as text`() {
        voice = false
        val classToTest = briefed()

        settle { classToTest.state.value.briefing?.finished == true }

        val told = classToTest.state.value.briefing!!
        assertThat(told.voiceFailed).isTrue()
        assertThat(told.voiced).isFalse()
        assertThat(player.played).isEmpty()
        // The voice is asked once, not again for every step.
        assertThat(spoken).containsExactly("One.")
        assertThat(told.step).isEqualTo(2)
    }

    @Test
    fun `the doctor pauses, steps, goes on and turns the voice off`() {
        player.hold = true
        val classToTest = briefed()
        settle { classToTest.state.value.briefing?.speaking == true }

        classToTest.pauseStory()
        var now = classToTest.state.value.briefing!!
        assertThat(now.playing).isFalse()
        assertThat(now.speaking).isFalse()
        assertThat(player.stops).isAtLeast(1)
        // A clip stopped by the pause is not a voice that failed.
        assertThat(now.voiceFailed).isFalse()

        // Paused, a step is only shown.
        classToTest.step(2)
        classToTest.step(7)
        now = classToTest.state.value.briefing!!
        assertThat(now.step).isEqualTo(2)
        assertThat(now.playing).isFalse()

        // Play goes on from the step shown; playing, another step is told at once.
        classToTest.playPause()
        settle { classToTest.state.value.briefing?.speaking == true }
        assertThat(classToTest.state.value.briefing?.step).isEqualTo(2)
        classToTest.step(1)
        settle { classToTest.state.value.briefing?.let { it.speaking && it.step == 1 } == true }
        assertThat(player.played.last()).isEqualTo(8)

        // The voice off: the story goes on in silence to its end.
        val before = player.played.size
        classToTest.sound(false)
        settle { classToTest.state.value.briefing?.finished == true }
        assertThat(player.played).hasSize(before)
        assertThat(classToTest.state.value.briefing?.sound).isFalse()

        // After the end, play starts again from the first step, and the next briefing keeps the choice of no voice.
        classToTest.playPause()
        assertThat(classToTest.state.value.briefing?.step).isEqualTo(0)
        classToTest.closeBriefing()
        assertThat(classToTest.state.value.briefing).isNull()
    }

    @Test
    fun `a question stops the story and Sevara answers it aloud with its sources`() {
        player.hold = true
        val classToTest = briefed()
        settle { classToTest.state.value.briefing?.speaking == true }
        answers += HttpStatusCode.OK to """{"answer":"Penicillin.","entries":["fact-2"]}"""
        answers += HttpStatusCode.OK to """{"answer":"Since 2019.","entries":[]}"""

        // Nothing written: nothing is asked.
        classToTest.ask()
        assertThat(asked).hasSize(1)

        classToTest.question("  Any allergy? ")
        classToTest.ask()
        settle { classToTest.state.value.briefing?.let { it.answer != null && it.speaking } == true }

        var now = classToTest.state.value.briefing!!
        assertThat(asked.last()).isEqualTo("ai/twin-briefing/11/ask")
        assertThat(sent.last()).contains(""""question":"Any allergy?"""")
        assertThat(now.playing).isFalse()
        assertThat(now.asking).isFalse()
        assertThat(now.question).isEmpty()
        assertThat(now.answer).isEqualTo(TwinAnswerUi("Any allergy?", "Penicillin.", listOf("fact-2")))
        assertThat(spoken.last()).isEqualTo("Penicillin.")
        // The story stays on the step it was at.
        assertThat(now.step).isEqualTo(0)

        // The next question takes the earlier one along.
        classToTest.dictated("Since when?")
        classToTest.ask()
        settle { classToTest.state.value.briefing?.answer?.text == "Since 2019." }
        assertThat(sent.last()).contains(""""earlier":[{"question":"Any allergy?","answer":"Penicillin."}]""")
        assertThat(classToTest.state.value.briefing?.asked).hasSize(2)

        // Play goes on with the story and takes the answer away.
        classToTest.playPause()
        settle { classToTest.state.value.briefing?.let { it.playing && it.speaking } == true }
        now = classToTest.state.value.briefing!!
        assertThat(now.answer).isNull()
        assertThat(now.step).isEqualTo(0)
    }

    @Test
    fun `Sevara is asked without a briefing, the twin is read for her sources and nothing is told`() {
        answers += HttpStatusCode.OK to twin(region("LUNGS", "INFO"))
        answers += HttpStatusCode.OK to """{"answer":"Penicillin.","entries":["fact-2"]}"""
        val classToTest = classToTest()

        classToTest.openAsk()
        settle { classToTest.state.value.twin != null }

        var now = classToTest.state.value.briefing!!
        assertThat(now.askOnly).isTrue()
        // No briefing was asked for and nothing is being written or told.
        assertThat(asked).containsExactly("patients/11/twin")
        assertThat(now.writing).isFalse()
        assertThat(now.playing).isFalse()
        assertThat(spoken).isEmpty()

        classToTest.question("Any allergy?")
        classToTest.ask()
        settle { classToTest.state.value.briefing?.answer != null }
        now = classToTest.state.value.briefing!!
        assertThat(asked.last()).isEqualTo("ai/twin-briefing/11/ask")
        assertThat(now.answer?.text).isEqualTo("Penicillin.")
        assertThat(now.askOnly).isTrue()
        assertThat(spoken).containsExactly("Penicillin.")

        // Play has no story to go on with: the answer stays.
        classToTest.playPause()
        assertThat(classToTest.state.value.briefing?.answer).isNotNull()
        classToTest.closeBriefing()
        assertThat(classToTest.state.value.briefing).isNull()
    }

    @Test
    fun `a question that fails stays in the field and says so`() {
        voice = false
        val classToTest = briefed()
        settle { classToTest.state.value.briefing?.finished == true }
        answers += failure

        classToTest.question("Any allergy?")
        classToTest.ask()
        settle { classToTest.state.value.briefing?.askError != null }

        val now = classToTest.state.value.briefing!!
        assertThat(now.askError?.text).isEqualTo(Res.string.twinAskFailed)
        assertThat(now.question).isEqualTo("Any allergy?")
        assertThat(now.asking).isFalse()
        assertThat(now.answer).isNull()
        // The briefing itself is still there.
        assertThat(now.error).isNull()
        assertThat(now.steps).hasSize(3)
    }

    @Test
    fun `a backend that sends no steps is told as one`() {
        val classToTest = briefed("""{"briefing":"Tooth 46 was filled. It healed.","factCount":1}""")

        settle { classToTest.state.value.briefing?.finished == true }

        assertThat(classToTest.state.value.briefing?.steps?.map { it.text })
            .containsExactly("Tooth 46 was filled. It healed.")
        assertThat(PatientTwinViewModel.readingMs("Hi.")).isEqualTo(2_500L)
        assertThat(PatientTwinViewModel.readingMs("x".repeat(100))).isEqualTo(5_500L)
        assertThat(PatientTwinViewModel.readingMs("x".repeat(1_000))).isEqualTo(12_000L)
    }

    @Test
    fun `the time row holds the days of the told entries, oldest first, each entry at its first step`() {
        fun dated(
            key: String,
            day: Int,
        ) = DatedEntry(TwinEntry(key = key), kotlinx.datetime.LocalDate(2026, 12, day))
        val steps =
            listOf(
                TwinBriefingStep("Allergy.", listOf("c")),
                TwinBriefingStep("Earlier.", listOf("a", "b", "gone")),
                TwinBriefingStep("Again.", listOf("c", "d")),
            )

        val stops = storyStops(steps, listOf(dated("a", 1), dated("b", 5), dated("c", 5), dated("d", 9), dated("e", 3)))

        assertThat(stops.map { it.date.dayOfMonth }).containsExactly(1, 5, 9).inOrder()
        assertThat(stops[1].marks.map { it.entry.key to it.step }).containsExactly("c" to 0, "b" to 1).inOrder()
        assertThat(stops.map { it.step }).containsExactly(1, 0, 2).inOrder()
        assertThat(storyStops(listOf(TwinBriefingStep("Words only.")), emptyList())).isEmpty()
    }

    @Test
    fun `only the pictures the figure shows are read`() {
        val status = mapOf("TEETH_MOUTH" to "ATTENTION", "LUNGS" to "INFO")
        val statusOf = { region: String -> status[region] ?: "NONE" }

        assertThat(neededPictures(statusOf, "LIVER", TwinLayer.Organs))
            .containsExactly(TWIN_BASE, TWIN_FAINT, "twin_g_bone_jaw", "twin_lungs_teal", "twin_liver_teal")
        // The skeleton view lights its own groups: the teeth that need attention and the chosen bones.
        assertThat(neededPictures(statusOf, "SKULL", TwinLayer.Skeleton))
            .containsExactly(TWIN_BASE, "twin_g_bone_skull", "twin_g_bone_jaw")
        // The muscle view brings its own picture and none of the other views' groups.
        assertThat(neededPictures(statusOf, null, TwinLayer.Muscles)).containsExactly(TWIN_BASE, "twin_view_muscles")
    }

    private fun history() =
        apiJson.decodeFromString(
            PatientTwin.serializer(),
            """{"entries":[
              {"key":"visit-1","kind":"PLANNED_VISIT","region":"TEETH_MOUTH","at":"2026-12-12T04:00:00Z"},
              {"key":"fact-2","kind":"FACT","type":"DIAGNOSIS","region":"TEETH_MOUTH","title":"Deep caries",
               "tooth":46,"doctorId":1,"doctorName":"Dilnoza Karimova","at":"2026-12-06T20:30:00Z"},
              {"key":"fact-3","kind":"DRAFT_FACT","type":"SYMPTOM","region":"LUNGS","title":"Cough",
               "doctorId":1,"doctorName":"Dilnoza Karimova","at":"2026-12-07T05:00:00Z"},
              {"key":"fact-1","kind":"FACT","type":"ALLERGY","region":"GENERAL","title":"Penicillin",
               "at":"2025-03-02T05:00:00Z","confirmedBy":[
                 {"doctorId":1,"doctorName":"Dilnoza Karimova","at":"2025-03-02T05:00:00Z"},
                 {"doctorId":2,"doctorName":"Rustam Aliyev","at":"2026-12-07T05:00:00Z"}]},
              {"key":"doc-1","kind":"DOCUMENT","type":"IMAGING","region":"LUNGS","title":"Chest X-ray",
               "at":"2024-10-18T00:00:00Z"},
              {"key":"fact-0","kind":"FACT","region":"LUNGS","at":"not a time"}]}""",
        )

    private val tashkent = PracticeClock("Asia/Tashkent")
    private val today = kotlinx.datetime.LocalDate(2026, 12, 10)

    @Test
    fun `the history lists the entries by practice day, newest first, without the unreadable ones`() {
        val entries = datedEntries(history(), tashkent)

        assertThat(entries.map { it.entry.key })
            .containsExactly("visit-1", "fact-2", "fact-3", "fact-1", "doc-1")
            .inOrder()
        // 20:30 UTC on the 6th is already the 7th in Tashkent.
        assertThat(entries[1].date.toString()).isEqualTo("2026-12-07")
        assertThat(entryYears(entries)).containsExactly(2026, 2025, 2024).inOrder()
    }

    @Test
    fun `the coverage counts what is on file, each doctor once, and names the next visit`() {
        val cover = coverage(datedEntries(history(), tashkent), today)

        assertThat(cover.since.toString()).isEqualTo("2024-10-18")
        // The booked visit is not on file yet.
        assertThat(cover.entries).isEqualTo(4)
        assertThat(cover.doctors).isEqualTo(2)
        assertThat(cover.documents).isEqualTo(1)
        assertThat(cover.next.toString()).isEqualTo("2026-12-12")
        assertThat(coverage(emptyList(), today)).isEqualTo(HistoryCoverage())
    }

    @Test
    fun `the timeline has a row per place with something on file and a mark per month`() {
        val lines = timeline(datedEntries(history(), tashkent), today)

        assertThat(lines.years).containsExactly(2024, 2025, 2026).inOrder()
        // The twin's order: General, the lungs (an organ), the teeth (a bone group).
        assertThat(lines.lanes.map { it.key }).containsExactly("GENERAL", "LUNGS", "TEETH_MOUTH").inOrder()
        val lungs = lines.lanes[1].bubbles
        assertThat(lungs.map { it.year to it.month }).containsExactly(2024 to 10, 2026 to 12).inOrder()
        // A fact still to confirm marks its month for attention.
        assertThat(lungs[1].attention).isTrue()
        // The teeth's December holds a fact and a booked visit: two entries, not "planned" only.
        val teeth = lines.lanes[2].bubbles.single()
        assertThat(teeth.count).isEqualTo(2)
        assertThat(teeth.planned).isFalse()
        // Across all years a mark stands in its year's third; in its own year, in its month's twelfth.
        assertThat(lines.position(lungs[0], null)).isWithin(0.001f).of(9.5f / 36f)
        assertThat(lines.position(lungs[0], 2024)).isWithin(0.001f).of(9.5f / 12f)
        assertThat(lines.position(lungs[0], 2026)).isNull()
        assertThat(lines.position(today, null)).isWithin(0.001f).of((2f + (11f + 9f / 31f) / 12f) / 3f)
        // A patient with nothing on file has no timeline.
        assertThat(timeline(emptyList(), today)).isEqualTo(TwinTimeline())
    }

    @Test
    fun `the history's filters take their kinds and the search reads titles, doctors and teeth`() {
        val entries = history().entries.associateBy { it.key }
        val fact = entries.getValue("fact-2")
        val draft = entries.getValue("fact-3")
        val allergy = entries.getValue("fact-1")

        assertThat(HistoryFilter.Diagnoses.takes(fact)).isTrue()
        assertThat(HistoryFilter.Diagnoses.takes(draft)).isFalse()
        assertThat(HistoryFilter.Symptoms.takes(draft)).isTrue()
        assertThat(HistoryFilter.Medicines.takes(allergy)).isTrue()
        assertThat(HistoryFilter.Documents.takes(entries.getValue("doc-1"))).isTrue()
        assertThat(HistoryFilter.Documents.takes(fact)).isFalse()
        assertThat(HistoryFilter.Planned.takes(entries.getValue("visit-1"))).isTrue()
        assertThat(HistoryFilter.entries.filter { it.takes(fact) })
            .containsExactly(HistoryFilter.All, HistoryFilter.Diagnoses)

        assertThat(matches(fact, "  ")).isTrue()
        assertThat(matches(fact, "caries dilnoza")).isTrue()
        assertThat(matches(fact, "46")).isTrue()
        assertThat(matches(fact, "caries rustam")).isFalse()
        // Every doctor who confirmed a fact is found, and what the screen adds (the kind, the place).
        assertThat(matches(allergy, "rustam")).isTrue()
        assertThat(matches(fact, "teeth", more = "Diagnosis Teeth and jaw")).isTrue()
    }

    @Test
    fun `the history shows the whole patient until a place is chosen, and clearing brings everything back`() {
        answers += HttpStatusCode.OK to twin(region("HEART_CIRCULATION", "ATTENTION"), region("LUNGS", "INFO"))
        val classToTest = classToTest()
        classToTest.load()
        settle { classToTest.state.value.twin != null }

        // The twin opens on what needs attention, but the history starts with everything.
        assertThat(classToTest.state.value.region).isEqualTo("HEART_CIRCULATION")
        assertThat(classToTest.state.value.whole).isTrue()
        assertThat(classToTest.state.value.narrowed).isFalse()

        // A month of the lungs on the timeline: the lungs, in that year.
        classToTest.month("LUNGS", 2024)
        assertThat(classToTest.state.value.region).isEqualTo("LUNGS")
        assertThat(classToTest.state.value.whole).isFalse()
        assertThat(classToTest.state.value.year).isEqualTo(2024)

        classToTest.wholePatient()
        assertThat(classToTest.state.value.whole).isTrue()
        // The place stays chosen on the figure.
        assertThat(classToTest.state.value.region).isEqualTo("LUNGS")
        assertThat(classToTest.state.value.narrowed).isTrue()

        classToTest.only(HistoryFilter.Diagnoses)
        classToTest.search("cough")
        classToTest.clearHistory()
        assertThat(classToTest.state.value.narrowed).isFalse()
        assertThat(classToTest.state.value.filter).isEqualTo(HistoryFilter.All)
        assertThat(classToTest.state.value.search).isEmpty()
        assertThat(classToTest.state.value.year).isNull()
    }

    @Test
    fun `doctors get the twin after the overview and clinic staff get no twin and no forms`() {
        assertThat(recordTabs(staff = false).take(2)).containsExactly(RecordTab.Overview, RecordTab.Twin).inOrder()
        assertThat(recordTabs(staff = false)).containsExactlyElementsIn(RecordTab.entries)
        assertThat(recordTabs(staff = true)).containsNoneOf(RecordTab.Twin, RecordTab.Forms)
    }
}
