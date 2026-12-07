package shifa.doctor.ui.twin

import org.jetbrains.compose.resources.StringResource
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.twinLayerMuscles
import shifa.doctor.generated.resources.twinLayerMusclesNote
import shifa.doctor.generated.resources.twinLayerSkeleton
import shifa.doctor.generated.resources.twinLayerSkeletonNote
import shifa.doctor.generated.resources.twinLayerSkin
import shifa.doctor.generated.resources.twinLayerSkinNote
import shifa.doctor.generated.resources.twinLayerVessels
import shifa.doctor.generated.resources.twinLayerVesselsNote
import shifa.doctor.generated.resources.twinRegionBonesJoints
import shifa.doctor.generated.resources.twinRegionBrainNerves
import shifa.doctor.generated.resources.twinRegionDigestive
import shifa.doctor.generated.resources.twinRegionEarsNoseThroat
import shifa.doctor.generated.resources.twinRegionEndocrine
import shifa.doctor.generated.resources.twinRegionEyes
import shifa.doctor.generated.resources.twinRegionGeneral
import shifa.doctor.generated.resources.twinRegionHeartCirculation
import shifa.doctor.generated.resources.twinRegionKidneysUrinary
import shifa.doctor.generated.resources.twinRegionLiver
import shifa.doctor.generated.resources.twinRegionLungs
import shifa.doctor.generated.resources.twinRegionMuscles
import shifa.doctor.generated.resources.twinRegionReproductive
import shifa.doctor.generated.resources.twinRegionSkin
import shifa.doctor.generated.resources.twinRegionSpine
import shifa.doctor.generated.resources.twinRegionTeethMouth
import shifa.doctor.generated.resources.twinShortBones
import shifa.doctor.generated.resources.twinShortBrain
import shifa.doctor.generated.resources.twinShortDigestive
import shifa.doctor.generated.resources.twinShortHeart
import shifa.doctor.generated.resources.twinShortKidneys
import shifa.doctor.generated.resources.twinShortTeeth

/**
 * Where a region sits on the figure. [chipY] is the label's centre as a fraction of the stage's height; [x] and [y]
 * are the point its leader line ends at, as fractions of the figure's frame. [layer] is the picture that lights the
 * region up, [attentionLayer] its red version when one exists, and [overSkeleton] says whether it is drawn above
 * the bones (bones, spine, teeth) or inside the body.
 */
internal data class FigureSpot(
    val short: StringResource,
    val left: Boolean,
    val chipY: Float,
    val x: Float,
    val y: Float,
    val layer: String,
    val attentionLayer: String? = null,
    val overSkeleton: Boolean = false,
)

/** The twin's body regions, in the backend's order (its `BodyRegion`); a region without a [spot] has no picture yet. */
internal enum class BodyRegion(
    val key: String,
    val label: StringResource,
    val spot: FigureSpot? = null,
) {
    General("GENERAL", Res.string.twinRegionGeneral),
    BrainNerves(
        "BRAIN_NERVES",
        Res.string.twinRegionBrainNerves,
        FigureSpot(Res.string.twinShortBrain, true, 0.0625f, 0.4606f, 0.0557f, "twin_brain_teal"),
    ),
    Eyes(
        "EYES",
        Res.string.twinRegionEyes,
        FigureSpot(Res.string.twinRegionEyes, false, 0.0975f, 0.5421f, 0.0919f, "twin_eyes_teal"),
    ),
    EarsNoseThroat("EARS_NOSE_THROAT", Res.string.twinRegionEarsNoseThroat),
    TeethMouth(
        "TEETH_MOUTH",
        Res.string.twinRegionTeethMouth,
        FigureSpot(
            Res.string.twinShortTeeth,
            true,
            0.135f,
            0.4815f,
            0.1258f,
            "twin_teeth_teal",
            attentionLayer = "twin_teeth_red",
            overSkeleton = true,
        ),
    ),
    HeartCirculation(
        "HEART_CIRCULATION",
        Res.string.twinRegionHeartCirculation,
        FigureSpot(Res.string.twinShortHeart, false, 0.26625f, 0.5368f, 0.2598f, "twin_heart_teal"),
    ),
    Lungs(
        "LUNGS",
        Res.string.twinRegionLungs,
        FigureSpot(Res.string.twinRegionLungs, true, 0.235f, 0.3947f, 0.2281f, "twin_lungs_teal"),
    ),
    Liver(
        "LIVER",
        Res.string.twinRegionLiver,
        FigureSpot(Res.string.twinRegionLiver, true, 0.3275f, 0.4212f, 0.3202f, "twin_liver_teal"),
    ),
    Digestive(
        "DIGESTIVE",
        Res.string.twinRegionDigestive,
        FigureSpot(Res.string.twinShortDigestive, false, 0.43375f, 0.5462f, 0.4294f, "twin_digestive_teal"),
    ),
    KidneysUrinary(
        "KIDNEYS_URINARY",
        Res.string.twinRegionKidneysUrinary,
        FigureSpot(Res.string.twinShortKidneys, false, 0.35375f, 0.5815f, 0.3604f, "twin_kidneys_teal"),
    ),
    Spine(
        "SPINE",
        Res.string.twinRegionSpine,
        FigureSpot(
            Res.string.twinRegionSpine,
            false,
            0.175f,
            0.5053f,
            0.1677f,
            "twin_spine_teal",
            overSkeleton = true,
        ),
    ),
    BonesJoints(
        "BONES_JOINTS",
        Res.string.twinRegionBonesJoints,
        FigureSpot(
            Res.string.twinShortBones,
            true,
            0.62125f,
            0.3606f,
            0.6249f,
            "twin_bones_teal",
            overSkeleton = true,
        ),
    ),
    Muscles("MUSCLES", Res.string.twinRegionMuscles),
    Skin("SKIN", Res.string.twinRegionSkin),
    Endocrine("ENDOCRINE", Res.string.twinRegionEndocrine),
    Reproductive("REPRODUCTIVE", Res.string.twinRegionReproductive),
    ;

    companion object {
        fun of(key: String): BodyRegion? = BodyRegion.entries.firstOrNull { it.key == key }

        /** The regions with a place on the figure. */
        val onFigure: List<BodyRegion> by lazy { BodyRegion.entries.filter { it.spot != null } }
    }
}

/** Where a body layer's picture goes in the stack of the figure. */
enum class LayerPlace { None, UnderOrgans, OverSkeleton, OnTop }

/**
 * The body layer shown. [faint] and [skeleton] are how strongly the organs and the bones show through in it.
 */
enum class TwinLayer(
    val label: StringResource,
    val note: StringResource,
    val file: String?,
    val place: LayerPlace,
    val faint: Float,
    val skeleton: Float,
) {
    Skeleton(Res.string.twinLayerSkeleton, Res.string.twinLayerSkeletonNote, null, LayerPlace.None, 1f, 1f),
    Muscles(
        Res.string.twinLayerMuscles,
        Res.string.twinLayerMusclesNote,
        "twin_view_muscles",
        LayerPlace.UnderOrgans,
        0f,
        0.22f,
    ),
    Vessels(
        Res.string.twinLayerVessels,
        Res.string.twinLayerVesselsNote,
        "twin_view_vessels",
        LayerPlace.OverSkeleton,
        0.6f,
        0.4f,
    ),
    Skin(Res.string.twinLayerSkin, Res.string.twinLayerSkinNote, "twin_view_skin", LayerPlace.OnTop, 1f, 0.55f),
}

internal const val TWIN_BASE = "twin_base_skeleton_v2"
internal const val TWIN_FAINT = "twin_organs_faint"

private const val ALPHA_SELECTED_EMPTY = 0.9f
private const val ALPHA_INFO = 0.55f

/** How strongly a region's picture shows: not at all when nothing is recorded, unless it is the chosen one. */
internal fun highlightAlpha(
    status: String,
    selected: Boolean,
): Float =
    when {
        status == "ATTENTION" -> 1f
        status == "INFO" -> if (selected) 1f else ALPHA_INFO
        selected -> ALPHA_SELECTED_EMPTY
        else -> 0f
    }

/** The picture for a region in [status]: the red one when it needs attention and has one. */
internal fun FigureSpot.pictureFor(status: String): String =
    if (status == "ATTENTION") attentionLayer ?: layer else layer

/** Every picture the figure needs right now, so only those are read and decoded. */
internal fun neededPictures(
    statusOf: (String) -> String,
    selected: String?,
    layer: TwinLayer,
): List<String> =
    buildList {
        add(TWIN_BASE)
        if (layer.faint > 0f) add(TWIN_FAINT)
        layer.file?.let { add(it) }
        BodyRegion.onFigure.forEach { r ->
            val spot = r.spot ?: return@forEach
            val status = statusOf(r.key)
            if (highlightAlpha(status, r.key == selected) > 0f) add(spot.pictureFor(status))
        }
    }
