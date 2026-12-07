@file:Suppress("ktlint:standard:max-line-length")

package shifa.doctor.ui.tasks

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
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Test
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.model.TaskStatus
import shifa.doctor.data.tasks.TasksRepository
import shifa.doctor.data.tracking.RecordingTracker
import shifa.doctor.data.tracking.events.HomeEvents
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.couldNotLoadTask
import shifa.doctor.generated.resources.failedToActivate
import shifa.doctor.generated.resources.failedToCancel
import shifa.doctor.generated.resources.taskActivated
import shifa.doctor.generated.resources.taskCancelled
import shifa.doctor.stopAll
import shifa.doctor.ui.navigation.ShellNotice

@OptIn(ExperimentalCoroutinesApi::class)
class TaskDetailViewModelTest {
    private val created = mutableListOf<androidx.lifecycle.ViewModel>()

    private val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    private var taskStatus = HttpStatusCode.OK
    private var cancelStatus = HttpStatusCode.OK
    private var activateStatus = HttpStatusCode.OK

    // What the backend holds for task 7, and what the last activation sent.
    private var stored = "ACTIVE"
    private var activation = ""
    private var checksFail = false
    private var submitted = false
    private val task = """{"id":7,"patientId":14,"patientName":"B","taskName":"BP","category":"VITAL","status":"%s","startDate":"2026-11-01","inputType":"NUMERIC","timesPerDay":2,"patientTimeZone":"Asia/Tashkent"}"""
    private val repo =
        TasksRepository({
            createHttpClient(
                { null },
                MockEngine { req ->
                    val path = req.url.encodedPath.substringAfter("/api/")
                    asked += req.method.value + " " + path
                    val json = headersOf(HttpHeaders.ContentType, "application/json")
                    when {
                        path == "tasks/7/check-ins" && checksFail ->
                            respond(
                                "{}",
                                HttpStatusCode.InternalServerError,
                                json,
                            )
                        path == "tasks/7/check-ins" && submitted ->
                            respond(
                                """[{"id":2,"scheduledDate":"2026-11-02","scheduledTime":"08:00","status":"COMPLETED","numericValue":118}]""",
                                HttpStatusCode.OK,
                                json,
                            )
                        path == "tasks/7/check-ins" ->
                            respond(
                                """[{"id":1,"scheduledDate":"2026-11-01","scheduledTime":"08:00","status":"COMPLETED","numericValue":120},{"id":2,"scheduledDate":"2026-11-02","scheduledTime":"08:00","status":"PENDING"},{"id":3,"scheduledDate":"2026-11-02","scheduledTime":"20:00","status":"PENDING"}]""",
                                HttpStatusCode.OK,
                                json,
                            )
                        path == "tasks/7/cancel" ->
                            respond(
                                if (cancelStatus == HttpStatusCode.OK) {
                                    task.format(
                                        "CANCELLED",
                                    )
                                } else {
                                    """{"status":409,"requestId":"r-c"}"""
                                },
                                cancelStatus,
                                json,
                            )
                        path == "tasks/7/activate" -> {
                            activation = String(req.body.toByteArray())
                            if (activateStatus == HttpStatusCode.OK) {
                                stored = "ACTIVE"
                                respond(task.format("ACTIVE"), HttpStatusCode.OK, json)
                            } else {
                                respond("""{"status":409,"requestId":"r-a"}""", activateStatus, json)
                            }
                        }
                        path.startsWith("doctors/me") -> respond("{}", HttpStatusCode.OK, json)
                        path == "tasks/7" && taskStatus != HttpStatusCode.OK ->
                            respond(
                                """{"status":${taskStatus.value},"requestId":"r-t"}""",
                                taskStatus,
                                json,
                            )
                        else -> respond(task.format(stored), HttpStatusCode.OK, json)
                    }
                },
            )
        })

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        created.stopAll()
        Dispatchers.resetMain()
        ShellNotice.pending.value = null
    }

    private fun settle(check: () -> Boolean) {
        repeat(300) {
            if (check()) return
            Thread.sleep(10)
        }
    }

    private fun loaded() =
        TaskDetailViewModel(7, repo).also { created += it }.also { vm ->
            vm.load().also {
                settle { vm.state.value.task != null && vm.state.value.checkIns != null }
            }
        }

    @Test
    fun `the task and its check-ins, newest first`() {
        val s = loaded().state.value
        assertThat(s.task!!.name).isEqualTo("BP")
        assertThat(s.checkIns!!.map { it.id }).containsExactly(3L, 2L, 1L).inOrder()
        assertThat(s.checkIns!!.last().date).isEqualTo(LocalDate(2026, 11, 1))
        assertThat(s.canCancel).isTrue()
    }

    @Test
    fun `404 is not found, any other failure can be retried, check-ins fail on their own`() {
        taskStatus = HttpStatusCode.NotFound
        val gone = TaskDetailViewModel(7, repo).also { created += it }.also { it.load() }
        settle { gone.state.value.error != null }
        assertThat(gone.state.value.notFound).isTrue()
        taskStatus = HttpStatusCode.InternalServerError
        val broken = TaskDetailViewModel(7, repo).also { created += it }.also { it.load() }
        settle { broken.state.value.error != null }
        assertThat(broken.state.value.notFound).isFalse()
        assertThat(broken.state.value.error?.text).isEqualTo(Res.string.couldNotLoadTask)
        assertThat(broken.state.value.error?.requestId).isEqualTo("r-t")
        taskStatus = HttpStatusCode.OK
        checksFail = true
        val partial = TaskDetailViewModel(7, repo).also { created += it }.also { it.load() }
        settle { partial.state.value.task != null }
        assertThat(partial.state.value.checkInsFailed).isTrue()
        assertThat(partial.state.value.checkIns).isNull()
    }

    @Test
    fun `cancel asks first, sends once, then goes back with the banner, a refusal says so`() {
        val classToTest = loaded()
        classToTest.askCancel(true)
        classToTest.cancel()
        classToTest.cancel()
        settle { classToTest.state.value.cancelled }
        assertThat(asked.count { it == "PATCH tasks/7/cancel" }).isEqualTo(1)
        assertThat(classToTest.state.value.task!!.status).isEqualTo(TaskStatus.Cancelled)
        assertThat(ShellNotice.pending.value?.text).isEqualTo(Res.string.taskCancelled)
        assertThat(ShellNotice.pending.value?.success).isTrue()
        cancelStatus = HttpStatusCode.Conflict
        val refused = loaded()
        refused.askCancel(true)
        refused.cancel()
        settle { !refused.state.value.cancelling && !refused.state.value.askCancel }
        assertThat(refused.state.value.cancelled).isFalse()
        assertThat(ShellNotice.pending.value?.text).isEqualTo(Res.string.failedToCancel)
        assertThat(ShellNotice.pending.value?.requestId).isEqualTo("r-c")
    }

    @Test
    fun `a draft opens with its own values, is checked, then activated once with the corrections`() {
        stored = "DRAFT"
        val classToTest = loaded()
        assertThat(classToTest.state.value.canActivate).isTrue()
        assertThat(classToTest.state.value.canCancel).isFalse()
        classToTest.openActivation()
        assertThat(classToTest.state.value.activation).isEqualTo(TaskActivation("BP", "2", "7"))
        // A wrong number is said on Activate and nothing is sent.
        classToTest.editActivation { it.copy(timesPerDay = "0", days = "3") }
        classToTest.activate()
        assertThat(classToTest.state.value.activationTried).isTrue()
        assertThat(asked).doesNotContain("PATCH tasks/7/activate")
        classToTest.editActivation { it.copy(name = " Ibuprofen 400 mg ", timesPerDay = "3") }
        classToTest.activate()
        classToTest.activate()
        settle { classToTest.state.value.task?.status == TaskStatus.Active && !classToTest.state.value.activating }
        assertThat(asked.count { it == "PATCH tasks/7/activate" }).isEqualTo(1)
        assertThat(activation).contains(""""taskName":"Ibuprofen 400 mg"""")
        assertThat(activation).contains(""""timesPerDay":3""")
        assertThat(activation).contains(""""durationDays":3""")
        assertThat(classToTest.state.value.activation).isNull()
        assertThat(classToTest.state.value.canActivate).isFalse()
        assertThat(ShellNotice.pending.value?.text).isEqualTo(Res.string.taskActivated)
        assertThat(ShellNotice.pending.value?.success).isTrue()
    }

    @Test
    fun `a refused activation keeps the form open and says so, an active task has nothing to activate`() {
        stored = "DRAFT"
        activateStatus = HttpStatusCode.Conflict
        val classToTest = loaded()
        classToTest.openActivation()
        classToTest.activate()
        settle { ShellNotice.pending.value != null && !classToTest.state.value.activating }
        assertThat(classToTest.state.value.activation).isNotNull()
        assertThat(ShellNotice.pending.value?.text).isEqualTo(Res.string.failedToActivate)
        assertThat(ShellNotice.pending.value?.requestId).isEqualTo("r-a")
        classToTest.closeActivation()
        assertThat(classToTest.state.value.activation).isNull()
        stored = "ACTIVE"
        val active = loaded()
        active.openActivation()
        assertThat(active.state.value.activation).isNull()
    }

    @Test
    fun `the activation form accepts whole numbers within the backend's limits only`() {
        assertThat(TaskActivation("A", "15", "365").valid).isTrue()
        assertThat(TaskActivation("A", "16", "7").times).isNull()
        assertThat(TaskActivation("A", "1.5", "7").times).isNull()
        assertThat(TaskActivation("A", "2", "0").duration).isNull()
        assertThat(TaskActivation(" ", "2", "7").valid).isFalse()
    }

    @Test
    fun `values read as people write them`() {
        assertThat(numberLabel(120.0)).isEqualTo("120")
        assertThat(numberLabel(36.6)).isEqualTo("36.6")
    }

    @Test
    fun `an open check-in shows what came in after a refresh, a 403 reads the profile again`() {
        val classToTest = loaded()
        classToTest.view(classToTest.state.value.checkIns!!.first { it.id == 2L })
        submitted = true
        classToTest.load()
        settle { classToTest.state.value.viewing?.numericValue != null }
        assertThat(classToTest.state.value.viewing!!.numericValue).isEqualTo(118.0)
        taskStatus = HttpStatusCode.Forbidden
        val client =
            createHttpClient(
                { null },
                MockEngine {
                        req ->
                    asked += req.url.encodedPath.substringAfter("/api/")
                    respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                },
            )
        val gated =
            TaskDetailViewModel(
                7,
                repo,
                shifa.doctor.data.profile.ProfileRepository { client },
            ).also { created += it }.also { it.load() }
        settle { asked.any { it.startsWith("doctors/me") } }
        assertThat(asked.any { it.startsWith("doctors/me") }).isTrue()
        assertThat(gated.state.value.error).isNotNull()
    }

    @Test
    fun `a task deleted meanwhile gives way to not found on refresh`() {
        val classToTest = loaded()
        taskStatus = HttpStatusCode.NotFound
        classToTest.load()
        settle { classToTest.state.value.notFound }
        assertThat(classToTest.state.value.task).isNull()
        assertThat(classToTest.state.value.canCancel).isFalse()
    }

    @Test
    fun `cancel is tracked by its outcome`() {
        val tracker = RecordingTracker()

        fun cancelled() =
            TaskDetailViewModel(7, repo, tracker = tracker).also { created += it }.also { vm ->
                vm.load()
                settle { vm.state.value.task != null }
                vm.cancel()
                settle { !vm.state.value.cancelling }
            }
        cancelled()
        cancelStatus = HttpStatusCode.Conflict
        cancelled()
        assertThat(tracker.events)
            .containsExactly(HomeEvents.TaskCancelled, HomeEvents.TaskCancelFailed("conflict"))
            .inOrder()
    }
}
