package io.github.safeuq.ideate.client.ui.dialog

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import io.github.safeuq.ideate.client.connect.StoredFolder
import io.github.safeuq.ideate.client.session.ActionPlace
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.textOf
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class KeyboardShortcutDialogTest {
  private val base = checkNotNull(KeymapManager.findKeymap(KeymapManager.defaultKeymapName()))
  private var closed = 0
  private val seenOutside = mutableListOf<Key>()

  @AfterTest
  fun reset() {
    KeymapManager.forgetUserKeymaps()
    KeymapManager.loadState(null)
  }

  private fun keys(text: String) =
    KeymapShortcut.Keyboard(
      KeyboardShortcutModel(checkNotNull(KeyStrokeText.parse(text)), null),
    )

  /** "New" has no shortcut; "Taken" has ⌃⌥⇧K, "Hidden" ⌃⌥⇧J and no place in the menus. */
  private fun assignTo(actionId: String, check: ComposeUiTest.() -> Unit) {
    KeymapShortcuts.backend = emptyMap()
    KeymapManager.applyChange(
      Keymap(
        "Test",
        base.name,
        mapOf(
          "Taken" to listOf(keys("control alt shift K")),
          "Hidden" to listOf(keys("control alt shift J")),
        ),
      ),
    )
    showUi(700, 500, { Screen(actionId) }, check)
  }

  @Composable
  private fun Screen(actionId: String) {
    CompositionLocalProvider(LocalClientFonts provides testFonts) {
      // What the window's own key handlers would get.
      Box(
        Modifier.onPreviewKeyEvent {
            seenOutside += it.key
            false
          }
          .onKeyEvent {
            seenOutside += it.key
            true
          },
      ) {
        AssignShortcut(
          actionId,
          { id -> if (id == "Hidden") null else ActionPlace("The $id", "Main Menu | Code") },
        ) {
          closed++
        }
      }
    }
  }

  private fun ComposeUiTest.press(key: Key, held: List<Key> = emptyList()) {
    onNode(isFocused()).performKeyInput { withKeysDown(held) { pressKey(key) } }
    waitForIdle()
  }

  private fun ComposeUiTest.click(label: String) {
    onNode(hasText(label) and hasClickAction()).performClick()
    waitForIdle()
  }

  private fun shortcutsOf(actionId: String) = KeymapManager.activeKeymap.own.orEmpty()[actionId]

  private fun text(keys: String) = textOf(checkNotNull(KeyStrokeText.parse(keys)))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * OK needs a stroke. ⌃⌥R is recorded, not run, and Enter then gives it to the action.
   */
  @Test
  fun `a key stroke is recorded and Enter assigns it`() =
    assignTo("New") {
      val ok = onNode(hasText("OK") and hasClickAction())
      ok.assertIsNotEnabled()
      press(Key.R, listOf(Key.CtrlLeft, Key.AltLeft, Key.ShiftLeft))
      onNodeWithText(text("control alt shift R")).assertExists()
      ok.assertIsEnabled()
      press(Key.Enter)
      assertEquals(listOf<KeymapShortcut>(keys("control alt shift R")), shortcutsOf("New"))
      assertEquals(1, closed)
      assertEquals(emptyList(), seenOutside)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * ⌘Q and ⌘W are key strokes here: nothing quits or closes. The app's Quit asks
   * [AssignShortcutDialogs].
   */
  @Test
  fun `the quit and close keys are recorded`() =
    assignTo("New") {
      assertTrue(AssignShortcutDialogs.open)
      for ((key, name) in listOf(Key.Q to "meta Q", Key.W to "meta W")) {
        press(key, listOf(Key.MetaLeft))
        onNodeWithText(text(name)).assertExists()
      }
      assertEquals(0, closed)
      assertEquals(emptyList(), seenOutside)
      press(Key.Escape)
      assertEquals(1, closed)
      assertEquals(null, shortcutsOf("New"))
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * Enter is a stroke while the field is empty, and with a modifier always; Escape closes.
   */
  @Test
  fun `Enter is recorded until there is a stroke`() =
    assignTo("New") {
      press(Key.Enter)
      onNodeWithText(text("ENTER")).assertExists()
      press(Key.Enter, listOf(Key.CtrlLeft))
      onNodeWithText(text("control ENTER")).assertExists()
      assertEquals(0, closed)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * The second field takes the focus when its box is ticked, and the shortcut has two strokes.
   */
  @Test
  fun `a second stroke`() =
    assignTo("New") {
      press(Key.R, listOf(Key.CtrlLeft, Key.AltLeft, Key.ShiftLeft))
      click("Second stroke:")
      press(Key.T, listOf(Key.CtrlLeft))
      click("OK")
      assertEquals(
        listOf<KeymapShortcut>(
          KeymapShortcut.Keyboard(
            KeyboardShortcutModel(
              checkNotNull(KeyStrokeText.parse("control alt shift R")),
              KeyStrokeText.parse("control T"),
            ),
          ),
        ),
        shortcutsOf("New"),
      )
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * A shortcut of another action is listed with its place, and OK asks first. Keep leaves it there,
   * Remove takes it away, Cancel changes nothing.
   */
  @Test
  fun `an assigned shortcut asks what to do with the other action`() {
    for (answer in listOf("Remove", "Keep", "Cancel")) {
      closed = 0
      assignTo("New") {
        assertTrue(onAllNodesWithText("Already assigned to:").fetchSemanticsNodes().isEmpty())
        press(Key.K, listOf(Key.CtrlLeft, Key.AltLeft, Key.ShiftLeft))
        onNodeWithText("Already assigned to:").assertExists()
        onNodeWithText("The Taken in Main Menu | Code").assertExists()
        click("OK")
        click(answer)
        val given = listOf<KeymapShortcut>(keys("control alt shift K"))
        // The parent has none either, so nothing is written for it.
        assertEquals(given.takeIf { answer != "Remove" }, shortcutsOf("Taken"), answer)
        assertEquals(given.takeIf { answer != "Cancel" }, shortcutsOf("New"), answer)
        assertEquals(1, closed, answer)
      }
      assertFalse(AssignShortcutDialogs.open)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * `ShortcutDialog.setShortcut` lists only actions with a place; without one nothing is asked.
   */
  @Test
  fun `an action without a place is no conflict`() =
    assignTo("New") {
      press(Key.J, listOf(Key.CtrlLeft, Key.AltLeft, Key.ShiftLeft))
      assertTrue(onAllNodesWithText("Already assigned to:").fetchSemanticsNodes().isEmpty())
      click("OK")
      assertEquals(listOf<KeymapShortcut>(keys("control alt shift J")), shortcutsOf("New"))
      assertEquals(1, closed)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * Measured in JetBrains Client (docs/plans/keymap-editor.md): 300 wide, and as high with
   * conflicts as without: a list that appears doesn't move the buttons.
   */
  @Test
  fun `the dialog keeps its measured size`() =
    assignTo("New") {
      val ok = onNode(hasText("OK") and hasClickAction())
      val before = ok.getBoundsInRoot()
      val name = onNodeWithText("The New in Main Menu | Code").getBoundsInRoot()
      // The name starts 10 from the left edge, OK ends 15 from the right one.
      assertEquals(300.dp, before.right - name.left + 25.dp)
      press(Key.K, listOf(Key.CtrlLeft, Key.AltLeft, Key.ShiftLeft))
      onNodeWithText("Already assigned to:").assertExists()
      assertEquals(before, ok.getBoundsInRoot())
      assertScreenshot("keyboard-shortcut-dialog", onAllNodes(isRoot())[1])
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * Tab leaves the field, so it is no stroke; the + menu has the keys the dialog takes itself.
   */
  @Test
  fun `Tab moves the focus and the plus menu sets it`() =
    assignTo("New") {
      press(Key.R, listOf(Key.CtrlLeft, Key.AltLeft, Key.ShiftLeft))
      press(Key.Tab)
      press(Key.T, listOf(Key.CtrlLeft, Key.AltLeft, Key.ShiftLeft))
      onNodeWithText(text("control alt shift R")).assertExists()
      onAllNodes(hasContentDescription("Set shortcuts with", substring = true))[0].performClick()
      waitForIdle()
      click("Set " + text("TAB"))
      onNodeWithText(text("TAB")).assertExists()
      assertEquals(0, closed)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/488
   *
   * A keymap that can't be written: the user is told, and the shortcuts stay as they were.
   */
  @Test
  fun `a failed save is shown`() {
    val file = File.createTempFile("ideate-keymaps", null)
    try {
      assignTo("New") {
        // A file where the folder should be.
        KeymapManager.folder = StoredFolder(file)
        press(Key.J, listOf(Key.CtrlLeft, Key.AltLeft, Key.ShiftLeft))
        click("OK")
        onNodeWithText("The keymap could not be saved", substring = true).assertExists()
        assertEquals(null, shortcutsOf("New"))
        click("OK")
        assertEquals(1, closed)
      }
    } finally {
      KeymapManager.folder = null
      file.delete()
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/488 */
  @Test
  fun `a double press is written as KeymapTextContext writes it`() {
    val shift = KeymapShortcut.Gesture("shift shift", "dblClick")
    assertEquals("\u21E7 \u21E7", gestureText(shift, mac = true))
    assertEquals("Shift Shift", gestureText(shift, mac = false))
    val withAlt = KeymapShortcut.Gesture("shift alt shift", "dblClick")
    assertEquals("\u2325\u21E7 \u21E7", gestureText(withAlt, mac = true))
    assertEquals("Alt+Shift Shift", gestureText(withAlt, mac = false))
  }
}
