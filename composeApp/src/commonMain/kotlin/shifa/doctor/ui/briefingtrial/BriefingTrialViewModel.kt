package shifa.doctor.ui.briefingtrial

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import shifa.doctor.data.api.requestId
import shifa.doctor.data.api.toUserMessage
import shifa.doctor.data.briefingtrial.BriefingTrialRepository
import shifa.doctor.data.briefingtrial.briefingTrialRepository
import shifa.doctor.data.model.ApiException
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.briefingTrialOpenFailed
import shifa.doctor.generated.resources.briefingTrialSaveFailed
import shifa.doctor.ui.emailcode.CodeBanner

/**
 * TRIAL-01 (ideation only, the user's call 2026-12-13): "Brief me" on a patient of the briefing trial shows the
 * briefings of both models as A and B (the backend never says which model wrote which), the confirmed facts they
 * were written from, and a score from 1 to 10 with an optional note for each. A patient outside the trial is
 * [BriefingTrialUiState.notInTrial]: the usual briefing is told.
 */
class BriefingTrialViewModel(
    private val patientId: Long,
    private val repo: BriefingTrialRepository = briefingTrialRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(BriefingTrialUiState())
    val state: StateFlow<BriefingTrialUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = BriefingTrialUiState()
        viewModelScope.launch {
            repo.open(patientId).fold(
                { case ->
                    _state.update {
                        it.copy(
                            open = case,
                            drafts =
                                case.briefings.orEmpty().associate { b ->
                                    b.id to TrialDraft(b.score, b.comment.orEmpty())
                                },
                        )
                    }
                },
                { e ->
                    _state.update {
                        if (e is ApiException.NotFound) {
                            it.copy(notInTrial = true)
                        } else {
                            it.copy(
                                error =
                                    CodeBanner(
                                        e.toUserMessage(Res.string.briefingTrialOpenFailed),
                                        requestId = e.requestId,
                                    ),
                            )
                        }
                    }
                },
            )
        }
    }

    fun toggleFacts() = _state.update { it.copy(factsShown = !it.factsShown) }

    fun onScore(
        briefingId: Long,
        score: Int,
    ) {
        if (score !in TRIAL_SCORES) return
        edit(briefingId) { it.copy(score = score) }
    }

    fun onComment(
        briefingId: Long,
        text: String,
    ) = edit(briefingId) { it.copy(comment = text.take(TRIAL_MAX_COMMENT)) }

    private fun edit(
        briefingId: Long,
        change: (TrialDraft) -> TrialDraft,
    ) = _state.update { s ->
        s.copy(drafts = s.drafts + (briefingId to change(s.drafts[briefingId] ?: TrialDraft())), saveError = null)
    }

    /** Saves every briefing's score; [BriefingTrialUiState.saved] then closes the comparison. */
    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            val failed =
                s.briefings.firstNotNullOfOrNull { b ->
                    val draft = s.drafts.getValue(b.id)
                    repo.score(b.id, draft.score ?: return@firstNotNullOfOrNull null, draft.comment).exceptionOrNull()
                }
            _state.update {
                if (failed == null) {
                    it.copy(saving = false, saved = true)
                } else {
                    it.copy(
                        saving = false,
                        saveError =
                            CodeBanner(
                                failed.toUserMessage(Res.string.briefingTrialSaveFailed),
                                requestId = failed.requestId,
                            ),
                    )
                }
            }
        }
    }
}
