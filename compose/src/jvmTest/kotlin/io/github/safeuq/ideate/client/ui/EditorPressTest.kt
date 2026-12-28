package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.GutterFill
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.StickyRange
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** A press in the editor while the backend's news make the gutter wider or the text longer. */
class EditorPressTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF26282E)),
      emptyMap(),
    )
  private val carets = mutableListOf<Pair<Int, Int?>>()
  private var file by
    mutableStateOf(
      EditorFile("/Main.java", TEXT, emptyList(), emptyList(), editable = true),
    )
  private val places = EditorPlaces()
  private var actions by mutableStateOf(actions(carets))

  private fun actions(moves: MutableList<Pair<Int, Int?>>) =
    EditorActions(
      type = {},
      key = {},
      moveCaret = { caret, anchor, _ -> moves += caret to anchor },
      undo = {},
      redo = {},
    )

  private fun showEditor(check: ComposeUiTest.() -> Unit) =
    showUi(
      400,
      240,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(400.dp, 240.dp).testTag("editor"),
            backendMenu = { listOf(MenuItem("Paste", id = "\$Paste")) },
            places = places,
          )
        }
      },
      check,
    )

  private fun coverageMark() {
    val fill = GutterFill(0xFF00FF00, 8)
    file = file.copy(highlights = listOf(Highlight(7, 0, 0, 5999, TextStyle(), gutterFill = fill)))
  }

  private fun moreLines() {
    file = file.copy(text = TEXT + "\n".repeat(200))
  }

  private fun ComposeUiTest.pressAt(x: Int, y: Int) =
    onNodeWithTag("editor").performMouseInput {
      moveTo(Offset(x.dp.toPx(), y.dp.toPx()))
      press()
    }

  private fun ComposeUiTest.release() {
    onNodeWithTag("editor").performMouseInput { release() }
    waitForIdle()
  }

  private fun clickDuring(news: () -> Unit) = showEditor {
    pressAt(160, 32)
    news()
    waitForIdle()
    release()
    val (caret, anchor) = carets.single()
    assertEquals(caret, anchor)
    // The editor has the focus: the arrow moves the caret.
    onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionRight) }
    waitForIdle()
    assertEquals(2, carets.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1030
   *
   * The first coverage mark makes the gutter wider. The click it came into did nothing.
   */
  @Test fun aCoverageMarkLeavesTheClick() = clickDuring(::coverageMark)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1030 */
  @Test fun moreLinesLeaveTheClick() = clickDuring(::moreLines)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1030
   *
   * The drag goes on, from where it started.
   */
  @Test
  fun aCoverageMarkLeavesTheDrag() = showEditor {
    pressAt(120, 10)
    onNodeWithTag("editor").performMouseInput { moveTo(Offset(160.dp.toPx(), 10.dp.toPx())) }
    waitForIdle()
    val before = carets.last()
    coverageMark()
    waitForIdle()
    onNodeWithTag("editor").performMouseInput { moveTo(Offset(240.dp.toPx(), 10.dp.toPx())) }
    release()
    val after = carets.last()
    assertEquals(before.second, after.second)
    assertTrue(after.first > before.first, "$before, then $after")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1030
   *
   * A finger's tap and its long press, which opens the menu.
   */
  @Test
  fun aCoverageMarkLeavesTheFinger() = showEditor {
    fun finger(gesture: TouchInjectionScope.() -> Unit) =
      onNodeWithTag("editor").performTouchInput(gesture)
    finger { down(Offset(160.dp.toPx(), 32.dp.toPx())) }
    coverageMark()
    waitForIdle()
    finger { up() }
    waitForIdle()
    assertEquals(1, carets.size)
    file = file.copy(highlights = emptyList())
    waitForIdle()
    finger { down(Offset(160.dp.toPx(), 32.dp.toPx())) }
    coverageMark()
    waitForIdle()
    finger {
      advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
      up()
    }
    waitForIdle()
    onNodeWithText("Paste").assertExists()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1030
   *
   * A diff's side gets new actions with each change; the handlers go on and use the newest ones.
   */
  @Test
  fun aClickUsesTheNewestActions() = showEditor {
    val newest = mutableListOf<Pair<Int, Int?>>()
    pressAt(160, 32)
    actions = actions(newest)
    waitForIdle()
    release()
    assertEquals(listOf(0, 1), listOf(carets.size, newest.size))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1030
   *
   * The pinned line of a scope whose end moves during the click.
   */
  @Test
  fun anEditLeavesTheClickOnAPinnedLine() = showEditor {
    val lines = "line\n".repeat(300)
    file = file.copy(text = lines, stickyRanges = listOf(StickyRange(0, 1_499)))
    waitForIdle()
    runOnIdle { runBlocking { places.of(file.path).listState.scrollToItem(100) } }
    waitForIdle()
    pressAt(160, 10)
    file = file.copy(text = lines + lines, stickyRanges = listOf(StickyRange(0, 2_999)))
    waitForIdle()
    release()
    // Line 1, not one of the lines behind the pinned one.
    assertTrue(carets.single().first < 5, "$carets")
  }

  private companion object {
    const val TEXT = "class Main { int first; int second; }\nclass Other { int a; }\n"
  }
}
