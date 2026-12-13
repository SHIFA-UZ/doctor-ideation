package shifa.doctor.ui.twin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLElement
import shifa.doctor.generated.resources.Res
import shifa.doctor.ui.widgets.AppOverlays
import kotlin.math.ceil

/**
 * The viewer (three.js, bundled in `files/twin3d/twin3d.js` and loaded the first time a twin opens) draws in a box of
 * the page under the app's canvas; the model files come by their addresses.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalResourceApi::class)
@Composable
internal actual fun TwinBody3d(
    scene: TwinScene,
    modifier: Modifier,
    onSelect: (String) -> Unit,
    onLive: (Boolean) -> Unit,
) {
    val select by rememberUpdatedState(onSelect)
    val live by rememberUpdatedState(onLive)
    val shown by rememberUpdatedState(scene)
    val box =
        remember {
            (document.createElement("div") as HTMLDivElement).apply {
                style.width = "100%"
                style.height = "100%"
            }
        }
    var viewer by remember { mutableStateOf<JsAny?>(null) }
    DisposableEffect(box) {
        var gone = false
        loadViewer(address(TwinScene.VIEWER)) { ok ->
            when {
                gone -> Unit
                !ok || !canDraw() -> live(false)
                else ->
                    viewer =
                        createViewer(
                            box,
                            { key -> if (BodyRegion.of(key) != null) select(key) },
                            { name -> if (name == shown.view && !AppOverlays.covering) live(true) },
                        )
            }
        }
        onDispose {
            gone = true
            viewer?.let(::disposeViewer)
        }
    }
    // A tray, pop-up or menu of the app can't be drawn over the box (it lies above the app's canvas): while one is
    // open the box hides and the caller shows its pictures again.
    val covered = AppOverlays.covering
    LaunchedEffect(viewer, scene, covered) {
        box.style.visibility = if (covered) "hidden" else "visible"
        val twin = viewer ?: return@LaunchedEffect
        scene.files.forEach { provide(twin, it, address(scene.path(it))) }
        setState(twin, scene.json)
        when {
            covered -> live(false)
            hasView(twin, scene.view) -> live(true)
        }
    }
    // The box lies above the app's canvas, so a header pinned over the list would be hidden behind it: cut the box's
    // top where the header covers it (clip-path also gives the header its clicks back).
    val pinnedHeaderBottom = LocalPinnedHeaderBottom.current
    val density = LocalDensity.current.density
    WebElementView(
        factory = { box },
        modifier =
            modifier.onGloballyPositioned { placed ->
                val covered = ceil((pinnedHeaderBottom() - placed.positionInWindow().y) / density).toInt()
                box.style.setProperty("clip-path", "inset(${covered.coerceAtLeast(0)}px 0 0 0)")
                // Compose's own wrapper around the box isn't cut or hidden with it and would keep the clicks meant
                // for the tabs or for a card's button: only the box itself takes the pointer.
                (box.parentElement as? HTMLElement)?.style?.setProperty("pointer-events", "none")
                box.style.setProperty("pointer-events", "auto")
            },
    )
}

// A resource's address for the page itself: main() maps resources to "./<path>?v=<build>", which the page's base
// address resolves; Res.getUri alone would hang that on the screen's own address (/patients/19./…).
@OptIn(ExperimentalResourceApi::class)
private fun address(path: String): String = Res.getUri(path).substringAfterLast("./")

// One script tag for the whole visit; later twins find the viewer already there.
private fun loadViewer(
    url: String,
    done: (Boolean) -> Unit,
): Unit =
    js(
        """{
        if (window.ShifaTwin3D) { done(true); return; }
        var waiting = window.shifaTwin3dWaiting;
        if (waiting) { waiting.push(done); return; }
        waiting = window.shifaTwin3dWaiting = [done];
        var tag = document.createElement('script');
        var tell = function (ok) { window.shifaTwin3dWaiting = null; waiting.forEach(function (f) { f(ok); }); };
        tag.src = url;
        tag.onload = function () { tell(!!window.ShifaTwin3D); };
        tag.onerror = function () { tag.remove(); tell(false); };
        document.head.appendChild(tag);
    }""",
    )

private fun canDraw(): Boolean = js("window.ShifaTwin3D.supported()")

private fun createViewer(
    box: HTMLDivElement,
    onSelect: (String) -> Unit,
    onLoaded: (String) -> Unit,
): JsAny = js("window.ShifaTwin3D.create(box, { onSelect: onSelect, onLoaded: onLoaded })")

private fun provide(
    twin: JsAny,
    name: String,
    url: String,
) {
    js("twin.provide(name, url)")
}

private fun setState(
    twin: JsAny,
    json: String,
) {
    js("twin.setState(json)")
}

private fun hasView(
    twin: JsAny,
    name: String,
): Boolean = js("twin.has(name)")

private fun disposeViewer(twin: JsAny) {
    js("twin.dispose()")
}

internal actual val twinLiveWhenNarrow: Boolean = false

// Each address is asked for once a visit; the viewer's own read then finds the file in the browser's cache.
internal actual fun warmTwinBody(paths: List<String>) {
    loadViewer(address(TwinScene.VIEWER)) {}
    paths.forEach { warm(address(it)) }
}

private fun warm(url: String) {
    js(
        """{
        var asked = window.shifaTwin3dWarm = window.shifaTwin3dWarm || {};
        if (asked[url]) return;
        asked[url] = true;
        fetch(url).then(function (r) { return r.arrayBuffer(); }).catch(function () { asked[url] = false; });
    }""",
    )
}
