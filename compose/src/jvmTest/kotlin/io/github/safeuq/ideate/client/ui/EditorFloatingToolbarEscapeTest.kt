package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

/** `EditorFloatingToolbarComponent`'s `ignoreMouseMotionRectangle`. */
@OptIn(ExperimentalTestApi::class)
class EditorFloatingToolbarEscapeTest {
  private var moves by mutableStateOf(0)
  private var pointer by mutableStateOf(Offset.Unspecified)
  private var escapes by mutableStateOf(0)

  private fun ComposeUiTest.settle() {
    waitForIdle()
    mainClock.advanceTimeBy(300)
    waitForIdle()
  }

  /** The mouse moves to [spot], as the editor's watcher reports it. */
  private fun ComposeUiTest.moveTo(spot: Offset) {
    onRoot().performMouseInput { moveTo(spot) }
    pointer = spot
    moves++
    settle()
  }

  private fun ComposeUiTest.escape() {
    escapes++
    settle()
  }

  private fun ComposeUiTest.boxShows() =
    onAllNodesWithContentDescription("Browser").fetchSemanticsNodes().isNotEmpty()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/445
   *
   * The box is at (100, 40), 40 × 34 (one button of 26 between insets of 7): after Esc a move
   * inside keeps it hidden, one outside shows it again, and then moves inside count again too.
   */
  @Test
  fun afterEscapeMovesInTheOldAreaKeepTheBoxHidden() =
    showUi(
      300,
      200,
      {
        Box(Modifier.fillMaxSize()) {
          EditorFloatingToolbars(
            listOf(
              FloatingToolbar(
                path = "index.html",
                autoHide = true,
                items = listOf(MenuItem("Browser", iconPath = "expui/general/close.svg")),
              ),
            ),
            pointerMoves = moves,
            escapes = escapes,
            modifier = Modifier.padding(start = 100.dp, top = 40.dp),
            pointer = pointer,
          )
        }
      },
    ) {
      val shows = mutableListOf<Pair<String, Boolean>>()
      fun note(step: String) = shows.add(step to boxShows())
      moveTo(Offset(10f, 10f))
      note("move in the editor")
      moveTo(Offset(120f, 57f))
      note("over the box")
      escape()
      note("Esc")
      moveTo(Offset(121f, 57f))
      note("1 px inside")
      moveTo(Offset(10f, 10f))
      note("outside")
      moveTo(Offset(120f, 57f))
      note("inside again")
      assertEquals(
        listOf(
          "move in the editor" to true,
          "over the box" to true,
          "Esc" to false,
          "1 px inside" to false,
          "outside" to true,
          "inside again" to true,
        ),
        shows,
      )
    }
}
