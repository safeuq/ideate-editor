package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.platform.LocalDensity
import io.github.safeuq.ideate.client.ui.LocalBeep
import io.github.safeuq.ideate.client.ui.LocalFileDrop
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.LocalMainMenuBar
import io.github.safeuq.ideate.client.ui.LocalPictureDecoder
import io.github.safeuq.ideate.client.ui.LocalTitleBarArea
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.LocalResizePointers
import io.github.safeuq.ideate.client.ui.component.ResizePointers
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.io.File

/**
 * What every Ideate window provides to its content: popups in their own windows, fonts, icons, the
 * macOS title bar and IntelliJ's splitter cursors. Shared by `Main.kt` and the tests'
 * `WindowDriver` so a test runs the same window setup as the app.
 */
@Composable
fun IdeateLocals(
  window: ComposeWindow,
  clientLib: File,
  fonts: ClientFonts,
  /** The content takes the title bar's place; else the system draws it, in the theme's colours. */
  isTitleMerged: Boolean = true,
  content: @Composable () -> Unit,
) {
  val density = LocalDensity.current
  val icons = remember(density) { DesktopResources.JarIcons(clientLib, density) }
  // On macOS the app draws in the title bar's place, as in IntelliJ: the main toolbar in the
  // editor window, an empty strip in the connections window.
  val isDark = LafManager.currentTheme.isDark
  if (!isTitleMerged) remember(window, isDark) { decorateWindowHeader(window.rootPane, isDark) }
  val titleBar = if (isTitleMerged) rememberMacTitleBar(window) else null
  // Menus and popups in their own windows, so they can go past this window's edge.
  val popups = remember(window) { WindowPopupHost(window) }
  CompositionLocalProvider(
    LocalPopupHost provides popups,
    LocalClientFonts provides fonts,
    LocalIcons provides icons,
    LocalPictureDecoder provides DesktopPictureDecoder,
    LocalFileDrop provides remember(density) { { target -> fileDrop(target, density) } },
    LocalBeep provides { java.awt.Toolkit.getDefaultToolkit().beep() },
    LocalTitleBarArea provides titleBar,
    // The main menu in the system menu bar on macOS; elsewhere the toolbar's button shows it.
    LocalMainMenuBar provides
      if (System.getProperty("os.name").startsWith("Mac"))
        { menus, onOpen, onSettings -> MacMenuBar(window, menus, onOpen, onSettings) }
      else null,
    // IntelliJ's Splitter cursors.
    LocalResizePointers provides
      ResizePointers(
        sideBySide =
          PointerIcon(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.W_RESIZE_CURSOR)),
        stacked = PointerIcon(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.N_RESIZE_CURSOR)),
      ),
  ) {
    popups.Content(content)
  }
}
