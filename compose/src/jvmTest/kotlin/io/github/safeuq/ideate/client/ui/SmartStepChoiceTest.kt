package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.SmartStep
import io.github.safeuq.ideate.client.session.SmartStepTarget
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

private const val TEXT = "aaaaaaaa(bbbbbbbb());\nnext\n"
private const val TARGET = 0xFF00FF00
private const val SELECTION = 0xFFFF00FF

class SmartStepChoiceTest {
  private val links = InlineValueLinks()
  private val steppedInto = mutableListOf<Int>()

  private fun target(start: Int, end: Int) =
    SmartStepTarget(JsonPrimitive(start), TEXT.substring(start, end), null, start, end)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1103
   *
   * While the choice is open the calls are marked, the arrows and Tab move it, Enter steps into the
   * chosen call, a tap into the tapped one, and Escape closes it. The caret stays.
   */
  @Test
  fun `keys and a tap choose the call to step into`() {
    val scheme =
      EditorScheme(
        "Test",
        listOf(
          mapOf(
            "TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22),
            "DEBUGGER_SMART_STEP_INTO_TARGET" to TextStyle(background = TARGET),
            "DEBUGGER_SMART_STEP_INTO_SELECTION" to TextStyle(background = SELECTION),
          ),
        ),
        listOf(emptyMap()),
        emptyMap(),
      )
    val carets = mutableListOf<Int>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, _, _ -> carets += caret },
        undo = {},
        redo = {},
      )
    val choice = links.smartStep
    choice.change = { change -> choice.step = choice.step?.let(change) }
    choice.stepInto = { steppedInto += it }
    showUi(
      400,
      160,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile("/a.txt", TEXT, emptyList(), emptyList()),
            scheme,
            actions,
            Modifier.size(400.dp, 160.dp).testTag("editor"),
            inlineValues = links,
          )
        }
      },
    ) {
      val editor = onNodeWithTag("editor")
      /** The columns of pixels with [color], from the first to the last. */
      fun marked(color: Long): IntRange? {
        waitForIdle()
        val pixels = editor.captureToImage().toPixelMap()
        val columns =
          (0 until pixels.width).filter { x ->
            (0 until pixels.height).any { pixels[x, it].toArgb() == color.toInt() }
          }
        return if (columns.isEmpty()) null else columns.first()..columns.last()
      }
      fun press(key: Key) {
        editor.performKeyInput { pressKey(key) }
        waitForIdle()
      }
      assertNull(marked(TARGET))
      // The focus is the session's to give (issue 1150); here a tap does it.
      editor.performTouchInput { click(Offset(200f, 60f)) }
      mainClock.advanceTimeBy(1000)
      waitForIdle()
      carets.clear()
      choice.step = SmartStep.of(listOf(target(0, 8), target(9, 17)))
      val first = checkNotNull(marked(SELECTION))
      val second = checkNotNull(marked(TARGET))
      assertTrue(first.last < second.first, "chosen $first, the other $second")
      for (key in listOf(Key.DirectionRight, Key.DirectionLeft, Key.Tab, Key.DirectionDown)) {
        val before = choice.step?.chosen
        press(key)
        assertEquals(1 - checkNotNull(before), choice.step?.chosen, "$key")
      }
      press(Key.Tab)
      assertEquals(second, marked(SELECTION))
      press(Key.Enter)
      assertEquals(listOf(1), steppedInto)
      assertEquals(emptyList(), carets)
      editor.performTouchInput {
        click(Offset(first.first + 20f, 8f))
      }
      mainClock.advanceTimeBy(1000)
      waitForIdle()
      assertEquals(listOf(1, 0), steppedInto)
      press(Key.Escape)
      assertNull(choice.step)
      assertNull(marked(TARGET))
    }
  }
}
