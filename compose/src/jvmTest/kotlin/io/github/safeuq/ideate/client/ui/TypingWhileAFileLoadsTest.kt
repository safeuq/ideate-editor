package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/** Typing right after a start, while the backend's folds and code vision still arrive. */
@OptIn(ExperimentalTestApi::class)
class TypingWhileAFileLoadsTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
      emptyMap(),
    )
  private val places = EditorPlaces()
  private val actions =
    EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {})

  // Lines of 5 characters: line 150 starts at 750.
  private fun opened(path: String) =
    EditorFile(
      path,
      "line\n".repeat(300),
      emptyList(),
      emptyList(),
      editable = true,
      caret = 750,
      caretToShow = 1,
    )

  private var file by mutableStateOf(opened("/Start.java"))

  private fun usages(id: Long, offset: Int) =
    Highlight(id, offset, offset + 1, 0, TextStyle(), codeVision = CodeVisionEntry("usages", "1"))

  private val steps =
    mapOf<String, (EditorFile) -> EditorFile>(
      "letter" to
        { shown ->
          shown.copy(
            text = shown.text.replaceRange(shown.caret, shown.caret, "x"),
            caret = shown.caret + 1,
          )
        },
      "imports fold" to
        { shown ->
          shown.copy(foldRegions = listOf(FoldRegion(1, 10, 259, "...", expanded = false)))
        },
      // In the folded lines, above a line in the view before the caret's, above the caret's.
      "code vision" to
        { shown ->
          shown.copy(highlights = listOf(usages(1, 200), usages(2, 735), usages(3, 750)))
        },
    )

  private fun <T> orders(items: List<T>): List<List<T>> =
    if (items.isEmpty()) listOf(emptyList())
    else items.flatMap { first -> orders(items - first).map { listOf(first) + it } }

  private fun showEditor(check: ComposeUiTest.() -> Unit) =
    showUi(
      600,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.requiredSize(600.dp), places = places)
        }
      },
      check,
    )

  /** [items] in this order, cut into frames in every way: abc, a|bc, ab|c, a|b|c. */
  private fun <T> frames(items: List<T>): List<List<List<T>>> =
    if (items.isEmpty()) listOf(emptyList())
    else
      (1..items.size).flatMap { size ->
        frames(items.drop(size)).map { listOf(items.take(size)) + it }
      }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/712
   *
   * The caret's line stays where it is, whatever comes first or at the same time.
   */
  @Test
  fun theCaretsLineStaysInEveryOrder() {
    val jumps = mutableListOf<String>()
    var tried = 0
    showEditor {
      waitForIdle()
      for (isFocused in listOf(false, true)) {
        if (isFocused) onRoot().performTouchInput { click(Offset(300f, 300f)) }
        for (sequence in orders(steps.keys.toList()).flatMap { frames(it) }.distinct()) {
          file = opened("/File${tried++}.java")
          waitForIdle()
          val top = places.of(file.path).caretRow!!.start
          for (frame in sequence) {
            file = frame.fold(file) { shown, step -> steps.getValue(step)(shown) }
            waitForIdle()
            val now = places.of(file.path).caretRow!!.start
            if (now != top) {
              jumps += "focused $isFocused, $sequence: at $frame from $top to $now"
              break
            }
          }
        }
      }
    }
    assertEquals(48, tried)
    assertEquals("", jumps.joinToString("\n"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/712
   *
   * With the caret above or below the view, the first line in the view stays.
   */
  @Test
  fun theFirstLineStaysWhenTheCaretIsOutOfView() {
    val jumps = mutableListOf<String>()
    var tried = 0
    showEditor {
      for (topBefore in listOf(100, 200)) {
        for (sequence in orders(steps.keys.toList()).flatMap { frames(it) }) {
          file = opened("/File${tried++}.java")
          waitForIdle()
          val list = places.of(file.path).listState
          runOnIdle { runBlocking { list.scrollToItem(topBefore, 7) } }
          waitForIdle()
          for (frame in sequence) {
            file = frame.fold(file) { shown, step -> steps.getValue(step)(shown) }
            waitForIdle()
          }
          val now = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
          if (now != topBefore - 49 to 7) jumps += "$topBefore, $sequence: $now"
        }
      }
    }
    assertEquals(48, tried)
    assertEquals("", jumps.joinToString("\n"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/712
   *
   * A change of the text away from the caret keeps the view too: a file changed on disk.
   */
  @Test
  fun aChangeAwayFromTheCaretKeepsTheView() {
    val folded = listOf(FoldRegion(1, 10, 259, "...", expanded = false))
    val changes =
      mapOf<String, (EditorFile) -> EditorFile>(
        "two lines added above" to
          { shown ->
            shown.copy(text = "1234\n1234\n" + shown.text, caret = shown.caret + 10)
          },
        "two lines removed above" to
          { shown ->
            shown.copy(text = shown.text.drop(10), caret = shown.caret - 10)
          },
        "a fold above gets shorter with the text" to
          { shown ->
            shown.copy(
              text = shown.text.replaceRange(100, 104, "else"),
              foldRegions = folded.map { it.copy(end = 99) },
            )
          },
        "lines added below" to { shown -> shown.copy(text = shown.text + "line\n") },
      )
    showEditor {
      for ((name, change) in changes) {
        val start = opened("/$name")
        file =
          start.copy(
            // Lines that differ from the others, else removing them looks like removing the last.
            text = start.text.replaceRange(0, 10, "1234\n5678\n"),
            foldRegions = folded.takeIf { "fold" in name }.orEmpty(),
          )
        waitForIdle()
        val top = places.of(file.path).caretRow!!.start
        file = change(file)
        waitForIdle()
        assertEquals(top, places.of(file.path).caretRow!!.start, name)
      }
      file = opened("/The caret out of view")
      waitForIdle()
      val list = places.of(file.path).listState
      runOnIdle { runBlocking { list.scrollToItem(200, 7) } }
      waitForIdle()
      file = changes.getValue("two lines added above")(file)
      waitForIdle()
      assertEquals(202 to 7, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/712
   *
   * Redo of an Enter: the backend's caret comes a frame before its text. The view doesn't scroll.
   */
  @Test
  fun aRedoneEnterDoesNotScroll() = showEditor {
    file = opened("/Redo.java").copy(caret = 752)
    waitForIdle()
    val list = places.of(file.path).listState
    val top = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
    file = file.copy(caret = 755)
    waitForIdle()
    file = file.copy(text = file.text.replaceRange(752, 752, "\n  "))
    waitForIdle()
    assertEquals(top, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
  }
}
