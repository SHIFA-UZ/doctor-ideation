package shifa.doctor.ui.profile

import com.google.common.truth.Truth.assertThat
import com.russhwolf.settings.MapSettings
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
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Before
import org.junit.Test
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.intelligence.AiChatsRepository
import shifa.doctor.data.intelligence.ChatDeleteOutbox
import shifa.doctor.data.intelligence.ChatMessage
import shifa.doctor.data.intelligence.ChatSessionStore
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.deleteAllChatsDone
import shifa.doctor.generated.resources.deleteAllChatsFailed
import shifa.doctor.generated.resources.trainingConsentFailed
import shifa.doctor.stopAll

@OptIn(ExperimentalCoroutinesApi::class)
class AiChatsPrivacyViewModelTest {
    private val created = mutableListOf<androidx.lifecycle.ViewModel>()
    private val calls = java.util.concurrent.CopyOnWriteArrayList<String>()

    // What the backend holds, and the status of the next call.
    private var allowed = false
    private var nextStatus = HttpStatusCode.OK
    private val client =
        createHttpClient(
            { null },
            MockEngine { req ->
                val path = req.url.encodedPath.removePrefix("/api/")
                val body = req.body.toByteArray().decodeToString()
                calls += "${req.method.value} $path $body".trim()
                val status = nextStatus.also { nextStatus = HttpStatusCode.OK }
                val answered = status == HttpStatusCode.OK && req.method.value == "PUT"
                if (answered) allowed = body.contains("\"allowed\":true")
                respond(
                    """{"decided":true,"allowed":$allowed}""",
                    status,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            },
        )
    private val at = Instant.parse("2026-12-08T05:00:00Z")
    private val chats = AiChatsRepository { client }
    private val store = ChatSessionStore(MapSettings(), { "1" }, { at })
    private val outbox = ChatDeleteOutbox(MapSettings(), chats) { "1" }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        created.stopAll()
        Dispatchers.resetMain()
    }

    private fun vm() = AiChatsPrivacyViewModel(chats, store, outbox) { AppLanguage.Uzbek }.also { created += it }

    // Up to 10 s: the calls are answered on the engine's threads (returns at once when met).
    private fun settle(check: () -> Boolean) {
        repeat(1000) {
            if (check()) return
            Thread.sleep(10)
        }
    }

    @Test
    fun `the section shows once the consent was read, and the switch records the other answer`() {
        val classToTest = vm()
        settle { classToTest.state.value.loaded }
        assertThat(classToTest.state.value.allowed).isFalse()

        classToTest.toggle()
        settle { classToTest.state.value.allowed }
        assertThat(classToTest.state.value.allowed).isTrue()
        assertThat(classToTest.state.value.saving).isFalse()
        assertThat(calls.last())
            .isEqualTo("""PUT ai/training-consent {"allowed":true,"textVersion":"2026-12-v1","language":"uz"}""")

        classToTest.toggle()
        settle { !classToTest.state.value.allowed }
        assertThat(allowed).isFalse()
    }

    @Test
    fun `without the consent (an older backend, offline) the section stays hidden and nothing can be changed`() {
        nextStatus = HttpStatusCode.NotFound
        val classToTest = vm()
        settle { calls.size == 1 }
        assertThat(classToTest.state.value.loaded).isFalse()
        classToTest.toggle()
        assertThat(calls).hasSize(1)
    }

    @Test
    fun `a switch the backend didn't take stays as it was, with a message`() {
        val classToTest = vm()
        settle { classToTest.state.value.loaded }
        nextStatus = HttpStatusCode.InternalServerError
        classToTest.toggle()
        settle { classToTest.state.value.banner != null }
        assertThat(classToTest.state.value.allowed).isFalse()
        assertThat(classToTest.state.value.banner!!.text).isEqualTo(Res.string.trainingConsentFailed)
    }

    @Test
    fun `delete all removes the backend's chats first, then this device's and the waiting deletes`() {
        store.ensureLoaded()
        val id = store.state.value.activeId!!
        store.replaceMessages(id, listOf(ChatMessage(ChatMessage.ROLE_USER, "Find Ada", at)))
        outbox.add("older")
        val classToTest = vm()
        settle { classToTest.state.value.loaded }

        classToTest.askDelete()
        assertThat(classToTest.state.value.asking).isTrue()
        classToTest.deleteAll()
        settle { classToTest.state.value.banner != null }
        assertThat(calls.last()).isEqualTo("DELETE ai/chats")
        assertThat(classToTest.state.value.asking).isFalse()
        assertThat(classToTest.state.value.banner!!.text).isEqualTo(Res.string.deleteAllChatsDone)
        assertThat(classToTest.state.value.banner!!.error).isFalse()
        assertThat(store.state.value.sessions.single().messages).isEmpty()
        assertThat(store.state.value.sessions.single().id).isNotEqualTo(id)
        assertThat(outbox.pending()).isEmpty()
    }

    @Test
    fun `a delete all the backend refused deletes nothing here`() {
        store.ensureLoaded()
        val id = store.state.value.activeId!!
        store.replaceMessages(id, listOf(ChatMessage(ChatMessage.ROLE_USER, "Find Ada", at)))
        val classToTest = vm()
        settle { classToTest.state.value.loaded }
        nextStatus = HttpStatusCode.InternalServerError
        classToTest.askDelete()
        classToTest.deleteAll()
        settle { classToTest.state.value.banner != null }
        assertThat(classToTest.state.value.banner!!.text).isEqualTo(Res.string.deleteAllChatsFailed)
        assertThat(store.state.value.active!!.messages).hasSize(1)
    }
}
