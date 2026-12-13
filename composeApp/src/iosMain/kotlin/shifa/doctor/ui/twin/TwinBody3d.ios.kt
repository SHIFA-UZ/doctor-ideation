package shifa.doctor.ui.twin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import platform.CoreGraphics.CGRectZero
import platform.UIKit.UIColor
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject
import shifa.doctor.generated.resources.Res

/**
 * The viewer runs in a web view that shows one page built here ([twinPage]): no address and nothing from the
 * network. The model files reach it as text; its messages come back through the `shifaTwin` handler.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun TwinBody3d(
    scene: TwinScene,
    modifier: Modifier,
    onSelect: (String) -> Unit,
    onLive: (Boolean) -> Unit,
) {
    val select by rememberUpdatedState(onSelect)
    val live by rememberUpdatedState(onLive)
    val scope = rememberCoroutineScope()
    val holder = remember { Holder() }
    UIKitView(
        factory = {
            val inbox = Inbox { text -> holder.bridge?.message(text) }
            val setup = WKWebViewConfiguration()
            setup.userContentController.addScriptMessageHandler(inbox, HOST)
            WKWebView(frame = CGRectZero.readValue(), configuration = setup).apply {
                holder.bridge =
                    TwinBodyBridge(
                        run = { script -> if (holder.bridge != null) evaluateJavaScript(script, null) },
                        read = { path, done -> scope.read(path, done) },
                        onSelect = { select(it) },
                        onLive = { live(it) },
                    )
                opaque = false
                backgroundColor = UIColor.clearColor
                scrollView.scrollEnabled = false
                scrollView.bounces = false
                scope.read(TwinScene.VIEWER) { script ->
                    if (script == null) {
                        live(false)
                    } else if (holder.bridge != null) {
                        loadHTMLString(twinPage(script.decodeToString()), baseURL = null)
                    }
                }
            }
        },
        modifier = modifier,
        update = { holder.bridge?.show(scene) },
        onRelease = { view ->
            holder.bridge = null
            view.configuration.userContentController.removeScriptMessageHandlerForName(HOST)
            view.stopLoading()
        },
    )
}

private const val HOST = "shifaTwin"

private class Holder {
    var bridge: TwinBodyBridge? = null
}

private class Inbox(
    private val onText: (String) -> Unit,
) : NSObject(),
    WKScriptMessageHandlerProtocol {
    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) {
        (didReceiveScriptMessage.body as? String)?.let(onText)
    }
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
