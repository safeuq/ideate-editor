package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** Swipes over a list the backend painted, whose rows are chosen by the press alone. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class LuxLateSwipeTest {
  /** The presses sent for four swipes of 200 ms, whose first move is handled [late] ms after. */
  private fun pressesOfFourSwipes(late: Long, holdMillis: Long = 0): Int {
    val sent = mutableListOf<LxEvent>()
    val dialog = LuxDialog(1, true, false, false, "Add New Configuration", 300, 400)
    showUi(
      300,
      400,
      { Box(Modifier.size(300.dp, 400.dp).luxPointer(dialog, 1f, { sent += it }, focus = null)) },
    ) {
      val scene = (this as SkikoComposeUiTest).scene
      fun finger(type: PointerEventType, y: Float, at: Long) =
        scene.sendPointerEvent(type, Offset(100f, y), timeMillis = at, type = PointerType.Touch)
      repeat(4) { swipe ->
        val start = 10_000L + swipe * 1_800
        finger(PointerEventType.Press, 340f, start)
        mainClock.advanceTimeBy(16 + holdMillis + late)
        (1..12).forEach { step ->
          finger(PointerEventType.Move, 340f - 22 * step, start + holdMillis + 16L * step)
          mainClock.advanceTimeBy(16)
        }
        finger(PointerEventType.Release, 76f, start + holdMillis + 200)
        mainClock.advanceTimeBy(1_500)
      }
      waitForIdle()
    }
    return sent.count { it is LxMouseEvent && it.type == LxMouseEventType.Pressed }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/894
   *
   * The same four swipes on a device that isn't busy.
   */
  @Test fun swipesOnTimePressNothing() = assertEquals(0, pressesOfFourSwipes(late = 0))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/894
   *
   * The finger moved after 16 ms, but a busy device handled that after the long press was due: the
   * press went out, and IntelliJ's `TreePopupImpl` chooses a row by the press alone.
   */
  @Test fun swipesHandledLatePressNothing() = assertEquals(0, pressesOfFourSwipes(late = 500))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/894
   *
   * The left press and the right click of each long press.
   */
  @Test
  fun aFingerHeldStillIsStillALongPress() =
    assertEquals(4 * 2, pressesOfFourSwipes(late = 0, holdMillis = 600))

  /**
   * What a finger's [steps] (type, y, millis from the start) send over a list; see [luxPointer].
   */
  private fun sentFor(
    vararg steps: Triple<PointerEventType, Float, Long>,
  ): List<LxEvent> {
    val sent = mutableListOf<LxEvent>()
    val dialog = LuxDialog(1, true, false, false, "Add New Configuration", 300, 400)
    showUi(
      300,
      400,
      { Box(Modifier.size(300.dp, 400.dp).luxPointer(dialog, 1f, { sent += it }, focus = null)) },
    ) {
      val scene = (this as SkikoComposeUiTest).scene
      var last = 0L
      steps.forEach { (type, y, at) ->
        mainClock.advanceTimeBy(at - last)
        last = at
        scene.sendPointerEvent(
          type,
          Offset(100f, y),
          timeMillis = 10_000L + at,
          type = PointerType.Touch,
        )
      }
      mainClock.advanceTimeBy(1_500)
      waitForIdle()
    }
    return sent
  }

  private fun List<LxEvent>.mouse(type: LxMouseEventType) = count {
    it is LxMouseEvent && it.type == type
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/894
   *
   * A quick swipe can come as a press and a release far from it, without a move. The long press
   * went out 0.4 s after the finger had left, and chose a row.
   */
  @Test
  fun aSwipeWithoutAMovePressesNothing() =
    assertEquals(
      0,
      sentFor(
          Triple(PointerEventType.Press, 340f, 0),
          Triple(PointerEventType.Release, 76f, 90),
        )
        .mouse(LxMouseEventType.Pressed),
    )
}
