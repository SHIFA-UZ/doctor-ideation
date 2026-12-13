package shifa.doctor.ui.briefingtrial

import androidx.compose.runtime.Stable
import shifa.doctor.data.model.TrialOpenCase
import shifa.doctor.ui.emailcode.CodeBanner

/** What the doctor has put in for one briefing, saved or not. */
data class TrialDraft(
    val score: Int? = null,
    val comment: String = "",
)

@Stable
data class BriefingTrialUiState(
    // The patient's facts and briefings, once read (the first reading writes the briefings).
    val open: TrialOpenCase? = null,
    val error: CodeBanner? = null,
    // The patient is not one of the trial's: the usual briefing is told instead.
    val notInTrial: Boolean = false,
    val drafts: Map<Long, TrialDraft> = emptyMap(),
    val factsShown: Boolean = false,
    val saving: Boolean = false,
    val saveError: CodeBanner? = null,
    // The scores are stored: the comparison closes.
    val saved: Boolean = false,
) {
    val briefings get() = open?.briefings.orEmpty()

    /** A model could not be reached: fewer briefings than the trial compares. */
    val incomplete: Boolean get() = open?.let { it.briefings.orEmpty().size < it.expected } ?: false

    val canSave: Boolean
        get() = !saving && briefings.isNotEmpty() && briefings.all { drafts[it.id]?.score != null }
}

const val TRIAL_MAX_COMMENT = 1000
val TRIAL_SCORES = 1..10
