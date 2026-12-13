@file:Suppress("ktlint:standard:max-line-length") // JSON fixtures

package shifa.doctor.ui.briefingtrial

import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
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
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.briefingtrial.BriefingTrialRepository
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.briefingTrialOpenFailed
import shifa.doctor.generated.resources.briefingTrialSaveFailed
import shifa.doctor.stopAll

@OptIn(ExperimentalCoroutinesApi::class)
class BriefingTrialViewModelTest {
    private val created = mutableListOf<androidx.lifecycle.ViewModel>()
    private val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    private var openStatus = HttpStatusCode.OK
    private var scoreStatus = HttpStatusCode.NoContent
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val case =
        """{"case":{"caseId":1,"patientId":50,"patientName":"Trial patient 001","language":"UZ","scored":1,"written":2},"facts":[{"date":"2020-03-01","type":"DIAGNOSIS","region":"HEART_CIRCULATION","text":"Gipertoniya","tooth":null,"doctor":"Dr. A"}],"briefings":[{"id":11,"label":"A","text":"First","score":null,"comment":null},{"id":12,"label":"B","text":"Second","score":7,"comment":"ok"}],"expected":2}"""

    private val engine =
        MockEngine { req ->
            val path = req.url.encodedPath.substringAfter("/api/")
            val sent = if (req.method.value == "PUT") " " + req.body.toByteArray().decodeToString() else ""
            asked += "${req.method.value} $path$sent"
            when {
                path.endsWith("/open") ->
                    when (openStatus) {
                        HttpStatusCode.OK -> respond(case, openStatus, json)
                        else -> respond("""{"status":${openStatus.value},"requestId":"r-open"}""", openStatus, json)
                    }
                path.endsWith("/score") ->
                    if (scoreStatus == HttpStatusCode.NoContent) {
                        respond("", scoreStatus)
                    } else {
                        respond("""{"status":500,"requestId":"r-score"}""", scoreStatus, json)
                    }
                else -> respond("{}", HttpStatusCode.NotFound, json)
            }
        }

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

    private fun opened() =
        BriefingTrialViewModel(
            50,
            BriefingTrialRepository({ createHttpClient({ null }, engine) }),
        ).also { created += it }

    @Test
    fun `a trial patient shows the facts and both briefings with the scores already given`() {
        val classToTest = opened()
        settle { classToTest.state.value.open != null }
        val state = classToTest.state.value
        assertThat(asked).contains("POST ai/briefing-trial/patients/50/open")
        assertThat(state.open?.facts?.single()?.text).isEqualTo("Gipertoniya")
        assertThat(state.briefings.map { it.label }).containsExactly("A", "B").inOrder()
        assertThat(state.drafts[12]).isEqualTo(TrialDraft(7, "ok"))
        assertThat(state.drafts[11]).isEqualTo(TrialDraft())
        assertThat(state.incomplete).isFalse()
        assertThat(state.notInTrial).isFalse()
        // B has a score, A has none yet.
        assertThat(state.canSave).isFalse()
    }

    @Test
    fun `a patient outside the trial is briefed as usual`() {
        openStatus = HttpStatusCode.NotFound
        val classToTest = opened()
        settle { classToTest.state.value.notInTrial }
        assertThat(classToTest.state.value.notInTrial).isTrue()
        assertThat(classToTest.state.value.error).isNull()
    }

    @Test
    fun `scores are saved for every briefing, then the comparison closes`() {
        val classToTest = opened()
        settle { classToTest.state.value.open != null }
        classToTest.onScore(11, 11)
        assertThat(classToTest.state.value.drafts[11]?.score).isNull()
        classToTest.onScore(11, 4)
        classToTest.onComment(11, " misses the allergy ")
        assertThat(classToTest.state.value.canSave).isTrue()
        classToTest.save()
        settle { classToTest.state.value.saved }
        assertThat(
            asked,
        ).contains("""PUT ai/briefing-trial/briefings/11/score {"score":4,"comment":"misses the allergy"}""")
        assertThat(asked).contains("""PUT ai/briefing-trial/briefings/12/score {"score":7,"comment":"ok"}""")
        assertThat(classToTest.state.value.saved).isTrue()
        assertThat(classToTest.state.value.saving).isFalse()
    }

    @Test
    fun `a failed save keeps what was typed`() {
        val classToTest = opened()
        settle { classToTest.state.value.open != null }
        classToTest.onScore(11, 6)
        scoreStatus = HttpStatusCode.InternalServerError
        classToTest.save()
        settle { classToTest.state.value.saveError != null }
        val state = classToTest.state.value
        assertThat(state.saveError?.text).isEqualTo(Res.string.briefingTrialSaveFailed)
        assertThat(state.saveError?.requestId).isEqualTo("r-score")
        assertThat(state.saved).isFalse()
        assertThat(state.drafts[11]?.score).isEqualTo(6)
        assertThat(state.saving).isFalse()
    }

    @Test
    fun `briefings that cannot be read say so and can be asked for again`() {
        openStatus = HttpStatusCode.InternalServerError
        val classToTest = opened()
        settle { classToTest.state.value.error != null }
        assertThat(classToTest.state.value.error?.text).isEqualTo(Res.string.briefingTrialOpenFailed)
        assertThat(classToTest.state.value.error?.requestId).isEqualTo("r-open")
        openStatus = HttpStatusCode.OK
        classToTest.load()
        settle { classToTest.state.value.open != null }
        assertThat(classToTest.state.value.error).isNull()
    }
}
