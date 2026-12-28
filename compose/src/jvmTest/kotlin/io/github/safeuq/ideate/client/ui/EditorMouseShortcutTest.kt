package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performMultiModalInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.KeyContext
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** IntelliJ's `IdeMouseEventDispatcher` in the editor: clicks run the active keymap's actions. */
class EditorMouseShortcutTest {
  private val file =
    EditorFile(
      "/Main.java",
      "class Main {\n  int a;\n}\n",
      emptyList(),
      emptyList(),
      editable = true,
    )
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF26282E)),
      emptyMap(),
    )
  private val ran = mutableListOf<String>()
  private val carets = mutableListOf<Pair<Int, Int?>>()
  private var enabled = true
  private val ranByWindow = mutableListOf<String>()
  private val windowKeys =
    object : KeyContext {
      override val editableText = false

      override fun perform(actionId: String) = ranByWindow.add(actionId)

      override fun runOnBackend(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) =
        Unit
    }
  private var caretAction: ((String, Int?, Boolean, EditorFile) -> Unit)? = null

  @AfterTest
  fun reset() {
    KeymapShortcuts.backend = emptyMap()
    KeymapManager.forgetUserKeymaps()
    KeymapManager.loadState(null)
  }

  /** The editor with only [shortcuts] for the mouse; every action is the backend's. */
  private fun showEditor(
    vararg shortcuts: Pair<String, String>,
    check: ComposeUiTest.() -> Unit,
  ) {
    val base = KeymapManager.findKeymap(KeymapManager.defaultKeymapName())!!
    val without =
      KeymapShortcuts.allShortcuts(base)
        .filterValues { list -> list.any { it is KeymapShortcut.Mouse } }
        .mapValues { (_, list) -> list.filter { it !is KeymapShortcut.Mouse } }
    val given =
      shortcuts.groupBy({ it.first }, { KeymapShortcut.mouse(it.second) }).mapValues { (id, own) ->
        without[id].orEmpty() + own
      }
    KeymapManager.applyChange(Keymap("Test", base.name, without + given))
    KeymapShortcuts.backend = shortcuts.associate { it.first to emptyList() }
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, anchor, _ -> carets += caret to anchor },
        undo = {},
        redo = {},
        lookupKey = {},
        runAction = { id, answered -> if (answered(enabled) && enabled) ran += id },
        caretAction = caretAction,
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.runsMouseShortcuts { windowKeys }) {
            EditorView(file, scheme, actions, Modifier.size(300.dp, 200.dp).testTag("editor"))
          }
        }
      },
    ) {
      check()
    }
  }

  private fun ComposeUiTest.click(
    held: List<Key> = emptyList(),
    button: MouseButton = MouseButton.Primary,
  ) {
    onNodeWithTag("editor").performMultiModalInput {
      key { held.forEach(::keyDown) }
      mouse {
        moveTo(Offset(100.dp.toPx(), 32.dp.toPx()))
        press(button)
        release(button)
      }
      key { held.forEach(::keyUp) }
    }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/579
   *
   * ⌘-click was built in. It is the keymap's now: the caret goes there, then the action runs.
   */
  @Test
  fun `a click runs the keymap's action`() =
    showEditor("GotoDeclaration" to "meta button1", "QuickJavaDoc" to "control button2") {
      click(listOf(Key.MetaLeft))
      assertEquals(listOf("GotoDeclaration"), ran)
      assertEquals(1, carets.size)
      click(listOf(Key.CtrlLeft), button = MouseButton.Tertiary)
      assertEquals(listOf("GotoDeclaration", "QuickJavaDoc"), ran)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/593
   *
   * The window runs what no view took: the editor's own clicks aren't among them.
   */
  @Test
  fun `the window does not run the editor's click again`() =
    showEditor("QuickJavaDoc" to "button2", "Back" to "button4") {
      click(button = MouseButton.Tertiary)
      click(button = MouseButton(3))
      assertEquals(listOf("QuickJavaDoc", "Back"), ran)
      assertEquals(emptyList(), ranByWindow)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/743
   *
   * Alt+click for Quick Evaluate Expression went to the backend; only its key ran Ideate's own.
   */
  @Test
  fun `a click runs the window's own action`() {
    val performed = mutableListOf<String>()
    KeymapDispatcher.windowActions =
      object : KeyContext {
        override val editableText = false

        override fun perform(actionId: String) =
          (actionId == "QuickEvaluateExpression").also { if (it) performed += actionId }

        override fun runOnBackend(
          actionIds: List<String>,
          answered: (enabled: Boolean) -> Boolean,
        ) = Unit
      }
    try {
      showEditor("QuickEvaluateExpression" to "alt button1") {
        click(listOf(Key.AltLeft))
        assertEquals(listOf("QuickEvaluateExpression"), performed)
        assertEquals(emptyList(), ran)
        assertEquals(1, carets.size)
      }
    } finally {
      KeymapDispatcher.windowActions = null
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/579
   *
   * Removed from the keymap, ⌘-click only moves the caret. The same for the editor's own mouse
   * actions in an editor with one caret.
   */
  @Test
  fun `a click without an action is a plain click`() =
    showEditor("EditorAddOrRemoveCaret" to "alt shift button1") {
      click(listOf(Key.MetaLeft))
      click(listOf(Key.AltLeft, Key.ShiftLeft))
      assertEquals(emptyList(), ran)
      assertEquals(2, carets.size)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/585 */
  @Test
  fun `the keymap's click adds a caret`() {
    val added = mutableListOf<Pair<String, Int?>>()
    caretAction = { actionId, offset, _, _ -> added += actionId to offset }
    showEditor("EditorAddOrRemoveCaret" to "alt shift button1") {
      click(listOf(Key.AltLeft, Key.ShiftLeft))
      click()
      assertEquals(listOf("EditorAddOrRemoveCaret"), added.map { it.first })
      assertEquals(carets.single().first, added.single().second)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/579 */
  @Test
  fun `a drag and a finger run nothing`() =
    showEditor("Click" to "button1", "Middle" to "button2") {
      onNodeWithTag("editor").performTouchInput { click(Offset(100.dp.toPx(), 32.dp.toPx())) }
      waitForIdle()
      for (button in listOf(MouseButton.Primary, MouseButton.Tertiary)) {
        onNodeWithTag("editor").performMouseInput {
          moveTo(Offset(100.dp.toPx(), 32.dp.toPx()))
          press(button)
          moveTo(Offset(160.dp.toPx(), 32.dp.toPx()))
          release(button)
        }
        waitForIdle()
      }
      assertEquals(emptyList(), ran)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/579
   *
   * A double click is the first click's action, then its own, and a third click has none.
   */
  @Test
  fun `quick clicks are counted`() =
    showEditor("Once" to "button2", "Twice" to "button2 doubleClick") {
      repeat(3) { click(button = MouseButton.Tertiary) }
      assertEquals(listOf("Once", "Twice"), ran)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/579 */
  @Test
  fun `the wheel runs an action with a modifier only`() =
    showEditor("Turn" to "control button142", "Plain" to "button142") {
      onNodeWithTag("editor").performMultiModalInput {
        mouse {
          moveTo(Offset(100.dp.toPx(), 32.dp.toPx()))
          scroll(1f)
        }
        key { keyDown(Key.CtrlLeft) }
        mouse { scroll(1f) }
        key { keyUp(Key.CtrlLeft) }
      }
      waitForIdle()
      assertEquals(listOf("Turn"), ran)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/611
   *
   * Shift+click moved the caret and selected nothing. The selection's other end stays where it was:
   * the caret here, at 0. With another modifier too, it is a plain click.
   */
  @Test
  fun `Shift+click extends the selection`() = showEditor {
    click(listOf(Key.ShiftLeft))
    click(listOf(Key.ShiftLeft, Key.MetaLeft))
    val (extended, plain) = carets
    assertEquals(0, extended.second)
    assertEquals(plain.first, plain.second)
    assertEquals(plain.first, extended.first)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/611 — so does Shift+drag. */
  @Test
  fun `Shift+drag extends the selection`() = showEditor {
    onNodeWithTag("editor").performMultiModalInput {
      key { keyDown(Key.ShiftLeft) }
      mouse {
        moveTo(Offset(100.dp.toPx(), 32.dp.toPx()))
        press()
        moveTo(Offset(160.dp.toPx(), 12.dp.toPx()))
        release()
      }
      key { keyUp(Key.ShiftLeft) }
    }
    waitForIdle()
    assertEquals(setOf<Int?>(0), carets.map { it.second }.toSet())
  }
}
