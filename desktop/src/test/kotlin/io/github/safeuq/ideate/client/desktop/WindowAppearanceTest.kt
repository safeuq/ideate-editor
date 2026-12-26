package io.github.safeuq.ideate.client.desktop

import androidx.compose.ui.graphics.Color
import io.github.safeuq.ideate.client.nameApplication
import io.github.safeuq.ideate.client.paintWindowBackground
import io.github.safeuq.ideate.client.useSystemAppearance
import java.awt.GraphicsEnvironment
import javax.swing.JFrame
import javax.swing.JRootPane
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowAppearanceTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/909
   *
   * macOS shows the app as "Ideate", not by its main class.
   */
  @Test
  fun macOsShowsTheAppAsIdeate() {
    nameApplication()
    assertEquals("Ideate", System.getProperty("apple.awt.application.name"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/120
   *
   * The window's macOS appearance follows the theme, so an unfocused dark window's traffic lights
   * are grey.
   */
  @Test
  fun theWindowsAppearanceFollowsTheTheme() {
    // AWT's own parts (menus, file choosers) follow macOS's mode, as in JetBrains Client.
    useSystemAppearance()
    assertEquals("system", System.getProperty("apple.awt.application.appearance"))
    val rootPane = JRootPane()
    decorateWindowHeader(rootPane, isDark = true)
    assertEquals(
      "NSAppearanceNameVibrantDark",
      rootPane.getClientProperty("apple.awt.windowAppearance"),
    )
    decorateWindowHeader(rootPane, isDark = false)
    assertEquals(
      "NSAppearanceNameVibrantLight",
      rootPane.getClientProperty("apple.awt.windowAppearance"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/140
   *
   * The AWT window's background and its content pane's are the theme's, so a resize shows no white
   * strip.
   */
  @Test
  fun theAwtWindowHasTheThemesBackground() {
    if (GraphicsEnvironment.isHeadless()) return
    val frame = JFrame()
    try {
      paintWindowBackground(frame, Color(0xFF191A1C))
      assertEquals(java.awt.Color(0x19, 0x1A, 0x1C), frame.background)
      assertEquals(java.awt.Color(0x19, 0x1A, 0x1C), frame.contentPane.background)
    } finally {
      frame.dispose()
    }
  }
}
