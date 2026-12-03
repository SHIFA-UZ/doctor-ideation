package shifa.doctor.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.StringResource
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.browserSiteSettings
import shifa.doctor.ui.emailcode.SUCCESS_BANNER_MS
import shifa.doctor.ui.theme.ShifaSpacing
import shifa.doctor.ui.widgets.ShifaToast
import shifa.doctor.ui.widgets.ToastTone
import shifa.doctor.utils.openAppSettings
import shifa.doctor.utils.platformName
import shifa.doctor.utils.tr

/**
 * A one-off message for the shell to show once it opens, from a screen that has already left (registration: "Some
 * profile details could not be saved…", flow 01/08 §8). [ShellNoticeToast] shows it.
 */
object ShellNotice {
    val pending = MutableStateFlow<Notice?>(null)

    /** A success ("Profile information saved") is done once the doctor moves on; a warning stays until closed. */
    fun dismissSuccess() = pending.update { it?.takeUnless(Notice::success) }
}

/** A note for the shell; [success] shows it as the calm teal banner ("Profile information saved") instead of a warning. */
data class Notice(
    val text: StringResource,
    val success: Boolean = false,
    // Filled into [text] ("Patient assigned: {name}").
    val args: List<String> = emptyList(),
    // A failed call's request id, shown under the text for support (CLAUDE.md "Data layer").
    val requestId: String? = null,
)

/**
 * The pending [ShellNotice] as the `.dr-toast` over the top of the page, under the status bar: it never moves the page.
 * Flow 01/19 §3: it slides down in 200 ms and goes by itself after 4 s (a warning 6 s); one carrying a request id stays
 * until closed, so support can read the id.
 */
@Composable
fun ShellNoticeToast(modifier: Modifier = Modifier) {
    val notice by ShellNotice.pending.collectAsState()
    // The last notice, drawn while it slides out.
    var shown by remember { mutableStateOf(notice) }
    notice?.let { shown = it }
    LaunchedEffect(notice) {
        val n = notice ?: return@LaunchedEffect
        if (n.requestId != null) return@LaunchedEffect
        delay(if (n.success) SUCCESS_BANNER_MS else WARNING_MS)
        ShellNotice.pending.compareAndSet(n, null)
    }
    AnimatedVisibility(
        notice != null,
        modifier.statusBarsPadding().padding(ShifaSpacing.Inset.Sm),
        enter = slideInVertically(tween(ENTER_MS, easing = LinearOutSlowInEasing)) { -it } + fadeIn(tween(ENTER_MS)),
        exit = fadeOut(tween(EXIT_MS)),
    ) {
        shown?.let {
            ShifaToast(
                tr(it.text, *it.args.toTypedArray()),
                tone = if (it.success) ToastTone.Ok else ToastTone.Warn,
                detail = it.requestId,
                onClose = { ShellNotice.pending.value = null },
            )
        }
    }
}

private const val WARNING_MS = 6_000L
private const val ENTER_MS = 200
private const val EXIT_MS = 150

/**
 * The app's page in the OS settings, where its permissions are. The web can't open the browser's settings, so there it
 * says where they are instead of doing nothing.
 */
fun openPermissionSettings() {
    if (platformName == "web") ShellNotice.pending.value = Notice(Res.string.browserSiteSettings) else openAppSettings()
}
