package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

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
      // 600×400 in a 1200×800 window, clicked at 900, 700: right edge at the click, 5 above it as
      // there is no room
      // below.
      assertEquals(900f - 600 + 25, line.left.value, 0.5f)
      assertEquals(700f - 5 - 400 + 1, line.top.value, 0.5f)
      answers.trySend(FullText("gone", failed = true))
      waitForIdle()
      onNodeWithText("ERROR OCCURRED: gone").assertIsDisplayed()
    }
  }
}
