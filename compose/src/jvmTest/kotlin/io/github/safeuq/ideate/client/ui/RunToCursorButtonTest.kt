package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RunToCursorButtonTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )

  /**
   * In the text where it is indented enough, else in the gutter unless something is there.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/756
   */
  @Test
  fun theButtonIsBeforeTheTextOrInTheGutter() {
    fun left(
      textLeft: Float,
      isChanged: Boolean = false,
      room: Float = 40f,
      taken: Boolean = false,
    ) = RunToCursorButton.leftOf(textLeft, isChanged, room) { taken }
    assertEquals(-6, left(16f, taken = true), "a gutter icon is not in the way of the text")
    assertEquals(0, left(20f, isChanged = true))
    assertEquals(-28, left(15f))
    assertEquals(-32, left(19f, isChanged = true))
    assertNull(left(0f, taken = true))
    assertNull(left(0f, room = 29f), "no room beside the line numbers")
  }

  /**
   * The mouse near the gutter shows the button of its line, whose click runs to that line and
   * leaves the caret; a key hides it, and the program's own line has Resume.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/756
   */
  @Test
  fun aClickRunsToTheLineUnderTheMouse() {
    val ranTo = mutableListOf<Int>()
    val carets = mutableListOf<Int>()
    var resumed = 0
    var isPaused by mutableStateOf(true)
    val actions =
      RunToCursorActions(
        executionLine = 1,
        canRunTo = { line, answer -> answer(line != 4) },
        runTo = { ranTo += it },
        resume = { resumed++ },
      )
    val text = "class A {\n    first();\n    second();\n\n    int field;\n}"
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile("/A.java", text, emptyList(), emptyList()),
            scheme,
            EditorActions({}, {}, { caret, _, _ -> carets += caret }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            inlineValues =
              rememberInlineValueLinks(
                "/A.java",
                emptyMap(),
                runToCursor = actions.takeIf { isPaused },
              ) { _, _, _, _ ->
              },
          )
        }
      },
    ) {
      fun hoverLine(line: Int, x: Float = 5f) {
        onNodeWithTag("editor").performMouseInput { moveTo(Offset(x, line * LINE + LINE / 2)) }
        waitForIdle()
      }
      hoverLine(2)
      val button = onNodeWithContentDescription("Run to Cursor").fetchSemanticsNode().boundsInRoot
      assertEquals(2 * LINE + LINE / 2, button.center.y, 1f)
      carets.clear()
      onNodeWithTag("editor").performMouseInput { click(button.center) }
      waitForIdle()
      assertEquals(listOf(2), ranTo)
      assertEquals(emptyList(), carets, "the caret stays")
      assertNoButton()

      hoverLine(1)
      onNodeWithContentDescription("Resume Program").performMouseInput { click() }
      assertEquals(1, resumed)

      for ((line, why) in listOf(3 to "empty", 4 to "no line breakpoint there")) {
        hoverLine(line)
        assertNoButton(why)
      }
      hoverLine(2, x = 300f)
      assertNoButton("too far right")

      onNodeWithTag("editor").performMouseInput { click(Offset(300f, LINE / 2)) }
      hoverLine(2)
      onNodeWithContentDescription("Run to Cursor").assertExists()
      onNodeWithTag("editor").performKeyInput { pressKey(Key.ShiftLeft) }
      waitForIdle()
      assertNoButton("a key")

      hoverLine(1)
      hoverLine(2)
      onNodeWithContentDescription("Run to Cursor").assertExists()
      isPaused = false
      waitForIdle()
      assertNoButton("the program runs")
      isPaused = true
      waitForIdle()
      onNodeWithContentDescription("Run to Cursor").assertExists("it stopped again")
    }
  }

  private fun ComposeUiTest.assertNoButton(why: String = "") {
    for (name in listOf("Run to Cursor", "Resume Program")) {
      assertTrue(
        runCatching { onNodeWithContentDescription(name).assertDoesNotExist() }.isSuccess,
        "$name: $why",
      )
    }
  }

  private companion object {
    /** The height of a line in px with [testFonts]. */
    const val LINE = 22f
  }
}
