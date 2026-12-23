package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.UiDensity
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ToolWindowDragTest {
  private val density = Islands.density

  @BeforeTest
  fun normalSize() {
    Islands.density = UiDensity.NORMAL
  }

  @AfterTest
  fun sizeBack() {
    Islands.density = density
  }

  private fun window(title: String, place: Place) =
    ToolWindow(title, title, "expui/toolwindows/commit.svg", place)

  private val project = window("Project", Place.LEFT_TOP)
  private val commit = window("Commit", Place.LEFT_TOP)
  private val versionControl = window("Version Control", Place.BOTTOM_LEFT)
  private val terminal = window("Terminal", Place.BOTTOM_LEFT)

  private var systemTakesTouch = false
  private val clicks = mutableListOf<ToolWindow>()
  private val hidden = mutableListOf<ToolWindow>()
  private val moreDrops = mutableListOf<Side>()
  private val drops = mutableListOf<Pair<ToolWindow, ToolWindowDrop>>()

  /** A 400 high left bar: Project 1..41, Commit 41..81; Terminal 320..360, Version Control 360. */
  private fun bar(
    more: List<ToolWindow> = emptyList(),
    overlay: Boolean = true,
    check: ComposeUiTest.(ToolWindowDrag) -> Unit,
  ) {
    val buttons =
      ToolWindowButtons(
        mapOf(
          Place.LEFT_TOP to listOf(project, commit),
          Place.BOTTOM_LEFT to listOf(versionControl, terminal),
        ),
        more,
      )
    val drag = ToolWindowDrag()
    drag.buttons = buttons
    drag.onDrop = { window, drop -> drops += window to drop }
    drag.onMoreDrop = { moreDrops += it }
    drag.width = 600f
    drag.menuEntries = { window ->
      if (window == null) moreButtonMenu(Side.LEFT) { moreDrops += it }
      else buttonMenu(window.place, onHide = { hidden += window }, onMove = {})
    }
    showUi(
      600,
      400,
      {
        // The whole window takes the mouse, also with no drag shown.
        Box(Modifier.fillMaxSize())
        ToolWindowBar(
          buttons,
          open = emptySet(),
          onClick = { clicks += it },
          vertical = true,
          windowFocused = true,
          Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (systemTakesTouch) event.changes.forEach { it.consume() }
              }
            }
          },
          top = listOf(Place.LEFT_TOP, Place.LEFT_BOTTOM),
          foot = listOf(Place.BOTTOM_LEFT),
          drag = drag,
        )
        // The header of Commit's open window, at 100..300.
        Box(Modifier.offset(100.dp).size(200.dp, 40.dp).dragsWindow(drag, commit))
        if (overlay) ToolWindowDragOverlay(drag)
      },
    ) {
      check(drag)
    }
  }

  /** The window itself; a button's tooltip is a second root. */
  private fun ComposeUiTest.screen() = onAllNodes(isRoot())[0]

  private fun ComposeUiTest.dragTo(from: Offset, to: Offset, release: Boolean = true) {
    screen().performMouseInput {
      moveTo(from)
      press()
      moveTo(from + Offset(0f, 10f))
      moveTo(to)
      if (release) release()
    }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * A button dragged with the mouse lands where it is let go, and that is no click. The foot is
   * drawn reversed: between Terminal and Version Control is in front of Terminal in the order.
   */
  @Test
  fun aDraggedButtonLandsWhereItIsLetGo() = bar {
    dragTo(Offset(20f, 20f), Offset(20f, 355f))
    assertEquals(listOf(project to ToolWindowDrop(Place.BOTTOM_LEFT, terminal, 1)), drops.toList())
    dragTo(Offset(20f, 380f), Offset(20f, 10f))
    assertEquals(versionControl to ToolWindowDrop(Place.LEFT_TOP, project, 0), drops.last())
    assertEquals(emptyList(), clicks.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * Let go outside every target the button goes back, and so it does when the drag is cancelled
   * (Escape). A press that hardly moves stays a click.
   */
  @Test
  fun aButtonGoesBackWithoutATarget() = bar { drag ->
    dragTo(Offset(20f, 20f), Offset(400f, 200f), release = false)
    assertEquals(project, drag.window)
    onAllNodesWithContentDescription("Project").fetchSemanticsNodes().let {
      assertEquals(0, it.size, "the dragged button is off the bar")
    }
    screen().performMouseInput { release() }
    waitForIdle()
    assertEquals(null, drag.window)

    dragTo(Offset(20f, 20f), Offset(20f, 355f), release = false)
    runOnIdle { drag.cancel() }
    screen().performMouseInput { release() }
    waitForIdle()
    assertEquals(emptyList(), drops.toList())
    assertEquals(emptyList(), clicks.toList())

    screen().performMouseInput {
      moveTo(Offset(20f, 20f))
      press()
      moveTo(Offset(22f, 23f))
      release()
    }
    waitForIdle()
    assertEquals(listOf(project), clicks.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * During the drag: the gap, the dashed box of the empty lower half, the target's area, the
   * button's picture and "Move To Left Bottom".
   */
  @Test
  fun theDragShowsWhereTheButtonLands() = bar { drag ->
    drag.panes = Rect(41f, 0f, 600f, 400f)
    dragTo(Offset(20f, 20f), Offset(30f, 75f), release = false)
    assertScreenshot("tool-window-drag", screen())
    screen().performMouseInput { release() }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * A window is dragged by its header too. Let go on its own place it keeps its spot among the
   * buttons: here Commit is still the last of Left Top, and Project's would stay in front of it.
   */
  @Test
  fun aWindowIsDraggedByItsHeader() = bar { drag ->
    dragTo(Offset(200f, 20f), Offset(20f, 390f))
    // The lowest one is the first in the order.
    assertEquals(commit to ToolWindowDrop(Place.BOTTOM_LEFT, versionControl, 2), drops.last())

    drag.panes = Rect(41f, 0f, 600f, 400f)
    dragTo(Offset(200f, 20f), Offset(200f, 40f))
    assertEquals(commit to ToolWindowDrop(Place.LEFT_TOP, null, 1), drops.last())
    dragTo(Offset(20f, 20f), Offset(200f, 40f))
    assertEquals(project to ToolWindowDrop(Place.LEFT_TOP, commit, 0), drops.last())
    // The panes' bottom area: last in the order is the highest at the foot.
    dragTo(Offset(200f, 20f), Offset(200f, 390f))
    assertEquals(commit to ToolWindowDrop(Place.LEFT_BOTTOM, null, 0), drops.last())
    dragTo(Offset(200f, 20f), Offset(400f, 390f))
    assertEquals(commit to ToolWindowDrop(Place.BOTTOM_RIGHT, null, 0), drops.last())
    dragTo(Offset(20f, 380f), Offset(200f, 390f))
    assertEquals(versionControl to ToolWindowDrop(Place.BOTTOM_LEFT, terminal, 1), drops.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * Over the panes the gap opens on the bar too: with Project over its own area, Commit stays where
   * it was and doesn't move up.
   */
  @Test
  fun theGapOpensForThePanesToo() = bar { drag ->
    drag.panes = Rect(41f, 0f, 600f, 400f)
    val commitTop = onNodeWithContentDescription("Commit").getUnclippedBoundsInRoot().top
    dragTo(Offset(20f, 20f), Offset(200f, 60f), release = false)
    assertEquals(
      commitTop,
      onNodeWithContentDescription("Commit").getUnclippedBoundsInRoot().top,
    )
    screen().performMouseInput { release() }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * ⋯ goes to the bar of the half it is let go in; in its own half nothing changes.
   */
  @Test
  fun theMoreButtonGoesToTheOtherBar() =
    bar(more = listOf(window("Database", Place.RIGHT_TOP))) {
      dragTo(Offset(20f, 100f), Offset(200f, 200f))
      assertEquals(emptyList(), moreDrops.toList())
      dragTo(Offset(20f, 100f), Offset(400f, 200f))
      assertEquals(listOf(Side.RIGHT), moreDrops.toList())
      assertEquals(emptyList(), drops.toList())
    }

  /** A finger held on the bar's button at [at] until its menu opens. */
  private fun ComposeUiTest.longPress(at: Offset) {
    screen().performTouchInput {
      down(at)
      advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
      move()
    }
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * A right click opens the button's menu, and ⋯'s, which moves it to the other bar.
   */
  @Test
  fun aRightClickOpensTheMenuOfTheButton() =
    bar(more = listOf(window("Database", Place.RIGHT_TOP))) { drag ->
      screen().performMouseInput { rightClick(Offset(20f, 60f)) }
      waitForIdle()
      assertEquals(commit, drag.menu?.window)
      onNodeWithText("Move To").assertExists()
      onNodeWithText("Hide").performClick()
      waitForIdle()
      assertEquals(listOf(commit), hidden.toList())
      assertEquals(null, drag.menu)

      screen().performMouseInput { rightClick(Offset(20f, 100f)) }
      waitForIdle()
      onNodeWithText("Move to Right Side").performClick()
      waitForIdle()
      assertEquals(listOf(Side.RIGHT), moreDrops.toList())
      assertEquals(emptyList(), clicks.toList())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * A finger: a long press opens the menu, and moving on closes it and drags the button. Lifted
   * without moving the menu stays. A tap is still a click.
   */
  @Test
  fun aLongPressOpensTheMenuAndMovingOnDrags() =
    bar(overlay = false) { drag ->
      longPress(Offset(20f, 20f))
      assertEquals(ButtonMenu(project, null), drag.menu)
      screen().performTouchInput { up() }
      waitForIdle()
      assertEquals(ButtonMenu(project, null), drag.menu)
      runOnIdle { drag.menu = null }

      longPress(Offset(20f, 20f))
      screen().performTouchInput { moveTo(Offset(20f, 355f)) }
      waitForIdle()
      assertEquals(null, drag.menu)
      assertEquals(project, drag.window)
      screen().performTouchInput { up() }
      waitForIdle()
      assertEquals(
        listOf(project to ToolWindowDrop(Place.BOTTOM_LEFT, terminal, 1)),
        drops.toList(),
      )
      assertEquals(emptyList(), clicks.toList())

      screen().performTouchInput { click(Offset(20f, 60f)) }
      waitForIdle()
      assertEquals(listOf(commit), clicks.toList())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * A second finger, or the system taking the touch (the app goes to the background), ends the drag
   * and the button goes back. A quick swipe doesn't start one: it scrolls the bar.
   */
  @Test
  fun aTouchDragEndsWithoutADrop() = bar { drag ->
    // No menu: the test scene would give it the finger's moves. On Android it is another window.
    drag.menuEntries = { emptyList() }
    longPress(Offset(20f, 20f))
    screen().performTouchInput { moveTo(Offset(20f, 355f)) }
    waitForIdle()
    assertEquals(project, drag.window)
    screen().performTouchInput { down(1, Offset(300f, 200f)) }
    waitForIdle()
    assertEquals(null, drag.window)
    screen().performTouchInput {
      up(1)
      up()
    }

    longPress(Offset(20f, 20f))
    screen().performTouchInput { moveTo(Offset(20f, 355f)) }
    waitForIdle()
    assertEquals(project, drag.window)
    // The driver's cancel() does nothing on the desktop; this is what Compose makes of one.
    systemTakesTouch = true
    screen().performTouchInput { up() }
    waitForIdle()
    assertEquals(null, drag.window)
    systemTakesTouch = false

    screen().performTouchInput { swipe(Offset(20f, 20f), Offset(20f, 355f), 100) }
    waitForIdle()
    assertEquals(emptyList(), drops.toList())
    assertEquals(emptyList(), clicks.toList())
  }
}
