package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.safeuq.ideate.client.connect.Gateway
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * Whether what a window paints behind the system's bars is dark, so that Android draws light icons
 * on it: at the [top] the status bar, and in a desktop window its buttons; at the [bottom] the
 * navigation bar. It is the colour that counts, not the theme's own `isDark`: Light's main toolbar
 * is dark. The project's tint is left out: it is as light or dark as the colour it is blended into,
 * and is gone before the window's buttons.
 */
data class DarkBars(val top: Boolean, val bottom: Boolean) {
  companion object {
    /** Under `ClientScreen`: the main toolbar at the top. */
    fun ofEditorWindow() =
      DarkBars(
        top =
          Islands.isDark(
            if (Islands.isIslands) Islands.windowBackground else Islands.headerBackground,
          ),
        bottom = Islands.isDark(Islands.windowBackground),
      )

    /** Under `ConnectApp`: one colour all over. */
    fun ofConnectionsWindow() = Islands.isDark(Gateway.background).let { DarkBars(it, it) }
  }
}

/** Tells the system about [bars] at the start and each time a new theme changes them. */
@Composable
fun FollowDarkBars(bars: () -> DarkBars, tell: (DarkBars) -> Unit) {
  val now = bars()
  LaunchedEffect(now) { tell(now) }
}
