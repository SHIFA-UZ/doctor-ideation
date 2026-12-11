package shifa.doctor.ui.twin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import shifa.doctor.data.model.TwinRegion
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.twinBodyHint
import shifa.doctor.generated.resources.twinResetView
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.widgets.ShifaChipGrid
import shifa.doctor.ui.widgets.ShifaLink
import shifa.doctor.utils.tr

/**
 * The figure's pictures, read from `files/twin` and decoded when the tab needs them: only [names], and not through
 * the drawable resources, so the layers (more than forty) neither slow the app's start on the web nor fill a phone's
 * memory.
 */
@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun rememberTwinPictures(names: List<String>): Map<String, ImageBitmap> {
    val pictures = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(names) {
        (pictures.keys - names.toSet()).forEach { pictures.remove(it) }
        names.filter { it !in pictures }.forEach { name ->
            val picture =
                withContext(Dispatchers.Default) {
                    runCatching { Res.readBytes("files/twin/$name.webp").decodeToImageBitmap() }.getOrNull()
                }
            if (picture != null) pictures[name] = picture
        }
    }
    return pictures
}

/**
 * The twin's figure (TWIN-01, TWIN-03): the body in the chosen view ([layer]), each of that view's groups lit by its
 * status, and a label per group. From [ShifaDimens.TwinStageMinWidth] wide the labels stand at both sides with a line
 * to their place on the body; narrower, the figure stands alone and the labels follow under it.
 */
@Composable
internal fun TwinFigure(
    statusOf: (String) -> String,
    selected: String?,
    layer: TwinLayer,
    pictures: Map<String, ImageBitmap>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    female: Boolean = false,
) = BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
    // Read here: the layout scopes below don't see this scope's width.
    val available = maxWidth
    val wide = available >= ShifaDimens.TwinStageMinWidth
    // TWIN-06: the live body draws under the pictures, which go once it shows the view (and stay where 3D can't draw).
    var live by remember { mutableStateOf(false) }
    var reset by remember { mutableIntStateOf(0) }
    val scene =
        twinScene(layer, statusOf, selected, if (wide) stageLight() else listOf(ShifaColors.Bg.Canvas), reset, female)
    val body: @Composable BoxScope.() -> Unit = {
        // TWIN-09: another body is another viewer; one viewer holds one body's files.
        key(female) { TwinBody3d(scene, Modifier.matchParentSize(), onSelect) { live = it } }
    }
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ShifaSize.S12),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (wide) {
            WideStage(
                min(available, ShifaDimens.TwinStageWidth),
                statusOf,
                selected,
                layer,
                pictures,
                onSelect,
                live,
                body,
            )
        } else {
            Box(
                Modifier
                    .width(min(available, ShifaDimens.TwinFigureWidth))
                    .aspectRatio(ShifaDimens.TwinFigureWidth / ShifaDimens.TwinFigureHeight)
                    .clip(ShifaRadius.ControlMd)
                    .background(ShifaColors.Bg.Canvas),
            ) {
                if (twinLiveWhenNarrow) body()
                if (!live) {
                    Layers(statusOf, selected, layer, pictures)
                    Canvas(Modifier.matchParentSize()) {
                        BodyRegion.onFigure(layer).forEach { r ->
                            val spot = r.spotIn(layer) ?: return@forEach
                            anchor(Offset(size.width * spot.x, size.height * spot.y), lineColor(statusOf(r.key)))
                        }
                    }
                }
            }
        }
        if (live) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr(Res.string.twinBodyHint),
                    Modifier.weight(1f, fill = false),
                    style = ShifaTextStyles.metaSmall(),
                    color = ShifaColors.Text.Secondary,
                )
                ShifaLink(tr(Res.string.twinResetView), { reset++ })
            }
        }
        if (!wide) {
            ShifaChipGrid(BodyRegion.onFigure(layer), Modifier.fillMaxWidth()) { r ->
                val spot = r.spotIn(layer) ?: return@ShifaChipGrid
                RegionChip(tr(spot.short), statusOf(r.key), r.key == selected, { onSelect(r.key) })
            }
        }
    }
}

// TWIN-05: a soft light behind the body (surface to the selected fill to the canvas), tokens only.
private fun stageLight(): List<Color> = listOf(ShifaColors.Bg.Surface, ShifaColors.Bg.Selected, ShifaColors.Bg.Canvas)

@Composable
private fun WideStage(
    width: Dp,
    statusOf: (String) -> String,
    selected: String?,
    layer: TwinLayer,
    pictures: Map<String, ImageBitmap>,
    onSelect: (String) -> Unit,
    live: Boolean,
    body: @Composable BoxScope.() -> Unit,
) {
    val scale = width / ShifaDimens.TwinStageWidth
    val height = ShifaDimens.TwinStageHeight * scale
    val column = ShifaDimens.TwinLabelColumn * scale
    val (surface, tint, canvas) = stageLight()
    val light = Brush.radialGradient(STAGE_LIGHT_SURFACE to surface, STAGE_LIGHT_TINT to tint, 1f to canvas)
    Box(Modifier.size(width, height).clip(ShifaRadius.ControlMd).background(light)) {
        // The live body stands between the label columns: on the web its box lies over the app's canvas, so nothing
        // of the app can be drawn (or tapped) on top of it.
        Box(Modifier.offset(x = column).size(width - column * 2, height), content = body)
        // The pictures and the lines to them belong to the still figure: a live body turns away from both.
        if (!live) {
            Box(
                Modifier
                    .offset(ShifaDimens.TwinFigureLeft * scale, ShifaDimens.TwinFigureTop * scale)
                    .size(ShifaDimens.TwinFigureWidth * scale, ShifaDimens.TwinFigureHeight * scale),
            ) {
                Layers(statusOf, selected, layer, pictures)
            }
        }
        if (!live) {
            Canvas(Modifier.matchParentSize()) {
                val edge = size.width * (ShifaDimens.TwinLabelColumn / ShifaDimens.TwinStageWidth)
                val elbow = size.width * (ShifaDimens.TwinElbow / ShifaDimens.TwinStageWidth)
                val left = size.width * (ShifaDimens.TwinFigureLeft / ShifaDimens.TwinStageWidth)
                val top = size.height * (ShifaDimens.TwinFigureTop / ShifaDimens.TwinStageHeight)
                val figureWidth = size.width * (ShifaDimens.TwinFigureWidth / ShifaDimens.TwinStageWidth)
                val figureHeight = size.height * (ShifaDimens.TwinFigureHeight / ShifaDimens.TwinStageHeight)
                BodyRegion.onFigure(layer).forEach { r ->
                    val spot = r.spotIn(layer) ?: return@forEach
                    val color = lineColor(statusOf(r.key))
                    val y = size.height * spot.chipY
                    val start = Offset(if (spot.left) edge else size.width - edge, y)
                    val bend = Offset(if (spot.left) edge + elbow else size.width - edge - elbow, y)
                    val end = Offset(left + figureWidth * spot.x, top + figureHeight * spot.y)
                    drawLine(color, start, bend, ShifaSize.S1.toPx())
                    drawLine(color, bend, end, ShifaSize.S1.toPx())
                    anchor(end, color)
                }
            }
        }
        BodyRegion.onFigure(layer).forEach { r ->
            val spot = r.spotIn(layer) ?: return@forEach
            Box(
                Modifier
                    .offset(
                        x = if (spot.left) width * 0f else width - column,
                        y = height * spot.chipY - ShifaDimens.TwinLabelHeight / 2,
                    ).width(column)
                    .height(ShifaDimens.TwinLabelHeight),
                contentAlignment = if (spot.left) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                RegionChip(tr(spot.short), statusOf(r.key), r.key == selected, { onSelect(r.key) })
            }
        }
    }
}

/**
 * The pictures, bottom to top: the faint organs, the view's own layer when it lies under the skeleton (muscles), the
 * lit organs, the bones, the view's layer when it lies over them (vessels, skin), and the lit groups of every view
 * but the organs'.
 */
@Composable
private fun BoxScope.Layers(
    statusOf: (String) -> String,
    selected: String?,
    layer: TwinLayer,
    pictures: Map<String, ImageBitmap>,
) {
    Picture(pictures[TWIN_FAINT], layer.faint)
    val body = layer.file?.let { pictures[it] }
    if (layer.bodyUnder) Picture(body, layer.body)
    if (layer.lightsUnder) Highlights(statusOf, selected, layer, pictures)
    Picture(pictures[TWIN_BASE], layer.skeleton)
    if (!layer.bodyUnder) Picture(body, layer.body)
    if (!layer.lightsUnder) Highlights(statusOf, selected, layer, pictures)
}

@Composable
private fun BoxScope.Highlights(
    statusOf: (String) -> String,
    selected: String?,
    layer: TwinLayer,
    pictures: Map<String, ImageBitmap>,
) = BodyRegion.onFigure(layer).forEach { r ->
    val status = statusOf(r.key)
    Picture(
        r.picture?.let { pictures[it] },
        highlightAlpha(status, r.key == selected),
        attentionFilter.takeIf { status == TwinRegion.ATTENTION },
    )
}

@Composable
private fun BoxScope.Picture(
    picture: ImageBitmap?,
    alpha: Float,
    filter: ColorFilter? = null,
) {
    if (picture == null || alpha <= 0f) return
    // Decorative: the labels name the groups and carry their status.
    Image(
        picture,
        null,
        Modifier.matchParentSize(),
        contentScale = ContentScale.FillBounds,
        alpha = alpha,
        colorFilter = filter,
    )
}

private const val ATTENTION_FADE = 0.6f
private const val STAGE_LIGHT_SURFACE = 0f
private const val STAGE_LIGHT_TINT = 0.45f

/**
 * The pictures are rendered in the brand's teal. A group that needs attention shows the same picture in red: each
 * pixel's red is taken from its green, and its green and blue from its (low) red.
 */
private val attentionFilter: ColorFilter by lazy {
    ColorFilter.colorMatrix(
        ColorMatrix().apply {
            this[0, 0] = 0f
            this[0, 1] = 1f
            this[1, 1] = 0f
            this[1, 0] = ATTENTION_FADE
            this[2, 2] = 0f
            this[2, 0] = ATTENTION_FADE
        },
    )
}

private fun lineColor(status: String): Color =
    when (status) {
        TwinRegion.ATTENTION -> ShifaColors.Border.Error
        TwinRegion.INFO -> ShifaColors.Border.Brand
        else -> ShifaColors.Border.Disabled
    }

private fun DrawScope.anchor(
    at: Offset,
    color: Color,
) {
    drawCircle(ShifaColors.Bg.Surface, ShifaSize.S4.toPx(), at)
    drawCircle(color, ShifaSize.S4.toPx(), at, style = Stroke(ShifaSize.S2.toPx()))
}

/** A region's label: a status mark (never colour alone) and its name; the chosen one is outlined. */
@Composable
internal fun RegionChip(
    label: String,
    status: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val attention = status == TwinRegion.ATTENTION
    val border =
        when {
            selected && attention -> ShifaColors.Border.Error
            selected -> ShifaColors.Border.Brand
            else -> ShifaColors.Border.Default
        }
    val fill =
        when {
            selected && attention -> ShifaColors.Bg.ErrorSubtle
            selected -> ShifaColors.Bg.Selected
            else -> ShifaColors.Bg.Surface
        }
    Row(
        modifier
            .height(ShifaDimens.TwinLabelHeight)
            .clip(ShifaRadius.Full)
            .background(fill)
            .border(ShifaSize.S2, border, ShifaRadius.Full)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = ShifaSize.S12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ShifaSize.S8),
    ) {
        StatusMark(status)
        Text(label, style = ShifaTextStyles.metaSmall(), color = ShifaColors.Text.Primary, maxLines = 1)
    }
}

/** Red disc with "!" for attention, a filled teal dot for information, a hollow ring for nothing recorded. */
@Composable
internal fun StatusMark(status: String) =
    when (status) {
        TwinRegion.ATTENTION ->
            Box(
                Modifier.size(ShifaSize.S18).background(ShifaColors.Text.Error, ShifaRadius.Full),
                contentAlignment = Alignment.Center,
            ) {
                Text("!", style = ShifaTextStyles.badgeCount(), color = ShifaColors.Text.Inverse)
            }
        TwinRegion.INFO ->
            Box(Modifier.size(ShifaSize.S12).background(ShifaColors.Interactive.Primary, ShifaRadius.Full))
        else ->
            Box(
                Modifier
                    .size(ShifaSize.S12)
                    .background(ShifaColors.Bg.Surface, ShifaRadius.Full)
                    .border(ShifaSize.S2, ShifaColors.Icon.Secondary, ShifaRadius.Full),
            )
    }
