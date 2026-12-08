package shifa.doctor.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import shifa.doctor.data.api.requestId
import shifa.doctor.data.api.toUserMessage
import shifa.doctor.data.intelligence.AiChatsRepository
import shifa.doctor.data.intelligence.ChatDeleteOutbox
import shifa.doctor.data.intelligence.ChatSessionStore
import shifa.doctor.data.intelligence.aiChatsRepository
import shifa.doctor.data.intelligence.chatDeleteOutbox
import shifa.doctor.data.intelligence.chatSessionStore
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.data.storage.languageStorage
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.aiChatsPrivacyTitle
import shifa.doctor.generated.resources.cancel
import shifa.doctor.generated.resources.delete
import shifa.doctor.generated.resources.deleteAllChats
import shifa.doctor.generated.resources.deleteAllChatsDone
import shifa.doctor.generated.resources.deleteAllChatsFailed
import shifa.doctor.generated.resources.deleteAllChatsHint
import shifa.doctor.generated.resources.deleteAllChatsQuestion
import shifa.doctor.generated.resources.deleteAllChatsQuestionBody
import shifa.doctor.generated.resources.ic_trash_22
import shifa.doctor.generated.resources.trainingConsentFailed
import shifa.doctor.generated.resources.trainingConsentOff
import shifa.doctor.generated.resources.trainingConsentOn
import shifa.doctor.generated.resources.trainingConsentSwitch
import shifa.doctor.ui.emailcode.CodeBanner
import shifa.doctor.ui.emailcode.codeBanner
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.widgets.DialogTone
import shifa.doctor.ui.widgets.ShifaDialogSheet
import shifa.doctor.ui.widgets.ShifaSection
import shifa.doctor.ui.widgets.ShifaSettingsItem
import shifa.doctor.ui.widgets.ShifaSheetHost
import shifa.doctor.utils.tr

data class AiChatsPrivacyUiState(
    // The consent was read: until then (offline, or a backend from before INTEL-11) the section doesn't show.
    val loaded: Boolean = false,
    val allowed: Boolean = false,
    val saving: Boolean = false,
    // "Delete all your chats?" is open, and the delete is running.
    val asking: Boolean = false,
    val deleting: Boolean = false,
    val banner: CodeBanner? = null,
)

/**
 * Privacy & data → "Shifa AI and your chats" (INTEL-11, board 7 of the Sevara canvas): the switch for the one consent
 * there is (may Shifa train its AI on the doctor's chats; off until the doctor says yes, and a yes counts for chats
 * from then on) and "Delete all my chats", which removes them from the backend and from this device.
 */
class AiChatsPrivacyViewModel(
    private val chats: AiChatsRepository = aiChatsRepository,
    private val store: ChatSessionStore = chatSessionStore,
    private val outbox: ChatDeleteOutbox = chatDeleteOutbox,
    private val language: () -> AppLanguage = { languageStorage.language.value },
) : ViewModel() {
    private val _state = MutableStateFlow(AiChatsPrivacyUiState())
    val state: StateFlow<AiChatsPrivacyUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            chats.consent().onSuccess { c -> _state.update { it.copy(loaded = true, allowed = c.allowed) } }
        }
    }

    /** The switch: the other answer is recorded; it shows the new state only once the backend has it. */
    fun toggle() {
        val s = _state.value
        if (!s.loaded || s.saving) return
        _state.update { it.copy(saving = true, banner = null) }
        viewModelScope.launch {
            chats.setConsent(!s.allowed, language()).fold(
                { c -> _state.update { it.copy(saving = false, allowed = c.allowed) } },
                { e -> _state.update { it.copy(saving = false, banner = failure(e, trainingFailed = true)) } },
            )
        }
    }

    fun askDelete() = _state.update { it.copy(asking = true, banner = null) }

    fun closeDelete() = _state.update { if (it.deleting) it else it.copy(asking = false) }

    /** The backend first: only when its copies are gone do this device's chats go (and the waiting deletes). */
    fun deleteAll() {
        if (_state.value.deleting) return
        _state.update { it.copy(deleting = true) }
        viewModelScope.launch {
            val banner =
                chats.deleteAll().fold(
                    {
                        store.clear()
                        outbox.clear()
                        CodeBanner(Res.string.deleteAllChatsDone, error = false)
                    },
                    { e -> failure(e, trainingFailed = false) },
                )
            _state.update { it.copy(deleting = false, asking = false, banner = banner) }
        }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }

    private fun failure(
        e: Throwable,
        trainingFailed: Boolean,
    ) = CodeBanner(
        e.toUserMessage(if (trainingFailed) Res.string.trainingConsentFailed else Res.string.deleteAllChatsFailed),
        requestId = e.requestId,
    )
}

class AiChatsPrivacyActions(
    val toggle: () -> Unit = {},
    val askDelete: () -> Unit = {},
    val closeDelete: () -> Unit = {},
    val deleteAll: () -> Unit = {},
    val dismissBanner: () -> Unit = {},
)

@Composable
fun AiChatsPrivacySection(viewModel: AiChatsPrivacyViewModel = viewModel { AiChatsPrivacyViewModel() }) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AiChatsPrivacyContent(
        state,
        AiChatsPrivacyActions(
            viewModel::toggle,
            viewModel::askDelete,
            viewModel::closeDelete,
            viewModel::deleteAll,
            viewModel::dismissBanner,
        ),
    )
}

@Composable
internal fun AiChatsPrivacyContent(
    state: AiChatsPrivacyUiState,
    actions: AiChatsPrivacyActions,
) {
    if (!state.loaded) return
    Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S16)) {
        codeBanner(state.banner, actions.dismissBanner)?.invoke()
        ShifaSection(tr(Res.string.aiChatsPrivacyTitle)) {
            Column {
                ShifaSettingsItem(
                    tr(Res.string.trainingConsentSwitch),
                    actions.toggle,
                    subtitle = tr(if (state.allowed) Res.string.trainingConsentOn else Res.string.trainingConsentOff),
                    checked = state.allowed,
                )
                ShifaSettingsItem(
                    tr(Res.string.deleteAllChats),
                    actions.askDelete,
                    subtitle = tr(Res.string.deleteAllChatsHint),
                    destructive = true,
                    divider = false,
                )
            }
        }
    }
    if (state.asking) {
        ShifaSheetHost(actions.closeDelete) {
            ShifaDialogSheet(
                tr(Res.string.deleteAllChatsQuestion),
                tr(Res.string.delete),
                actions.deleteAll,
                body = tr(Res.string.deleteAllChatsQuestionBody),
                tone = DialogTone.Destructive,
                icon = Res.drawable.ic_trash_22,
                cancelText = tr(Res.string.cancel),
                onCancel = actions.closeDelete,
                confirmLoading = state.deleting,
            )
        }
    }
}
