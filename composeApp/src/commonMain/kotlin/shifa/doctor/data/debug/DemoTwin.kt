package shifa.doctor.data.debug

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import shifa.doctor.data.api.apiJson

/**
 * The demo backend's patient twin (TWIN-01): the same fictional story for every patient. A dental visit with an
 * allergy and a regular medication, an older visit to an orthopaedist (TWIN-03: a knee and a muscle, each with its
 * side), two older documents and a check-up booked five days from "now".
 */
internal object DemoTwin {
    private const val VISIT = "2026-12-07T09:30:00Z"
    private const val DOCS = "2026-10-18T00:00:00Z"
    private const val PLANNED = "2026-12-12T09:00:00Z"
    private const val DOCTOR = "Dilnoza Karimova"
    private const val EARLIER = "2026-11-20T10:00:00Z"
    private const val ORTHOPAEDIST = "Rustam Aliyev"
    private const val AGAIN = "2026-12-08T08:00:00Z"

    fun twin(patient: Long): JsonObject =
        JsonObject(
            mapOf(
                "patientId" to JsonPrimitive(patient),
                // TWIN-09: every second demo patient shows the female body.
                "figure" to JsonPrimitive(if (patient % 2 == 0L) "FEMALE" else "MALE"),
                "alwaysRelevant" to JsonArray(listOf(allergy, enalapril)),
                "regions" to JsonArray(regions),
                "entries" to
                    JsonArray(
                        listOf(planned, allergy, enalapril, caries, filling, healthy, knee, biceps, blood, xray),
                    ),
            ),
        )

    /**
     * TWIN-12: an answer to the question in [body] from the demo's facts: about the allergy, the medicine or the
     * teeth when the question names them, else that nothing about it is confirmed (and no source).
     */
    fun answer(body: String): JsonObject {
        val asked = runCatching { apiJson.parseToJsonElement(body).jsonObject }.getOrNull()
        val question = asked?.get("question")?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()

        fun said(
            text: String,
            vararg of: JsonObject,
        ) = JsonObject(
            mapOf("answer" to JsonPrimitive(text), "entries" to JsonArray(of.map { it.getValue("key") })),
        )
        return when {
            "allerg" in question -> said("Yes. An allergy to penicillin is confirmed, by two doctors.", allergy)
            "medic" in question || "take" in question ->
                said("She takes Enalapril, 10 mg every day. No other regular medicine is confirmed.", enalapril)
            "tooth" in question || "teeth" in question || "dent" in question ->
                said(
                    "Tooth 46 had deep caries and got a composite filling. Tooth 36 is healthy.",
                    caries,
                    filling,
                    healthy,
                )
            else -> said("Nothing about that is confirmed in this patient's record.")
        }
    }

    /**
     * TWIN-02: the briefing for the scope in [body] (`region`, `tooth`), written from the demo's confirmed facts; null
     * when the scope holds none, where the backend answers 400.
     */
    fun briefing(body: String): JsonObject? {
        val asked = runCatching { apiJson.parseToJsonElement(body).jsonObject }.getOrNull()
        val region = asked?.get("region")?.jsonPrimitive?.contentOrNull
        val tooth = asked?.get("tooth")?.jsonPrimitive?.intOrNull
        val facts =
            listOf(allergy, enalapril, caries, filling, healthy, knee, biceps).filter { fact ->
                (region == null || fact["region"]?.jsonPrimitive?.contentOrNull == region) &&
                    (tooth == null || fact["tooth"]?.jsonPrimitive?.intOrNull == tooth)
            }
        if (facts.isEmpty()) return null
        val titles = facts.joinToString("; ") { it.getValue("title").jsonPrimitive.content }

        fun step(
            text: String,
            vararg of: JsonObject,
        ) = JsonObject(
            mapOf(
                "text" to JsonPrimitive(text),
                "entries" to JsonArray(of.filter { it in facts }.map { it.getValue("key") }),
            ),
        )
        // TWIN-10: the briefing as it is told, each step with the entries it is about.
        val steps =
            when {
                tooth != null -> listOf(step("Tooth $tooth: $titles.", *facts.toTypedArray()))
                region != null -> listOf(step("On file here: $titles.", *facts.toTypedArray()))
                else ->
                    listOf(
                        step(
                            "This patient is allergic to penicillin and takes Enalapril, 10 mg every day.",
                            allergy,
                            enalapril,
                        ),
                        step(
                            "Earlier, the orthopaedist found a meniscus tear in the right knee and a strained biceps " +
                                "in the left arm.",
                            knee,
                            biceps,
                        ),
                        step(
                            "At the last dental visit, deep caries of tooth 46 was treated with a composite filling.",
                            caries,
                            filling,
                        ),
                        step("Tooth 36 is healthy. A check-up is booked.", healthy),
                    )
            }
        return JsonObject(
            mapOf(
                "briefing" to JsonPrimitive(steps.joinToString(" ") { it.getValue("text").jsonPrimitive.content }),
                "factCount" to JsonPrimitive(facts.size),
                "region" to (region?.let(::JsonPrimitive) ?: JsonNull),
                "tooth" to (tooth?.let(::JsonPrimitive) ?: JsonNull),
                "steps" to JsonArray(steps),
            ),
        )
    }

    // TWIN-04: the orthopaedist heard the same allergy at a later visit: one fact, confirmed by both.
    private val allergy =
        JsonObject(
            fact(1, "GENERAL", "ALLERGY", "Penicillin", "Ha, penitsillinga allergiyam bor.") +
                (
                    "confirmedBy" to
                        JsonArray(listOf(confirmation(1, DOCTOR, VISIT, 89), confirmation(2, ORTHOPAEDIST, AGAIN, 72)))
                ),
        )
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
    private val knee =
        fact(
            6,
            "THIGH_KNEE_SHIN",
            "DIAGNOSIS",
            "Meniscus tear",
            "O'ng tizzada menisk yirtilgan.",
            side = "RIGHT",
            at = EARLIER,
            doctor = 2 to ORTHOPAEDIST,
        )
    private val biceps =
        fact(
            7,
            "MUSCLES_UPPER_ARM",
            "DIAGNOSIS",
            "Strained biceps",
            "Chap qo'lning bitsepsi cho'zilgan.",
            side = "LEFT",
            at = EARLIER,
            doctor = 2 to ORTHOPAEDIST,
        )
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

    // Every place of the backend's `BodyRegion`, in its order, with its view (TWIN-03); what the story fills is below.
    private val places: List<Pair<String, String?>> =
        listOf("GENERAL" to null) +
            view(
                "ORGANS",
                "BRAIN_NERVES EYES EARS_NOSE_THROAT LUNGS HEART_CIRCULATION LIVER DIGESTIVE KIDNEYS_URINARY " +
                    "ENDOCRINE REPRODUCTIVE",
            ) +
            view(
                "SKELETON",
                "BONES_JOINTS SKULL TEETH_MOUTH SPINE RIBS_STERNUM SHOULDER_ARM WRIST_HAND PELVIS_HIP " +
                    "THIGH_KNEE_SHIN ANKLE_FOOT",
            ) +
            view(
                "MUSCLES",
                "MUSCLES MUSCLES_HEAD_NECK MUSCLES_SHOULDER MUSCLES_CHEST MUSCLES_UPPER_ARM MUSCLES_FOREARM_HAND " +
                    "MUSCLES_ABDOMEN MUSCLES_BACK MUSCLES_HIP MUSCLES_THIGH MUSCLES_LOWER_LEG",
            ) +
            view(
                "VESSELS",
                "AORTA CORONARY_VESSELS LUNG_VESSELS NECK_VESSELS VENA_CAVA ABDOMINAL_VESSELS PELVIC_VESSELS " +
                    "LIMB_VESSELS",
            ) +
            view("SKIN", "SKIN SKIN_HEAD_NECK SKIN_ARMS SKIN_TRUNK SKIN_LEGS")

    private fun view(
        name: String,
        places: String,
    ): List<Pair<String, String?>> = places.split(' ').map { it to name }

    private val filled: Map<String, JsonObject> =
        listOf(
            region("GENERAL", "INFO", 3),
            region("TEETH_MOUTH", "ATTENTION", 3, "VISIT_PLANNED"),
            region("HEART_CIRCULATION", "INFO", 1),
            region("THIGH_KNEE_SHIN", "INFO", 1, lastAt = EARLIER),
            region("MUSCLES_UPPER_ARM", "INFO", 1, lastAt = EARLIER),
        ).associateBy { it.getValue("region").jsonPrimitive.content }

    private val regions: List<JsonObject> =
        places.map { (name, view) ->
            val row = filled[name] ?: region(name)
            JsonObject(row + ("view" to (view?.let(::JsonPrimitive) ?: JsonNull)))
        }

    private fun confirmation(
        doctorId: Int,
        doctorName: String,
        at: String,
        appointmentId: Int,
    ) = JsonObject(
        mapOf(
            "doctorId" to JsonPrimitive(doctorId),
            "doctorName" to JsonPrimitive(doctorName),
            "at" to JsonPrimitive(at),
            "appointmentId" to JsonPrimitive(appointmentId),
        ),
    )

    private fun fact(
        id: Int,
        region: String,
        type: String,
        title: String,
        quote: String,
        tooth: Int? = null,
        side: String? = null,
        at: String = VISIT,
        doctor: Pair<Int, String> = 1 to DOCTOR,
    ): JsonObject =
        entry(
            key = "fact-$id",
            kind = "FACT",
            region = region,
            title = title,
            at = at,
            extra =
                buildMap {
                    put("type", JsonPrimitive(type))
                    put("quote", JsonPrimitive(quote))
                    put("doctorId", JsonPrimitive(doctor.first))
                    put("doctorName", JsonPrimitive(doctor.second))
                    // The demo doctor's own visit; the orthopaedist's is another doctor's and does not open.
                    put("appointmentId", JsonPrimitive(if (doctor.first == 1) 89 else 71))
                    tooth?.let { put("tooth", JsonPrimitive(it)) }
                    side?.let { put("side", JsonPrimitive(it)) }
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
        lastAt: String = VISIT,
    ): JsonObject =
        JsonObject(
            buildMap {
                put("region", JsonPrimitive(name))
                put("status", JsonPrimitive(status))
                put("factCount", JsonPrimitive(count))
                if (count > 0) put("lastAt", JsonPrimitive(lastAt))
                reason?.let {
                    put("attentionReason", JsonPrimitive(it))
                    put("attentionCount", JsonPrimitive(1))
                    put("attentionAt", JsonPrimitive(PLANNED))
                }
            },
        )
}
