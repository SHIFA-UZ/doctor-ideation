package shifa.doctor.ui.sevara

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import org.jetbrains.compose.resources.painterResource
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.img_sevara
import shifa.doctor.generated.resources.img_sevara_blink
import shifa.doctor.generated.resources.img_sevara_talk
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.utils.rememberReduceMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** What Sevara is doing, as her figure shows it. */
enum class SevaraMood { Idle, Thinking, Speaking }

/**
 * Sevara as a figure (TWIN-10; the user's call 2026-12-12: a real-looking woman doctor, from the three pictures he
 * made for it; not in docs/design, which has no picture of her). `img_sevara` is her portrait; `img_sevara_talk` and
 * `img_sevara_blink` are see-through patches of the same face (the mouth open, the eyes closed), cut to lie exactly on
 * it, so fading them in and out moves her lips and lids. She comes in with a short rise and blinks; a ring pulses
 * around her while she thinks (slow) or speaks (quick). Still with reduced motion and in previews. Decorative: the
 * words beside her say what she does.
 */
@Composable
fun SevaraFigure(
    mood: SevaraMood,
    modifier: Modifier = Modifier,
) {
    val still = rememberReduceMotion() || LocalInspectionMode.current
    var arrived by remember { mutableStateOf(still) }
    LaunchedEffect(Unit) { arrived = true }
    val rise by animateFloatAsState(if (arrived) 1f else 0f, tween(ARRIVE_MS))
    // One clock for every endless movement, read while drawing only.
    val beat =
        rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(BEAT_MS, easing = LinearEasing)))
    val ring = ShifaColors.Interactive.Primary
    Box(
        modifier
            .size(ShifaDimens.SevaraFigure)
            .clearAndSetSemantics {}
            .graphicsLayer {
                alpha = rise
                translationY = (1 - rise) * ShifaSize.S16.toPx()
            }.drawBehind {
                // The portrait is a little smaller than the box, so the ring has room to grow.
                if (mood == SevaraMood.Idle || still) return@drawBehind
                val pulse = (beat.value * if (mood == SevaraMood.Speaking) TALK_RINGS else THINK_RINGS) % 1f
                val inner = size.minDimension / 2 - ShifaSize.S6.toPx()
                drawCircle(
                    ring.copy(alpha = RING_ALPHA * (1 - pulse)),
                    inner + ShifaSize.S6.toPx() * pulse,
                    style = Stroke(ShifaSize.S2.toPx()),
                )
            }.padding(ShifaSize.S6)
            .clip(CircleShape),
    ) {
        Image(painterResource(Res.drawable.img_sevara), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Image(
            painterResource(Res.drawable.img_sevara_talk),
            null,
            Modifier.fillMaxSize().graphicsLayer {
                alpha =
                    when {
                        mood != SevaraMood.Speaking -> 0f
                        still -> STILL_TALK
                        else -> talk(beat.value)
                    }
            },
            contentScale = ContentScale.Crop,
        )
        Image(
            painterResource(Res.drawable.img_sevara_blink),
            null,
            Modifier.fillMaxSize().graphicsLayer { alpha = if (still) 0f else blink(beat.value) },
            contentScale = ContentScale.Crop,
        )
    }
}

// How far her mouth is open (0..1) at a moment of the beat: syllables of uneven size, never a steady flap.
internal fun talk(beat: Float): Float {
    val syllable = abs(sin(beat * TALK_WAVES * PI.toFloat()))
    val phrase = 0.55f + 0.45f * sin(beat * PHRASE_WAVES * 2 * PI.toFloat())
    return (syllable * phrase).coerceIn(0f, 1f)
}

// How far her eyes are closed (0..1): one short blink a beat.
internal fun blink(beat: Float): Float {
    if (beat !in BLINK_FROM..BLINK_TO) return 0f
    val through = (beat - BLINK_FROM) / (BLINK_TO - BLINK_FROM)
    return sin(through * PI.toFloat())
}

private const val ARRIVE_MS = 450
private const val BEAT_MS = 3200
private const val TALK_RINGS = 3f
private const val THINK_RINGS = 1f
private const val RING_ALPHA = 0.45f
private const val TALK_WAVES = 18f
private const val PHRASE_WAVES = 3f
private const val STILL_TALK = 0f
private const val BLINK_FROM = 0.9f
private const val BLINK_TO = 0.96f

/**
 * Sevara's face as a round button of an icon button's size: asking her something, wherever she isn't on show herself
 * (TWIN-14; not in docs/design). [label] is what a screen reader says.
 */
@Composable
fun SevaraButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Image(
    painterResource(Res.drawable.img_sevara),
    label,
    modifier
        .size(ShifaSize.Touch)
        .clip(CircleShape)
        .border(ShifaSize.S2, ShifaColors.Border.Brand, CircleShape)
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable(role = Role.Button, onClick = onClick),
    contentScale = ContentScale.Crop,
)
