package shifa.doctor.ui.twin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import shifa.doctor.data.api.requestId
import shifa.doctor.data.api.toUserMessage
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.TwinRegion
import shifa.doctor.data.profile.profileRepository
import shifa.doctor.data.twin.TwinRepository
import shifa.doctor.data.twin.twinRepository
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.history
import shifa.doctor.generated.resources.twinAlwaysRelevant
import shifa.doctor.generated.resources.twinAlwaysRelevantEmpty
import shifa.doctor.generated.resources.twinAlwaysRelevantHint
import shifa.doctor.generated.resources.twinByOrgan
import shifa.doctor.generated.resources.twinByOrganHint
import shifa.doctor.generated.resources.twinCredit
import shifa.doctor.generated.resources.twinFactsCount
import shifa.doctor.generated.resources.twinFactsToConfirm
import shifa.doctor.generated.resources.twinHasInformation
import shifa.doctor.generated.resources.twinHistoryEmpty
import shifa.doctor.generated.resources.twinHistoryHint
import shifa.doctor.generated.resources.twinLastOn
import shifa.doctor.generated.resources.twinLoadFailed
import shifa.doctor.generated.resources.twinNeedsAttention
import shifa.doctor.generated.resources.twinNothingRecorded
import shifa.doctor.generated.resources.twinRegionEmpty
import shifa.doctor.generated.resources.twinSubtitle
import shifa.doctor.generated.resources.twinTitle
import shifa.doctor.generated.resources.twinVisitPlannedOn
import shifa.doctor.ui.calendar.longDate
import shifa.doctor.ui.emailcode.CodeBanner
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaSpacing
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.widgets.SegmentedTabs
import shifa.doctor.ui.widgets.ShifaChipGrid
import shifa.doctor.ui.widgets.ShifaLoadError
import shifa.doctor.ui.widgets.ShifaSkeleton
import shifa.doctor.ui.widgets.TabItem
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.tr

@Stable
data class PatientTwinUiState(
    val twin: PatientTwin? = null,
    val error: CodeBanner? = null,
    // The region chosen on the figure and under "By organ" (a backend region name); null until the twin is read.
    val region: String? = null,
    val layer: TwinLayer = TwinLayer.Skeleton,
) {
    fun statusOf(region: String): String = twin?.region(region)?.status ?: TwinRegion.NONE
}

/** The patient twin (TWIN-01): read on open and on every return to the record; a failed re-read keeps what shows. */
class PatientTwinViewModel(
    private val patientId: Long,
    private val repo: TwinRepository = twinRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(PatientTwinUiState())
    val state: StateFlow<PatientTwinUiState> = _state.asStateFlow()

    private var reading: Job? = null

    fun load() {
        reading?.cancel()
        reading =
            viewModelScope.launch {
                repo.twin(patientId).fold(
                    { twin ->
                        _state.update { it.copy(twin = twin, error = null, region = it.region ?: firstRegion(twin)) }
                    },
                    { e ->
                        val banner = CodeBanner(e.toUserMessage(Res.string.twinLoadFailed), requestId = e.requestId)
                        _state.update { it.copy(error = banner.takeIf { _ -> it.twin == null }) }
                    },
                )
            }
    }

    fun select(region: String) = _state.update { it.copy(region = region) }

    fun show(layer: TwinLayer) = _state.update { it.copy(layer = layer) }

    /** What opens first: a region that needs attention, else one that holds information (a body region first). */
    private fun firstRegion(twin: PatientTwin): String? =
        (
            twin.regions.firstOrNull { it.needsAttention }
                ?: twin.regions.firstOrNull { it.hasInformation && it.region != TwinRegion.GENERAL }
                ?: twin.regions.firstOrNull { it.hasInformation }
        )?.region
}

@Composable
internal fun PatientTwinTab(
    patientId: Long,
    viewModel: PatientTwinViewModel = viewModel(key = "patient-twin-$patientId") { PatientTwinViewModel(patientId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.load()
        onPauseOrDispose {}
    }
    val pictures = rememberTwinPictures(neededPictures(state::statusOf, state.region, state.layer))
    PatientTwinContent(
        state,
        pictures,
        PracticeClock(profileRepository.me.value?.profile?.timeZone),
        viewModel::select,
        viewModel::show,
        viewModel::load,
    )
}

/**
 * The Twin tab (TWIN-01, Sevara design canvas board 5; not in docs/design): the figure with its body layers and
 * regions, what is always relevant, the history on one time axis, and the facts region by region.
 */
@Composable
internal fun PatientTwinContent(
    state: PatientTwinUiState,
    pictures: Map<String, ImageBitmap>,
    clock: PracticeClock,
    onSelect: (String) -> Unit,
    onLayer: (TwinLayer) -> Unit,
    retry: () -> Unit,
) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ShifaSpacing.Stack.Md)) {
    val twin = state.twin
    when {
        twin == null && state.error != null ->
            Card { ShifaLoadError(tr(state.error.text), retry, requestId = state.error.requestId, compact = true) }
        twin == null -> Card { repeat(4) { ShifaSkeleton(Modifier.fillMaxWidth().height(ShifaSize.S40)) } }
        else -> {
            Card {
                Heading(tr(Res.string.twinTitle), tr(Res.string.twinSubtitle))
                SegmentedTabs(
                    TwinLayer.entries.map { TabItem(tr(it.label)) },
                    state.layer.ordinal,
                    { onLayer(TwinLayer.entries[it]) },
                    onSurface = true,
                )
                Text(tr(state.layer.note), style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
                TwinFigure(state::statusOf, state.region, state.layer, pictures, onSelect)
                state.region?.let { RegionSummary(it, twin, clock) }
                Text(tr(Res.string.twinCredit), style = ShifaTextStyles.caption(), color = ShifaColors.Text.Tertiary)
            }
            Card {
                Heading(tr(Res.string.twinAlwaysRelevant), tr(Res.string.twinAlwaysRelevantHint))
                if (twin.alwaysRelevant.isEmpty()) Empty(tr(Res.string.twinAlwaysRelevantEmpty))
                twin.alwaysRelevant.forEach { HistoryEntry(it) }
            }
            Card {
                Heading(tr(Res.string.history), tr(Res.string.twinHistoryHint))
                val days = historyDays(twin, clock)
                if (days.isEmpty()) Empty(tr(Res.string.twinHistoryEmpty)) else TwinHistory(days, clock.today())
            }
            Card {
                Heading(tr(Res.string.twinByOrgan), tr(Res.string.twinByOrganHint))
                ShifaChipGrid(BodyRegion.entries, Modifier.fillMaxWidth()) { r ->
                    val count = twin.region(r.key)?.factCount ?: 0
                    val label = if (count > 0) "${tr(r.label)} · $count" else tr(r.label)
                    RegionChip(label, state.statusOf(r.key), r.key == state.region, { onSelect(r.key) })
                }
                val chosen = state.region?.let { twin.entriesOf(it) }.orEmpty()
                if (chosen.isEmpty()) Empty(tr(Res.string.twinRegionEmpty))
                chosen.forEach { HistoryEntry(it, quote = true) }
            }
        }
    }
}

/** The chosen region in words: its name, its status, why it needs attention, how much is known and since when. */
@Composable
private fun RegionSummary(
    key: String,
    twin: PatientTwin,
    clock: PracticeClock,
) {
    val region = twin.region(key)
    val status = region?.status ?: TwinRegion.NONE
    Column(
        Modifier
            .fillMaxWidth()
            .background(ShifaColors.Bg.Canvas, ShifaRadius.ControlMd)
            .padding(ShifaSize.S12),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
        ) {
            StatusMark(status)
            Text(
                BodyRegion.of(key)?.let { tr(it.label) } ?: key,
                style = ShifaTextStyles.contextName(),
                color = ShifaColors.Text.Primary,
            )
        }
        val word =
            when (status) {
                TwinRegion.ATTENTION -> tr(Res.string.twinNeedsAttention)
                TwinRegion.INFO -> tr(Res.string.twinHasInformation)
                else -> tr(Res.string.twinNothingRecorded)
            }
        Text(word, style = ShifaTextStyles.chipSlot(), color = ShifaColors.Text.Secondary)
        val reason =
            when (region?.attentionReason) {
                TwinRegion.TO_CONFIRM -> tr(Res.string.twinFactsToConfirm, region?.attentionCount ?: 0)
                TwinRegion.VISIT_PLANNED ->
                    dayOf(region?.attentionAt, clock)?.let { tr(Res.string.twinVisitPlannedOn, it) }
                else -> null
            }
        reason?.let { Text(it, style = ShifaTextStyles.chipSlot(), color = ShifaColors.Text.Error) }
        if (region != null && region.factCount > 0) {
            val last = dayOf(region.lastAt, clock)?.let { " · ${tr(Res.string.twinLastOn, it)}" }.orEmpty()
            Text(
                tr(Res.string.twinFactsCount, region.factCount) + last,
                style = ShifaTextStyles.metaSmall(),
                color = ShifaColors.Text.Secondary,
            )
        }
    }
}

/** "7 December 2026" in practice time; nothing for a time the app can't read. */
@Composable
private fun dayOf(
    iso: String?,
    clock: PracticeClock,
): String? =
    iso?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let {
        val date = clock.local(it).date
        "${longDate(date)} ${date.year}"
    }

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth().background(ShifaColors.Bg.Surface, ShifaRadius.ControlLg).padding(ShifaSize.S14),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S10),
        content = content,
    )

@Composable
private fun Heading(
    title: String,
    hint: String,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
    Text(title, style = ShifaTextStyles.contextName(), color = ShifaColors.Text.Primary)
    Text(hint, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
}

@Composable
private fun Empty(text: String) = Text(text, style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Secondary)
