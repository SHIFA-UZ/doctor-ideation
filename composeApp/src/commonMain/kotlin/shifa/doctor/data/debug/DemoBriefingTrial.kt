package shifa.doctor.data.debug

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import shifa.doctor.data.api.apiJson

/**
 * The demo briefing trial (TRIAL-01), in memory: three made-up patients, each with fixed briefings A and B and the
 * facts they were written from; scores are kept until the app is closed. Answered as the backend does.
 */
internal class DemoBriefingTrial {
    private class Case(
        val id: Long,
        val patient: Long,
        val name: String,
        val language: String,
        val facts: List<Triple<String, String, String>>,
        val briefings: List<Pair<Long, String>>,
    )

    private val scores = mutableMapOf<Long, Pair<Int, String?>>()

    private val cases =
        listOf(
            Case(
                1,
                DEMO_TWIN_PATIENT,
                "Demo patient 001",
                "EN",
                listOf(
                    Triple("2019-04-11", "HEART_CIRCULATION", "High blood pressure, on losartan 50 mg daily."),
                    Triple("2024-10-02", "HEART_CIRCULATION", "Blood pressure 138/86 at the yearly check."),
                    Triple("2026-11-20", "LUNGS", "Dry cough for two weeks, no fever. Chest clear."),
                ),
                listOf(
                    101L to
                        "Long-standing high blood pressure since 2019, on losartan 50 mg, 138/86 at the last yearly " +
                        "check. Recent: a dry cough for two weeks in November 2026, no fever, chest clear.",
                    102L to
                        "The patient has hypertension. A cough was noted recently. Blood pressure was measured " +
                        "in 2024.",
                ),
            ),
            Case(
                2,
                DEMO_ONE_BRIEFING_PATIENT,
                "Demo patient 002",
                "EN",
                listOf(
                    Triple("2021-02-03", "DIGESTIVE", "Type 2 diabetes, on metformin 1000 mg twice daily."),
                    Triple("2026-09-15", "DIGESTIVE", "HbA1c 7.4 % at the check."),
                ),
                // One model could not be reached: one briefing of two.
                listOf(
                    201L to
                        "Type 2 diabetes since 2021 on metformin 1000 mg twice daily; HbA1c 7.4 % in September 2026.",
                ),
            ),
        )

    /** The comparison for [patientId]: the demo's first twin patient is in the trial, nobody else. */
    fun forPatient(patientId: Long): JsonElement? = cases.firstOrNull { it.patient == patientId }?.let(::opened)

    /** Stores a score; null when [path] isn't the score route. */
    fun score(
        method: String,
        path: String,
        body: String,
    ): JsonElement? {
        val m = SCORE.matchEntire(path)?.takeIf { method == "PUT" } ?: return null
        val sent = apiJson.parseToJsonElement(body).jsonObject
        val comment = sent["comment"]?.jsonPrimitive?.takeIf { it.isString }?.content
        scores[m.groupValues[1].toLong()] = sent.getValue("score").jsonPrimitive.int to comment
        return JsonObject(emptyMap())
    }

    private fun summary(case: Case) =
        buildJsonObject {
            put("caseId", case.id)
            put("patientId", case.patient)
            put("patientName", case.name)
            put("language", case.language)
            put("scored", case.briefings.count { it.first in scores })
            put("written", case.briefings.size)
        }

    private fun opened(case: Case) =
        buildJsonObject {
            put("case", summary(case))
            putJsonArray("facts") {
                case.facts.forEach { (date, region, text) ->
                    add(
                        buildJsonObject {
                            put("date", date)
                            put("type", "DIAGNOSIS")
                            put("region", region)
                            put("text", text)
                            put("doctor", "Dr. Demo")
                        },
                    )
                }
            }
            putJsonArray("briefings") {
                case.briefings.forEachIndexed { i, (id, text) ->
                    add(
                        buildJsonObject {
                            put("id", id)
                            put("label", ('A' + i).toString())
                            put("text", text)
                            scores[id]?.let { (score, comment) ->
                                put("score", score)
                                comment?.let { put("comment", it) }
                            }
                        },
                    )
                }
            }
            put("expected", 2)
        }

    private companion object {
        // The demo patient with a twin, and one whose second briefing could not be written.
        const val DEMO_TWIN_PATIENT = 11L
        const val DEMO_ONE_BRIEFING_PATIENT = 12L
        val SCORE = Regex("ai/briefing-trial/briefings/(\\d+)/score")
    }
}
