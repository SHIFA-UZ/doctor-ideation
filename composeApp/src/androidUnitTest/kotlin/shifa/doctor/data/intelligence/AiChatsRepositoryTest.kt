package shifa.doctor.data.intelligence

import com.google.common.truth.Truth.assertThat
import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import shifa.doctor.data.api.createHttpClient
import shifa.doctor.data.model.ApiException
import shifa.doctor.data.storage.AppLanguage

class AiChatsRepositoryTest {
    private val calls = mutableListOf<String>()

    // The status of each call, in order; OK when none is queued.
    private val statuses = ArrayDeque<HttpStatusCode>()
    private val client =
        createHttpClient(
            { null },
            MockEngine { req ->
                val path = req.url.encodedPath.removePrefix("/api/")
                calls += "${req.method.value} $path ${req.body.toByteArray().decodeToString()}".trim()
                respond(
                    """{"decided":true,"allowed":true,"decidedAt":"2026-12-08T10:00:00Z","textVersion":"2026-12-v1"}""",
                    statuses.removeFirstOrNull() ?: HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            },
        )
    private val classToTest = AiChatsRepository { client }
    private val settings = MapSettings()
    private var doctor = "1"
    private val outbox = ChatDeleteOutbox(settings, classToTest) { doctor }

    @Test
    fun `a rating names the answer and sends only what was given`() =
        runTest {
            assertThat(classToTest.rate(12, ChatMessage.RATING_UP).isSuccess).isTrue()
            assertThat(classToTest.rate(12, ChatMessage.RATING_DOWN, "WRONG", "  not true ").isSuccess).isTrue()
            assertThat(classToTest.rate(12, null).isSuccess).isTrue()
            assertThat(calls)
                .containsExactly(
                    """PUT ai/chat-messages/12/rating {"rating":"UP"}""",
                    """PUT ai/chat-messages/12/rating {"rating":"DOWN","reason":"WRONG","comment":"not true"}""",
                    "PUT ai/chat-messages/12/rating {}",
                ).inOrder()
        }

    @Test
    fun `the consent is read, and an answer goes with the wording version and the language`() =
        runTest {
            val read = classToTest.consent().getOrThrow()
            assertThat(read.decided).isTrue()
            assertThat(read.allowed).isTrue()
            classToTest.setConsent(false, AppLanguage.English).getOrThrow()
            assertThat(calls.last())
                .isEqualTo("""PUT ai/training-consent {"allowed":false,"textVersion":"2026-12-v1","language":"en"}""")
        }

    @Test
    fun `deleting a chat the backend never had is done, any other failure is a failure`() =
        runTest {
            statuses += HttpStatusCode.NotFound
            assertThat(classToTest.delete("chat_1_0").isSuccess).isTrue()
            statuses += HttpStatusCode.InternalServerError
            assertThat(classToTest.delete("chat_1_0").exceptionOrNull())
                .isInstanceOf(ApiException.ServerError::class.java)
            assertThat(classToTest.deleteAll().isSuccess).isTrue()
            assertThat(calls).containsExactly("DELETE ai/chats/chat_1_0", "DELETE ai/chats/chat_1_0", "DELETE ai/chats")
        }

    @Test
    fun `the outbox keeps a delete until the backend took it, per doctor`() =
        runTest {
            outbox.add("a")
            outbox.add("b")
            outbox.add("a")
            assertThat(outbox.pending()).containsExactly("a", "b").inOrder()

            // "a" goes, "b" meets a server failure and waits; a chat the backend never had (404) is done too.
            statuses += listOf(HttpStatusCode.OK, HttpStatusCode.BadGateway)
            outbox.flush()
            assertThat(outbox.pending()).containsExactly("b")
            statuses += HttpStatusCode.NotFound
            outbox.flush()
            assertThat(outbox.pending()).isEmpty()

            // Another doctor on this device has an own list.
            outbox.add("c")
            doctor = "2"
            assertThat(outbox.pending()).isEmpty()
            outbox.flush()
            doctor = "1"
            assertThat(outbox.pending()).containsExactly("c")
            outbox.clear()
            assertThat(outbox.pending()).isEmpty()
        }

    @Test
    fun `a delete this account may never make is dropped`() =
        runTest {
            outbox.add("a")
            statuses += HttpStatusCode.Forbidden
            outbox.flush()
            assertThat(outbox.pending()).isEmpty()
        }
}
