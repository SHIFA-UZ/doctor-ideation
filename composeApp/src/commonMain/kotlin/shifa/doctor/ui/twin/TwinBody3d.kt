package shifa.doctor.ui.twin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import shifa.doctor.data.model.TwinRegion
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * TWIN-06: what the live 3D body shows. [view] is the model file of the view on show (`files/twin3d/<view>.glb`, one
 * named mesh per body group; TWIN-09: the [female] body's files are in `files/twin3d/female`); [json] is the state its viewer takes (`scripts/twin3d/viewer.js`): the view, each
 * group's status, the chosen group, the colours and the stage's light, all from the design tokens.
 */
internal class TwinScene(
    val view: String,
    val json: String,
    val female: Boolean = false,
) {
    /** The model files this scene draws: the view's own, with the skin and the bones as a faint body around it. */
    val files: List<String> get() = listOf(SKIN, SKELETON, view).distinct().filter { it != SKELETON || view != SKIN }

    /** Where the model file [name] of this scene's body is. */
    fun path(name: String): String = if (female) "$FOLDER/female/$name.glb" else "$FOLDER/$name.glb"

    override fun equals(other: Any?): Boolean = other is TwinScene && other.json == json

    override fun hashCode(): Int = json.hashCode()

    companion object {
        const val FOLDER = "files/twin3d"
        const val VIEWER = "$FOLDER/twin3d.js"

        /** The files the twin opens with (the organs' view), for [warmTwinBody]. */
        fun opening(female: Boolean): List<String> = TwinScene("organs", "", female).let { s -> s.files.map(s::path) }

        private const val SKIN = "skin"
        private const val SKELETON = "skeleton"
    }
}

/** The 3D scene for [layer]: the groups with something on file lit by their status, [selected] in focus. */
internal fun twinScene(
    layer: TwinLayer,
    statusOf: (String) -> String,
    selected: String?,
    stage: List<Color>,
    reset: Int = 0,
    female: Boolean = false,
): TwinScene {
    val view = layer.name.lowercase()
    val json =
        buildJsonObject {
            put("layer", view)
            if (female) put("figure", "female")
            putJsonObject("status") {
                BodyRegion.of(layer).forEach { r ->
                    val status = statusOf(r.key)
                    if (status != TwinRegion.NONE) put(r.key, status)
                }
            }
            selected?.let { put("selected", it) }
            putJsonObject("colors") {
                put("plain", ShifaColors.Raw.OrbHighlight.css())
                put("rest", ShifaColors.Raw.OrbHighlight.css())
                put("info", ShifaColors.Bg.Brand.css())
                put("attention", ShifaColors.Border.Error.css())
                put("chosen", ShifaColors.Text.BrandStrong.css())
                put("ghost", ShifaColors.Border.Brand.css())
            }
            put("background", JsonArray(stage.map { JsonPrimitive(it.css()) }))
            put("reset", reset)
        }.toString()
    return TwinScene(view, json, female)
}

private const val RGB = 0xFFFFFF
private const val HEX = 16
private const val HEX_DIGITS = 6

private fun Color.css(): String = "#" + (toArgb() and RGB).toString(HEX).padStart(HEX_DIGITS, '0')

/**
 * The app's side of the viewer inside a phone's web view (Android, iOS): it takes the viewer's messages ([message])
 * and the scene to show ([show]), reads the model files the scene needs ([read] by their path, once each) and answers
 * with the
 * script to run in the page ([run]). The page is `twinPage`; the web draws the viewer in the page itself instead.
 */
internal class TwinBodyBridge(
    private val run: (String) -> Unit,
    private val read: (path: String, done: (ByteArray?) -> Unit) -> Unit,
    private val onSelect: (String) -> Unit,
    private val onLive: (Boolean) -> Unit,
) {
    private var ready = false
    private var scene: TwinScene? = null
    private val asked = mutableSetOf<String>()
    private val loaded = mutableSetOf<String>()

    fun show(next: TwinScene) {
        scene = next
        if (ready) push()
    }

    /** A message from the page: `ready`, `unsupported`, `loaded:<file>`, `error:<file>` or `select:<group>`. */
    fun message(text: String) {
        val value = text.substringAfter(':', "")
        when (text.substringBefore(':')) {
            "ready" -> {
                ready = true
                push()
            }
            "unsupported" -> onLive(false)
            "loaded" -> {
                loaded += value
                live()
            }
            // A file that didn't load may be asked for again; the pictures stay until the view's own file is in.
            "error" -> asked -= value
            "select" -> if (BodyRegion.of(value) != null) onSelect(value)
        }
    }

    private fun push() {
        val now = scene ?: return
        now.files.filter(asked::add).forEach { name ->
            read(now.path(name)) { bytes ->
                if (bytes == null) asked -= name else run("window.twin.provide('$name','b64:${encode(bytes)}')")
            }
        }
        run("window.twin.setState(${now.json})")
        live()
    }

    private fun live() {
        if (scene?.view in loaded) onLive(true)
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun encode(bytes: ByteArray): String = Base64.encode(bytes)
}

/** The page a phone's web view shows: nothing but the stage and the viewer's [script]. */
internal fun twinPage(script: String): String =
    """<!doctype html><html><head><meta charset="utf-8">""" +
        """<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">""" +
        "<style>html,body,#stage{margin:0;width:100%;height:100%;overflow:hidden;background:transparent}</style>" +
        "</head>" +
        """<body><div id="stage"></div><script>$script</script>""" +
        "<script>window.twin=ShifaTwin3D.boot()</script></body></html>"

/**
 * TWIN-06: the live 3D body: drag to turn it, pinch or scroll to zoom, tap a group to choose it ([onSelect]).
 * [onLive] tells when the view on show is drawn (true) or that this device can't draw 3D (false); until then the
 * caller keeps the rendered pictures over it.
 */
@Composable
internal expect fun TwinBody3d(
    scene: TwinScene,
    modifier: Modifier,
    onSelect: (String) -> Unit,
    onLive: (Boolean) -> Unit,
)

/**
 * The bottom edge, in window pixels, of a header pinned over the scrolling content the body sits in (the record's
 * tabs). On the web the live body is a box of the page above the app's canvas: Compose cuts it at the list's edge but
 * not under a pinned header, so the box cuts itself there. Read when the body is placed, never in composition.
 */
internal val LocalPinnedHeaderBottom = compositionLocalOf<() -> Float> { { 0f } }

/**
 * Starts reading the viewer and the model files at [paths] before the Twin tab opens, so the body is there when it
 * does. Only the web has something to fetch; in the apps the files are part of the app.
 */
internal expect fun warmTwinBody(paths: List<String>)

/**
 * Whether the live body also draws in the narrow layout (the figure alone, under [ShifaDimens.TwinStageMinWidth]).
 * Not on the web yet: in a test browser at phone width the app's canvas went blank in a patch above the 3D box (the
 * tabs disappeared), which the wide stage doesn't show; the pictures stay there until that is understood.
 */
internal expect val twinLiveWhenNarrow: Boolean
