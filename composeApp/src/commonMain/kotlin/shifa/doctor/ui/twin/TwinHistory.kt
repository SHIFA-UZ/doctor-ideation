package shifa.doctor.ui.twin

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.TwinEntry
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.document
import shifa.doctor.generated.resources.today
import shifa.doctor.generated.resources.twinConfirmedBy
import shifa.doctor.generated.resources.twinDraftSource
import shifa.doctor.generated.resources.twinFromDocuments
import shifa.doctor.generated.resources.twinPlanned
import shifa.doctor.generated.resources.twinSideBoth
import shifa.doctor.generated.resources.twinSideLeft
import shifa.doctor.generated.resources.twinSideRight
import shifa.doctor.generated.resources.twinToConfirmTag
import shifa.doctor.generated.resources.twinToothNumber
import shifa.doctor.generated.resources.twinVisitWith
import shifa.doctor.generated.resources.visitRecordOpen
import shifa.doctor.ui.calendar.longDate
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.visit.factTypeLabel
import shifa.doctor.ui.widgets.ShifaLink
import shifa.doctor.ui.widgets.StatusBadge
import shifa.doctor.ui.widgets.StatusTone
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.tr

/** One day of the history: its date in practice time and what is known from that day, region by region. */
internal data class HistoryDay(
    val date: LocalDate,
    val entries: List<TwinEntry>,
) {
    val planned: Boolean get() = entries.isNotEmpty() && entries.all { it.isPlanned }

    fun of(region: String): List<TwinEntry> = entries.filter { it.region == region }
}

/** The twin's entries by practice day, oldest first; an entry whose time the app can't read is left out. */
internal fun historyDays(
    twin: PatientTwin,
    clock: PracticeClock,
): List<HistoryDay> =
    twin.entries
        .mapNotNull { e -> runCatching { Instant.parse(e.at) }.getOrNull()?.let { clock.local(it).date to e } }
        .groupBy({ it.first }, { it.second })
        .map { (date, entries) -> HistoryDay(date, entries) }
        .sortedBy { it.date }

/** The regions that have anything in [days], in the twin's order. */
internal fun historyLanes(days: List<HistoryDay>): List<BodyRegion> =
    BodyRegion.entries.filter { r -> days.any { d -> d.entries.any { it.region == r.key } } }

/**
 * The history (TWIN-01): the days as columns on one time axis, the regions as rows. The region names stay in place
 * while the days scroll; it opens at the newest day. A planned visit is outlined in the warning colour.
 */
@Composable
internal fun TwinHistory(
    days: List<HistoryDay>,
    today: LocalDate,
    modifier: Modifier = Modifier,
    // VISIT-REC-01: what opening an entry does, or null when it opens nothing.
    open: (TwinEntry) -> (() -> Unit)? = { null },
) {
    val scroll = rememberScrollState()
    // Opens at the newest day: once the row has been measured and is wider than the screen.
    LaunchedEffect(days.size) { scroll.scrollTo(snapshotFlow { scroll.maxValue }.first { it > 0 }) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
        Row {
            Spacer(Modifier.width(ShifaDimens.TwinHistoryLane))
            Days(days, scroll) { day -> DayHead(day, today) }
        }
        historyLanes(days).forEach { region ->
            HorizontalDivider(color = ShifaColors.Border.Default)
            Row {
                Text(
                    tr(region.label),
                    Modifier.width(ShifaDimens.TwinHistoryLane).padding(top = ShifaSize.S6, end = ShifaSize.S8),
                    style = ShifaTextStyles.chipSlot(),
                    color = ShifaColors.Text.Primary,
                )
                Days(days, scroll) { day ->
                    Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S6)) {
                        day.of(region.key).forEach { HistoryEntry(it, onOpen = open(it)) }
                    }
                }
            }
        }
    }
}

/** One row's day cells. Every row shares [scroll], so the columns of all rows move together. */
@Composable
private fun RowScope.Days(
    days: List<HistoryDay>,
    scroll: ScrollState,
    cell: @Composable (HistoryDay) -> Unit,
) = Row(Modifier.weight(1f).horizontalScroll(scroll)) {
    days.forEach { day ->
        Box(Modifier.width(ShifaDimens.TwinHistoryColumn).padding(horizontal = ShifaSize.S4)) { cell(day) }
    }
}

@Composable
private fun DayHead(
    day: HistoryDay,
    today: LocalDate,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
    Text(
        longDate(day.date),
        style = ShifaTextStyles.chipSlot(),
        color = if (day.date == today) ShifaColors.Text.BrandStrong else ShifaColors.Text.Primary,
    )
    val note =
        when {
            day.planned -> tr(Res.string.twinPlanned)
            day.date == today -> tr(Res.string.today)
            else -> ""
        }
    Text(note, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
    // The time axis: a line through every day and a dot on each; hollow for a day that is only planned.
    Box(Modifier.fillMaxWidth().height(ShifaSize.S16), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(ShifaSize.S2).background(ShifaColors.Border.Default))
        if (day.planned) {
            Box(
                Modifier
                    .size(ShifaSize.S12)
                    .background(ShifaColors.Bg.Surface, ShifaRadius.Full)
                    .border(ShifaSize.S2, ShifaColors.Border.Warning, ShifaRadius.Full),
            )
        } else {
            Box(Modifier.size(ShifaSize.S12).background(ShifaColors.Interactive.Primary, ShifaRadius.Full))
        }
    }
}

/** One thing known about the patient: what kind, what, the tooth and the quote when there are any, and its source. */
@Composable
internal fun HistoryEntry(
    entry: TwinEntry,
    modifier: Modifier = Modifier,
    quote: Boolean = false,
    // VISIT-REC-01: opens the visit this entry comes from (notes, facts, transcript); null shows no link.
    onOpen: (() -> Unit)? = null,
) = Column(
    modifier
        .fillMaxWidth()
        .background(ShifaColors.Bg.Surface, ShifaRadius.ControlMd)
        .border(
            ShifaSize.S2,
            if (entry.isPlanned || entry.isDraft) ShifaColors.Border.Warning else ShifaColors.Border.Default,
            ShifaRadius.ControlMd,
        ).padding(ShifaSize.S10),
    verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
) {
    StatusBadge(entryKind(entry), tone = entryTone(entry))
    val tooth = entry.tooth?.let { tr(Res.string.twinToothNumber, it) }
    // TWIN-03: the side of the body, when the doctor named one.
    val side =
        when (entry.side) {
            TwinEntry.LEFT -> tr(Res.string.twinSideLeft)
            TwinEntry.RIGHT -> tr(Res.string.twinSideRight)
            TwinEntry.BOTH -> tr(Res.string.twinSideBoth)
            else -> null
        }
    val title = listOfNotNull(entry.title.takeIf { it.isNotBlank() }, tooth, side).joinToString(" · ")
    if (title.isNotEmpty()) Text(title, style = ShifaTextStyles.chipSlot(), color = ShifaColors.Text.Primary)
    if (quote) {
        entry.quote?.takeIf { it.isNotBlank() }?.let {
            Text(
                "“$it”",
                style = ShifaTextStyles.metaSmall().copy(fontStyle = FontStyle.Italic),
                color = ShifaColors.Text.Secondary,
            )
        }
    }
    entrySource(entry)?.let { Text(it, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary) }
    onOpen?.let { ShifaLink(tr(Res.string.visitRecordOpen), it) }
}

@Composable
private fun entryKind(entry: TwinEntry): String =
    when {
        entry.isDraft -> tr(Res.string.twinToConfirmTag)
        entry.isPlanned -> tr(Res.string.twinPlanned)
        entry.isDocument -> tr(Res.string.document)
        else -> factTypeLabel(entry.type.orEmpty())
    }

private fun entryTone(entry: TwinEntry): StatusTone =
    when {
        entry.isDraft || entry.isPlanned -> StatusTone.Warn
        entry.isDocument -> StatusTone.Info
        entry.type == "ALLERGY" -> StatusTone.Err
        else -> StatusTone.Brand
    }

@Composable
private fun entrySource(entry: TwinEntry): String? {
    val doctor = entry.doctorName?.takeIf { it.isNotBlank() }
    val confirmers = entry.confirmers
    return when {
        entry.isDraft -> tr(Res.string.twinDraftSource)
        entry.isDocument -> tr(Res.string.twinFromDocuments)
        entry.isPlanned -> doctor?.let { tr(Res.string.twinVisitWith, it) }
        // TWIN-04: a fact several doctors confirmed names them all, the first to document it first.
        else -> confirmers.takeIf { it.isNotEmpty() }?.let { tr(Res.string.twinConfirmedBy, it.joinToString(", ")) }
    }
}
