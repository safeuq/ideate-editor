package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Rename Session's balloon (`RenamePopup`): "Session name:" over a field holding the tab's title.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
@OptIn(ExperimentalTestApi::class)
class TerminalRenameBalloonTest {
  private val renamed = mutableListOf<String>()
  private var closes = 0

  private fun balloon(check: androidx.compose.ui.test.ComposeUiTest.() -> Unit) =
    showUi(
      300,
      200,
      {
        var open by remember { mutableStateOf(true) }
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          if (open)
            TerminalRenameBalloon(
              "Remote",
              onRename = { renamed += it },
              onClose = {
                closes++
                open = false
              },
            )
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Enter with a name renames the tab and closes the balloon.
   */
  @Test
  fun enterWithANameRenames() = balloon {
    onNodeWithText("Session name:").assertExists()
    val field = onNode(hasSetTextAction())
    field.performTextClearance()
    field.performTextInput("Build")
    field.performKeyInput { pressKey(Key.Enter) }
    waitForIdle()
    assertEquals(listOf("Build"), renamed)
    assertEquals(1, closes)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Enter on an empty field keeps the balloon open with nothing renamed (the error outline); Escape
   * closes it without a rename.
   */
  @Test
  fun anEmptyNameDoesNotCloseAndEscapeCancels() = balloon {
    val field = onNode(hasSetTextAction())
    field.performTextClearance()
    field.performKeyInput { pressKey(Key.Enter) }
    waitForIdle()
    assertEquals(0, closes)
    field.performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(emptyList(), renamed)
    assertEquals(1, closes)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The balloon is 79 high, as in JetBrains Client: 5 top inset, the label's 17 line box (Swing's,
   * not Compose's 16), the 2 gap, the 34 field (28 at normal density, as measured, and the 3 border
   * insets) and the 21 bottom inset that holds the pointer.
   */
  @Test
  fun theBalloonIsJetBrainsClientsHeight() {
    val density = Islands.density
    Islands.density = UiDensity.NORMAL
    try {
      balloonHeight()
    } finally {
      Islands.density = density
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Docked at the lower edge of a phone it has no pointer, and the field takes the whole width.
   */
  @Test
  fun dockedItIsAsWideAsTheWindow() =
    showUi(
      412,
      915,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          AppPopup(AboveAnchorCentre, docks = true) {
            Box(Modifier.testTag("balloon"), propagateMinConstraints = true) {
              TerminalRenameBalloon("Remote", {}, {})
            }
          }
        }
      },
    ) {
      val bounds = onNodeWithTag("balloon").getBoundsInRoot()
      assertEquals(DpRect(0.dp, bounds.top, 412.dp, 915.dp), bounds)
      val field = onNode(hasSetTextAction()).getBoundsInRoot()
      assertTrue(field.width > 370.dp, "the field at $field")
      assertTrue(bounds.bottom - field.bottom < 16.dp, "$field in $bounds")
    }

  private fun balloonHeight() =
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.testTag("balloon")) { TerminalRenameBalloon("Remote", {}, {}) }
        }
      },
    ) {
      val bounds = onNodeWithTag("balloon").getBoundsInRoot()
      assertEquals(79.dp, bounds.bottom - bounds.top)
    }
}
