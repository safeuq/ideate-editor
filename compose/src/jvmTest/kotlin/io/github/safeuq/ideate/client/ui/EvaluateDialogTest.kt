package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EvaluateDialogState
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.JsonNull

@OptIn(ExperimentalTestApi::class)
class EvaluateDialogTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )
  private val done = mutableListOf<String>()
  private val focused = mutableListOf<String?>()
  private var dialog by mutableStateOf(EvaluateDialogState("one"))

  private val actions =
    EditorActions(
      type = {},
      key = { if (it == EditorKey.ENTER) done += "evaluate" },
      moveCaret = { _, _ -> },
      undo = {},
      redo = {},
      focusEmbedded = { focused += it },
    )

  private val windowFocus = WindowFocus()

  private fun show(width: Int = 1000, height: Int = 700, test: ComposeUiTest.() -> Unit) =
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalWindowFocus provides windowFocus,
          LocalDialog provides
            { _, _, content ->
              Box(Modifier.size(width.dp, height.dp)) { content() }
            },
        ) {
          val state =
            SessionState(
              scheme = scheme,
              embeddedEditors =
                listOf("first", "second").associateWith {
                  EditorFile(it, "names", emptyList(), emptyList(), editable = true)
                },
            )
          EvaluateDialog(
            dialog,
            expressionField(dialog.editor, state, actions, { emptyList() }, { _, _ -> }),
            scheme,
            { emptyFlow() },
            evaluate = { done += "evaluate" },
            addToWatches = { done += "watch" },
            close = { done += "close" },
          )
        }
      },
      check = test,
    )

  private fun failed(error: String) =
    ValueTree(DebugVariables(JsonNull).evaluatingInDialog().evaluationFailed(null, error)) { _, _ ->
    }

  /**
   * The field has the focus as soon as it is there, and again after a step and after Evaluate;
   * nothing is evaluated by any of that.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun theFieldHasTheFocus() = show {
    onNodeWithText("Nothing to show").assertExists()
    dialog = dialog.copy(editor = "first")
    waitForIdle()
    assertEquals("first", focused.last())
    dialog = dialog.copy(editor = "second")
    waitForIdle()
    assertEquals("second", focused.last())
    assertEquals(emptyList(), done)

    onNode(hasText("Evaluate") and hasClickAction()).performClick()
    assertEquals(listOf("evaluate"), done)
    dialog = dialog.copy(result = failed("Cannot find local variable 'names'"))
    waitForIdle()
    onNodeWithText("Cannot find local variable 'names'", substring = true).assertExists()
    assertEquals("second", focused.last())
  }

  /**
   * Enter evaluates, ⇧⌘⏎ only adds a watch, Escape closes. A plain Enter counts once, though the
   * dialog's default button is Evaluate too.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun theDialogsKeys() {
    dialog = dialog.copy(editor = "first")
    show {
      waitForIdle()
      val field = onNodeWithTag("evaluateDialogField")
      field.performKeyInput { pressKey(Key.Enter) }
      assertEquals(listOf("evaluate"), done)
      field.performKeyInput {
        withKeyDown(if (IS_MAC) Key.MetaLeft else Key.CtrlLeft) {
          withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) }
        }
      }
      assertEquals(listOf("evaluate", "watch"), done)
      field.performKeyInput { pressKey(Key.Escape) }
      assertEquals(listOf("evaluate", "watch", "close"), done)
    }
  }

  /**
   * A dialog in a window of its own keeps its focus while the main window is used, whose clicks and
   * keys went to the dialog's field: the window knows its field, and a click into it takes the keys
   * back.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun aClickIntoTheFieldTakesTheKeysBack() {
    dialog = dialog.copy(editor = "first")
    show {
      waitForIdle()
      assertEquals("first", windowFocus.embeddedEditor)
      focused.clear()
      onNodeWithTag("evaluateDialogField").performClick()
      assertEquals("first", focused.firstOrNull())
      dialog = dialog.copy(editor = null)
      waitForIdle()
      assertEquals(null, windowFocus.embeddedEditor)
    }
  }

  /**
   * On a phone the dialog takes the page, so that the result has room.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun onAPhoneTheDialogTakesThePage() {
    dialog = dialog.copy(editor = "first", result = failed("missing"))
    show(413, 800) {
      waitForIdle()
      val tree = onNodeWithTag("evaluateDialogResult").fetchSemanticsNode().size
      assert(tree.height > 500) { "the result is ${tree.height} high" }
      assert(tree.width > 380) { "the result is ${tree.width} wide" }
    }
  }
}
