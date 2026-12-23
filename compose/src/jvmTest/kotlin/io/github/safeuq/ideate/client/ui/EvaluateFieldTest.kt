package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class EvaluateFieldTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )

  private fun at(document: String) =
    SessionState(
      scheme = scheme,
      evaluateEditor = document,
      embeddedEditors =
        mapOf(document to EditorFile(document, "total", emptyList(), emptyList(), editable = true)),
    )

  /**
   * After a step the field has a new document. The caret stayed in the field, but the session
   * wasn't told of the new document, and what was typed went into the program's source.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theKeysStayWithTheFieldAfterAStep() {
    var state by mutableStateOf(at("first"))
    val focused = mutableListOf<String?>()
    val keys = mutableListOf<EditorKey>()
    val replaced = mutableListOf<Pair<String, String>>()
    val actions =
      EditorActions(
        type = {},
        key = { keys += it },
        moveCaret = { _, _ -> },
        undo = {},
        redo = {},
        focusEmbedded = { focused += it },
      )
    showUi(
      600,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EvaluateField(
            state,
            actions,
            { listOf("index + 1") },
            { key, text -> replaced += key to text },
          ) {}
        }
      },
    ) {
      onNodeWithTag("evaluateField").performMouseInput { click() }
      waitForIdle()
      assertEquals("first", focused.last())
      state = at("second")
      waitForIdle()
      assertEquals("second", focused.last())
      onNodeWithTag("evaluateField").performKeyInput { pressKey(Key.Enter) }
      assertEquals(listOf(EditorKey.ENTER), keys)

      onNodeWithContentDescription("Recent expressions").performMouseInput { click() }
      onNodeWithText("index + 1").performMouseInput { click() }
      waitForIdle()
      assertEquals(listOf("second" to "index + 1"), replaced)
      assertEquals("second", focused.last())
    }
  }

  /**
   * An expression chosen from the list of recent ones, with the focus elsewhere before, left the
   * keys outside the field.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theListOfRecentExpressionsGivesTheFieldTheFocus() {
    val focused = mutableListOf<String?>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _ -> },
        undo = {},
        redo = {},
        focusEmbedded = { focused += it },
      )
    showUi(
      600,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EvaluateField(at("first"), actions, { listOf("index + 1") }, { _, _ -> }) {}
        }
      },
    ) {
      onNodeWithContentDescription("Recent expressions").performMouseInput { click() }
      onNodeWithText("index + 1").performMouseInput { click() }
      waitForIdle()
      assertEquals("first", focused.lastOrNull())
    }
  }

  /**
   * There was no way to add a watch: the field's button and Cmd+Shift+Enter (Ctrl+Shift+Enter) do.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theButtonAndTheShortcutAddAWatch() {
    var added = 0
    val keys = mutableListOf<EditorKey>()
    val actions =
      EditorActions(type = {}, key = { keys += it }, moveCaret = { _, _ -> }, undo = {}, redo = {})
    showUi(
      600,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EvaluateField(at("first"), actions, { emptyList() }, { _, _ -> }) { added++ }
        }
      },
    ) {
      onNodeWithContentDescription("Add to Watches").performMouseInput { click() }
      assertEquals(1, added)
      onNodeWithTag("evaluateField").performMouseInput { click() }
      onNodeWithTag("evaluateField").performKeyInput {
        withKeyDown(if (IS_MAC) Key.MetaLeft else Key.CtrlLeft) {
          withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) }
        }
      }
      assertEquals(2, added)
      assertEquals(emptyList(), keys)
    }
  }
}
