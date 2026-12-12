package shifa.doctor.ui.twin

import kotlinx.datetime.LocalDate
import shifa.doctor.data.model.TwinBriefingStep
import shifa.doctor.data.model.TwinEntry

/** One entry of the told briefing on the time row (TWIN-10), and the step that tells it. */
internal data class StoryMark(
    val entry: TwinEntry,
    val step: Int,
)

/** One day of the time row: what the story tells of it, in the order it is told. */
internal data class StoryStop(
    val date: LocalDate,
    val marks: List<StoryMark>,
) {
    /** The step that reaches this day first. */
    val step: Int get() = marks.minOf { it.step }
}

/**
 * The time row of a told briefing (TWIN-10): the days of the entries its [steps] name, oldest first. An entry belongs
 * to the first step that names it; a key the twin doesn't hold (or whose time the app can't read) is left out, so the
 * row never shows what the twin doesn't.
 */
internal fun storyStops(
    steps: List<TwinBriefingStep>,
    entries: List<DatedEntry>,
): List<StoryStop> {
    val byKey = entries.associateBy { it.entry.key }
    val seen = mutableSetOf<String>()
    return steps
        .flatMapIndexed { index, step ->
            step.entries.filter { seen.add(it) }.mapNotNull {
                    key ->
                byKey[key]?.let { it.date to StoryMark(it.entry, index) }
            }
        }.groupBy({ it.first }, { it.second })
        .map { (date, marks) -> StoryStop(date, marks) }
        .sortedBy { it.date }
}
