package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.MouseStroke
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** `IdeMouseEventDispatcher` outside the editor: the mouse's other buttons over any view. */
class WindowMouseShortcutTest {
  private val ran = mutableListOf<String>()
  private val recorded = mutableListOf<MouseStroke>()
  private var isBlocked = false
  private val keys =
    object : KeyContext {
      override val editableText = false

      override fun perform(actionId: String) = ran.add(actionId)

      override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) =
        Unit
    }

  @AfterTest
  fun reset() {
    KeymapManager.forgetUserKeymaps()
    KeymapManager.loadState(null)
  }

  /** A window with a plain view and a pad of the Keymap page. */
  private fun showWindow(check: ComposeUiTest.() -> Unit) {
    val shortcuts =
      mapOf("Back" to "button4", "Forward" to "button5", "GotoDeclaration" to "button2")
    KeymapManager.applyChange(
      Keymap(
        "Test",
        KeymapManager.defaultKeymapName(),
        shortcuts.mapValues { listOf(KeymapShortcut.mouse(it.value)) },
      ),
    )
    showUi(
      200,
      200,
      {
        Column(Modifier.runsMouseShortcuts { keys.takeUnless { isBlocked } }) {
          Box(Modifier.size(100.dp).testTag("view"))
          Box(
            Modifier.size(100.dp).testTag("pad").recordsMouseStrokes(doubleClick = true) {
              recorded += it
            },
          )
        }
      },
    ) {
      check()
    }
  }

  private fun ComposeUiTest.click(tag: String, button: MouseButton) {
    onNodeWithTag(tag).performMouseInput { click(button = button) }
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/593 */
  @Test
  fun theOtherButtonsRunTheirActionsOverAnyView() = showWindow {
    click("view", BACK)
    click("view", FORWARD)
    click("view", MouseButton.Tertiary)
    assertEquals(listOf("Back", "Forward", "GotoDeclaration"), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/593
   *
   * The left button, a finger, a drag, and a window under a dialog.
   */
  @Test
  fun nothingElseRunsThem() = showWindow {
    click("view", MouseButton.Primary)
    onNodeWithTag("view").performTouchInput { click() }
    onNodeWithTag("view").performMouseInput {
      press(MouseButton.Tertiary)
      moveBy(androidx.compose.ui.geometry.Offset(40f, 0f))
      release(MouseButton.Tertiary)
    }
    isBlocked = true
    click("view", BACK)
    assertEquals(emptyList(), ran)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/593
   *
   * The Keymap page's pad records the button as a shortcut; it must not leave the page too.
   */
  @Test
  fun thePadOnlyRecords() = showWindow {
    click("pad", BACK)
    click("pad", MouseButton.Tertiary)
    assertEquals(listOf(4, 2), recorded.map { it.button })
    assertEquals(emptyList(), ran)
  }

  private companion object {
    val BACK = MouseButton(3)
    val FORWARD = MouseButton(4)
  }
}
