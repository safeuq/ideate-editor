package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The editor's place when its view is built anew: a phone turned, a bottom window shown instead.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/627
 */
@OptIn(ExperimentalTestApi::class)
class TurnedWindowTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
      emptyMap(),
    )
  private val upright = DpSize(411.dp, 850.dp)
  private val sideways = DpSize(850.dp, 411.dp)
  private var size by mutableStateOf(upright)
  private val places = EditorPlaces()
  private var file by mutableStateOf(EditorFile("/A.txt", "", emptyList(), emptyList()))
  private val actions =
    EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {})

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/914
   *
   * A popup with the focus is a window of its own, and the editor under it keeps its Compose focus.
   */
  @Test
  fun theCaretIsDrawnOnlyInAFocusedWindow() {
    var isWindowFocused by mutableStateOf(true)
    file = EditorFile("/A.txt", "line", emptyList(), emptyList(), editable = true, caret = 2)
    showUi(
      400,
      400,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ResizableWindow(DpSize(400.dp, 400.dp), isWindowFocused) {
            EditorView(file, scheme, actions, Modifier.testTag("editor"), places = places)
          }
        }
      },
    ) {
      // Over more than one blink.
      fun isDrawn() =
        (1..15).any {
          mainClock.advanceTimeBy(100)
          val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
          (0 until pixels.width).any { x ->
            (0 until pixels.height).any { y -> pixels[x, y] == Color.Red }
          }
        }
      onNodeWithTag("editor").performMouseInput { click() }
      assertTrue(isDrawn())
      isWindowFocused = false
      waitForIdle()
      assertFalse(isDrawn(), "a popup has the focus")
      isWindowFocused = true
      waitForIdle()
      assertTrue(isDrawn(), "the popup closed")
    }
  }

  /** Two views in turn, as ClientScreen's layouts have; null size: neither is there. */
  private fun showEditor(check: ComposeUiTest.() -> Unit) =
    showUi(
      900,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val view = Modifier.requiredSize(size).testTag("editor")
          Box(Modifier.requiredSize(size)) {
            if (size.width < size.height) EditorView(file, scheme, actions, view, places = places)
            else if (size.width > size.height)
              EditorView(file, scheme, actions, view, places = places)
          }
        }
      },
    ) {
      waitForIdle()
      check()
    }

  private fun ComposeUiTest.turn(to: DpSize) {
    size = to
    waitForIdle()
  }

  private fun ComposeUiTest.scrollTo(row: Int, offset: Int = 0) {
    runOnIdle { runBlocking { places.of(file.path).listState.scrollToItem(row, offset) } }
    waitForIdle()
  }

  private val top
    get() =
      places.of(file.path).listState.run { firstVisibleItemIndex to firstVisibleItemScrollOffset }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/627 — a caret put there by navigation. */
  @Test
  fun aTurnKeepsTheTopLine() {
    file =
      EditorFile(
        "/A.txt",
        "line\n".repeat(300),
        emptyList(),
        emptyList(),
        editable = true,
        caret = 500,
        caretToShow = 1,
      )
    showEditor {
      assertTrue(top.first in 60..100, "the navigation's caret is centred: $top")
      scrollTo(200, 7)
      turn(sideways)
      assertEquals(200 to 7, top)
      turn(upright)
      assertEquals(200 to 7, top)
      // Away and back, as the bottom windows of an upright phone; then the next navigation.
      turn(DpSize(0.dp, 0.dp))
      turn(upright)
      assertEquals(200 to 7, top)
      file = file.copy(caret = 50, caretToShow = 2)
      waitForIdle()
      assertEquals(0, top.first)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/627 — the rows are other ones then. */
  @Test
  fun aTurnKeepsTheTopTextOfAWrappedFile() {
    file =
      EditorFile(
        "/notes.md",
        ("word ".repeat(100) + "\n").repeat(60),
        emptyList(),
        emptyList(),
        editable = true,
        caretToShow = 1,
      )
    showEditor {
      val upright = checkNotNull(places.of(file.path).rows).visual
      scrollTo(upright.rowCount * 3 / 4)
      val start = upright.row(top.first).start
      turn(sideways)
      val turned = checkNotNull(places.of(file.path).rows).visual
      assertTrue(turned.rowCount < upright.rowCount, "wider rows")
      assertEquals(turned.visualRowOf(start), top.first)
      turn(this@TurnedWindowTest.upright)
      // The first text of the wide row, which may be a row above.
      val back = upright.row(top.first)
      assertTrue(back.start <= start && start - back.start < 200, "$start in ${back.start}")
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/627 — the last tab's place is its own. */
  @Test
  fun anotherTabAndBackKeepsThePlace() {
    val first =
      EditorFile("/A.txt", "line\n".repeat(300), emptyList(), emptyList(), caretToShow = 1)
    file = first
    showEditor {
      scrollTo(150)
      file = first.copy(path = "/B.txt")
      waitForIdle()
      file = first
      waitForIdle()
      assertEquals(150, top.first)
      // Closed and opened again it is a new view.
      places.keep(setOf("/B.txt"))
      assertEquals(0, top.first)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/627 — the caret is followed when it moves
   * and when the soft keyboard covers it, not when only the focus or the height changes.
   */
  @Test
  fun onlyAMovedOrACoveredCaretIsFollowed() {
    val text = "line\n".repeat(300)
    file = EditorFile("/A.txt", text, emptyList(), emptyList(), editable = true, caret = 25)
    showEditor {
      scrollTo(200)
      onNodeWithTag("editor").performMouseInput { click(center) }
      waitForIdle()
      assertEquals(200, top.first, "the focus")
      turn(DpSize(411.dp, 500.dp))
      assertEquals(200, top.first, "a shorter view")
      turn(upright)
      file = file.copy(caret = 220 * 5)
      waitForIdle()
      assertEquals(200, top.first, "a caret in view")
      turn(DpSize(411.dp, 420.dp))
      assertTrue(top.first in 201..220, "the keyboard over the caret: $top")
      file = file.copy(caret = 25)
      waitForIdle()
      assertEquals(4, top.first, "the caret moved, a line above it stays visible (issue 979)")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/699 — in a focused editor without soft
   * wraps (not a text file) the rule that keeps the caret in view undid the centring, and went a
   * view too far back from the last line.
   */
  @Test
  fun aFarCaretIsCentredOrInView() {
    val text = "line\n".repeat(300)
    file = EditorFile("/A.java", text, emptyList(), emptyList(), editable = true, caret = 25)
    showEditor {
      onNodeWithTag("editor").performMouseInput { click(center) }
      waitForIdle()
      fun shown() = places.of(file.path).listState.layoutInfo.visibleItemsInfo.map { it.index }
      // The backend's jump to line 151.
      file = file.copy(caret = 750, caretToShow = 1)
      waitForIdle()
      val rows = shown()
      assertTrue(150 - rows.first() in rows.size / 2 - 2..rows.size / 2 + 2, "centred: $rows")
      // The caret alone, as Move Caret to Text Start and End put it.
      file = file.copy(caret = 0)
      waitForIdle()
      assertEquals(0, top.first)
      file = file.copy(caret = text.length)
      waitForIdle()
      assertTrue(300 in shown(), "the last line: ${shown()}")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/915
   *
   * On a phone held sideways the soft keyboard slides over the whole view and back. The caret's
   * line was in view before, so it's in view after, also when the caret moves meanwhile.
   */
  @Test
  fun theCaretsLineIsInViewAfterTheKeyboardCloses() {
    val slide = listOf(250, 30, 10, 0, 10, 30, 250, 400)
    for (movedAt in listOf(null) + slide.indices) {
      var height by mutableStateOf(400)
      val places = EditorPlaces()
      val text = "line\n".repeat(300)
      file = EditorFile("/A.txt", text, emptyList(), emptyList(), editable = true, caret = 110 * 5)
      showUi(
        900,
        900,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            val view = Modifier.requiredSize(800.dp, height.dp).testTag("editor")
            EditorView(file, scheme, actions, view, places = places)
          }
        },
      ) {
        val list = places.of(file.path).listState
        runOnIdle { runBlocking { list.scrollToItem(100) } }
        onNodeWithTag("editor").performMouseInput { click() }
        waitForIdle()
        slide.forEachIndexed { index, next ->
          height = next
          waitForIdle()
          if (index == movedAt) file = file.copy(caret = 111 * 5)
          waitForIdle()
        }
        val row = if (movedAt == null) 110 else 111
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == row }
        assertTrue(item != null && item.offset >= 0, "moved at $movedAt: $item")
      }
    }
  }
}
