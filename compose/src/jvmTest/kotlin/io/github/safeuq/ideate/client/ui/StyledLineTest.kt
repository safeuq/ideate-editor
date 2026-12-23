package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.graphics.Color
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextStyle
import kotlin.test.Test
import kotlin.test.assertEquals

/** The debugger's current line in Islands Light: white text on blue, over a warning's yellow. */
class StyledLineTest {
  private val white = 0xFFFFFFFF
  private val purple = 0xFF871094

  /**
   * `System.out` on the current line kept its own colour: the debugger's style, on a higher layer,
   * starts before it, and Compose shows the style that starts later.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theHigherLayerWinsWhereverItStarts() {
    val line =
      styledLine(
        "System.out",
        lineStart = 100,
        listOf(
          Highlight(1, 107, 110, 2000, TextStyle(foreground = purple, fontType = 2)),
          Highlight(2, 96, 120, 5998, TextStyle(foreground = white)),
        ),
      )
    assertEquals(
      listOf(0 to 7, 7 to 10),
      line.spanStyles.map { it.start to it.end },
    )
    assertEquals(setOf(Color(white)), line.spanStyles.map { it.item.color }.toSet())
  }

  /**
   * A warning's yellow hid the white text.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theCurrentLineHidesTheBackgroundsBelowIt() {
    val warning = Highlight(1, 0, 5, 4000, TextStyle(background = 0xFFF5EAC1))
    val match = Highlight(2, 0, 5, Int.MAX_VALUE - 1, TextStyle(background = 0xFFFCD47E))
    assertEquals(
      listOf(null, 0xFFFCD47E),
      onExecutionLine(listOf(warning, match)).map { it.style.background },
    )
  }
}
