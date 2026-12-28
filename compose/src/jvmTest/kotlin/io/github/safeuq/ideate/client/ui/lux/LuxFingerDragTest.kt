package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.LxCursor
import com.jetbrains.rd.ide.model.LxCustomCursor
import com.jetbrains.rd.ide.model.LxDefaultCursor
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxMouseWheelEvent
import com.jetbrains.rd.ide.model.LxRoundRectShape
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import java.awt.Cursor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the backend gets for a finger's drag over something it painted. */
class LuxFingerDragTest {
  private val sent = mutableListOf<LxEvent>()

  /** From (100, 100): 40 up and 20 to the left, in 400 ms unless [stepMillis] says less. */
  private fun TouchInjectionScope.drag(stepMillis: Long) {
    down(Offset(100f, 100f) * density)
    repeat(4) { moveBy(Offset(-5f, -10f) * density, stepMillis) }
    up()
  }

  private fun fingerDrag(
    cursor: LxCursor?,
    stepMillis: Long = 100,
    thumb: Rect? = null,
    isDiagram: Boolean = false,
  ) {
    val dialog = LuxDialog(1, true, false, false, "Merge", 300, 200)
    dialog.cursor = cursor
    dialog.scrollsByWheelOnly = isDiagram
    if (thumb != null)
      dialog.handles.filled(LxRoundRectShape(0.0, 0.0, 7.0, 90.0, 7.0, 7.0), thumb, null, 0.5f)
    showUi(
      300,
      200,
      {
        Box(
          Modifier.size(300.dp, 200.dp).luxPointer(dialog, 1f, { sent += it }, focus = null),
        )
      },
    ) {
      onRoot().performTouchInput { drag(stepMillis) }
      waitForIdle()
    }
  }

  /** The events without the hover before the press and the exit after it. */
  private fun buttons() =
    sent.filterIsInstance<LxMouseEvent>().mapNotNull {
      "${it.type} ${it.x},${it.y}"
        .takeUnless { text ->
          text.startsWith("Entered") || text.startsWith("Moved") || text.startsWith("Exited")
        }
    }

  private fun wheels() = sent.filterIsInstance<LxMouseWheelEvent>()

  private fun scrolled(modifiers: Int) =
    wheels().filter { it.scrollType == 3 && it.modifiers == modifiers }.sumOf { it.wheelRotation }

  private fun assertScrolled() {
    assertEquals(emptyList(), buttons(), "no press: it would move the caret and open the keyboard")
    assertEquals(40 to 20, scrolled(0) to scrolled(64), "down and right, in pixels")
    assertEquals(setOf(100 to 100), wheels().map { it.x to it.y }.toSet(), "where it started")
    assertEquals(listOf(2, 2), wheels().take(2).map { it.scrollType }, "TouchScrollUtil.isBegin")
    assertEquals(listOf(4, 4), wheels().takeLast(2).map { it.scrollType }, "TouchScrollUtil.isEnd")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * The three texts of the backend's merge window didn't scroll by finger: a drag set the caret.
   */
  @Test
  fun aFingerScrollsText() {
    fingerDrag(LxDefaultCursor(Cursor.TEXT_CURSOR))
    assertScrolled()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * The text pointer of a dark theme is a picture.
   */
  @Test
  fun aFingerScrollsTextInADarkTheme() {
    fingerDrag(LxCustomCursor(7))
    assertScrolled()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * A list and the line numbers have the plain pointer. In a dialog a drag there selected lines
   * (issue 780).
   */
  @Test
  fun aFingerScrollsAListAndLineNumbers() {
    fingerDrag(LxDefaultCursor(Cursor.DEFAULT_CURSOR))
    assertScrolled()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1076
   *
   * A diagram didn't move under a finger: its canvas takes the turns of a mouse wheel, 20 pixels
   * each. The way of 10 pixels waits for the next 10.
   */
  @Test
  fun aFingerScrollsADiagramAsAWheel() {
    fingerDrag(LxDefaultCursor(Cursor.DEFAULT_CURSOR), stepMillis = 10, isDiagram = true)
    assertEquals(emptyList(), buttons())
    assertEquals(
      listOf(Triple(0, 1, 0), Triple(0, 1, 0), Triple(0, 1, 64)),
      wheels().map { Triple(it.scrollType, it.wheelRotation, it.modifiers) },
    )
    assertEquals(setOf(100 to 100), wheels().map { it.x to it.y }.toSet(), "where it started")
  }

  /** The step the backend throws the text by when the finger leaves: down, then right. */
  private fun lastSteps() =
    listOf(0, 64).map { modifiers ->
      wheels().last { it.scrollType == 3 && it.modifiers == modifiers }.wheelRotation
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * A slow drag of 100 pixels threw the text 735 pixels: `TouchScroll` takes the last step times
   * 40, and that step was long because it came late.
   */
  @Test
  fun aSlowFingerDoesNotThrowTheText() {
    fingerDrag(LxDefaultCursor(Cursor.TEXT_CURSOR))
    assertTrue(lastSteps().all { it in -2..2 }, "below the fling's 3 pixels: ${lastSteps()}")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * 10 pixels up and 5 to the left in 10 ms are 17 and 8 in 1/60 s.
   */
  @Test
  fun aFastFingerThrowsTheTextByItsSpeed() {
    fingerDrag(LxDefaultCursor(Cursor.TEXT_CURSOR), stepMillis = 10)
    val (down, right) = lastSteps()
    assertTrue(down in 15..18 && right in 7..9, "$down down, $right right")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * A fast swipe of 100 pixels moved the text 64: the way since the last move came with the lift.
   */
  @Test
  fun theTextFollowsToWhereTheFingerLeaves() {
    val dialog = LuxDialog(1, true, false, false, "Merge", 300, 200)
    dialog.cursor = LxDefaultCursor(Cursor.TEXT_CURSOR)
    showUi(
      300,
      200,
      { Box(Modifier.size(300.dp, 200.dp).luxPointer(dialog, 1f, { sent += it }, focus = null)) },
    ) {
      onRoot().performTouchInput {
        down(Offset(100f, 100f) * density)
        moveBy(Offset(0f, -20f) * density, 100)
        updatePointerBy(0, Offset(0f, -30f) * density)
        advanceEventTime(100)
        up()
      }
      waitForIdle()
      assertEquals(50, scrolled(0), "20 by the move and 30 by the lift")
    }
  }

  private val realDrag =
    listOf(
      "Pressed 100,100",
      "Dragged -5,-10",
      "Dragged -10,-20",
      "Dragged -15,-30",
      "Dragged -20,-40",
      "Released 80,60",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * A thumb in a dialog didn't follow the finger: the backend got moves, not drags.
   */
  @Test
  fun aFingerDragsAThumb() {
    fingerDrag(LxDefaultCursor(Cursor.DEFAULT_CURSOR), thumb = Rect(97f, 60f, 104f, 150f))
    assertEquals(realDrag, buttons())
    assertEquals(emptyList(), wheels())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * A splitter shows its own pointer, so its drag starts at once.
   */
  @Test
  fun aFingerDragsADivider() {
    fingerDrag(LxDefaultCursor(Cursor.E_RESIZE_CURSOR))
    assertEquals(realDrag, buttons())
    assertEquals(emptyList(), wheels())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * `LuxEventSynchronizer.mouseDragged`: relative to the press.
   */
  @Test
  fun aMouseDragsOverText() {
    val dialog = LuxDialog(1, true, false, false, "Merge", 300, 200)
    dialog.cursor = LxDefaultCursor(Cursor.TEXT_CURSOR)
    showUi(
      300,
      200,
      {
        Box(Modifier.size(300.dp, 200.dp).luxPointer(dialog, 1f, { sent += it }, focus = null))
      },
    ) {
      onRoot().performMouseInput {
        moveTo(Offset(100f, 100f) * density)
        press()
        moveTo(Offset(130f, 90f) * density)
        release()
      }
      waitForIdle()
      assertEquals(listOf("Pressed 100,100", "Dragged 30,-10", "Released 130,90"), buttons())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/698
   *
   * A dialog taller than its room, e.g. over the soft keyboard, pans under the finger; a text in it
   * doesn't scroll as well, and nothing is pressed.
   */
  @Test
  fun aPanOfTheDialogPressesAndScrollsNothing() {
    val dialog = LuxDialog(1, true, false, false, "Merge", 300, 400)
    val scroll = ScrollState(0)
    dialog.cursor = LxDefaultCursor(Cursor.TEXT_CURSOR)
    showUi(
      300,
      200,
      {
        Box(Modifier.size(300.dp, 200.dp).verticalScroll(scroll)) {
          Box(Modifier.size(300.dp, 400.dp).luxPointer(dialog, 1f, { sent += it }, focus = null))
        }
      },
    ) {
      onRoot().performTouchInput {
        down(Offset(100f, 150f) * density)
        repeat(10) { moveBy(Offset(-6f, -7f) * density, 50) }
      }
      waitForIdle()
      assertTrue(scroll.value > 0, "the dialog pans")
      val scrolledBefore = wheels().size
      onRoot().performTouchInput {
        repeat(3) { moveBy(Offset(0f, -7f) * density, 50) }
        up()
      }
      waitForIdle()
      assertEquals(scrolledBefore, wheels().size, "the text stays still while the dialog pans")
      assertEquals(emptyList(), buttons())
      assertEquals(LxMouseEventType.Exited, sent.filterIsInstance<LxMouseEvent>().last().type)
    }
  }
}
