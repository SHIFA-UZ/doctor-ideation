package shifa.doctor.ui.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The trays, pop-ups and menus open over the app right now. A box of the page drawn above the app's canvas (the
 * twin's live 3D body on the web) reads [covering] and steps aside while one is open: the app can't draw over it.
 */
object AppOverlays {
    private var open by mutableIntStateOf(0)

    val covering: Boolean get() = open > 0

    internal fun opened() {
        open++
    }

    internal fun closed() {
        open--
    }
}

/** Placed by every tray, pop-up and menu of the kit while it is open. */
@Composable
internal fun OverlayOpen() {
    DisposableEffect(Unit) {
        AppOverlays.opened()
        onDispose { AppOverlays.closed() }
    }
}
