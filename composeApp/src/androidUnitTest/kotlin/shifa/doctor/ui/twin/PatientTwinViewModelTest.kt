package shifa.doctor.ui.twin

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
import org.junit.After
import org.junit.Before
import org.junit.Test
import shifa.doctor.data.api.apiJson
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.TwinConfirmation
import shifa.doctor.data.model.TwinEntry
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.data.twin.TwinRepository
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.twinBriefingFailed
import shifa.doctor.stopAll
import shifa.doctor.ui.patients.RecordTab
import shifa.doctor.ui.patients.recordTabs
import shifa.doctor.utils.PracticeClock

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
    private val client =
        createHttpClient(
            { null },
            MockEngine { req ->
                val path = req.url.encodedPath.substringAfter("/api/")
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                asked += path
                val (status, body) = answers.removeFirst()
                respond(body, status, json)
            },
        )

    private fun classToTest() =
        PatientTwinViewModel(11, TwinRepository { client }, { AppLanguage.English }).also { created += it }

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
        assertThat(classToTest.state.value.chosen.map { it.key }).containsExactly("fact-1")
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

    @Test
    fun `the history groups entries by practice day, oldest first`() {
        val twin =
            apiJson.decodeFromString(
                PatientTwin.serializer(),
                """{"entries":[
                  {"key":"visit-1","kind":"PLANNED_VISIT","region":"TEETH_MOUTH","at":"2026-12-12T04:00:00Z"},
                  {"key":"fact-2","kind":"FACT","region":"TEETH_MOUTH","at":"2026-12-06T20:30:00Z"},
                  {"key":"fact-1","kind":"FACT","region":"LUNGS","at":"2026-12-07T05:00:00Z"},
                  {"key":"fact-0","kind":"FACT","region":"LUNGS","at":"not a time"}]}""",
            )

        val days = historyDays(twin, PracticeClock("Asia/Tashkent"))

        // 20:30 UTC on the 6th is already the 7th in Tashkent.
        assertThat(days.map { it.date.toString() }).containsExactly("2026-12-07", "2026-12-12").inOrder()
        assertThat(days[0].entries.map { it.key }).containsExactly("fact-2", "fact-1")
        assertThat(days[0].planned).isFalse()
        assertThat(days[1].planned).isTrue()
        assertThat(historyLanes(days)).containsExactly(BodyRegion.Lungs, BodyRegion.TeethMouth).inOrder()
    }

    @Test
    fun `doctors get the twin after the overview and clinic staff get no twin and no forms`() {
        assertThat(recordTabs(staff = false).take(2)).containsExactly(RecordTab.Overview, RecordTab.Twin).inOrder()
        assertThat(recordTabs(staff = false)).containsExactlyElementsIn(RecordTab.entries)
        assertThat(recordTabs(staff = true)).containsNoneOf(RecordTab.Twin, RecordTab.Forms)
    }
}
