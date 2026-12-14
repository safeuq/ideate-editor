package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** Gateway's start popup (`StartProgress`) on a phone held upright, 393 dp wide. */
@OptIn(ExperimentalTestApi::class)
class StartProgressTest {
  private val fonts = ClientFonts(FontFamily.Monospace, FontFamily.SansSerif)

  private fun phone(onCancel: (() -> Unit)?, check: ComposeUiTest.() -> Unit) =
    runDesktopComposeUiTest(width = 393, height = 800) {
      setContent {
        CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
          StartProgress("Starting", "Waiting for the backend", fonts, onCancel)
        }
      }
      waitForIdle()
      check()
    }

  /** From the title's top to the detail line's bottom. */
  private fun ComposeUiTest.textHeight(): Dp =
    onNodeWithText("Waiting for the backend").getBoundsInRoot().bottom -
      onNodeWithText("Starting").getBoundsInRoot().top

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/62
   *
   * On a narrow screen Cancel is IntelliJ's round × after the bar, not the Cancel button.
   */
  @Test
  fun aNarrowPopupCancelsWithTheRoundCross() =
    phone({}) {
      onAllNodesWithContentDescription("Cancel").assertCountEquals(1)
      onAllNodesWithText("Cancel").assertCountEquals(0)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/63
   *
   * The round × does not make the popup taller than it is without it (was 20 dp taller).
   */
  @Test
  fun theCrossDoesNotMakeThePopupTaller() {
    var without = Dp.Unspecified
    phone(null) { without = textHeight() }
    phone({}) { assertEquals(without, textHeight()) }
  }
}
