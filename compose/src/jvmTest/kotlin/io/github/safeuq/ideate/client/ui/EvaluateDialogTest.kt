package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EvaluateDialogState
import io.github.safeuq.ideate.client.session.EvaluationMode
import io.github.safeuq.ideate.client.session.FocusedValues
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.ValueStyle
import io.github.safeuq.ideate.client.session.ValueText
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.Json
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
      key = { if (it == EditorKey.ENTER) done += "enter" },
      moveCaret = { _, _, _ -> },
      undo = {},
      redo = {},
      focusEmbedded = { focused += it },
    )

  private val windowFocus = WindowFocus()
  private val replaced = mutableListOf<String>()
  private val values = FocusedValues()
  private var paused by mutableStateOf(true)

  private fun show(
    width: Int = 1000,
    height: Int = 700,
    menu: @Composable () -> Unit = {},
    test: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalWindowFocus provides windowFocus,
          LocalDialog provides
            { _, _, _, content ->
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
            expressionField(
              dialog.editor,
              state,
              actions,
              { listOf("newest", "older") },
              { _, text -> replaced += text },
            ),
            scheme,
            { emptyFlow() },
            evaluate = { done += "evaluate" },
            addToWatches = { done += "watch" },
            close = { done += "close" },
            switchMode = { done += "switch" },
            valueActions =
              ValueActions(
                edit = { row -> dialog.result?.change { it.editingValue(row, "3") } },
                copy = { done += "copy $it" },
                copyName = { done += "name $it" },
                evaluate = { row: Int? -> done += "evaluate $row" }.takeIf { paused },
                focused = values,
              ) { row, _, _, _ ->
                BasicText("field of ${row.name}")
              },
          )
          menu()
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
   * Enter goes to the field alone, which evaluates, and not to the default button too; ⇧⌘⏎ only
   * adds a watch, Escape closes.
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
      assertEquals(listOf("enter"), done)
      field.performKeyInput {
        withKeyDown(if (IS_MAC) Key.MetaLeft else Key.CtrlLeft) {
          withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) }
        }
      }
      assertEquals(listOf("enter", "watch"), done)
      field.performKeyInput { pressKey(Key.Escape) }
      assertEquals(listOf("enter", "watch", "close"), done)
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
   * Shift with a click selects several rows of the result, and Copy Value gets all of them.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/952
   */
  @Test
  fun severalRowsOfTheResult() {
    fun value(id: Int, parent: Int?, name: String) =
      DebugValue(
        id,
        parent,
        DebugValue.Place.VALUE,
        name,
        listOf(ValueText(name, ValueStyle.PLAIN)),
        raw = name,
      )
    val variables =
      DebugVariables(
        JsonNull,
        rows =
          listOf(value(0, null, "zero"), value(1, null, "one"), value(2, null, "two")).associateBy {
            it.id
          },
        selected = 0,
      )
    dialog = dialog.copy(result = ValueTree(variables) { _, _ -> })
    show {
      waitForIdle()
      onNodeWithText("zero").performClick()
      onNodeWithTag("evaluateDialogResult").performKeyInput {
        keyDown(Key.ShiftLeft)
        pressKey(Key.DirectionDown)
        keyUp(Key.ShiftLeft)
        withKeyDown(if (IS_MAC) Key.MetaLeft else Key.CtrlLeft) { pressKey(Key.C) }
      }
      assertEquals("copy [0, 1]", done.last())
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

  /**
   * In a code fragment Enter is for the text, Ctrl+Enter evaluates, Alt+Down and Alt+Up go through
   * the history, and Alt+M is the way back to an expression.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun theKeysOfACodeFragment() {
    dialog = dialog.copy(editor = "first", mode = EvaluationMode.CODE_FRAGMENT)
    show {
      waitForIdle()
      onNodeWithText("Code fragment:").assertExists()
      assertEquals("first", focused.last())
      val field = onNodeWithTag("evaluateDialogField")
      field.performKeyInput { pressKey(Key.Enter) }
      assertEquals(listOf("enter"), done)
      done.clear()
      field.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Enter) } }
      assertEquals(listOf("evaluate"), done)
      field.performKeyInput {
        withKeyDown(Key.AltLeft) {
          pressKey(Key.DirectionDown)
          pressKey(Key.DirectionDown)
          pressKey(Key.DirectionDown)
          pressKey(Key.DirectionUp)
        }
      }
      assertEquals(listOf("newest", "older", "newest"), replaced)
      field.performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.M) } }
      assertEquals(listOf("evaluate", "switch"), done)
    }
  }

  /**
   * The expand icon of an expression opens it as a code fragment, not in a popup.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun theExpandIconSwitchesTheMode() {
    dialog = dialog.copy(editor = "first")
    show {
      waitForIdle()
      onNodeWithContentDescription("Expand").performClick()
      assertEquals(listOf("switch"), done)
      onNodeWithTag("expandedField").assertDoesNotExist()
    }
  }

  /**
   * Changing the mode while a value's children are on their way doesn't ask for them again: they
   * were in the tree twice.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun changingTheModeLoadsTheResultOnce() {
    var loads = 0
    val tree = ValueTree(DebugVariables(JsonNull).evaluatingInDialog()) { _, _ -> loads++ }
    dialog = dialog.copy(editor = "first", result = tree)
    show {
      waitForIdle()
      dialog = dialog.copy(mode = EvaluationMode.CODE_FRAGMENT)
      waitForIdle()
      onNodeWithText("Code fragment:").assertExists()
      assertEquals(1, loads)
    }
  }

  /**
   * The menu of the variables is there for the result too; F2 opens the field in the row, and the
   * keys don't go to the dialog.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/755
   */
  @Test
  fun theResultHasTheMenuOfAValue() {
    val variables = DebugVariables(JsonNull).evaluatingInDialog()
    val root = variables.rows.getValue(DebugVariables.ROOT)
    val value = root.copy(raw = "3", canBeModified = true, waiting = false)
    dialog = dialog.copy(editor = "first", result = ValueTree(variables.with(value)) { _, _ -> })
    show {
      waitForIdle()
      val row = onNodeWithText("Evaluating…", substring = true)
      row.performMouseInput { rightClick() }
      onNodeWithText("Set Value…").assertExists()
      onNodeWithText("Add to Watches").assertExists()
      onNodeWithText("Copy Value").performClick()
      assertEquals(listOf("copy [0]"), done)
      row.performClick()
      onNodeWithTag("evaluateDialogResult").performKeyInput { pressKey(Key.F2) }
      waitForIdle()
      onNodeWithText("field of result").assertExists()
      assertEquals(listOf("copy [0]"), done)
    }
  }

  /**
   * The menu of a value had no Copy Name and no Evaluate Expression…. Both are off for a row that
   * is no value, and nothing is evaluated while the program runs.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aValuesNameIsCopiedAndItsExpressionEvaluated() {
    val variables = DebugVariables(JsonNull).evaluatingInDialog()
    val message = variables.rows.getValue(DebugVariables.ROOT).copy(waiting = false)
    val valueId = Json.parseToJsonElement("""{"type":"XValueId","uid":41}""")
    fun result(row: DebugValue) = ValueTree(variables.with(row)) { _, _ -> }
    dialog = dialog.copy(editor = "first", result = result(message.copy(container = valueId)))
    show {
      fun choose(entry: String) {
        waitForIdle()
        onNodeWithText("Evaluating…", substring = true).performMouseInput { rightClick() }
        onNodeWithText(entry).performClick()
        waitForIdle()
      }
      choose("Copy Name")
      choose("Evaluate Expression…")
      assertEquals(listOf("name result", "evaluate 0"), done)
      paused = false
      choose("Evaluate Expression…")
      assertEquals(listOf("name result", "evaluate 0"), done)
      onNodeWithText("Copy Name").performClick()
      assertEquals(listOf("name result", "evaluate 0", "name result"), done)
      paused = true
      dialog = dialog.copy(result = result(message))
      choose("Evaluate Expression…")
      onNodeWithText("Copy Name").performClick()
      assertEquals(listOf("name result", "evaluate 0", "name result"), done)
    }
  }

  /**
   * ⌥F8 with the focus in a tree of values took the expression at the editor's caret. It takes the
   * tree's selected value, an empty dialog with none selected, and the editor's with the focus
   * elsewhere.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun theFocusedTreesValueIsEvaluated() {
    val variables = DebugVariables(JsonNull).evaluatingInDialog()
    val tree = ValueTree(variables) { _, _ -> }
    dialog = dialog.copy(editor = "first", result = tree)
    show {
      fun evaluate() {
        waitForIdle()
        values.evaluateOr { done += "editor" }
      }
      fun clickRow() = onNodeWithText("Evaluating…", substring = true).performClick()
      evaluate()
      clickRow()
      evaluate()
      tree.change { it.copy(selected = null) }
      evaluate()
      onNodeWithTag("evaluateDialogField").performClick()
      evaluate()
      clickRow()
      dialog = dialog.copy(result = null)
      evaluate()
      assertEquals(
        listOf("editor", "evaluate 0", "evaluate null", "editor", "editor"),
        done,
      )
    }
  }

  /**
   * Each window keeps its own focus: after another window's tree or editor was used, ⌥F8 took the
   * editor's expression although a tree still had the focus in the window used again.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun theTreeOfTheWindowUsedAgainIsEvaluated() {
    val variables = DebugVariables(JsonNull).evaluatingInDialog()
    dialog = dialog.copy(editor = "first", result = ValueTree(variables) { _, _ -> })
    show {
      fun row() = onNodeWithText("Evaluating…", substring = true)
      waitForIdle()
      row().performClick()
      waitForIdle()
      assertNotNull(windowFocus.evaluateValue)
      // The other window.
      values.evaluate = null
      row().performClick()
      waitForIdle()
      values.evaluateOr { done += "editor" }
      assertEquals(listOf("evaluate 0"), done)
      onNodeWithTag("evaluateDialogField").performClick()
      waitForIdle()
      assertNull(windowFocus.evaluateValue)
    }
  }

  /**
   * An entry of the main menu is for what had the focus before the menu opened: the tree keeps its
   * focus while a menu is there.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun aMenusEvaluateTakesTheTreesValue() {
    val variables = DebugVariables(JsonNull).evaluatingInDialog()
    dialog = dialog.copy(editor = "first", result = ValueTree(variables) { _, _ -> })
    var open by mutableStateOf(false)
    val menu: @Composable () -> Unit = {
      if (open)
        DropDownMenu(
          listOf(MenuItem("From the menu") { values.evaluateOr { done += "editor" } }),
          beside = false,
        ) {
          open = false
        }
    }
    show(menu = menu) {
      waitForIdle()
      onNodeWithText("Evaluating…", substring = true).performClick()
      waitForIdle()
      open = true
      waitForIdle()
      onNodeWithText("From the menu").performClick()
      waitForIdle()
      assertEquals(listOf("evaluate 0"), done)
    }
  }
}
