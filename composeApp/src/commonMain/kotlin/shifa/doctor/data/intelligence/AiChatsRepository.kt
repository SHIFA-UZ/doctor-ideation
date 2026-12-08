package shifa.doctor.data.intelligence

import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import shifa.doctor.data.api.ApiConfig.Endpoints
import shifa.doctor.data.api.apiCall
import shifa.doctor.data.api.apiJson
import shifa.doctor.data.api.httpClient
import shifa.doctor.data.model.AiTrainingConsent
import shifa.doctor.data.model.ApiException
import shifa.doctor.data.profile.profileRepository
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.data.storage.secureSettings

@Serializable
private data class RatingBody(
    val rating: String? = null,
    val reason: String? = null,
    val comment: String? = null,
)

@Serializable
private data class TitleBody(
    val title: String,
)

@Serializable
private data class ConsentBody(
    val allowed: Boolean,
    val textVersion: String,
    val language: String,
)

/**
 * The doctor's Intelligence chats as the backend keeps them (INTEL-11): a thumbs up or down on an answer, rename and
 * delete carried over from the device, "delete all", and the one consent there is, to training Shifa's AI on these
 * chats. The backend stores a turn itself when its answer is complete; nothing here uploads a chat. Nothing is logged
 * but failures, by code.
 */
class AiChatsRepository(
    private val client: () -> HttpClient = { httpClient },
) {
    /**
     * [rating]: [ChatMessage.RATING_UP], [ChatMessage.RATING_DOWN], or null to take it back. [reason] (one of
     * [RatingReason]) and [comment] are kept by the backend with a thumbs down only.
     */
    suspend fun rate(
        messageId: Long,
        rating: String?,
        reason: String? = null,
        comment: String? = null,
    ): Result<Unit> =
        apiCall {
            client().put(Endpoints.aiChatRating(messageId)) {
                contentType(ContentType.Application.Json)
                setBody(RatingBody(rating, reason, comment?.trim()?.take(MAX_COMMENT)?.ifEmpty { null }))
            }
        }

    suspend fun rename(
        conversationId: String,
        title: String,
    ): Result<Unit> =
        apiCall {
            client().put(Endpoints.aiChatTitle(conversationId)) {
                contentType(ContentType.Application.Json)
                setBody(TitleBody(title.trim().take(MAX_TITLE)))
            }
        }

    /** A chat the backend never had (written before INTEL-11, or never answered) is a 404, which is "deleted" too. */
    suspend fun delete(conversationId: String): Result<Unit> =
        apiCall<Unit> { client().delete(Endpoints.aiChat(conversationId)) }
            .recoverCatching { if (it is ApiException.NotFound) Unit else throw it }

    suspend fun deleteAll(): Result<Unit> = apiCall { client().delete(Endpoints.AI_CHATS) }

    suspend fun consent(): Result<AiTrainingConsent> = apiCall { client().get(Endpoints.AI_TRAINING_CONSENT) }

    /** The doctor's answer, with the wording version the app showed ([CONSENT_TEXT_VERSION]) and its language. */
    suspend fun setConsent(
        allowed: Boolean,
        language: AppLanguage,
    ): Result<AiTrainingConsent> =
        apiCall {
            client().put(Endpoints.AI_TRAINING_CONSENT) {
                contentType(ContentType.Application.Json)
                setBody(ConsentBody(allowed, CONSENT_TEXT_VERSION, language.backendCode))
            }
        }

    companion object {
        /** Names the wording of `trainingConsentBody`; change it whenever that text changes its meaning. */
        const val CONSENT_TEXT_VERSION = "2026-12-v1"
        private const val MAX_COMMENT = 1000
        private const val MAX_TITLE = 160
    }
}

/** Why an answer got a thumbs down: the backend's fixed codes, in the order the chips show. */
enum class RatingReason { WRONG, INCOMPLETE, NOT_WHAT_I_ASKED, WRONG_LANGUAGE, OTHER }

/**
 * Deleting a chat on the device must delete it on the backend too, also when the phone is offline at that moment:
 * the ids wait here (per doctor, in the encrypted settings) and go out with the next [flush]. Only a delete this
 * account may never make (403) is dropped; anything else is tried again.
 */
class ChatDeleteOutbox(
    private val settings: Settings = secureSettings,
    private val chats: AiChatsRepository = aiChatsRepository,
    private val doctorId: () -> String = { profileRepository.me.value?.profile?.id?.toString() ?: "anonymous" },
) {
    private fun key() = "$KEY_PREFIX${doctorId()}"

    internal fun pending(): List<String> =
        settings.getStringOrNull(key())
            ?.let { runCatching { apiJson.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }
            .orEmpty()

    private fun write(
        key: String,
        ids: List<String>,
    ) = if (ids.isEmpty()) settings.remove(key) else settings.putString(key, apiJson.encodeToString(LIST, ids))

    /** The doctor deleted this chat here. */
    fun add(conversationId: String) {
        val ids = pending()
        if (conversationId !in ids) write(key(), (ids + conversationId).takeLast(MAX_PENDING))
    }

    /** After "delete all" reached the backend: nothing is left to delete one by one. */
    fun clear() = settings.remove(key())

    /** Sends what waits; what the backend took (a chat it never had counts) leaves the list. */
    suspend fun flush() {
        // The doctor these ids belong to: another sign-in during the calls must not get them.
        val key = key()
        val done =
            pending().filter { id ->
                chats.delete(id).fold({ true }, { it is ApiException.Forbidden })
            }
        if (done.isNotEmpty()) write(key, pending().filterNot { it in done })
    }

    companion object {
        const val KEY_PREFIX = "shifa_intelligence_chat_deletes_v1:"
        private const val MAX_PENDING = 200
        private val LIST = ListSerializer(String.serializer())
    }
}

val aiChatsRepository by lazy { AiChatsRepository() }

val chatDeleteOutbox by lazy { ChatDeleteOutbox() }
