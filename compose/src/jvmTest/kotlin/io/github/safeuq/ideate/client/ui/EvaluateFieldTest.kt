package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DebugWatch
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorKey
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.InlineWatchField
import io.github.safeuq.ideate.client.session.RecentExpression
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.WatchPlace
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalTestApi::class)
class EvaluateFieldTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )

  private fun at(document: String, text: String = "total") =
    SessionState(
      scheme = scheme,
      evaluateEditor = document,
      embeddedEditors =
        mapOf(document to EditorFile(document, text, emptyList(), emptyList(), editable = true)),
    )

  /**
   * Evaluate Expression… opens the field with the focus in it; a pause alone doesn't.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/747
   */
  @Test
  fun evaluateExpressionPutsTheFocusIntoTheField() {
    var state by mutableStateOf(at("first"))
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
          EvaluateField(state, actions, { emptyList() }, { _, _ -> }) {}
        }
      },
    ) {
      waitForIdle()
      assertEquals(emptyList(), focused.filterNotNull())
      state = at("second").copy(evaluateFocus = "second")
      waitForIdle()
      assertEquals("second", focused.last())
    }
  }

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

  /**
   * The field in a watch's row takes the keys at once. Escape cancels it, a pick from the list of
   * recent expressions ends it like Enter, and the focus that goes elsewhere keeps what was typed.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aWatchsFieldEndsWithTheFocusOrEscape() {
    val focused = mutableListOf<String?>()
    val ends = mutableListOf<String>()
    val elsewhere = FocusRequester()
    var state by mutableStateOf(at("first").copy(evaluateEditor = null, watchEditor = "first"))
    val actions =
      EditorActions(
        type = {},
        key = { ends += it.name },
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
          Box(Modifier.fillMaxSize())
          Box(Modifier.size(9.dp).focusRequester(elsewhere).focusable())
          WatchField(
            state,
            actions,
            { listOf("index + 1") },
            { _, text -> ends += text },
            400.dp,
            Modifier.offset(20.dp, 40.dp),
            onLeave = { ends += "left" },
            onCancel = { ends += "cancelled" },
            onGone = { ends += "gone" },
          )
        }
      },
    ) {
      waitForIdle()
      assertEquals("first", focused.last())
      onNodeWithTag("watchField").performKeyInput { pressKey(Key.Enter) }
      assertEquals(listOf("ENTER"), ends)
      onNodeWithContentDescription("Recent expressions").performMouseInput { click() }
      onNodeWithText("index + 1").performMouseInput { click() }
      waitForIdle()
      assertEquals(listOf("ENTER", "index + 1", "ENTER"), ends)
      onNodeWithTag("watchField").performKeyInput { pressKey(Key.Escape) }
      assertEquals("cancelled", ends.last())
      elsewhere.requestFocus()
      waitForIdle()
      assertEquals("left", ends.last())
      assertEquals(5, ends.size)

      // A step takes the field away: nothing is kept, and the tree gets the keys.
      onNodeWithTag("watchField").performMouseInput { click() }
      waitForIdle()
      ends.clear()
      state = state.copy(watchEditor = null)
      waitForIdle()
      assertEquals(listOf("gone"), ends)
    }
  }

  /**
   * Enter and a click elsewhere finish the edit of an inline watch; with Escape and the field gone
   * with the program or the connection the old one stays.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun anEditedInlineWatchStaysUnlessTheEditIsFinished() {
    val place = WatchPlace("/A.java", 1)
    val edited =
      InlineWatchField("1", place, replaced = DebugWatch(RecentExpression("a"), place = place))
    val ends = mutableListOf<String>()
    val elsewhere = FocusRequester()
    val state = at("first").copy(evaluateEditor = null, watchEditor = "first")
    var field by mutableStateOf<InlineWatchField?>(edited)
    val actions = EditorActions(type = {}, key = {}, moveCaret = { _, _ -> }, undo = {}, redo = {})
    showUi(
      600,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.size(9.dp).focusRequester(elsewhere).focusable())
          field?.let {
            InlineWatchFieldEditor(
              it,
              state,
              actions,
              { emptyList() },
              { _, _ -> },
              onShown = {},
              onFinish = { isLeft -> ends += "finished $isLeft" },
              onClose = { ends += "closed" },
              300.dp,
            )
          }
        }
      },
    ) {
      waitForIdle()
      onNodeWithTag("watchField").performKeyInput { pressKey(Key.Escape) }
      assertEquals(listOf("closed"), ends)
      elsewhere.requestFocus()
      waitForIdle()
      assertEquals(listOf("closed", "finished true"), ends)
      onNodeWithTag("watchField").performMouseInput { click() }
      waitForIdle()
      ends.clear()
      field = null
      waitForIdle()
      assertEquals(listOf("closed"), ends)
    }
  }

  /**
   * A click on the watch that was selected before edits it; a double click and the click that
   * brought the focus don't.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun onlyASingleLaterClickEditsAWatch() = runTest {
    val edited = mutableListOf<Int>()
    val clicks = WatchClicks(this) { edited += it }
    clicks.interval = 300
    clicks.quiet()
    clicks.click(1)
    delay(400)
    clicks.click(2)
    delay(100)
    clicks.click(2)
    delay(400)
    clicks.click(3)
    delay(100)
    clicks.cancel()
    delay(400)
    assertEquals(emptyList(), edited)
    clicks.click(4)
    delay(400)
    assertEquals(listOf(4), edited)
  }

  /**
   * On a phone's width the hint of the empty field went on in a second line, cut in half by the
   * field's edge. It is one line, as in a wide field.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/733
   */
  @Test
  fun theHintIsOneLine() {
    val actions = EditorActions(type = {}, key = {}, moveCaret = { _, _ -> }, undo = {}, redo = {})
    fun lowestDrawnRow(width: Int): Int {
      var row = -1
      showUi(
        width,
        100,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            EvaluateField(at("first", text = ""), actions, { emptyList() }, { _, _ -> }) {}
          }
        },
      ) {
        val pixels = onNodeWithTag("evaluateField").captureToImage().toPixelMap()
        row =
          (0 until pixels.height).last { y ->
            (0 until 100).any { x -> pixels[x, y] != pixels[0, y] }
          }
      }
      return row
    }
    val oneLine = lowestDrawnRow(1200)
    val narrow = lowestDrawnRow(300)
    assertTrue(narrow <= oneLine, "Drawn down to row $narrow, one line ends at $oneLine")
  }
}
