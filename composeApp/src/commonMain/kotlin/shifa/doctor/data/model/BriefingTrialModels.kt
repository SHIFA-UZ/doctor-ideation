package shifa.doctor.data.model

import kotlinx.serialization.Serializable

/** TRIAL-01: one made-up patient of the briefing trial, with how many of its briefings this doctor has scored. */
@Serializable
data class TrialCase(
    val caseId: Long = 0,
    val patientId: Long = 0,
    val patientName: String = "",
    // The language the briefings are written in: UZ, RU or EN.
    val language: String = "",
    val scored: Int = 0,
    val written: Int = 0,
) {
    /** Every written briefing has this doctor's score. */
    val done: Boolean get() = written > 0 && scored >= written
}

/** A confirmed fact the briefings were written from, so the reader can check them. */
@Serializable
data class TrialFact(
    val date: String = "",
    val type: String? = null,
    val region: String = "",
    val text: String = "",
    val tooth: Int? = null,
    val doctor: String? = null,
)

/** A briefing as the doctor reads it: a letter (A, B), never the model that wrote it. */
@Serializable
data class TrialBriefing(
    val id: Long = 0,
    val label: String = "",
    val text: String = "",
    val score: Int? = null,
    val comment: String? = null,
)

@Serializable
data class TrialOpenCase(
    val case: TrialCase = TrialCase(),
    val facts: List<TrialFact>? = null,
    val briefings: List<TrialBriefing>? = null,
    // How many briefings the trial compares; more than [briefings] while a model could not be reached.
    val expected: Int = 0,
)

@Serializable
data class TrialScoreRequest(
    val score: Int,
    val comment: String? = null,
)
