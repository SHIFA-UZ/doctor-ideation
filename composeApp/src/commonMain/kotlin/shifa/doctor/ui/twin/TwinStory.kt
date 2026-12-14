package shifa.doctor.ui.twin

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.datetime.LocalDate
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.TwinEntry
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.close
import shifa.doctor.generated.resources.ic_chev_l_16
import shifa.doctor.generated.resources.ic_chev_r_16
import shifa.doctor.generated.resources.ic_pause_filled_24
import shifa.doctor.generated.resources.ic_play_filled_24
import shifa.doctor.generated.resources.ic_refresh_22
import shifa.doctor.generated.resources.ic_send_18
import shifa.doctor.generated.resources.ic_volume_18
import shifa.doctor.generated.resources.next
import shifa.doctor.generated.resources.previous
import shifa.doctor.generated.resources.stepOfTotal
import shifa.doctor.generated.resources.today
import shifa.doctor.generated.resources.twinAskAnswer
import shifa.doctor.generated.resources.twinAskEarlier
import shifa.doctor.generated.resources.twinAskGoOn
import shifa.doctor.generated.resources.twinAskHint
import shifa.doctor.generated.resources.twinAskIntro
import shifa.doctor.generated.resources.twinAskLabel
import shifa.doctor.generated.resources.twinAskSend
import shifa.doctor.generated.resources.twinAskThinking
import shifa.doctor.generated.resources.twinAskTitle
import shifa.doctor.generated.resources.twinAskYou
import shifa.doctor.generated.resources.twinBriefingSource
import shifa.doctor.generated.resources.twinBriefingTitle
import shifa.doctor.generated.resources.twinBriefingWriting
import shifa.doctor.generated.resources.twinStoryAgain
import shifa.doctor.generated.resources.twinStoryDone
import shifa.doctor.generated.resources.twinStoryHideText
import shifa.doctor.generated.resources.twinStoryNoVoice
import shifa.doctor.generated.resources.twinStoryPause
import shifa.doctor.generated.resources.twinStoryPaused
import shifa.doctor.generated.resources.twinStoryPlay
import shifa.doctor.generated.resources.twinStoryShowText
import shifa.doctor.generated.resources.twinStorySourceTitle
import shifa.doctor.generated.resources.twinStorySources
import shifa.doctor.generated.resources.twinStorySpeaking
import shifa.doctor.generated.resources.twinStoryTelling
import shifa.doctor.generated.resources.twinStoryVoice
import shifa.doctor.generated.resources.twinToothNumber
import shifa.doctor.generated.resources.visitRecordOpen
import shifa.doctor.ui.analytics.shortMonth
import shifa.doctor.ui.sevara.SevaraFigure
import shifa.doctor.ui.sevara.SevaraMood
import shifa.doctor.ui.speech.SpeechOrPlainField
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.visit.factTypeLabel
import shifa.doctor.ui.widgets.ShifaIconButton
import shifa.doctor.ui.widgets.ShifaIconButtonVariant
import shifa.doctor.ui.widgets.ShifaLink
import shifa.doctor.ui.widgets.ShifaLoadError
import shifa.doctor.ui.widgets.ShifaTray
import shifa.doctor.ui.widgets.isPlainEnter
import shifa.doctor.utils.PracticeClock
import shifa.doctor.utils.rememberReduceMotion
import shifa.doctor.utils.tr

/** TWIN-10: what the doctor can do with the told briefing. */
class TwinStoryActions(
    val playPause: () -> Unit = {},
    val step: (Int) -> Unit = {},
    val sound: (Boolean) -> Unit = {},
    val pause: () -> Unit = {},
    // TWIN-12: the question to Sevara as it is written, words dictated into it, and asking it.
    val question: (String) -> Unit = {},
    val dictated: (String) -> Unit = {},
    val ask: () -> Unit = {},
    // Opening a fact's own visit record, when this doctor has one (as in the twin's history).
    val visit: (TwinEntry) -> (() -> Unit)? = { null },
)

/**
 * The briefing, told (TWIN-10, the user's ask of 11 December 2026; not in docs/design): Sevara's figure says it step
 * by step, aloud when the voice is to be had, and a time row under her fills with the facts as she reaches them,
 * oldest day first. The doctor can pause, step back and forth, turn the voice off and read the whole text. It is
 * written from confirmed facts only, as before (TWIN-02); the facts themselves stay in the twin.
 *
 * TWIN-11 (the user's corrections of 12 December 2026): the axis runs on top of the row with the facts under it, and
 * every claim has its source one tap away: the facts a step tells are named under its words and on the row, and a
 * tap on one pauses the story and shows where it comes from (what was said, when, who confirmed it, the visit).
 *
 * TWIN-12 (the same corrections): the doctor can chime in. A question written or dictated under the controls pauses
 * the story; Sevara answers from the confirmed facts in her words' place, with her sources, aloud when the voice is
 * on; "Go on with the briefing" or play takes the story up again.
 */
@Composable
internal fun TwinBriefingSheet(
    briefing: TwinBriefingUi,
    twin: PatientTwin?,
    clock: PracticeClock,
    retry: () -> Unit,
    close: () -> Unit,
    actions: TwinStoryActions = TwinStoryActions(),
) {
    val about =
        when {
            briefing.tooth != null -> tr(Res.string.twinToothNumber, briefing.tooth)
            briefing.region != null -> regionName(briefing.region)
            else -> null
        }
    val title =
        if (briefing.askOnly) {
            tr(Res.string.twinAskTitle)
        } else {
            listOfNotNull(tr(Res.string.twinBriefingTitle), about).joinToString(": ")
        }
    ShifaTray(title, close) {
        if (briefing.error != null) {
            ShifaLoadError(tr(briefing.error.text), retry, requestId = briefing.error.requestId, compact = true)
            return@ShifaTray
        }
        val dated = remember(twin, clock) { twin?.let { datedEntries(it, clock) }.orEmpty() }
        val stops = remember(briefing.steps, dated) { storyStops(briefing.steps, dated) }
        // The fact whose source is open (its key); a new briefing starts with none.
        var source by remember(briefing.steps) { mutableStateOf<String?>(null) }
        val onSource = { key: String ->
            source = key.takeIf { it != source }
            if (source != null) actions.pause()
        }
        // What her words rest on: an answer's sources while one shows, else the facts of the step.
        val told = briefing.answer?.entries ?: briefing.steps.getOrNull(briefing.step)?.entries.orEmpty()
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ShifaSize.S14),
        ) {
            Stage(
                briefing,
                told.mapNotNull { key -> dated.firstOrNull { it.entry.key == key }?.entry },
                source,
                onSource,
                actions.playPause,
            )
            if (briefing.writing) return@Column
            if (stops.isNotEmpty()) TimeRow(stops, briefing, source, onSource)
            dated.firstOrNull { it.entry.key == source }?.let {
                SourceCard(
                    it,
                    actions.visit(it.entry),
                ) { source = null }
            }
            if (briefing.askOnly) {
                // TWIN-14: no story to steer: the question, the voice, and what was asked before.
                AskRow(briefing, actions, voice = true)
                Earlier(briefing)
                return@Column
            }
            Controls(briefing, actions)
            AskRow(briefing, actions)
            if (briefing.voiceFailed) {
                Text(
                    tr(Res.string.twinStoryNoVoice),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
            }
            Words(briefing, actions.step)
        }
    }
}

/** Sevara and what she says now: her figure, what she is doing, the step's words and where the story stands. */
@Composable
private fun Stage(
    briefing: TwinBriefingUi,
    sources: List<TwinEntry>,
    source: String?,
    onSource: (String) -> Unit,
    goOn: () -> Unit,
) = BoxWithConstraints(
    Modifier.fillMaxWidth().background(ShifaColors.Bg.SuccessSubtle, ShifaRadius.ControlLg).padding(ShifaSize.S16),
) {
    val answer = briefing.answer
    val mood =
        when {
            // While the briefing is written, a step's voice is fetched, or a question is being answered.
            briefing.writing || briefing.asking -> SevaraMood.Thinking
            briefing.playing && briefing.voiced && !briefing.speaking -> SevaraMood.Thinking
            briefing.playing || briefing.speaking -> SevaraMood.Speaking
            else -> SevaraMood.Idle
        }
    val doing =
        when {
            briefing.writing -> tr(Res.string.twinBriefingWriting)
            briefing.asking -> tr(Res.string.twinAskThinking)
            answer != null -> tr(Res.string.twinAskAnswer)
            briefing.askOnly -> tr(Res.string.twinAskIntro)
            briefing.finished -> tr(Res.string.twinStoryDone)
            !briefing.playing -> tr(Res.string.twinStoryPaused)
            briefing.speaking -> tr(Res.string.twinStorySpeaking)
            else -> tr(Res.string.twinStoryTelling)
        }
    val words: @Composable ColumnScope.() -> Unit = {
        Text(doing, style = ShifaTextStyles.legend(), color = ShifaColors.Text.BrandStrong)
        if (!briefing.writing) {
            // TWIN-12: an answer takes the step's place until the story goes on.
            answer?.let {
                Text(
                    tr(Res.string.twinAskYou, it.question),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
            }
            Crossfade(
                answer?.text ?: if (briefing.askOnly) tr(Res.string.twinAskHint) else briefing.step,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) { shown ->
                Text(
                    (shown as? String) ?: briefing.steps.getOrNull(shown as Int)?.text.orEmpty(),
                    // The longest step keeps the card from jumping in height between steps.
                    Modifier.heightIn(min = ShifaDimens.TwinStoryWordsMin),
                    style = ShifaTextStyles.storyWords(),
                    color = ShifaColors.Text.Primary,
                )
            }
            if (sources.isNotEmpty()) SourceChips(sources, source, onSource)
            if (briefing.askOnly) {
                // No story to go on with and no steps to count.
            } else if (answer != null) {
                ShifaLink(tr(Res.string.twinAskGoOn), goOn)
            } else {
                Text(
                    tr(Res.string.stepOfTotal, briefing.step + 1, briefing.steps.size),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
            }
        }
    }
    if (maxWidth < ShifaDimens.TwinStoryWideMin) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ShifaSize.S10),
        ) {
            SevaraFigure(mood)
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ShifaSize.S8),
                content = words,
            )
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ShifaSize.S20),
        ) {
            SevaraFigure(mood)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ShifaSize.S8), content = words)
        }
    }
}

/**
 * The time row: one stop per day the story tells, oldest first, ending at today. A stop lights up when the story
 * reaches it and its facts rise into place; the row follows the step being told.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeRow(
    stops: List<StoryStop>,
    briefing: TwinBriefingUi,
    source: String?,
    onSource: (String) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val scroll = rememberScrollState()
    // A few days share the row's whole width; many keep their least width and the row scrolls.
    val stopWidth = maxOf(ShifaDimens.TwinStoryStop, (maxWidth - ShifaDimens.TwinStoryEnd) / stops.size)
    val stopPx = with(LocalDensity.current) { stopWidth.roundToPx() }
    val current = stops.indexOfFirst { stop -> stop.marks.any { it.step == briefing.step } }
    LaunchedEffect(current, briefing.finished) {
        val target =
            when {
                briefing.finished -> scroll.maxValue
                current >= 0 -> current * stopPx + stopPx / 2 - scroll.viewportSize / 2
                else -> return@LaunchedEffect
            }
        scroll.animateScrollTo(target.coerceIn(0, scroll.maxValue), tween(SCROLL_MS))
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), verticalAlignment = Alignment.Top) {
        // The line is teal as far as the story has come along the row, also past a day told later (an allergy is
        // named first, whenever it was documented).
        val far = if (briefing.finished) stops.size else stops.indexOfLast { it.step <= briefing.step }
        stops.forEachIndexed { index, stop ->
            Column(
                Modifier.width(stopWidth),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
            ) {
                DateLabel(stop.date, stop.step <= briefing.step)
                AxisStop(
                    reached = stop.step <= briefing.step,
                    before = index > 0,
                    telling = index == current && !briefing.finished,
                    onward = index < far,
                    passed = index <= far,
                )
                FlowRow(
                    Modifier.padding(horizontal = ShifaSize.S4),
                    horizontalArrangement = Arrangement.spacedBy(ShifaSize.S6, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
                ) {
                    stop.marks.forEach { mark ->
                        StoryCard(
                            mark.entry,
                            told = mark.step <= briefing.step,
                            telling = mark.step == briefing.step && !briefing.finished,
                            chosen = mark.entry.key == source,
                            onClick = { onSource(mark.entry.key) },
                        )
                    }
                }
            }
        }
        // The row ends at today: the story has caught up with the present.
        Column(
            Modifier.width(ShifaDimens.TwinStoryEnd),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
        ) {
            Text(
                tr(Res.string.today),
                style = ShifaTextStyles.tableHead(),
                color = if (briefing.finished) ShifaColors.Text.BrandStrong else ShifaColors.Text.Tertiary,
                maxLines = 1,
            )
            AxisStop(
                briefing.finished,
                before = true,
                telling = false,
                onward = null,
                passed = briefing.finished,
                ring = true,
            )
        }
    }
}

/** A fact on the time row: its kind, what it says and where in the body; an allergy in the error tone. */
@Composable
private fun StoryCard(
    entry: TwinEntry,
    told: Boolean,
    telling: Boolean,
    chosen: Boolean,
    onClick: () -> Unit,
) {
    val still = rememberReduceMotion() || LocalInspectionMode.current
    val shown by animateFloatAsState(if (told) 1f else 0f, tween(if (still) 0 else REVEAL_MS))
    val edge by animateColorAsState(
        if (telling || chosen) ShifaColors.Border.Brand else Color.Transparent,
        tween(REVEAL_MS),
    )
    val allergy = entry.type == "ALLERGY"
    Column(
        Modifier
            .width(ShifaDimens.TwinStoryCard)
            .graphicsLayer {
                alpha = shown
                // Under the axis a fact comes down from it.
                translationY = (shown - 1) * ShifaSize.S12.toPx()
            }.clip(ShifaRadius.ControlMd)
            .background(
                when {
                    allergy -> ShifaColors.Bg.ErrorSubtle
                    chosen -> ShifaColors.Bg.Selected
                    else -> ShifaColors.Bg.Canvas
                },
            ).border(ShifaSize.S2, edge, ShifaRadius.ControlMd)
            // A fact not told yet is not there to tap.
            .then(
                if (told) {
                    Modifier
                        .semantics { selected = chosen }
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            ).padding(ShifaSize.S8),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S2),
    ) {
        entry.type?.takeIf { it.isNotBlank() }?.let {
            Text(
                factTypeLabel(it),
                style = ShifaTextStyles.caption(),
                color = if (allergy) ShifaColors.Text.Error else ShifaColors.Text.Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            entry.title,
            style = ShifaTextStyles.metaSmall().copy(fontWeight = FontWeight.Bold),
            color = ShifaColors.Text.Primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val place = listOfNotNull(shortName(entry.region), entry.tooth?.let { tr(Res.string.twinToothNumber, it) })
        Text(
            place.joinToString(" · "),
            style = ShifaTextStyles.caption(),
            color = ShifaColors.Text.Secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The facts the step being told is about, each a tap away from its source. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceChips(
    sources: List<TwinEntry>,
    source: String?,
    onSource: (String) -> Unit,
) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(ShifaSize.S6),
    verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
) {
    Text(
        tr(Res.string.twinStorySources),
        Modifier.align(Alignment.CenterVertically),
        style = ShifaTextStyles.metaSmall(),
        color = ShifaColors.Text.Secondary,
    )
    sources.forEach { entry ->
        val chosen = entry.key == source
        Text(
            entryTitle(entry),
            Modifier
                .clip(ShifaRadius.Full)
                .background(if (chosen) ShifaColors.Interactive.Primary else ShifaColors.Bg.Surface)
                .semantics { selected = chosen }
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(role = Role.Button) { onSource(entry.key) }
                .padding(horizontal = ShifaSize.S10, vertical = ShifaSize.S4),
            style = ShifaTextStyles.metaSmall(),
            color = if (chosen) ShifaColors.Text.Inverse else ShifaColors.Text.BrandStrong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Where a fact of the briefing comes from: what it is, when and by whom it was confirmed, what was said, and the way
 * to the doctor's own visit record ([visit], null for another doctor's visit: its notes are theirs).
 */
@Composable
private fun SourceCard(
    dated: DatedEntry,
    visit: (() -> Unit)?,
    close: () -> Unit,
) = Column(
    Modifier
        .fillMaxWidth()
        .background(ShifaColors.Bg.Canvas, ShifaRadius.ControlLg)
        .border(ShifaSize.S1, ShifaColors.Border.Brand, ShifaRadius.ControlLg)
        .padding(ShifaSize.S12)
        .semantics { liveRegion = LiveRegionMode.Polite },
    verticalArrangement = Arrangement.spacedBy(ShifaSize.S6),
) {
    val entry = dated.entry
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            tr(Res.string.twinStorySourceTitle),
            Modifier.weight(1f),
            style = ShifaTextStyles.legend(),
            color = ShifaColors.Text.BrandStrong,
        )
        ShifaLink(tr(Res.string.close), close)
    }
    Text(
        entryTitle(entry),
        style = ShifaTextStyles.chipSlot().copy(fontWeight = FontWeight.Bold),
        color = ShifaColors.Text.Primary,
    )
    val date = "${dated.date.dayOfMonth} ${tr(shortMonth(dated.date.monthNumber))} ${dated.date.year}"
    Text(
        listOfNotNull(entryKind(entry), regionName(entry.region), date).joinToString(" · "),
        style = ShifaTextStyles.metaSmall(),
        color = ShifaColors.Text.Secondary,
    )
    entrySource(entry)?.let { Text(it, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary) }
    entry.quote?.takeIf { it.isNotBlank() }?.let {
        Text(
            "“$it”",
            style = ShifaTextStyles.bodyText().copy(fontStyle = FontStyle.Italic),
            color = ShifaColors.Text.Primary,
        )
    }
    visit?.let { ShifaLink(tr(Res.string.visitRecordOpen), it) }
}

/**
 * A stop's piece of the axis: the line to it ([before]) and on from it ([onward]: whether it goes on in teal, null
 * at the row's end), teal as far as the story has come, and its mark, filled once the story has told the day
 * ([reached]), with a ring that pulses while it does.
 */
@Composable
private fun AxisStop(
    reached: Boolean,
    before: Boolean,
    telling: Boolean,
    onward: Boolean?,
    // Whether the line has come as far as this stop.
    passed: Boolean,
    ring: Boolean = false,
) {
    val still = rememberReduceMotion() || LocalInspectionMode.current
    val idle = ShifaColors.Border.Default
    val live = ShifaColors.Interactive.Primary
    val halo = ShifaColors.Alpha.Teal25
    val into by animateColorAsState(if (passed) live else idle, tween(REVEAL_MS))
    val mark by animateColorAsState(if (reached) live else idle, tween(REVEAL_MS))
    val out by animateColorAsState(if (onward == true) live else idle, tween(REVEAL_MS))
    val pulse =
        rememberInfiniteTransition().animateFloat(
            0f,
            1f,
            infiniteRepeatable(tween(PULSE_MS, easing = LinearEasing)),
        )
    Box(
        Modifier.fillMaxWidth().height(ShifaSize.S24).drawBehind {
            val y = size.height / 2
            val mid = size.width / 2
            val line = ShifaSize.S2.toPx()
            if (before) drawLine(into, Offset(0f, y), Offset(mid, y), line)
            if (onward != null) drawLine(out, Offset(mid, y), Offset(size.width, y), line)
            if (telling) {
                val grow = if (still) 1f else 0.6f + 0.4f * pulse.value
                val fade = if (still) 1f else 1f - 0.6f * pulse.value
                drawCircle(halo.copy(alpha = halo.alpha * fade), ShifaSize.S12.toPx() * grow, Offset(mid, y))
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val hollow = ring || !reached
        Box(
            Modifier
                .size(ShifaSize.S12)
                .background(if (hollow) ShifaColors.Bg.Surface else mark, ShifaRadius.Full)
                .then(if (hollow) Modifier.border(ShifaSize.S2, mark, ShifaRadius.Full) else Modifier),
        )
    }
}

@Composable
private fun DateLabel(
    date: LocalDate,
    reached: Boolean,
) = Text(
    "${date.dayOfMonth} ${tr(shortMonth(date.monthNumber))} ${date.year}",
    style = ShifaTextStyles.tableHead(),
    color = if (reached) ShifaColors.Text.Primary else ShifaColors.Text.Tertiary,
    maxLines = 1,
)

/** Where the story stands, a piece per step, then back, play or pause (again at the end), on, and the voice. */
@Composable
private fun Controls(
    briefing: TwinBriefingUi,
    actions: TwinStoryActions,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S10)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
        briefing.steps.indices.forEach { index ->
            val done = index < briefing.step || briefing.finished
            val fill =
                when {
                    done -> ShifaColors.Interactive.Primary
                    index == briefing.step -> ShifaColors.Alpha.Teal75
                    else -> ShifaColors.Border.Default
                }
            Box(Modifier.weight(1f).height(ShifaSize.S4).background(fill, ShifaRadius.Full))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
        ShifaIconButton(
            Res.drawable.ic_volume_18,
            tr(Res.string.twinStoryVoice),
            { actions.sound(!briefing.sound) },
            variant = ShifaIconButtonVariant.Secondary,
            selected = briefing.voiced,
        )
        Spacer(Modifier.weight(1f))
        ShifaIconButton(
            Res.drawable.ic_chev_l_16,
            tr(Res.string.previous),
            { actions.step(briefing.step - 1) },
            variant = ShifaIconButtonVariant.Secondary,
            enabled = briefing.step > 0,
        )
        val (icon, label) =
            when {
                briefing.playing -> Res.drawable.ic_pause_filled_24 to tr(Res.string.twinStoryPause)
                briefing.finished -> Res.drawable.ic_refresh_22 to tr(Res.string.twinStoryAgain)
                else -> Res.drawable.ic_play_filled_24 to tr(Res.string.twinStoryPlay)
            }
        ShifaIconButton(icon, label, actions.playPause)
        ShifaIconButton(
            Res.drawable.ic_chev_r_16,
            tr(Res.string.next),
            { actions.step(briefing.step + 1) },
            variant = ShifaIconButtonVariant.Secondary,
            enabled = briefing.step < briefing.steps.lastIndex,
        )
        Spacer(Modifier.weight(1f))
        // As wide as the voice button, so play stays in the middle.
        Spacer(Modifier.width(ShifaSize.Touch))
    }
}

/**
 * TWIN-12: the doctor's question to Sevara: a field (with the mic where the screen offers dictation) and Ask. A
 * failed question says so and stays in the field.
 */
@Composable
private fun AskRow(
    briefing: TwinBriefingUi,
    actions: TwinStoryActions,
    // The voice's switch beside the field, where the story's controls (which hold it) aren't shown.
    voice: Boolean = false,
) = Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S6)) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8)) {
        if (voice) {
            ShifaIconButton(
                Res.drawable.ic_volume_18,
                tr(Res.string.twinStoryVoice),
                { actions.sound(!briefing.sound) },
                variant = ShifaIconButtonVariant.Secondary,
                selected = briefing.voiced,
            )
        }
        SpeechOrPlainField(
            briefing.question,
            actions.question,
            tr(Res.string.twinAskLabel),
            field = ASK_FIELD,
            append = actions.dictated,
            // One line, so Enter sends at every width (the user's call, 2026-12-13); ask() itself refuses an empty
            // question or a second one while the first is answered.
            modifier =
                Modifier.weight(1f).onPreviewKeyEvent { e ->
                    if (!e.isPlainEnter) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown) actions.ask()
                    true
                },
        )
        ShifaIconButton(
            Res.drawable.ic_send_18,
            tr(Res.string.twinAskSend),
            actions.ask,
            enabled = briefing.question.isNotBlank() && !briefing.asking,
        )
    }
    briefing.askError?.let {
        ShifaLoadError(tr(it.text), actions.ask, requestId = it.requestId, compact = true)
    }
}

/** TWIN-14: what was asked before the answer on show, newest first, each with its answer. */
@Composable
private fun Earlier(briefing: TwinBriefingUi) {
    val before = briefing.asked.filter { it != briefing.answer }.reversed()
    if (before.isEmpty()) return
    Text(tr(Res.string.twinAskEarlier), style = ShifaTextStyles.legend(), color = ShifaColors.Text.Secondary)
    before.forEach { turn ->
        Column(
            Modifier.fillMaxWidth().background(ShifaColors.Bg.Canvas, ShifaRadius.ControlMd).padding(ShifaSize.S12),
            verticalArrangement = Arrangement.spacedBy(ShifaSize.S4),
        ) {
            Text(turn.question, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Secondary)
            Text(turn.text, style = ShifaTextStyles.bodyText(), color = ShifaColors.Text.Primary)
        }
    }
}

/** The whole briefing in words, on demand: every step (a tap goes to it), then what it was written from. */
@Composable
private fun Words(
    briefing: TwinBriefingUi,
    onStep: (Int) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    ShifaLink(tr(if (open) Res.string.twinStoryHideText else Res.string.twinStoryShowText), { open = !open })
    if (!open) return
    Column(verticalArrangement = Arrangement.spacedBy(ShifaSize.S4)) {
        briefing.steps.forEachIndexed { index, step ->
            val chosen = index == briefing.step
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(ShifaRadius.ControlMd)
                    .background(if (chosen) ShifaColors.Bg.Selected else ShifaColors.Bg.Surface)
                    .semantics { selected = chosen }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(role = Role.Button) { onStep(index) }
                    .padding(ShifaSize.S8),
                horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
            ) {
                Text(
                    "${index + 1}",
                    Modifier.width(ShifaSize.S16),
                    style = ShifaTextStyles.tableHead(),
                    color = if (chosen) ShifaColors.Text.BrandStrong else ShifaColors.Text.Tertiary,
                )
                Text(
                    step.text,
                    Modifier.weight(1f),
                    style = ShifaTextStyles.bodyText(),
                    color = ShifaColors.Text.Primary,
                )
            }
        }
    }
    Text(
        tr(Res.string.twinBriefingSource, briefing.factCount),
        style = ShifaTextStyles.metaSmall(),
        color = ShifaColors.Text.Secondary,
    )
}

private const val ASK_FIELD = "twin-ask"
private const val REVEAL_MS = 450
private const val SCROLL_MS = 600
private const val PULSE_MS = 1400
