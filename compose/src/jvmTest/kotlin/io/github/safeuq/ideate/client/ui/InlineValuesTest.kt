package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.ExecutionPoint
import io.github.safeuq.ideate.client.session.InlinePiece
import io.github.safeuq.ideate.client.session.InlineValue
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class InlineValuesTest {
  private fun attributes(color: Long) = TextStyle(foreground = color, fontType = 2)

  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000),
          "DEBUGGER_INLINED_VALUES" to attributes(0xFFFF0000),
          "DEBUGGER_INLINED_VALUES_EXECUTION_LINE" to attributes(0xFF00FF00),
          "DEBUGGER_INLINED_VALUES_MODIFIED" to attributes(0xFF0000FF),
        ),
      ),
      listOf(emptyMap()),
      emptyMap(),
    )

  /**
   * A paused program's values stood only in the Debug window. They are drawn behind their lines: in
   * grey (here red), on the debugger's line in a lighter colour (green), what changed in yellow
   * (blue).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/534
   */
  @Test
  fun valuesAreDrawnBehindTheirLines() {
    fun value(changed: Boolean) = InlineValue("a", listOf(InlinePiece("MMMM", changed)))
    val file = EditorFile("/A.java", "int a;\nb;\nc;\n", emptyList(), emptyList(), editable = true)
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            executionPoint = ExecutionPoint("/A.java", 1, true),
            inlineValues = mapOf(0 to listOf(value(false), value(true)), 1 to listOf(value(false))),
          )
        }
      },
    ) {
      val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
      fun columns(isShown: (Color) -> Boolean, rows: IntRange) =
        (0 until pixels.width).filter { x -> rows.any { isShown(pixels[x, it]) } }
      val line = EditorLineMetrics.of(EditorFont().size, EditorFont().lineSpacing).lineHeight
      val lineHeight = (line * density.density).toInt()
      val first = 0 until lineHeight
      val second = lineHeight until 2 * lineHeight
      val third = 2 * lineHeight until 3 * lineHeight
      val red = { color: Color -> color.red > 0.6f && color.green < 0.3f && color.blue < 0.3f }
      val green = { color: Color -> color.green > 0.6f && color.red < 0.3f && color.blue < 0.3f }
      val blue = { color: Color -> color.blue > 0.6f && color.red < 0.3f && color.green < 0.3f }
      val normal = columns(red, first)
      val changed = columns(blue, first)
      assertEquals(true, normal.isNotEmpty() && changed.isNotEmpty(), "$normal $changed")
      assertEquals(true, normal.first() < changed.first(), "the values are not side by side")
      assertEquals(true, columns(green, second).isNotEmpty(), "no value on the debugger's line")
      assertEquals(emptyList(), columns(red, second), "the wrong colour on the debugger's line")
      assertEquals(emptyList(), columns({ red(it) || green(it) || blue(it) }, third))
    }
  }

  /**
   * A value that could not be read shows only its name, as in JetBrains Client.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/534
   */
  @Test
  fun aValueWithAnErrorShowsItsName() {
    assertEquals("a: 1", inlineText(InlineValue("a", listOf(InlinePiece("1", false)))))
    assertEquals("a", inlineText(InlineValue("a", emptyList())))
  }
}
