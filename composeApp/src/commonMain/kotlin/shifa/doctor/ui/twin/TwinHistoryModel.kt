package shifa.doctor.ui.twin

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import shifa.doctor.data.model.PatientTwin
import shifa.doctor.data.model.TwinEntry
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.all
import shifa.doctor.generated.resources.documents
import shifa.doctor.generated.resources.twinFilterDiagnoses
import shifa.doctor.generated.resources.twinFilterMedicines
import shifa.doctor.generated.resources.twinFilterPlanned
import shifa.doctor.generated.resources.twinFilterSymptoms
import shifa.doctor.generated.resources.twinFilterTreatments
import shifa.doctor.utils.PracticeClock

/** One entry of the twin with its day in practice time. */
internal data class DatedEntry(
    val entry: TwinEntry,
    val date: LocalDate,
)

/**
 * The twin's entries with their practice day, newest first (TWIN-05); the entries of one day keep the backend's
 * order. An entry whose time the app can't read is left out.
 */
internal fun datedEntries(
    twin: PatientTwin,
    clock: PracticeClock,
): List<DatedEntry> =
    twin.entries
        .mapNotNull { e ->
            runCatching { Instant.parse(e.at) }.getOrNull()?.let { DatedEntry(e, clock.local(it).date) }
        }.sortedByDescending { it.date }

/** What the history can be narrowed to (TWIN-05): a kind of fact, the documents, or the booked visits. */
enum class HistoryFilter(
    val label: StringResource,
    private val types: Set<String> = emptySet(),
) {
    All(Res.string.all),
    Diagnoses(Res.string.twinFilterDiagnoses, setOf("DIAGNOSIS")),
    Medicines(Res.string.twinFilterMedicines, setOf("MEDICATION", "CURRENT_MEDICATION", "ALLERGY")),
    Treatments(Res.string.twinFilterTreatments, setOf("THERAPY")),
    Symptoms(Res.string.twinFilterSymptoms, setOf("SYMPTOM")),
    Documents(Res.string.documents),
    Planned(Res.string.twinFilterPlanned),
    ;

    fun takes(entry: TwinEntry): Boolean =
        when (this) {
            All -> true
            Documents -> entry.isDocument
            Planned -> entry.isPlanned
            else -> (entry.isFact || entry.isDraft) && entry.type?.uppercase() in types
        }
}

/**
 * Whether [entry] answers a search for [text]: every word of it is in the entry's title, its doctors' names, its
 * tooth number or [more] (what the screen shows with it in the app's language: the kind and the place).
 */
internal fun matches(
    entry: TwinEntry,
    text: String,
    more: String = "",
): Boolean {
    val words = text.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val hay =
        (listOfNotNull(entry.title, entry.doctorName, entry.tooth?.toString(), more) + entry.confirmers)
            .joinToString(" ")
            .lowercase()
    return words.all { it in hay }
}

/** How much the twin holds (TWIN-05): since when, from how many doctors, how many documents, and the next visit. */
internal data class HistoryCoverage(
    val since: LocalDate? = null,
    val entries: Int = 0,
    val doctors: Int = 0,
    val documents: Int = 0,
    val next: LocalDate? = null,
)

internal fun coverage(
    entries: List<DatedEntry>,
    today: LocalDate,
): HistoryCoverage {
    val known = entries.filterNot { it.entry.isPlanned }
    val doctors =
        known
            .filter { it.entry.isFact || it.entry.isDraft }
            .flatMap { d ->
                val e = d.entry
                e.confirmedBy.map { it.doctorId?.toString() ?: it.doctorName }.ifEmpty {
                    listOf(e.doctorId?.toString() ?: e.doctorName)
                }
            }.filterNotNull()
            .filter { it.isNotBlank() }
            .distinct()
    return HistoryCoverage(
        since = known.minOfOrNull { it.date },
        entries = known.size,
        doctors = doctors.size,
        documents = known.count { it.entry.isDocument },
        next = entries.filter { it.entry.isPlanned && it.date >= today }.minOfOrNull { it.date },
    )
}

/** What one place holds in one month: how many entries, whether any waits for a check, whether all are booked. */
internal data class TimelineBubble(
    val year: Int,
    val month: Int,
    val count: Int,
    val attention: Boolean,
    val planned: Boolean,
)

/** One place's row of the timeline; [key] is the backend's region name. */
internal data class TimelineLane(
    val key: String,
    val bubbles: List<TimelineBubble>,
)

/**
 * The history over time (TWIN-05): [years] is the axis, every year from the first entry's to the last one's (or this
 * year's), and each lane is one place with something on file, in the twin's order.
 */
internal data class TwinTimeline(
    val years: List<Int> = emptyList(),
    val lanes: List<TimelineLane> = emptyList(),
) {
    /**
     * Where [bubble] stands along the axis, 0 to 1: across all [years], or across the months of [year] when one is
     * chosen; null when it lies outside.
     */
    fun position(
        bubble: TimelineBubble,
        year: Int?,
    ): Float? =
        when {
            years.isEmpty() -> null
            year != null -> if (bubble.year == year) (bubble.month - MID_MONTH) / MONTHS else null
            else -> ((bubble.year - years.first()) * MONTHS + bubble.month - MID_MONTH) / (years.size * MONTHS)
        }

    /** Where [date] stands along the axis, as [position] does for a bubble. */
    fun position(
        date: LocalDate,
        year: Int?,
    ): Float? {
        val inYear = (date.monthNumber - 1 + (date.dayOfMonth - 1) / DAYS) / MONTHS
        return when {
            years.isEmpty() || date.year !in years -> null
            year != null -> if (date.year == year) inYear else null
            else -> (date.year - years.first() + inYear) / years.size
        }
    }

    private companion object {
        const val MONTHS = 12f
        const val MID_MONTH = 0.5f
        const val DAYS = 31f
    }
}

internal fun timeline(
    entries: List<DatedEntry>,
    today: LocalDate,
): TwinTimeline {
    if (entries.isEmpty()) return TwinTimeline()
    val first = entries.minOf { it.date.year }
    val last = maxOf(entries.maxOf { it.date.year }, today.year)
    val known = BodyRegion.entries.map { it.key }
    val keys = entries.map { it.entry.region }.distinct()
    val order = known.filter { it in keys } + keys.filterNot { it in known }
    val lanes =
        order.map { key ->
            val bubbles =
                entries
                    .filter { it.entry.region == key }
                    .groupBy { it.date.year to it.date.monthNumber }
                    .map { (month, of) ->
                        TimelineBubble(
                            year = month.first,
                            month = month.second,
                            count = of.size,
                            attention = of.any { it.entry.isDraft },
                            planned = of.all { it.entry.isPlanned },
                        )
                    }.sortedWith(compareBy({ it.year }, { it.month }))
            TimelineLane(key, bubbles)
        }
    return TwinTimeline((first..last).toList(), lanes)
}

/** The years that hold anything, newest first: the period tabs. */
internal fun entryYears(entries: List<DatedEntry>): List<Int> =
    entries.map { it.date.year }.distinct().sortedDescending()
