package shifa.doctor.data.debug

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The demo backend's patient twin (TWIN-01): the same fictional story for every patient. A dental visit with an
 * allergy and a regular medication, two older documents and a check-up booked five days from "now".
 */
internal object DemoTwin {
    private const val VISIT = "2026-12-07T09:30:00Z"
    private const val DOCS = "2026-10-18T00:00:00Z"
    private const val PLANNED = "2026-12-12T09:00:00Z"
    private const val DOCTOR = "Dilnoza Karimova"

    fun twin(patient: Long): JsonObject =
        JsonObject(
            mapOf(
                "patientId" to JsonPrimitive(patient),
                "alwaysRelevant" to JsonArray(listOf(allergy, enalapril)),
                "regions" to JsonArray(regions),
                "entries" to
                    JsonArray(
                        listOf(planned, allergy, enalapril, caries, filling, healthy, blood, xray),
                    ),
            ),
        )

    private val allergy =
        fact(1, "GENERAL", "ALLERGY", "Penicillin", "Ha, penitsillinga allergiyam bor.")
    private val enalapril =
        fact(
            2,
            "HEART_CIRCULATION",
            "CURRENT_MEDICATION",
            "Enalapril 10 mg, daily",
            "Qon bosimi uchun har kuni Enalapril o'n milligramm ichaman.",
        )
    private val caries =
        fact(3, "TEETH_MOUTH", "DIAGNOSIS", "Deep caries", "Qirq oltinchi tishda chuqur kariyes bor.", tooth = 46)
    private val filling =
        fact(4, "TEETH_MOUTH", "THERAPY", "Composite filling", "Kariyes tozalandi va plomba qo'yildi.", tooth = 46)
    private val healthy =
        fact(5, "TEETH_MOUTH", "SYMPTOM", "Healthy", "O'ttiz oltinchi tish sog'lom.", tooth = 36)
    private val blood = document(11, "Blood test results", "LAB_RESULT")
    private val xray = document(12, "Chest X-ray report", "IMAGING")
    private val planned =
        entry(
            key = "visit-90",
            kind = "PLANNED_VISIT",
            region = "TEETH_MOUTH",
            title = "Check-up",
            at = PLANNED,
            extra = mapOf("appointmentId" to JsonPrimitive(90), "doctorName" to JsonPrimitive(DOCTOR)),
        )

    private val regions: List<JsonObject> =
        listOf(
            region("GENERAL", "INFO", 3),
            region("BRAIN_NERVES"),
            region("EYES"),
            region("EARS_NOSE_THROAT"),
            region("TEETH_MOUTH", "ATTENTION", 3, "VISIT_PLANNED"),
            region("HEART_CIRCULATION", "INFO", 1),
            region("LUNGS"),
            region("LIVER"),
            region("DIGESTIVE"),
            region("KIDNEYS_URINARY"),
            region("SPINE"),
            region("BONES_JOINTS"),
            region("MUSCLES"),
            region("SKIN"),
            region("ENDOCRINE"),
            region("REPRODUCTIVE"),
        )

    private fun fact(
        id: Int,
        region: String,
        type: String,
        title: String,
        quote: String,
        tooth: Int? = null,
    ): JsonObject =
        entry(
            key = "fact-$id",
            kind = "FACT",
            region = region,
            title = title,
            at = VISIT,
            extra =
                buildMap {
                    put("type", JsonPrimitive(type))
                    put("quote", JsonPrimitive(quote))
                    put("doctorId", JsonPrimitive(1))
                    put("doctorName", JsonPrimitive(DOCTOR))
                    put("appointmentId", JsonPrimitive(89))
                    tooth?.let { put("tooth", JsonPrimitive(it)) }
                },
        )

    private fun document(
        id: Int,
        title: String,
        category: String,
    ): JsonObject =
        entry(
            key = "document-$id",
            kind = "DOCUMENT",
            region = "GENERAL",
            title = title,
            at = DOCS,
            extra = mapOf("type" to JsonPrimitive(category), "documentId" to JsonPrimitive(id)),
        )

    private fun entry(
        key: String,
        kind: String,
        region: String,
        title: String,
        at: String,
        extra: Map<String, JsonPrimitive>,
    ): JsonObject =
        JsonObject(
            mapOf(
                "key" to JsonPrimitive(key),
                "kind" to JsonPrimitive(kind),
                "region" to JsonPrimitive(region),
                "title" to JsonPrimitive(title),
                "at" to JsonPrimitive(at),
            ) + extra,
        )

    private fun region(
        name: String,
        status: String = "NONE",
        count: Int = 0,
        reason: String? = null,
    ): JsonObject =
        JsonObject(
            buildMap {
                put("region", JsonPrimitive(name))
                put("status", JsonPrimitive(status))
                put("factCount", JsonPrimitive(count))
                if (count > 0) put("lastAt", JsonPrimitive(VISIT))
                reason?.let {
                    put("attentionReason", JsonPrimitive(it))
                    put("attentionCount", JsonPrimitive(1))
                    put("attentionAt", JsonPrimitive(PLANNED))
                }
            },
        )
}
