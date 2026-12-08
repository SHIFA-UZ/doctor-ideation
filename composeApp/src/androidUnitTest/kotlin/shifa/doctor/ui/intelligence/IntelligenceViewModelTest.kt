package shifa.doctor.ui.intelligence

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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Test
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.intelligence.AiChatsRepository
import shifa.doctor.data.intelligence.ChatDeleteOutbox
import shifa.doctor.data.intelligence.ChatMessage
import shifa.doctor.data.intelligence.ChatSessionStore
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.data.tracking.RecordingTracker
import shifa.doctor.data.tracking.events.ChatEvents
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.intelDownloadEmpty
import shifa.doctor.generated.resources.trainingConsentFailed
import shifa.doctor.stopAll

@OptIn(ExperimentalCoroutinesApi::class)
class IntelligenceViewModelTest {
    private val created = mutableListOf<androidx.lifecycle.ViewModel>()

    private var clock = Instant.parse("2026-11-05T05:00:00Z")
    private val store = ChatSessionStore(MapSettings(), { "1" }, { clock })

    // INTEL-11: the backend's side. "DELETE ai/chats/x" and the like, in order; the consent the backend holds
    // (null: never answered); the status of the next call.
    private val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
    private var consent: Boolean? = true
    private var nextStatus = HttpStatusCode.OK
    private val client =
        createHttpClient(
            { null },
            MockEngine { req ->
                val path = req.url.encodedPath.removePrefix("/api/")
                val body = req.body.toByteArray().decodeToString()
                calls += "${req.method.value} $path $body".trim()
                val status = nextStatus.also { nextStatus = HttpStatusCode.OK }
                if (status == HttpStatusCode.OK && req.method.value == "PUT" && path == "ai/training-consent") {
                    consent = body.contains("\"allowed\":true")
                }
                respond(
                    """{"decided":${consent != null},"allowed":${consent == true}}""",
                    status,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            },
        )
    private val chats = AiChatsRepository { client }
    private val outbox = ChatDeleteOutbox(MapSettings(), chats) { "1" }

    private fun frame(tracker: RecordingTracker = RecordingTracker()) =
        IntelligenceViewModel(
            store,
            { clock },
            tracker = tracker,
            chats = chats,
            outbox = outbox,
            language = { AppLanguage.Russian },
        ).also { created += it }

    // Up to 10 s: the calls are answered on the engine's threads (returns at once when met).
    private fun settle(check: () -> Boolean) {
        repeat(1000) {
            if (check()) return
            Thread.sleep(10)
        }
    }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        created.stopAll()
        Dispatchers.resetMain()
    }

    private fun opened() = frame().also { it.load() }

    private fun talk(text: String) {
        clock = Instant.fromEpochMilliseconds(clock.toEpochMilliseconds() + 60_000)
        store.replaceMessages(
            store.state.value.activeId!!,
            listOf(
                ChatMessage(ChatMessage.ROLE_USER, text, clock),
                ChatMessage(
                    ChatMessage.ROLE_ASSISTANT,
                    "Ok.",
                    clock,
                    "search_patients",
                    JsonObject(mapOf("cardType" to JsonPrimitive("patient_search"))),
                ),
            ),
        )
    }

    @Test
    fun `cold start shows the welcome, back leaves from there and returns to it from a conversation`() {
        val classToTest = opened()
        assertThat(classToTest.state.value.conversationOpen).isFalse()
        assertThat(classToTest.back()).isTrue()
        talk("Help me find a patient.")
        assertThat(classToTest.state.value.conversationOpen).isTrue()
        assertThat(classToTest.back()).isFalse()
        assertThat(classToTest.state.value.conversationOpen).isFalse()
        // New conversation reuses the empty chat: no pile of "New chat"s.
        classToTest.newConversation()
        classToTest.newConversation()
        assertThat(store.state.value.sessions.count { it.messages.isEmpty() }).isEqualTo(1)
    }

    @Test
    fun `rename starts with the shortened title without the added ellipsis`() {
        val classToTest = opened()
        talk("Show upcoming appointments for Aziza Bahodirovna Karimova next week please")
        val chat = store.state.value.active!!
        assertThat(chat.displayTitle).endsWith("…")
        classToTest.askRename(chat)
        assertThat(classToTest.state.value.renameText).doesNotContain("…")
        assertThat(classToTest.state.value.canRename).isFalse()
    }

    @Test
    fun `back during the first question of a new chat returns to the welcome, not out of Intelligence`() {
        val classToTest = opened()
        val empty = store.state.value.activeId
        // UIT B78: nothing is stored until the first turn ends, but the thread shows.
        classToTest.threadShowing(true)
        assertThat(classToTest.state.value.conversationOpen).isTrue()
        assertThat(classToTest.back()).isFalse()
        assertThat(store.state.value.activeId).isEqualTo(empty)
        classToTest.threadShowing(false)
        assertThat(classToTest.state.value.conversationOpen).isFalse()
        assertThat(classToTest.back()).isTrue()
    }

    @Test
    fun `history searches every message, select opens a chat and closes the sheet`() {
        val classToTest = opened()
        talk("Find Ada Lovelace")
        classToTest.newConversation()
        talk("Summarize my schedule for today.")
        classToTest.history(true)
        classToTest.query("lovelace")
        assertThat(classToTest.state.value.listed.map { it.displayTitle }).containsExactly("Find Ada Lovelace")
        classToTest.select(classToTest.state.value.listed.single().id)
        assertThat(classToTest.state.value.history).isFalse()
        assertThat(classToTest.state.value.query).isEmpty()
        assertThat(classToTest.state.value.active!!.displayTitle).isEqualTo("Find Ada Lovelace")
    }

    @Test
    fun `rename keeps the time and refuses blank or unchanged titles, delete of the open chat opens the newest`() {
        val classToTest = opened()
        talk("Find Ada")
        val chat = classToTest.state.value.active!!
        classToTest.askRename(chat)
        assertThat(classToTest.state.value.renameText).isEqualTo("Find Ada")
        assertThat(classToTest.state.value.canRename).isFalse()
        classToTest.renameText("  ")
        assertThat(classToTest.state.value.canRename).isFalse()
        classToTest.renameText("Ada booking")
        classToTest.rename()
        val renamed = store.state.value.sessions.first { it.id == chat.id }
        assertThat(renamed.displayTitle).isEqualTo("Ada booking")
        assertThat(renamed.updatedAt).isEqualTo(chat.updatedAt)
        assertThat(classToTest.state.value.renaming).isNull()

        classToTest.askDelete(renamed)
        classToTest.delete()
        assertThat(store.state.value.sessions.none { it.id == chat.id }).isTrue()
        assertThat(classToTest.state.value.active).isNotNull()
    }

    @Test
    fun `export names the file and holds the conversation, an empty chat says there is nothing yet`() {
        val classToTest = opened()
        assertThat(classToTest.export()).isNull()
        assertThat(classToTest.state.value.banner!!.text).isEqualTo(Res.string.intelDownloadEmpty)
        talk("Find Ada")
        val file = classToTest.export()!!
        assertThat(file.fileName).startsWith("shifa-intelligence-chat_")
        assertThat(file.fileName).endsWith(".txt")
        assertThat(file.fileName).doesNotContain(":")
        val text = file.bytes.decodeToString()
        assertThat(text).startsWith("Shifa Intelligence conversation export\n")
        assertThat(text).contains("--- [0] USER @ ")
        assertThat(text).contains("toolName: search_patients")
        assertThat(text).contains("--- JSON (machine-readable) ---")
    }

    @Test
    fun `rename, delete and export are tracked by outcome`() {
        val tracker = RecordingTracker()
        val classToTest = frame(tracker).also { it.load() }
        classToTest.export()
        talk("Find Ada")
        classToTest.export()
        classToTest.exported()
        classToTest.exportFailed()
        classToTest.askRename(classToTest.state.value.active)
        classToTest.renameText("Ada booking")
        classToTest.rename()
        classToTest.askDelete(classToTest.state.value.active)
        classToTest.delete()
        assertThat(tracker.events)
            .containsExactly(
                ChatEvents.IntelligenceConversationExportFailed("empty"),
                ChatEvents.IntelligenceConversationExported,
                ChatEvents.IntelligenceConversationExportFailed("share_failed"),
                ChatEvents.IntelligenceConversationRenamed,
                ChatEvents.IntelligenceConversationDeleted,
            ).inOrder()
    }

    @Test
    fun `the greeting's name comes from the profile through the ViewModel`() {
        val profile =
            shifa.doctor.data.profile.ProfileRepository {
                shifa.doctor.data.api.createHttpClient(
                    { null },
                    io.ktor.client.engine.mock.MockEngine {
                        respond(
                            """{"profile":{"firstName":"Aziza","lastName":"Karimova"}}""",
                            io.ktor.http.HttpStatusCode.OK,
                            io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )
            }
        val classToTest =
            IntelligenceViewModel(store, { clock }, profile, chats = chats, outbox = outbox).also { created += it }
        assertThat(classToTest.state.value.doctorFirst).isNull()
        kotlinx.coroutines.runBlocking { profile.refresh() }
        assertThat(classToTest.state.value.doctorFirst).isEqualTo("Aziza")
        assertThat(classToTest.state.value.doctorLast).isEqualTo("Karimova")
    }

    @Test
    fun `deleting a chat with answers deletes the backend's copy, an empty chat asks nothing`() {
        val classToTest = opened()
        settle { calls.size == 1 }
        // The empty welcome chat: nothing was ever stored for it.
        classToTest.askDelete(store.state.value.active)
        classToTest.delete()
        talk("Find Ada")
        val id = store.state.value.activeId!!
        classToTest.askDelete(store.state.value.active)
        assertThat(outbox.pending()).isEmpty()
        classToTest.delete()
        settle { calls.size == 2 && outbox.pending().isEmpty() }
        assertThat(calls).containsExactly("GET ai/training-consent", "DELETE ai/chats/$id").inOrder()
        assertThat(outbox.pending()).isEmpty()
    }

    @Test
    fun `a delete made offline waits and goes out on the next return`() {
        val classToTest = opened()
        settle { calls.size == 1 }
        talk("Find Ada")
        val id = store.state.value.activeId!!
        nextStatus = HttpStatusCode.ServiceUnavailable
        classToTest.askDelete(store.state.value.active)
        classToTest.delete()
        settle { calls.size == 2 }
        assertThat(outbox.pending()).containsExactly(id)
        assertThat(store.state.value.sessions.none { it.id == id }).isTrue()

        classToTest.load()
        settle { outbox.pending().isEmpty() }
        assertThat(calls.last()).isEqualTo("DELETE ai/chats/$id")
        assertThat(outbox.pending()).isEmpty()
    }

    @Test
    fun `a rename is passed on to the backend`() {
        val classToTest = opened()
        settle { calls.size == 1 }
        talk("Find Ada")
        val id = store.state.value.activeId!!
        classToTest.askRename(store.state.value.active)
        classToTest.renameText("Ada's visits")
        classToTest.rename()
        settle { calls.size == 2 }
        assertThat(calls.last()).isEqualTo("""PUT ai/chats/$id/title {"title":"Ada's visits"}""")
    }

    @Test
    fun `the training question shows until it is answered, and the answer is recorded with its wording`() {
        consent = null
        val classToTest = opened()
        settle { classToTest.state.value.consentAsk }
        assertThat(classToTest.state.value.consentAsk).isTrue()
        // Back in the app within the same run: not read or asked again.
        classToTest.load()

        classToTest.answerConsent(true)
        settle { !classToTest.state.value.consentAsk }
        assertThat(classToTest.state.value.consentAsk).isFalse()
        val version = AiChatsRepository.CONSENT_TEXT_VERSION
        assertThat(calls)
            .containsExactly(
                "GET ai/training-consent",
                """PUT ai/training-consent {"allowed":true,"textVersion":"$version","language":"ru"}""",
            ).inOrder()
    }

    @Test
    fun `an answered question is not asked, and one that can't be read is read again later`() {
        val answered = opened()
        settle { calls.size == 1 }
        assertThat(answered.state.value.consentAsk).isFalse()

        consent = null
        nextStatus = HttpStatusCode.NotFound
        val classToTest = opened()
        settle { calls.size == 2 }
        assertThat(classToTest.state.value.consentAsk).isFalse()
        // Every return to the screen loads; the first one after the failed read asks.
        settle {
            classToTest.load()
            classToTest.state.value.consentAsk
        }
        assertThat(classToTest.state.value.consentAsk).isTrue()
    }

    @Test
    fun `an answer the backend didn't take keeps the question open with a message, closing records nothing`() {
        consent = null
        val classToTest = opened()
        settle { classToTest.state.value.consentAsk }
        nextStatus = HttpStatusCode.InternalServerError
        classToTest.answerConsent(false)
        settle { classToTest.state.value.consentError != null }
        assertThat(classToTest.state.value.consentAsk).isTrue()
        assertThat(classToTest.state.value.consentError!!.text).isEqualTo(Res.string.trainingConsentFailed)
        assertThat(classToTest.state.value.consentSaving).isFalse()

        classToTest.closeConsent()
        assertThat(classToTest.state.value.consentAsk).isFalse()
        assertThat(consent).isNull()
    }
}
