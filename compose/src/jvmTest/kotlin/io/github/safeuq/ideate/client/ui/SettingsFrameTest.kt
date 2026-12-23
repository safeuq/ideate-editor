package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Settings window over the soft keyboard ([SettingsFrame]). */
@OptIn(ExperimentalTestApi::class)
class SettingsFrameTest {
  private var room by mutableIntStateOf(340)
  private var keyboard by mutableIntStateOf(0)
  private var text by mutableStateOf("")

  private fun showFrame(fontScale: Float = 1f, check: ComposeUiTest.() -> Unit) =
    showUi(
      800,
      600,
      {
        val density = LocalDensity.current
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDensity provides Density(density.density, fontScale),
        ) {
          Box(Modifier.size(800.dp, room.dp)) {
            SettingsFrame("Settings", listOf(DialogAction("OK") {}), 800.dp, 700.dp, keyboard) { low
              ->
              TextField(text, { text = it })
              BasicText(if (low) "low" else "enough", Modifier.fillMaxWidth().weight(1f))
            }
          }
        }
      },
      check = check,
    )

  private fun ComposeUiTest.shown(text: String) =
    onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  private fun ComposeUiTest.settle() {
    mainClock.advanceTimeBy(300)
    waitForIdle()
  }

  private fun ComposeUiTest.checkRows(shown: Boolean) =
    assertEquals(
      listOf(shown, shown, !shown),
      listOf(shown("Settings"), shown("OK"), shown("low")),
      "title, buttons, low room",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/566
   *
   * A phone held sideways: the keyboard leaves 120 dp. The title and the buttons go once it has
   * stopped moving and come back when it is closed; the field keeps its focus and its text.
   */
  @Test
  fun theTitleAndTheButtonsMakeRoomForThePage() = showFrame {
    checkRows(shown = true)
    onNode(hasSetTextAction()).performClick()
    onNode(hasSetTextAction()).performTextInput("ab")
    mainClock.autoAdvance = false
    for (step in 1..5) {
      keyboard = step * 44
      room = 340 - step * 44
      mainClock.advanceTimeBy(48)
      checkRows(shown = true)
    }
    mainClock.autoAdvance = true
    settle()
    checkRows(shown = false)
    onNode(hasSetTextAction()).assertIsFocused()
    onNode(hasSetTextAction()).performTextInput("c")
    assertEquals("abc", text)

    keyboard = 0
    room = 340
    settle()
    checkRows(shown = true)
    onNode(hasSetTextAction()).assertIsFocused()
    assertEquals("abc", text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/566
   *
   * Only the soft keyboard counts: a low window without it keeps OK and Cancel.
   */
  @Test
  fun aLowWindowWithoutTheKeyboardKeepsItsButtons() {
    room = 120
    showFrame {
      settle()
      checkRows(shown = true)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/566
   *
   * With 230 dp a page has more than four rows at the usual font size, but not at 150 %.
   */
  @Test
  fun largerTextNeedsMoreRoom() {
    room = 230
    keyboard = 220
    showFrame {
      settle()
      checkRows(shown = true)
    }
    showFrame(fontScale = 1.5f) {
      settle()
      checkRows(shown = false)
    }
  }
}
