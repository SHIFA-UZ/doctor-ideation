package shifa.doctor.ui.briefingtrial

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import shifa.doctor.data.model.TrialBriefing
import shifa.doctor.data.model.TrialFact
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.briefingTrial
import shifa.doctor.generated.resources.briefingTrialBriefing
import shifa.doctor.generated.resources.briefingTrialFacts
import shifa.doctor.generated.resources.briefingTrialHideFacts
import shifa.doctor.generated.resources.briefingTrialIntro
import shifa.doctor.generated.resources.briefingTrialMissing
import shifa.doctor.generated.resources.briefingTrialNote
import shifa.doctor.generated.resources.briefingTrialSave
import shifa.doctor.generated.resources.briefingTrialScoreOf
import shifa.doctor.generated.resources.briefingTrialShowFacts
import shifa.doctor.generated.resources.briefingTrialWriting
import shifa.doctor.generated.resources.briefingTrialYourScore
import shifa.doctor.generated.resources.ic_alert_circle_16
import shifa.doctor.ui.emailcode.codeBanner
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaSpacing
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.twin.regionName
import shifa.doctor.ui.widgets.AiResponseText
import shifa.doctor.ui.widgets.LocalWideLayout
import shifa.doctor.ui.widgets.ShifaBanner
import shifa.doctor.ui.widgets.ShifaBannerType
import shifa.doctor.ui.widgets.ShifaChip
import shifa.doctor.ui.widgets.ShifaInputField
import shifa.doctor.ui.widgets.ShifaLink
import shifa.doctor.ui.widgets.ShifaListSkeleton
import shifa.doctor.ui.widgets.ShifaLoadError
import shifa.doctor.ui.widgets.ShifaPrimaryButton
import shifa.doctor.ui.widgets.ShifaSection
import shifa.doctor.ui.widgets.ShifaSectionType
import shifa.doctor.ui.widgets.ShifaSheetHost
import shifa.doctor.ui.widgets.ShifaTray
import shifa.doctor.utils.tr

class BriefingTrialActions(
    val close: () -> Unit = {},
    val retry: () -> Unit = {},
    val toggleFacts: () -> Unit = {},
    val onScore: (Long, Int) -> Unit = { _, _ -> },
    val onComment: (Long, String) -> Unit = { _, _ -> },
    val save: () -> Unit = {},
)

/**
 * TRIAL-01 (ideation only; not in the design: built from the kit): what "Brief me" opens for a patient of the
 * briefing trial, in the place of the told briefing: both models' briefings as A and B, the confirmed facts and a
 * 1 to 10 score for each. A patient outside the trial calls [onNotInTrial] (the usual briefing) and shows nothing.
 */
@Composable
fun BriefingTrialSheet(
    patientId: Long,
    onClose: () -> Unit,
    onNotInTrial: () -> Unit,
    viewModel: BriefingTrialViewModel =
        viewModel(key = "briefing-trial-$patientId") { BriefingTrialViewModel(patientId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    val usual by rememberUpdatedState(onNotInTrial)
    // Each "Brief me" reads again: the other model's briefing may have been written since.
    LaunchedEffect(Unit) { if (state.open != null || state.error != null || state.saved) viewModel.load() }
    LaunchedEffect(state.notInTrial, state.saved) {
        if (state.notInTrial) {
            usual()
        } else if (state.saved) {
            close()
        }
    }
    if (state.notInTrial) return
    ShifaSheetHost(onClose, confirmHide = { !state.saving }, maxWidth = ShifaDimens.TwinStoryDialog) {
        BriefingTrialContent(
            state,
            BriefingTrialActions(
                close = onClose,
                retry = viewModel::load,
                toggleFacts = viewModel::toggleFacts,
                onScore = viewModel::onScore,
                onComment = viewModel::onComment,
                save = viewModel::save,
            ),
        )
    }
}

@Composable
internal fun BriefingTrialContent(
    state: BriefingTrialUiState,
    actions: BriefingTrialActions,
) = ShifaTray(tr(Res.string.briefingTrial), actions.close, Modifier.imePadding()) {
    state.error?.let {
        ShifaLoadError(tr(it.text), actions.retry, requestId = it.requestId, compact = true)
        return@ShifaTray
    }
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S16),
    ) {
        val case = state.open
        if (case == null) {
            Text(
                tr(Res.string.briefingTrialWriting),
                style = ShifaTextStyles.bodyText(),
                color = ShifaColors.Text.Secondary,
            )
            ShifaListSkeleton(count = 2)
            return@Column
        }
        Text(tr(Res.string.briefingTrialIntro), style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Secondary)
        if (state.incomplete) {
            ShifaBanner(tr(Res.string.briefingTrialMissing), Res.drawable.ic_alert_circle_16, ShifaBannerType.Warning)
        }
        val cards: @Composable (Modifier) -> Unit = { each ->
            state.briefings.forEach { b ->
                BriefingCard(b, state.drafts[b.id] ?: TrialDraft(), !state.saving, actions, each)
            }
        }
        if (LocalWideLayout.current) {
            Row(horizontalArrangement = Arrangement.spacedBy(ShifaSize.S16)) { cards(Modifier.weight(1f)) }
        } else {
            cards(Modifier)
        }
        Facts(case.facts.orEmpty(), state.factsShown, actions.toggleFacts)
        state.saveError?.let { codeBanner(it)?.invoke() }
        if (state.briefings.isNotEmpty()) {
            ShifaPrimaryButton(
                tr(Res.string.briefingTrialSave),
                actions.save,
                Modifier.fillMaxWidth(),
                enabled = state.canSave || state.saving,
                loading = state.saving,
            )
        }
    }
}

@Composable
private fun Card(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = ShifaSection(title, modifier, type = ShifaSectionType.CardOnWhite) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ShifaSize.S12), content = content)
}

/** The confirmed facts both briefings were written from, folded until asked for: the briefings are read first. */
@Composable
private fun Facts(
    facts: List<TrialFact>,
    shown: Boolean,
    onToggle: () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S12)) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(ShifaSpacing.Gap.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            tr(Res.string.briefingTrialFacts, facts.size),
            style = ShifaTextStyles.panelTitle(),
            color = ShifaColors.Text.Primary,
        )
        ShifaLink(tr(if (shown) Res.string.briefingTrialHideFacts else Res.string.briefingTrialShowFacts), onToggle)
    }
    if (shown) {
        facts.forEach { fact ->
            Column(verticalArrangement = Arrangement.spacedBy(ShifaSpacing.Stack.Xs)) {
                Text(
                    listOfNotNull(
                        fact.date,
                        regionName(fact.region).takeIf { fact.region.isNotBlank() },
                        fact.tooth?.toString(),
                        fact.doctor,
                    ).joinToString(" · "),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
                Text(fact.text, style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Primary)
            }
        }
    }
}

@Composable
private fun BriefingCard(
    briefing: TrialBriefing,
    draft: TrialDraft,
    enabled: Boolean,
    actions: BriefingTrialActions,
    modifier: Modifier,
) = Card(tr(Res.string.briefingTrialBriefing, briefing.label), modifier) {
    AiResponseText(briefing.text)
    Text(tr(Res.string.briefingTrialYourScore), style = ShifaTextStyles.legend(), color = ShifaColors.Text.Secondary)
    // Two rows of five: a card is half the dialog on a computer and the phone's width otherwise.
    TRIAL_SCORES.chunked(TRIAL_SCORES.count() / 2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(ShifaSpacing.Gap.Xs)) {
            row.forEach { n ->
                val label = tr(Res.string.briefingTrialScoreOf, briefing.label, n)
                Box(Modifier.weight(1f), propagateMinConstraints = true) {
                    ShifaChip(
                        n.toString(),
                        selected = draft.score == n,
                        onClick = { if (enabled) actions.onScore(briefing.id, n) },
                        modifier = Modifier.semantics { contentDescription = label },
                    )
                }
            }
        }
    }
    ShifaInputField(
        draft.comment,
        { actions.onComment(briefing.id, it) },
        tr(Res.string.briefingTrialNote),
        enabled = enabled,
    )
}
