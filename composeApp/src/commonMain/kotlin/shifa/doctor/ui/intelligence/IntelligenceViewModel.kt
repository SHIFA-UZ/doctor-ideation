package shifa.doctor.ui.intelligence

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import shifa.doctor.data.api.requestId
import shifa.doctor.data.api.toUserMessage
import shifa.doctor.data.intelligence.AiChatsRepository
import shifa.doctor.data.intelligence.ChatDeleteOutbox
import shifa.doctor.data.intelligence.ChatSession
import shifa.doctor.data.intelligence.ChatSessionStore
import shifa.doctor.data.intelligence.ChatStoreState
import shifa.doctor.data.intelligence.aiChatsRepository
import shifa.doctor.data.intelligence.chatDeleteOutbox
import shifa.doctor.data.intelligence.chatSessionStore
import shifa.doctor.data.profile.ProfileRepository
import shifa.doctor.data.profile.profileRepository
import shifa.doctor.data.storage.AppLanguage
import shifa.doctor.data.storage.languageStorage
import shifa.doctor.data.tracking.Tracker
import shifa.doctor.data.tracking.Tracking
import shifa.doctor.data.tracking.events.ChatEvents
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.intelDownloadEmpty
import shifa.doctor.generated.resources.intelDownloadFailed
import shifa.doctor.generated.resources.trainingConsentFailed
import shifa.doctor.ui.emailcode.CodeBanner
import shifa.doctor.utils.currentInstant

data class IntelligenceUiState(
    val store: ChatStoreState = ChatStoreState(),
    val history: Boolean = false,
    val query: String = "",
    // The open conversation's options (Download, Rename, Delete).
    val menu: Boolean = false,
    // The chat being renamed (the field's text), or deleted.
    val renaming: ChatSession? = null,
    val renameText: String = "",
    val deleting: ChatSession? = null,
    val banner: CodeBanner? = null,
    // A reply is streaming in the open chat (INTEL-04 sets it): deleting that chat asks to stop it first.
    val busy: Boolean = false,
    // The thread shows with nothing stored yet: the first question running or failed, or the voice panel (UIT B78).
    val threadShowing: Boolean = false,
    // The doctor's first and last name for the welcome's greeting; null until the profile is there.
    val doctorFirst: String? = null,
    val doctorLast: String? = null,
    // INTEL-11: the question "may Shifa train its AI on your chats", shown until it is answered once.
    val consentAsk: Boolean = false,
    val consentSaving: Boolean = false,
    val consentError: CodeBanner? = null,
) {
    val active: ChatSession? get() = store.active

    /** A conversation is open (it has messages, or its thread shows); otherwise the welcome shows (02 §317). */
    val conversationOpen: Boolean get() = threadShowing || active?.messages?.isNotEmpty() == true

    /** The history list: every chat, newest first, those matching the search. */
    val listed: List<ChatSession> get() = store.sessions.filter { it.matchesQuery(query) }

    /** Save is off for a blank or unchanged title (flow 03/02 §9 target). */
    val canRename: Boolean get() = renameText.isNotBlank() && renameText.trim() != renaming?.displayTitleText()
}

/** A finished export for the share sheet. */
class ChatExport(
    val fileName: String,
    val bytes: ByteArray,
)

/**
 * Shifa Intelligence's frame (INTEL-02, 02 §4.1, flows 03/01 and 03/02): the open chat, the welcome, the history sheet,
 * rename, delete and export. The chats live in [ChatSessionStore]; the thread writes its turns there too.
 *
 * INTEL-11: the backend keeps a copy of every answered turn, so a delete here deletes that copy too (through the
 * [ChatDeleteOutbox], which also works offline), a rename is passed on, and the doctor is asked once whether Shifa
 * may train its AI on these chats.
 */
class IntelligenceViewModel(
    private val store: ChatSessionStore = chatSessionStore,
    private val now: () -> Instant = ::currentInstant,
    profile: ProfileRepository = profileRepository,
    private val tracker: Tracker = Tracking,
    private val chats: AiChatsRepository = aiChatsRepository,
    private val outbox: ChatDeleteOutbox = chatDeleteOutbox,
    private val language: () -> AppLanguage = { languageStorage.language.value },
) : ViewModel() {
    private val _state = MutableStateFlow(IntelligenceUiState())
    val state: StateFlow<IntelligenceUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { store.state.collect { s -> _state.update { it.copy(store = s) } } }
        viewModelScope.launch {
            profile.me.collect { me ->
                _state.update { it.copy(doctorFirst = me?.profile?.firstName, doctorLast = me?.profile?.lastName) }
            }
        }
    }

    // The consent was read in this app run: the question shows at most once per run.
    private var consentChecked = false

    /**
     * On open (and on every return): the chats of the doctor signed in now. Deletes that waited for a connection go
     * out, and the training question is asked if it was never answered.
     */
    fun load() {
        store.ensureLoaded()
        viewModelScope.launch {
            outbox.flush()
            if (consentChecked) return@launch
            consentChecked = true
            chats.consent().fold(
                { consent -> if (!consent.decided) _state.update { it.copy(consentAsk = true) } },
                // Offline, or a backend from before INTEL-11: read again on the next return.
                { consentChecked = false },
            )
        }
    }

    /** "Allow" or "Not now": recorded with the wording shown; a failure keeps the question open with a message. */
    fun answerConsent(allowed: Boolean) {
        if (_state.value.consentSaving) return
        _state.update { it.copy(consentSaving = true, consentError = null) }
        viewModelScope.launch {
            chats.setConsent(allowed, language()).fold(
                { _state.update { it.copy(consentAsk = false, consentSaving = false) } },
                { e ->
                    val text = e.toUserMessage(Res.string.trainingConsentFailed)
                    _state.update {
                        it.copy(consentSaving = false, consentError = CodeBanner(text, requestId = e.requestId))
                    }
                },
            )
        }
    }

    /** Closed without an answer (Back, the scrim): nothing is recorded, and the next app run asks again. */
    fun closeConsent() =
        _state.update { if (it.consentSaving) it else it.copy(consentAsk = false, consentError = null) }

    /** App bar back: from a conversation to the welcome; true when the welcome was showing (leave Intelligence). */
    fun back(): Boolean {
        if (!_state.value.conversationOpen) return true
        store.goToWelcome()
        return false
    }

    /**
     * New conversation: the empty chat if there is one, else a new one (flow 03/02 §12: repeated taps made a pile of
     * empty "New chat"s). Its id is the backend's new `conversationId` once something is sent.
     */
    fun newConversation() {
        store.goToWelcome()
        _state.update { it.copy(history = false, query = "", menu = false) }
    }

    fun history(open: Boolean) = _state.update { it.copy(history = open, query = if (open) it.query else "") }

    fun query(text: String) = _state.update { it.copy(query = text) }

    fun select(id: String) {
        store.select(id)
        _state.update { it.copy(history = false, query = "") }
    }

    fun menu(open: Boolean) = _state.update { it.copy(menu = open) }

    fun askRename(session: ChatSession?) =
        _state.update { it.copy(menu = false, renaming = session, renameText = session?.displayTitleText().orEmpty()) }

    fun renameText(text: String) = _state.update { it.copy(renameText = text) }

    fun rename() {
        val s = _state.value
        val target = s.renaming ?: return
        if (!s.canRename) return
        store.rename(target.id, s.renameText)
        // The backend's copy takes the title too; a chat it doesn't have (never answered) is a harmless 404.
        if (target.messages.isNotEmpty()) viewModelScope.launch { chats.rename(target.id, s.renameText) }
        tracker.track(ChatEvents.IntelligenceConversationRenamed)
        _state.update { it.copy(renaming = null, renameText = "") }
    }

    fun askDelete(session: ChatSession?) = _state.update { it.copy(menu = false, deleting = session) }

    fun delete() {
        val target = _state.value.deleting ?: return
        store.delete(target.id)
        // Deleted here means deleted at Shifa: the id waits in the outbox until the backend has taken it.
        if (target.messages.isNotEmpty()) {
            outbox.add(target.id)
            viewModelScope.launch { outbox.flush() }
        }
        tracker.track(ChatEvents.IntelligenceConversationDeleted)
        _state.update { it.copy(deleting = null) }
    }

    fun busy(on: Boolean) = _state.update { it.copy(busy = on) }

    fun threadShowing(on: Boolean) = _state.update { it.copy(threadShowing = on) }

    /** The open chat as a `.txt` for the share sheet; null (with a message) when there is nothing to export yet. */
    fun export(): ChatExport? {
        _state.update { it.copy(menu = false) }
        val active = _state.value.active
        if (active == null || active.messages.isEmpty()) {
            tracker.track(ChatEvents.IntelligenceConversationExportFailed("empty"))
            _state.update { it.copy(banner = CodeBanner(Res.string.intelDownloadEmpty)) }
            return null
        }
        val at = now()
        val stamp = at.toString().replace(':', '-').replace('.', '-')
        val safeId = active.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return ChatExport("shifa-intelligence-$safeId-$stamp.txt", active.exportText(at).encodeToByteArray())
    }

    /** The share sheet opened with the export. */
    fun exported() = tracker.track(ChatEvents.IntelligenceConversationExported)

    /** The share sheet couldn't open. */
    fun exportFailed() {
        tracker.track(ChatEvents.IntelligenceConversationExportFailed("share_failed"))
        _state.update { it.copy(banner = CodeBanner(Res.string.intelDownloadFailed)) }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }
}

// The rename field starts with the title the doctor sees ("New chat" stays empty: it isn't a title to edit), without
// the "…" the app added when it shortened the first question (UIT B159); a title the doctor typed stays as typed.
private fun ChatSession.displayTitleText(): String =
    displayTitle
        .takeUnless { it == ChatSession.UNTITLED }
        ?.let { if (titleCustom) it else it.removeSuffix("…") }
        .orEmpty()
