package shifa.doctor.ui.twin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.datetime.LocalDate
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.TwinEntry
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.clearFilters
import shifa.doctor.generated.resources.confirmed
import shifa.doctor.generated.resources.doctors
import shifa.doctor.generated.resources.document
import shifa.doctor.generated.resources.documents
import shifa.doctor.generated.resources.today
import shifa.doctor.generated.resources.twinAllTeeth
import shifa.doctor.generated.resources.twinAllYears
import shifa.doctor.generated.resources.twinBubbleLabel
import shifa.doctor.generated.resources.twinConfirmedBy
import shifa.doctor.generated.resources.twinDraftSource
import shifa.doctor.generated.resources.twinEntries
import shifa.doctor.generated.resources.twinEntriesCount
import shifa.doctor.generated.resources.twinFromDocuments
import shifa.doctor.generated.resources.twinHistoryEmpty
import shifa.doctor.generated.resources.twinHistoryNextVisit
import shifa.doctor.generated.resources.twinHistoryNoMatch
import shifa.doctor.generated.resources.twinHistorySince
import shifa.doctor.generated.resources.twinHistoryTitle
import shifa.doctor.generated.resources.twinLegendRecorded
import shifa.doctor.generated.resources.twinNeedsAttention
import shifa.doctor.generated.resources.twinNothingYetIn
import shifa.doctor.generated.resources.twinPlanned
import shifa.doctor.generated.resources.twinSearchHint
import shifa.doctor.generated.resources.twinSideBoth
import shifa.doctor.generated.resources.twinSideLeft
import shifa.doctor.generated.resources.twinSideRight
import shifa.doctor.generated.resources.twinTimeline
import shifa.doctor.generated.resources.twinToConfirmTag
import shifa.doctor.generated.resources.twinToothNumber
import shifa.doctor.generated.resources.twinVisitWith
import shifa.doctor.generated.resources.twinWholePatient
import shifa.doctor.generated.resources.visitRecordOpen
import shifa.doctor.ui.analytics.shortMonth
import shifa.doctor.ui.calendar.longDate
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.visit.factTypeLabel
import shifa.doctor.ui.widgets.LocalCardOnSurface
import shifa.doctor.ui.widgets.SegmentedTabs
import shifa.doctor.ui.widgets.ShifaCarousel
import shifa.doctor.ui.widgets.ShifaChip
import shifa.doctor.ui.widgets.ShifaLink
import shifa.doctor.ui.widgets.ShifaSearchField
import shifa.doctor.ui.widgets.ShifaSheetHost
import shifa.doctor.ui.widgets.ShifaTray
import shifa.doctor.ui.widgets.StatusBadge
import shifa.doctor.ui.widgets.StatusTone
import shifa.doctor.ui.widgets.TabItem
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.tr

/** What the doctor does in the history (TWIN-05): its scope, its period, its filter and its search. */
class TwinHistoryActions(
    val whole: () -> Unit = {},
    val year: (Int?) -> Unit = {},
    val filter: (HistoryFilter) -> Unit = {},
    val search: (String) -> Unit = {},
    val clear: () -> Unit = {},
    // A month of one place on the timeline: the place's key and the year.
    val bubble: (String, Int) -> Unit = { _, _ -> },
)

/**
 * The patient's history (TWIN-05, proposal 5 of the twin redesign; not in docs/design): how much is on file, the
 * history over time with one row per place of the body, then every entry on one dated rail, newest first. The place
 * chosen on the figure narrows it, as do the period, the kind of entry and a search. [scrolls] keeps the entries in
 * their own scrolling area (beside the figure on wide screens); otherwise the list runs with the page.
 */
@Composable
internal fun TwinHistoryPanel(
    state: PatientTwinUiState,
    twin: PatientTwin,
    clock: PracticeClock,
    actions: TwinHistoryActions,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    scrolls: Boolean = false,
    // VISIT-REC-01: what opening an entry does, or null when it opens nothing.
    open: (TwinEntry) -> (() -> Unit)? = { null },
    // TWIN-02: choosing a tooth under Teeth; null leaves the tooth chips out.
    onTooth: ((Int?) -> Unit)? = null,
) = Column(modifier, verticalArrangement = Arrangement.spacedBy(ShifaSize.S12)) {
    val today = clock.today()
    val all = datedEntries(twin, clock)
    val cover = coverage(all, today)
    CoverageHead(cover)
    if (all.isEmpty()) {
        Text(tr(Res.string.twinHistoryEmpty), style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Secondary)
        return@Column
    }
    val scope = state.region.takeUnless { state.whole }
    val found =
        all.filter { d ->
            val e = d.entry
            state.filter.takes(e) && matches(e, state.search, "${entryKind(e).orEmpty()} ${regionName(e.region)}")
        }
    val scoped =
        found.filter { d ->
            (scope == null || d.entry.region == scope) &&
                (scope != PatientTwinUiState.TEETH || state.tooth == null || d.entry.tooth == state.tooth)
        }
    val listed = scoped.filter { state.year == null || it.date.year == state.year }
    val lines = timeline(found, today)
    // The years of the whole patient, whatever place is chosen: the timeline shows every place's row, and a place
    // with one year on file must not take the choice of the period away (the user's report, 2026-12-13).
    val years = entryYears(all)
    // A mark of the timeline also opens its entries in a pop-up: the list under the timeline is small beside the
    // figure (the user's call, 2026-12-13).
    var picked by remember { mutableStateOf<Pair<String, TimelineBubble>?>(null) }
    TimelineBlock(lines, years, scoped, state, scope, today, actions, onSelect) { key, bubble ->
        actions.bubble(key, bubble.year)
        picked = key to bubble
    }
    picked?.let { (key, bubble) ->
        val close = { picked = null }
        val of =
            found.filter {
                it.entry.region == key && it.date.year == bubble.year && it.date.monthNumber == bubble.month
            }
        ShifaSheetHost(close, maxWidth = ShifaDimens.TwinStoryDialog) {
            ShifaTray("${regionName(key)}: ${tr(shortMonth(bubble.month))} ${bubble.year}", close) {
                EntryList(of, today, scrolls = true) { e ->
                    open(e)?.let { go ->
                        {
                            close()
                            go()
                        }
                    }
                }
            }
        }
    }
    CompositionLocalProvider(LocalCardOnSurface provides true) {
        ShifaCarousel {
            HistoryFilter.entries.forEach { f ->
                ShifaChip(tr(f.label), f == state.filter, { actions.filter(f) })
            }
        }
        if (onTooth != null && scope == PatientTwinUiState.TEETH && state.teeth.isNotEmpty()) {
            ShifaCarousel {
                ShifaChip(tr(Res.string.twinAllTeeth), state.tooth == null, { onTooth(null) })
                state.teeth.forEach { t ->
                    ShifaChip(tr(Res.string.twinToothNumber, t), t == state.tooth, { onTooth(t) })
                }
            }
        }
    }
    ShifaSearchField(state.search, actions.search, tr(Res.string.twinSearchHint), Modifier.fillMaxWidth())
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8, Alignment.End),
    ) {
        state.region?.let { key ->
            SegmentedTabs(
                listOf(TabItem(tr(Res.string.twinWholePatient)), TabItem(shortName(key))),
                if (state.whole) 0 else 1,
                { if (it == 0) actions.whole() else onSelect(key) },
                Modifier.weight(1f),
                onSurface = true,
            )
        }
        Text(
            tr(Res.string.twinEntriesCount, listed.size),
            style = ShifaTextStyles.tableHead(),
            color = ShifaColors.Text.Primary,
            maxLines = 1,
        )
        if (state.narrowed) ShifaLink(tr(Res.string.clearFilters), actions.clear)
    }
    EntryList(listed, today, scrolls, open)
}

/** "Patient history", since when and the next visit, and three counts: entries, doctors, documents. */
@Composable
private fun CoverageHead(cover: HistoryCoverage) =
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ShifaSize.S16),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
            Text(
                tr(Res.string.twinHistoryTitle),
                style = ShifaTextStyles.sectionHeading(),
                color = ShifaColors.Text.Primary,
            )
            val since = cover.since?.let { tr(Res.string.twinHistorySince, longDate(it)) }
            val next = cover.next?.let { tr(Res.string.twinHistoryNextVisit, longDate(it)) }
            val line = listOfNotNull(since, next).joinToString(" · ")
            if (line.isNotEmpty()) {
                Text(line, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
            }
        }
        if (cover.entries > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(ShifaSize.S16)) {
                Stat(cover.entries, tr(Res.string.twinEntries))
                Stat(cover.doctors, tr(Res.string.doctors))
                Stat(cover.documents, tr(Res.string.documents))
            }
        }
    }

@Composable
private fun Stat(
    value: Int,
    label: String,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S2)) {
    Text(value.toString(), style = ShifaTextStyles.heroNamePhone(), color = ShifaColors.Text.Primary)
    Text(label, style = ShifaTextStyles.kpiLabel(), color = ShifaColors.Text.Secondary, maxLines = 1)
}

/**
 * The history over time: the period tabs, the axis (years, or the months of the chosen year), one row per place with
 * a mark per month that holds anything, and what the marks mean. A row or a mark chooses its place.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.TimelineBlock(
    lines: TwinTimeline,
    years: List<Int>,
    scoped: List<DatedEntry>,
    state: PatientTwinUiState,
    scope: String?,
    today: LocalDate,
    actions: TwinHistoryActions,
    onSelect: (String) -> Unit,
    onBubble: (String, TimelineBubble) -> Unit,
) {
    // One year on file shows its months at once; there is no longer view to choose.
    val year = state.year ?: lines.years.singleOrNull()
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
    ) {
        Text(tr(Res.string.twinTimeline), style = ShifaTextStyles.contextName(), color = ShifaColors.Text.Primary)
        if (years.size > 1) {
            val tabs =
                listOf(TabItem(tr(Res.string.twinAllYears), scoped.size)) +
                    years.map { y -> TabItem(y.toString(), scoped.count { it.date.year == y }) }
            SegmentedTabs(
                tabs,
                state.year?.let { years.indexOf(it) + 1 } ?: 0,
                { actions.year(if (it == 0) null else years[it - 1]) },
                Modifier.weight(1f, fill = false),
                onSurface = true,
            )
        } else if (year != null) {
            // No period to choose: the months shown still say which year they are.
            Text(year.toString(), style = ShifaTextStyles.contextName(), color = ShifaColors.Text.Secondary)
        }
    }
    val mark = lines.position(today, year)
    Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S2)) {
        Row {
            Spacer(Modifier.width(ShifaDimens.TwinLaneLabel))
            Axis(lines.years, year)
        }
        lines.lanes.forEach { lane ->
            val chosen = lane.key == scope
            Row(
                Modifier
                    .fillMaxWidth()
                    .alpha(if (scope == null || chosen) 1f else DIMMED)
                    .background(if (chosen) ShifaColors.Bg.Selected else ShifaColors.Bg.Surface, ShifaRadius.ControlMd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    shortName(lane.key),
                    Modifier
                        .width(ShifaDimens.TwinLaneLabel)
                        .semantics { selected = chosen }
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(role = Role.Button) { if (chosen) actions.whole() else onSelect(lane.key) }
                        .padding(horizontal = ShifaSize.S8, vertical = ShifaSize.S6),
                    style = ShifaTextStyles.legend(),
                    color = if (chosen) ShifaColors.Text.BrandStrong else ShifaColors.Text.Primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Lane(lane, lines, year, mark, onBubble)
            }
        }
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(start = ShifaDimens.TwinLaneLabel),
        horizontalArrangement = Arrangement.spacedBy(ShifaSize.S14),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S4),
    ) {
        Legend(tr(Res.string.twinLegendRecorded)) { Dot(BubbleLook.Recorded) }
        if (lines.lanes.any { l -> l.bubbles.any { it.attention } }) {
            Legend(tr(Res.string.twinNeedsAttention)) { Dot(BubbleLook.Attention) }
        }
        if (lines.lanes.any { l -> l.bubbles.any { it.planned } }) {
            Legend(tr(Res.string.twinPlanned)) { Dot(BubbleLook.Planned) }
        }
        if (mark != null) {
            Legend(tr(Res.string.today)) {
                Box(Modifier.size(ShifaSize.S2, ShifaSize.S12).background(ShifaColors.Text.BrandStrong))
            }
        }
    }
    // The places of the view shown that hold nothing yet, by name: an empty place is an answer too.
    val empty = BodyRegion.onFigure(state.layer).filter { r -> lines.lanes.none { it.key == r.key } }
    if (empty.isNotEmpty() && state.filter == HistoryFilter.All && state.search.isBlank()) {
        val names = empty.map { shortName(it.key) }.joinToString(", ")
        Text(
            tr(Res.string.twinNothingYetIn, names),
            Modifier.padding(start = ShifaDimens.TwinLaneLabel),
            style = ShifaTextStyles.metaSmall(),
            color = ShifaColors.Text.Secondary,
        )
    }
}

private const val DIMMED = 0.45f

/** The axis' labels: the years, or the months of [year]; every second or third one when they would not fit. */
@Composable
private fun RowScope.Axis(
    years: List<Int>,
    year: Int?,
) = BoxWithConstraints(Modifier.weight(1f).padding(end = ShifaSize.S12).height(ShifaSize.S18)) {
    val cells = if (year != null) MONTHS else years.size
    if (cells == 0) return@BoxWithConstraints
    val cell = maxWidth / cells
    val step = stepFor(cell)
    repeat(cells) { i ->
        if (i % step != 0) return@repeat
        Text(
            if (year != null) tr(shortMonth(i + 1)) else years[i].toString(),
            Modifier.offset(x = cell * i).width(cell * step),
            style = ShifaTextStyles.metaSmall(),
            color = ShifaColors.Text.Secondary,
            textAlign = if (step == 1) TextAlign.Center else TextAlign.Start,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private const val MONTHS = 12

/** Every how many cells a label fits when one cell is [cell] wide. */
private fun stepFor(cell: Dp): Int {
    var step = 1
    while (cell * step < ShifaDimens.TwinAxisLabel && step < MONTHS) step++
    return step
}

/** One place's months: a base line, a rule per year (or month), today's rule, and a mark per month with entries. */
@Composable
private fun RowScope.Lane(
    lane: TimelineLane,
    lines: TwinTimeline,
    year: Int?,
    today: Float?,
    onBubble: (String, TimelineBubble) -> Unit,
) {
    val rule = ShifaColors.Border.Default
    val now = ShifaColors.Text.BrandStrong
    val cells = if (year != null) MONTHS else lines.years.size
    BoxWithConstraints(
        Modifier
            .weight(1f)
            .padding(end = ShifaSize.S12)
            .height(ShifaSize.S28)
            .drawBehind {
                val thin = ShifaSize.S1.toPx()
                if (cells > 0) {
                    repeat(cells + 1) { i ->
                        val x = size.width * i / cells
                        drawLine(rule, Offset(x, 0f), Offset(x, size.height), thin)
                    }
                }
                drawLine(rule, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), ShifaSize.S2.toPx())
                if (today != null) {
                    val x = size.width * today
                    val dash = ShifaSize.S3.toPx()
                    drawLine(
                        now,
                        Offset(x, 0f),
                        Offset(x, size.height),
                        ShifaSize.S2.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
                    )
                }
            },
    ) {
        val name = regionName(lane.key)
        lane.bubbles.forEach { b ->
            val at = lines.position(b, year) ?: return@forEach
            val label = tr(Res.string.twinBubbleLabel, name, "${tr(shortMonth(b.month))} ${b.year}", b.count)
            Box(
                Modifier
                    .offset(x = maxWidth * at - ShifaSize.S28 / 2)
                    .size(ShifaSize.S28)
                    .clip(ShifaRadius.Full)
                    .semantics { contentDescription = label }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(role = Role.Button) { onBubble(lane.key, b) },
                contentAlignment = Alignment.Center,
            ) {
                val look =
                    when {
                        b.attention -> BubbleLook.Attention
                        b.planned -> BubbleLook.Planned
                        else -> BubbleLook.Recorded
                    }
                Dot(look, b.count)
            }
        }
    }
}

private enum class BubbleLook { Recorded, Attention, Planned }

/**
 * A mark of the timeline: teal for what is on file, red where something waits for the doctor's check, a hollow ring
 * for a booked visit; from two entries on it grows and carries their number. Its meaning is also in the legend and in
 * its spoken label, never in the colour alone.
 */
@Composable
private fun Dot(
    look: BubbleLook,
    count: Int = 1,
) {
    val many = count > 1
    val fill =
        when (look) {
            BubbleLook.Recorded -> ShifaColors.Interactive.Primary
            BubbleLook.Attention -> ShifaColors.Text.Error
            BubbleLook.Planned -> ShifaColors.Bg.Surface
        }
    Box(
        Modifier
            .size(if (many) ShifaSize.S22 else ShifaSize.S12)
            .background(fill, ShifaRadius.Full)
            .then(
                if (look == BubbleLook.Planned) {
                    Modifier.border(ShifaSize.S2, ShifaColors.Border.Brand, ShifaRadius.Full)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (many) {
            Text(
                count.toString(),
                style = ShifaTextStyles.tableHead(),
                color = if (look == BubbleLook.Planned) ShifaColors.Text.Primary else ShifaColors.Text.Inverse,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Legend(
    text: String,
    mark: @Composable () -> Unit,
) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S6)) {
    mark()
    Text(text, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary, maxLines = 1)
}

/** The entries on one rail, newest first, under their year; only one is open at a time. */
@Composable
private fun ColumnScope.EntryList(
    listed: List<DatedEntry>,
    today: LocalDate,
    scrolls: Boolean,
    open: (TwinEntry) -> (() -> Unit)?,
) {
    if (listed.isEmpty()) {
        Text(tr(Res.string.twinHistoryNoMatch), style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Secondary)
        return
    }
    var opened by remember { mutableStateOf<String?>(null) }
    Column(
        if (scrolls) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier,
    ) {
        listed.groupBy { it.date.year }.forEach { (year, of) ->
            Row(
                Modifier.padding(top = ShifaSize.S4, bottom = ShifaSize.S6),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
            ) {
                Text(year.toString(), style = ShifaTextStyles.contextName(), color = ShifaColors.Text.Primary)
                Text(
                    tr(Res.string.twinEntriesCount, of.size),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
            }
            of.forEachIndexed { i, d ->
                val key = d.entry.key
                HistoryRow(
                    d,
                    showDate = i == 0 || of[i - 1].date != d.date,
                    today = today,
                    open = key.isNotEmpty() && opened == key,
                    onToggle = { opened = if (opened == key) null else key },
                    onOpen = open(d.entry),
                )
            }
        }
    }
}

/**
 * One entry on the rail (the design system's timeline row): its day, a dot (hollow for a booked visit, with a halo
 * for today), then what it is, its kind and place, its source and its status. Its quote and the link to the doctor's
 * own visit record open on a tap.
 */
@Composable
private fun HistoryRow(
    dated: DatedEntry,
    showDate: Boolean,
    today: LocalDate,
    open: Boolean,
    onToggle: () -> Unit,
    onOpen: (() -> Unit)?,
) = Row(
    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
    horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
) {
    val entry = dated.entry
    val date = dated.date
    Column(
        Modifier.width(ShifaDimens.TwinDateGutter).padding(top = ShifaSize.S10),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S2),
    ) {
        if (showDate) {
            Text(
                "${date.dayOfMonth} ${tr(shortMonth(date.monthNumber))}",
                style = ShifaTextStyles.tableHead(),
                color = ShifaColors.Text.Primary,
                maxLines = 1,
            )
            val note =
                when {
                    date == today -> tr(Res.string.today)
                    entry.isPlanned -> tr(Res.string.twinPlanned)
                    else -> null
                }
            note?.let {
                Text(it, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Tertiary, maxLines = 1)
            }
        }
    }
    Box(Modifier.width(ShifaSize.S20).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.width(ShifaSize.S2).fillMaxHeight().background(ShifaColors.Border.Default))
        Box(
            Modifier
                .padding(top = ShifaSize.S8)
                .size(ShifaSize.S20)
                .background(
                    if (date == today && !entry.isPlanned) ShifaColors.Alpha.Teal25 else ShifaColors.Bg.Surface,
                    ShifaRadius.Full,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Dot(if (entry.isPlanned) BubbleLook.Planned else BubbleLook.Recorded)
        }
    }
    val quote = entry.quote?.takeIf { it.isNotBlank() }
    val opens = quote != null || onOpen != null
    Column(
        Modifier
            .weight(1f)
            .padding(bottom = ShifaSize.S6)
            .clip(ShifaRadius.ControlMd)
            .background(if (open) ShifaColors.Bg.Selected else ShifaColors.Bg.Canvas)
            .then(
                if (opens) {
                    Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button, onClick = onToggle)
                } else {
                    Modifier
                },
            ).padding(ShifaSize.S10),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ShifaSize.S2)) {
                val title = entryTitle(entry)
                if (title.isNotEmpty()) {
                    Text(
                        title,
                        style = ShifaTextStyles.chipSlot().copy(fontWeight = FontWeight.Bold),
                        color = ShifaColors.Text.Primary,
                    )
                }
                Text(
                    listOfNotNull(entryKind(entry), regionName(entry.region)).joinToString(" · "),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
                entrySource(entry)?.let {
                    Text(it, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
                }
            }
            StatusBadge(entryStatus(entry), tone = entryTone(entry))
        }
        if (open) {
            quote?.let {
                Text(
                    "“$it”",
                    style = ShifaTextStyles.metaSmall().copy(fontStyle = FontStyle.Italic),
                    color = ShifaColors.Text.Secondary,
                )
            }
            onOpen?.let { ShifaLink(tr(Res.string.visitRecordOpen), it) }
        }
    }
}

/** What the entry says: its title, its tooth and (TWIN-03) the side of the body, when the doctor named them. */
@Composable
internal fun entryTitle(entry: TwinEntry): String {
    val tooth = entry.tooth?.let { tr(Res.string.twinToothNumber, it) }
    val side =
        when (entry.side) {
            TwinEntry.LEFT -> tr(Res.string.twinSideLeft)
            TwinEntry.RIGHT -> tr(Res.string.twinSideRight)
            TwinEntry.BOTH -> tr(Res.string.twinSideBoth)
            else -> null
        }
    return listOfNotNull(entry.title.takeIf { it.isNotBlank() }, tooth, side).joinToString(" · ")
}

/** The kind of a fact ("Diagnosis"); a document and a booked visit say what they are in their status. */
@Composable
internal fun entryKind(entry: TwinEntry): String? =
    if (entry.isFact || entry.isDraft) entry.type?.takeIf { it.isNotBlank() }?.let { factTypeLabel(it) } else null

@Composable
private fun entryStatus(entry: TwinEntry): String =
    when {
        entry.isDraft -> tr(Res.string.twinToConfirmTag)
        entry.isPlanned -> tr(Res.string.twinPlanned)
        entry.isDocument -> tr(Res.string.document)
        else -> tr(Res.string.confirmed)
    }

private fun entryTone(entry: TwinEntry): StatusTone =
    when {
        entry.isDraft -> StatusTone.Warn
        entry.isPlanned -> StatusTone.Info
        entry.isDocument -> StatusTone.Muted
        else -> StatusTone.Brand
    }

@Composable
internal fun entrySource(entry: TwinEntry): String? {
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

/** A region's name in the app's language; its key when the app doesn't know it. */
@Composable
internal fun regionName(key: String): String = BodyRegion.of(key)?.let { tr(it.label) } ?: key

/** A region's short name where the figure has one ("Heart"), else its name. */
@Composable
internal fun shortName(key: String): String = BodyRegion.of(key)?.let { tr(it.spot?.short ?: it.label) } ?: key
