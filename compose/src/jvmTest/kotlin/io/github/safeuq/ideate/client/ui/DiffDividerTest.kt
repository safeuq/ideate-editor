package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.DiffChange
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DiffDividerTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/797
   *
   * The texts start 40 below the divider's top, under their titles, and are scrolled to line 2: the
   * change in line 1 is just above them and must not be painted beside the titles.
   */
  @Test
  fun aChangeAboveTheTextsIsNotPaintedBesideTheTitles() {
    val changed = 0xFFFF0000
    val scheme =
      EditorScheme(
        "Test",
        listOf(
          mapOf(
            "TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22),
            "CHANGED" to TextStyle(background = changed),
          ),
        ),
        listOf(emptyMap()),
        emptyMap(),
      )
    val lineStarts = IntArray(20) { it * 2 }
    val visual = VisualLines(lineStarts, 40, emptyList())
    fun redRows(firstLine: Int): Int {
      var rows = 0
      val states = List(2) { LazyListState(firstLine) }
      showUi(
        200,
        200,
        {
          Row(Modifier.size(200.dp).testTag("diff")) {
            for (state in states) {
              LazyColumn(Modifier.size(50.dp, 160.dp), state) {
                items(20) { Box(Modifier.height(20.dp)) }
              }
            }
            DiffDivider(
              states,
              listOf(visual, visual),
              listOf(40f, 40f),
              listOf(DiffChange(1, 2, 1, 2)),
              listOf(null),
              emptyList(),
              null,
              scheme,
              colorKey = { "CHANGED" },
            )
          }
        },
      ) {
        val pixels = onNodeWithTag("diff").captureToImage().toPixelMap()
        rows = (0 until pixels.height).count { y -> pixels[101, y] == Color(changed) }
      }
      return rows
    }
    assertEquals(20, redRows(firstLine = 0), "the change is in view")
    assertEquals(0, redRows(firstLine = 2), "the change is above the texts")
  }
}
