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
import shifa.doctor.data.twin.TwinRepository
import shifa.doctor.stopAll
import shifa.doctor.ui.patients.RecordTab
import shifa.doctor.ui.patients.recordTabs
import shifa.doctor.utils.PracticeClock

@OptIn(ExperimentalCoroutinesApi::class)
class PatientTwinViewModelTest {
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

    private fun classToTest() = PatientTwinViewModel(11, TwinRepository { client }).also { created += it }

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

        classToTest.select("LIVER")
        classToTest.show(TwinLayer.Vessels)
        classToTest.load()
        settle { asked.size == 2 && answers.isEmpty() }
        Thread.sleep(50)

        assertThat(classToTest.state.value.region).isEqualTo("LIVER")
        assertThat(classToTest.state.value.layer).isEqualTo(TwinLayer.Vessels)
    }

    @Test
    fun `only the pictures the figure shows are read`() {
        val status = mapOf("TEETH_MOUTH" to "ATTENTION", "LUNGS" to "INFO")
        val statusOf = { region: String -> status[region] ?: "NONE" }

        assertThat(neededPictures(statusOf, "LIVER", TwinLayer.Skeleton))
            .containsExactly(TWIN_BASE, TWIN_FAINT, "twin_teeth_red", "twin_lungs_teal", "twin_liver_teal")
        // The muscle layer hides the faint organs and brings its own picture.
        assertThat(neededPictures(statusOf, null, TwinLayer.Muscles))
            .containsExactly(TWIN_BASE, "twin_view_muscles", "twin_teeth_red", "twin_lungs_teal")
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
        assertThat(historyLanes(days)).containsExactly(BodyRegion.TeethMouth, BodyRegion.Lungs).inOrder()
    }

    @Test
    fun `doctors get the twin after the overview and clinic staff get no twin and no forms`() {
        assertThat(recordTabs(staff = false).take(2)).containsExactly(RecordTab.Overview, RecordTab.Twin).inOrder()
        assertThat(recordTabs(staff = false)).containsExactlyElementsIn(RecordTab.entries)
        assertThat(recordTabs(staff = true)).containsNoneOf(RecordTab.Twin, RecordTab.Forms)
    }
}
