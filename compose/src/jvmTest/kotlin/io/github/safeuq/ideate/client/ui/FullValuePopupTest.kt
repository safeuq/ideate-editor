package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.FullValuePopupState
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.LinePlacement
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow

@OptIn(ExperimentalTestApi::class)
class FullValuePopupTest {
  /**
   * A long value could not be read in the Debug window. A text of a million characters opens too:
   * only its first pieces are laid out.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/532
   */
  @Test
  fun theWholeTextShowsOnceItIsThere() {
    val answers = Channel<FullText>(Channel.UNLIMITED)
    val text = answers.receiveAsFlow()
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.padding(100.dp).fillMaxSize()) {
            FullValuePopup(text, Offset(800f, 600f), null) {}
          }
        }
      },
    ) {
      onNodeWithText("Evaluating…").assertIsDisplayed()
      answers.trySend(FullText("first line\n" + "x".repeat(1_000_000)))
      waitForIdle()
      onNodeWithText("first line").assertIsDisplayed()
      val line = boundsOfText("first line")
      // 600×395 in a 1200×800 window, clicked at 900, 700: right edge at the click, 5 above it as
      // there is no room below.
      assertEquals(900f - 600 + 25, line.left.value, 0.5f)
      assertEquals(700f - 5 - 395 + 1, line.top.value, 0.5f)
      answers.trySend(FullText("gone", failed = true))
      waitForIdle()
      onNodeWithText("ERROR OCCURRED: gone").assertIsDisplayed()
    }
  }

  /**
   * JSON was only there as the plain text. It has a tab with the formatted text, and the tab chosen
   * last shows again the next time.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/570
   */
  @Test
  fun jsonHasATabAndTheChosenTabIsKept() {
    val value = """{"a":1}"""
    fun popup(check: ComposeUiTest.() -> Unit) =
      showUi(
        1200,
        800,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            Box(Modifier.fillMaxSize()) {
              FullValuePopup(flowOf(FullText(value)), Offset(800f, 100f), null) {}
            }
          }
        },
      ) {
        waitUntil { onAllNodesWithText("JSON").fetchSemanticsNodes().isNotEmpty() }
        check()
      }
    FullValuePopupState.loadState(null)
    try {
      popup {
        onNodeWithText("  \"a\" : 1").assertIsDisplayed()
        onNodeWithText(value).assertDoesNotExist()
        onNodeWithText("Raw").performClick()
        onNodeWithText(value).assertIsDisplayed()
      }
      popup { onNodeWithText(value).assertIsDisplayed() }
    } finally {
      FullValuePopupState.loadState(null)
    }
  }

  /**
   * With too little room below and above, the popup covered the link. It gets lower: the click at
   * 300 of 1000 leaves 700 below, less the gap.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/570
   */
  @Test
  fun thePopupIsNotHigherThanTheRoomBesideTheLink() {
    val place = BesidePoint(Offset(500f, 300f), gap = 5)
    val anchor = IntRect(0, 0, 10, 10)
    val window = IntSize(1000, 1000)
    assertEquals(695, place.mostHeight(anchor, window))
    val top = place.calculatePosition(anchor, window, LayoutDirection.Ltr, IntSize(400, 695)).y
    assertEquals(305, top)
  }

  /**
   * In the editor the popup's place is inside the one that belongs to the value's line, which lost
   * the limit.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1020
   */
  @Test
  fun theRoomCountsInTheEditorToo() {
    val beside = BesidePoint(Offset(500f, 300f), gap = 5)
    val place = LinePlacement(beside, 280..300, 1000, 20, 180, 180)
    assertEquals(695, place.mostHeight(IntRect(0, 0, 10, 10), IntSize(1000, 1000)))
  }
}
