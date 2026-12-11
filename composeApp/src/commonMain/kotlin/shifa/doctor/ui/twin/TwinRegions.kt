package shifa.doctor.ui.twin

import org.jetbrains.compose.resources.StringResource
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.twinLayerMuscles
import shifa.doctor.generated.resources.twinLayerMusclesNote
import shifa.doctor.generated.resources.twinLayerOrgans
import shifa.doctor.generated.resources.twinLayerOrgansNote
import shifa.doctor.generated.resources.twinLayerSkeleton
import shifa.doctor.generated.resources.twinLayerSkeletonNote
import shifa.doctor.generated.resources.twinLayerSkin
import shifa.doctor.generated.resources.twinLayerSkinNote
import shifa.doctor.generated.resources.twinLayerVessels
import shifa.doctor.generated.resources.twinLayerVesselsNote
import shifa.doctor.generated.resources.twinRegionAbdominalVessels
import shifa.doctor.generated.resources.twinRegionAnkleFoot
import shifa.doctor.generated.resources.twinRegionAorta
import shifa.doctor.generated.resources.twinRegionBonesJoints
import shifa.doctor.generated.resources.twinRegionBrainNerves
import shifa.doctor.generated.resources.twinRegionBreast
import shifa.doctor.generated.resources.twinRegionCoronaryVessels
import shifa.doctor.generated.resources.twinRegionDigestive
import shifa.doctor.generated.resources.twinRegionEarsNoseThroat
import shifa.doctor.generated.resources.twinRegionEndocrine
import shifa.doctor.generated.resources.twinRegionEyes
import shifa.doctor.generated.resources.twinRegionGeneral
import shifa.doctor.generated.resources.twinRegionHeartCirculation
import shifa.doctor.generated.resources.twinRegionKidneysUrinary
import shifa.doctor.generated.resources.twinRegionLimbVessels
import shifa.doctor.generated.resources.twinRegionLiver
import shifa.doctor.generated.resources.twinRegionLungVessels
import shifa.doctor.generated.resources.twinRegionLungs
import shifa.doctor.generated.resources.twinRegionMuscles
import shifa.doctor.generated.resources.twinRegionMusclesAbdomen
import shifa.doctor.generated.resources.twinRegionMusclesBack
import shifa.doctor.generated.resources.twinRegionMusclesChest
import shifa.doctor.generated.resources.twinRegionMusclesForearmHand
import shifa.doctor.generated.resources.twinRegionMusclesHeadNeck
import shifa.doctor.generated.resources.twinRegionMusclesHip
import shifa.doctor.generated.resources.twinRegionMusclesLowerLeg
import shifa.doctor.generated.resources.twinRegionMusclesShoulder
import shifa.doctor.generated.resources.twinRegionMusclesThigh
import shifa.doctor.generated.resources.twinRegionMusclesUpperArm
import shifa.doctor.generated.resources.twinRegionNeckVessels
import shifa.doctor.generated.resources.twinRegionPelvicVessels
import shifa.doctor.generated.resources.twinRegionPelvisHip
import shifa.doctor.generated.resources.twinRegionReproductive
import shifa.doctor.generated.resources.twinRegionRibsSternum
import shifa.doctor.generated.resources.twinRegionShoulderArm
import shifa.doctor.generated.resources.twinRegionSkin
import shifa.doctor.generated.resources.twinRegionSkinArms
import shifa.doctor.generated.resources.twinRegionSkinHeadNeck
import shifa.doctor.generated.resources.twinRegionSkinLegs
import shifa.doctor.generated.resources.twinRegionSkinTrunk
import shifa.doctor.generated.resources.twinRegionSkull
import shifa.doctor.generated.resources.twinRegionSpine
import shifa.doctor.generated.resources.twinRegionTeethMouth
import shifa.doctor.generated.resources.twinRegionThighKneeShin
import shifa.doctor.generated.resources.twinRegionVenaCava
import shifa.doctor.generated.resources.twinRegionWristHand
import shifa.doctor.generated.resources.twinShortAbdomen
import shifa.doctor.generated.resources.twinShortAbdominal
import shifa.doctor.generated.resources.twinShortArms
import shifa.doctor.generated.resources.twinShortBack
import shifa.doctor.generated.resources.twinShortBrain
import shifa.doctor.generated.resources.twinShortChest
import shifa.doctor.generated.resources.twinShortCoronary
import shifa.doctor.generated.resources.twinShortDigestive
import shifa.doctor.generated.resources.twinShortFoot
import shifa.doctor.generated.resources.twinShortForearm
import shifa.doctor.generated.resources.twinShortHeadNeck
import shifa.doctor.generated.resources.twinShortHeart
import shifa.doctor.generated.resources.twinShortHip
import shifa.doctor.generated.resources.twinShortKidneys
import shifa.doctor.generated.resources.twinShortLeg
import shifa.doctor.generated.resources.twinShortLegs
import shifa.doctor.generated.resources.twinShortLowerLeg
import shifa.doctor.generated.resources.twinShortNeckVessels
import shifa.doctor.generated.resources.twinShortPelvic
import shifa.doctor.generated.resources.twinShortPelvis
import shifa.doctor.generated.resources.twinShortRibs
import shifa.doctor.generated.resources.twinShortShoulder
import shifa.doctor.generated.resources.twinShortShoulderArm
import shifa.doctor.generated.resources.twinShortTeeth
import shifa.doctor.generated.resources.twinShortThigh
import shifa.doctor.generated.resources.twinShortTrunk
import shifa.doctor.generated.resources.twinShortUpperArm
import shifa.doctor.generated.resources.twinShortWristHand

/**
 * Where a place sits on the figure. [chipY] is the label's centre as a fraction of the stage's height; [x] and [y]
 * are the point its leader line ends at, as fractions of the figure's frame.
 */
internal data class FigureSpot(
    val short: StringResource,
    val left: Boolean,
    val chipY: Float,
    val x: Float,
    val y: Float,
)

/**
 * The twin's places in the body, in the backend's order (its `BodyRegion`). Each is a group of one view of the figure
 * ([view]; General belongs to every view). [picture] lights the place up and [spot] is its label on the figure; a
 * place without them is listed under the figure only: the ones that take what concerns the whole (bones and joints,
 * muscles, skin in general) and the ones the anatomy model has no part for (ears nose throat, hormones, reproductive
 * organs, the vessels of the limbs).
 *
 * TWIN-04 (the user's call, 2026-12-09): the teeth are offered in the organs' view as well ([alsoIn]), the view the
 * twin opens in, with their own label position there ([alsoSpot]: the right side is taken by the eyes' label).
 */
internal enum class BodyRegion(
    val key: String,
    val label: StringResource,
    val view: TwinLayer? = null,
    val picture: String? = null,
    val spot: FigureSpot? = null,
    val alsoIn: TwinLayer? = null,
    val alsoSpot: FigureSpot? = null,
) {
    General("GENERAL", Res.string.twinRegionGeneral),
    BrainNerves(
        "BRAIN_NERVES",
        Res.string.twinRegionBrainNerves,
        TwinLayer.Organs,
        "twin_brain_teal",
        FigureSpot(Res.string.twinShortBrain, true, 0.0625f, 0.4606f, 0.0557f),
    ),
    Eyes(
        "EYES",
        Res.string.twinRegionEyes,
        TwinLayer.Organs,
        "twin_eyes_teal",
        FigureSpot(Res.string.twinRegionEyes, false, 0.0975f, 0.5421f, 0.0919f),
    ),
    EarsNoseThroat("EARS_NOSE_THROAT", Res.string.twinRegionEarsNoseThroat, TwinLayer.Organs),
    Lungs(
        "LUNGS",
        Res.string.twinRegionLungs,
        TwinLayer.Organs,
        "twin_lungs_teal",
        FigureSpot(Res.string.twinRegionLungs, true, 0.235f, 0.3947f, 0.2281f),
    ),
    HeartCirculation(
        "HEART_CIRCULATION",
        Res.string.twinRegionHeartCirculation,
        TwinLayer.Organs,
        "twin_heart_teal",
        FigureSpot(Res.string.twinShortHeart, false, 0.2662f, 0.5368f, 0.2598f),
    ),
    Liver(
        "LIVER",
        Res.string.twinRegionLiver,
        TwinLayer.Organs,
        "twin_liver_teal",
        FigureSpot(Res.string.twinRegionLiver, true, 0.3275f, 0.4212f, 0.3202f),
    ),
    Digestive(
        "DIGESTIVE",
        Res.string.twinRegionDigestive,
        TwinLayer.Organs,
        "twin_digestive_teal",
        FigureSpot(Res.string.twinShortDigestive, false, 0.4338f, 0.5462f, 0.4294f),
    ),
    KidneysUrinary(
        "KIDNEYS_URINARY",
        Res.string.twinRegionKidneysUrinary,
        TwinLayer.Organs,
        "twin_kidneys_teal",
        FigureSpot(Res.string.twinShortKidneys, false, 0.3538f, 0.5815f, 0.3604f),
    ),
    Endocrine("ENDOCRINE", Res.string.twinRegionEndocrine, TwinLayer.Organs),
    Reproductive("REPRODUCTIVE", Res.string.twinRegionReproductive, TwinLayer.Organs),

    // TWIN-09: on the female body only; for a man it is a place in the list.
    Breast("BREAST", Res.string.twinRegionBreast, TwinLayer.Organs),
    BonesJoints("BONES_JOINTS", Res.string.twinRegionBonesJoints, TwinLayer.Skeleton),
    Skull(
        "SKULL",
        Res.string.twinRegionSkull,
        TwinLayer.Skeleton,
        "twin_g_bone_skull",
        FigureSpot(Res.string.twinRegionSkull, true, 0.0816f, 0.4986f, 0.0698f),
    ),
    TeethMouth(
        "TEETH_MOUTH",
        Res.string.twinRegionTeethMouth,
        TwinLayer.Skeleton,
        "twin_g_bone_jaw",
        FigureSpot(Res.string.twinShortTeeth, false, 0.1382f, 0.4667f, 0.128f),
        alsoIn = TwinLayer.Organs,
        alsoSpot = FigureSpot(Res.string.twinShortTeeth, true, 0.148f, 0.4667f, 0.128f),
    ),
    Spine(
        "SPINE",
        Res.string.twinRegionSpine,
        TwinLayer.Skeleton,
        "twin_g_bone_spine",
        FigureSpot(Res.string.twinRegionSpine, false, 0.3259f, 0.4972f, 0.321f),
    ),
    RibsSternum(
        "RIBS_STERNUM",
        Res.string.twinRegionRibsSternum,
        TwinLayer.Skeleton,
        "twin_g_bone_ribs",
        FigureSpot(Res.string.twinShortRibs, true, 0.2757f, 0.475f, 0.2506f),
    ),
    ShoulderArm(
        "SHOULDER_ARM",
        Res.string.twinRegionShoulderArm,
        TwinLayer.Skeleton,
        "twin_g_bone_arm",
        FigureSpot(Res.string.twinShortShoulderArm, true, 0.2132f, 0.3708f, 0.2239f),
    ),
    WristHand(
        "WRIST_HAND",
        Res.string.twinRegionWristHand,
        TwinLayer.Skeleton,
        "twin_g_bone_hand",
        FigureSpot(Res.string.twinShortWristHand, false, 0.5112f, 0.8306f, 0.5115f),
    ),
    PelvisHip(
        "PELVIS_HIP",
        Res.string.twinRegionPelvisHip,
        TwinLayer.Skeleton,
        "twin_g_bone_pelvis",
        FigureSpot(Res.string.twinShortPelvis, true, 0.4475f, 0.3917f, 0.446f),
    ),
    ThighKneeShin(
        "THIGH_KNEE_SHIN",
        Res.string.twinRegionThighKneeShin,
        TwinLayer.Skeleton,
        "twin_g_bone_leg",
        FigureSpot(Res.string.twinShortLeg, true, 0.7112f, 0.3972f, 0.7172f),
    ),
    AnkleFoot(
        "ANKLE_FOOT",
        Res.string.twinRegionAnkleFoot,
        TwinLayer.Skeleton,
        "twin_g_bone_foot",
        FigureSpot(Res.string.twinShortFoot, false, 0.9397f, 0.6083f, 0.9521f),
    ),
    Muscles("MUSCLES", Res.string.twinRegionMuscles, TwinLayer.Muscles),
    MusclesHeadNeck(
        "MUSCLES_HEAD_NECK",
        Res.string.twinRegionMusclesHeadNeck,
        TwinLayer.Muscles,
        "twin_g_muscle_neck",
        FigureSpot(Res.string.twinShortHeadNeck, true, 0.1655f, 0.4986f, 0.1566f),
    ),
    MusclesShoulder(
        "MUSCLES_SHOULDER",
        Res.string.twinRegionMusclesShoulder,
        TwinLayer.Muscles,
        "twin_g_muscle_shoulder",
        FigureSpot(Res.string.twinShortShoulder, true, 0.228f, 0.4042f, 0.2197f),
    ),
    MusclesChest(
        "MUSCLES_CHEST",
        Res.string.twinRegionMusclesChest,
        TwinLayer.Muscles,
        "twin_g_muscle_chest",
        FigureSpot(Res.string.twinShortChest, false, 0.266f, 0.5986f, 0.2785f),
    ),
    MusclesUpperArm(
        "MUSCLES_UPPER_ARM",
        Res.string.twinRegionMusclesUpperArm,
        TwinLayer.Muscles,
        "twin_g_muscle_upper_arm",
        FigureSpot(Res.string.twinShortUpperArm, true, 0.3029f, 0.2444f, 0.2973f),
    ),
    MusclesForearmHand(
        "MUSCLES_FOREARM_HAND",
        Res.string.twinRegionMusclesForearmHand,
        TwinLayer.Muscles,
        "twin_g_muscle_forearm",
        FigureSpot(Res.string.twinShortForearm, true, 0.4233f, 0.1944f, 0.4211f),
    ),
    MusclesAbdomen(
        "MUSCLES_ABDOMEN",
        Res.string.twinRegionMusclesAbdomen,
        TwinLayer.Muscles,
        "twin_g_muscle_abdomen",
        FigureSpot(Res.string.twinShortAbdomen, false, 0.391f, 0.5778f, 0.3829f),
    ),
    MusclesBack(
        "MUSCLES_BACK",
        Res.string.twinRegionMusclesBack,
        TwinLayer.Muscles,
        "twin_g_muscle_back",
        FigureSpot(Res.string.twinShortBack, false, 0.3285f, 0.5944f, 0.3095f),
    ),
    MusclesHip(
        "MUSCLES_HIP",
        Res.string.twinRegionMusclesHip,
        TwinLayer.Muscles,
        "twin_g_muscle_hip",
        FigureSpot(Res.string.twinShortHip, false, 0.477f, 0.6139f, 0.4763f),
    ),
    MusclesThigh(
        "MUSCLES_THIGH",
        Res.string.twinRegionMusclesThigh,
        TwinLayer.Muscles,
        "twin_g_muscle_thigh",
        FigureSpot(Res.string.twinShortThigh, true, 0.6092f, 0.3889f, 0.6123f),
    ),
    MusclesLowerLeg(
        "MUSCLES_LOWER_LEG",
        Res.string.twinRegionMusclesLowerLeg,
        TwinLayer.Muscles,
        "twin_g_muscle_lower_leg",
        FigureSpot(Res.string.twinShortLowerLeg, false, 0.8187f, 0.6083f, 0.8277f),
    ),
    Aorta(
        "AORTA",
        Res.string.twinRegionAorta,
        TwinLayer.Vessels,
        "twin_g_vessel_aorta",
        FigureSpot(Res.string.twinRegionAorta, false, 0.3062f, 0.5153f, 0.2919f),
    ),
    CoronaryVessels(
        "CORONARY_VESSELS",
        Res.string.twinRegionCoronaryVessels,
        TwinLayer.Vessels,
        "twin_g_vessel_coronary",
        FigureSpot(Res.string.twinShortCoronary, false, 0.2437f, 0.5625f, 0.2494f),
    ),
    LungVessels(
        "LUNG_VESSELS",
        Res.string.twinRegionLungVessels,
        TwinLayer.Vessels,
        "twin_g_vessel_lung",
        FigureSpot(Res.string.twinRegionLungVessels, true, 0.2592f, 0.4764f, 0.2312f),
    ),
    NeckVessels(
        "NECK_VESSELS",
        Res.string.twinRegionNeckVessels,
        TwinLayer.Vessels,
        "twin_g_vessel_neck",
        FigureSpot(Res.string.twinShortNeckVessels, true, 0.1967f, 0.4819f, 0.2093f),
    ),
    VenaCava(
        "VENA_CAVA",
        Res.string.twinRegionVenaCava,
        TwinLayer.Vessels,
        "twin_g_vessel_cava",
        FigureSpot(Res.string.twinRegionVenaCava, true, 0.3465f, 0.4819f, 0.3422f),
    ),
    AbdominalVessels(
        "ABDOMINAL_VESSELS",
        Res.string.twinRegionAbdominalVessels,
        TwinLayer.Vessels,
        "twin_g_vessel_abdomen",
        FigureSpot(Res.string.twinShortAbdominal, false, 0.3687f, 0.5153f, 0.361f),
    ),
    PelvicVessels(
        "PELVIC_VESSELS",
        Res.string.twinRegionPelvicVessels,
        TwinLayer.Vessels,
        "twin_g_vessel_pelvis",
        FigureSpot(Res.string.twinShortPelvic, true, 0.4575f, 0.4528f, 0.4563f),
    ),
    LimbVessels("LIMB_VESSELS", Res.string.twinRegionLimbVessels, TwinLayer.Vessels),
    Skin("SKIN", Res.string.twinRegionSkin, TwinLayer.Skin),
    SkinHeadNeck(
        "SKIN_HEAD_NECK",
        Res.string.twinRegionSkinHeadNeck,
        TwinLayer.Skin,
        "twin_g_skin_head",
        FigureSpot(Res.string.twinShortHeadNeck, true, 0.1034f, 0.4986f, 0.0922f),
    ),
    SkinArms(
        "SKIN_ARMS",
        Res.string.twinRegionSkinArms,
        TwinLayer.Skin,
        "twin_g_skin_arms",
        FigureSpot(Res.string.twinShortArms, false, 0.3867f, 0.7917f, 0.3835f),
    ),
    SkinTrunk(
        "SKIN_TRUNK",
        Res.string.twinRegionSkinTrunk,
        TwinLayer.Skin,
        "twin_g_skin_trunk",
        FigureSpot(Res.string.twinShortTrunk, true, 0.3484f, 0.4028f, 0.3441f),
    ),
    SkinLegs(
        "SKIN_LEGS",
        Res.string.twinRegionSkinLegs,
        TwinLayer.Skin,
        "twin_g_skin_legs",
        FigureSpot(Res.string.twinShortLegs, false, 0.7018f, 0.5986f, 0.7075f),
    ),
    ;

    /** Whether [layer] offers this place: its own view, or the second one it is a guest of. General is in none. */
    fun isIn(layer: TwinLayer): Boolean = view == layer || alsoIn == layer

    /** Where this place's label sits on the figure in [layer]. */
    fun spotIn(layer: TwinLayer): FigureSpot? = if (alsoIn == layer) alsoSpot else spot

    /**
     * The view to show when this place is chosen while [current] shows: [current] when it offers the place (General
     * is offered by every view), else the place's own.
     */
    fun viewFrom(current: TwinLayer): TwinLayer = if (view == null || isIn(current)) current else view

    companion object {
        fun of(key: String): BodyRegion? = BodyRegion.entries.firstOrNull { it.key == key }

        // A view's own groups in the twin's order; its guests (the teeth in the organs' view) stand after the last
        // group of the head, where the body has them.
        private val byLayer: Map<TwinLayer, List<BodyRegion>> by lazy {
            TwinLayer.entries.associateWith { layer ->
                val guests = BodyRegion.entries.filter { it.alsoIn == layer }
                BodyRegion.entries
                    .filter { it.view == layer }
                    .flatMap { own -> if (own == EarsNoseThroat) listOf(own) + guests else listOf(own) }
                    .let { groups -> groups + guests.filterNot { it in groups } }
            }
        }

        private val figureByLayer: Map<TwinLayer, List<BodyRegion>> by lazy {
            byLayer.mapValues { (layer, groups) -> groups.filter { it.spotIn(layer) != null && it.picture != null } }
        }

        /** The groups of [layer], in the twin's order. */
        fun of(layer: TwinLayer): List<BodyRegion> = byLayer[layer].orEmpty()

        /** The groups of [layer] with a picture and a label on the figure. */
        fun onFigure(layer: TwinLayer): List<BodyRegion> = figureByLayer[layer].orEmpty()
    }
}

/**
 * The view of the figure (TWIN-03): which body layer shows and whose groups are offered. [file] is the layer's own
 * picture, drawn at [body] under the skeleton ([bodyUnder]) or over it; [faint] and [skeleton] are how strongly the
 * organs and the bones show through; [lightsUnder] puts the lit groups inside the body (the organs) instead of on top.
 */
enum class TwinLayer(
    val label: StringResource,
    val note: StringResource,
    val file: String? = null,
    val body: Float = 0f,
    val bodyUnder: Boolean = false,
    val faint: Float = 0f,
    val skeleton: Float = 1f,
    val lightsUnder: Boolean = false,
) {
    Organs(
        Res.string.twinLayerOrgans,
        Res.string.twinLayerOrgansNote,
        faint = 1f,
        skeleton = 0.45f,
        lightsUnder = true,
    ),
    Skeleton(Res.string.twinLayerSkeleton, Res.string.twinLayerSkeletonNote),
    Muscles(
        Res.string.twinLayerMuscles,
        Res.string.twinLayerMusclesNote,
        "twin_view_muscles",
        body = 0.55f,
        bodyUnder = true,
        skeleton = 0.22f,
    ),
    Vessels(
        Res.string.twinLayerVessels,
        Res.string.twinLayerVesselsNote,
        "twin_view_vessels",
        body = 0.6f,
        faint = 0.6f,
        skeleton = 0.4f,
    ),
    Skin(Res.string.twinLayerSkin, Res.string.twinLayerSkinNote, "twin_view_skin", body = 0.8f, skeleton = 0.5f),
}

internal const val TWIN_BASE = "twin_base_skeleton_v2"
internal const val TWIN_FAINT = "twin_organs_faint"

private const val ALPHA_SELECTED_EMPTY = 0.9f
private const val ALPHA_INFO = 0.55f

/** How strongly a place's picture shows: not at all when nothing is recorded, unless it is the chosen one. */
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
        BodyRegion.onFigure(layer).forEach { r ->
            val picture = r.picture ?: return@forEach
            if (highlightAlpha(statusOf(r.key), r.key == selected) > 0f) add(picture)
        }
    }
