package io.github.safeuq.ideate.client.connect

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.Dp
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** Gateway's start popup (`StartProgress`) on a phone held upright, 393 dp wide. */
@OptIn(ExperimentalTestApi::class)
class StartProgressTest {
  private fun phone(onCancel: (() -> Unit)?, check: ComposeUiTest.() -> Unit) =
    showUi(
      393,
      800,
      { StartProgress("Starting", "Waiting for the backend", testFonts, onCancel) },
      check,
    )

  /** From the title's top to the detail line's bottom. */
  private fun ComposeUiTest.textHeight(): Dp =
    boundsOfText("Waiting for the backend").bottom - boundsOfText("Starting").top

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
