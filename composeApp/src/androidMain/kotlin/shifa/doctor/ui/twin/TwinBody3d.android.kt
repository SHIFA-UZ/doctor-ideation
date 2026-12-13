package shifa.doctor.ui.twin

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import shifa.doctor.generated.resources.Res

/**
 * The viewer runs in a web view that shows one page built here ([twinPage]): no address, no network, no files. The
 * model files reach it as text; its messages come back through `ShifaTwinHost`.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
internal actual fun TwinBody3d(
    scene: TwinScene,
    modifier: Modifier,
    onSelect: (String) -> Unit,
    onLive: (Boolean) -> Unit,
) {
    // Previews and screenshot tests have no web view to draw with: the pictures stay.
    if (LocalInspectionMode.current) return
    val select by rememberUpdatedState(onSelect)
    val live by rememberUpdatedState(onLive)
    val scope = rememberCoroutineScope()
    val holder = remember { Holder() }
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                val main = Handler(Looper.getMainLooper())
                val bridge =
                    TwinBodyBridge(
                        run = { script -> if (holder.view != null) evaluateJavascript(script, null) },
                        read = { path, done -> scope.read(path, done) },
                        onSelect = { select(it) },
                        onLive = { live(it) },
                    )
                holder.view = this
                holder.bridge = bridge
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.blockNetworkLoads = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                // A drag turns the body: the screen around it must not scroll meanwhile.
                setOnTouchListener { view, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        view.parent?.requestDisallowInterceptTouchEvent(
                            true,
                        )
                    }
                    false
                }
                // The page's messages arrive on a thread of the web view.
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun post(text: String) {
                            main.post { if (holder.view != null) bridge.message(text) }
                        }
                    },
                    HOST,
                )
                scope.read(TwinScene.VIEWER) { script ->
                    if (script == null) {
                        live(false)
                    } else if (holder.view != null) {
                        loadDataWithBaseURL(null, twinPage(script.decodeToString()), "text/html", "utf-8", null)
                    }
                }
            }
        },
        modifier = modifier,
        update = { holder.bridge?.show(scene) },
        onRelease = { view ->
            holder.view = null
            holder.bridge = null
            view.removeJavascriptInterface(HOST)
            view.destroy()
        },
    )
}

private const val HOST = "ShifaTwinHost"

private class Holder {
    var view: WebView? = null
    var bridge: TwinBodyBridge? = null
}

@OptIn(ExperimentalResourceApi::class)
private fun CoroutineScope.read(
    path: String,
    done: (ByteArray?) -> Unit,
) {
    launch {
        done(withContext(Dispatchers.IO) { runCatching { Res.readBytes(path) }.getOrNull() })
    }
}

internal actual val twinLiveWhenNarrow: Boolean = true

internal actual fun warmTwinBody(paths: List<String>) = Unit
