package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.session.ColorRef
import io.github.safeuq.ideate.client.session.TextChunk
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonPrimitive

/** A found line and its file, as Find in Files and Search Everywhere's Text tab draw them. */
class UsageLineTest {
  private val keyword = Color(0xFFCF8E6D)
  private val chunks =
    listOf(
      TextChunk("HHHH", ColorRef(null, 0xFFCF8E6D), bold = false, italic = false),
      TextChunk(" return", null, bold = true, italic = false),
    )
  private val match
    get() = Islands.color("SearchMatch.startBackground")

  /** Which of [colours] the content shows on black. */
  private fun shown(colours: List<Color>, content: @Composable () -> Unit): List<Color> {
    var found = emptyList<Color>()
    showUi(
      300,
      24,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.height(24.dp).background(Color.Black), Alignment.CenterStart) { content() }
        }
      },
    ) {
      val pixels = onRoot().captureToImage().toPixelMap()
      val all = buildSet {
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) add(pixels[x, y])
      }
      found = colours.filter { colour -> all.any { it.isNear(colour) } }
    }
    return found
  }

  private fun Color.isNear(other: Color) =
    listOf(red - other.red, green - other.green, blue - other.blue).all { abs(it) < 0.02f }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1152
   *
   * Find in Files marks the match in every row, and the code keeps its colours except on the
   * selected row.
   */
  @Test
  fun theMatchIsMarkedAndTheCodeKeepsItsColours() {
    assertEquals(
      listOf(keyword, match),
      shown(listOf(keyword, match)) { UsageLineText(chunks, selected = false, marked = true) },
    )
    assertEquals(
      listOf(match),
      shown(listOf(keyword, match)) { UsageLineText(chunks, selected = true, marked = true) },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1152
   *
   * Search Everywhere's Text tab leaves the match unmarked where its row isn't selected.
   */
  @Test
  fun anUnmarkedMatchHasNoBackground() {
    assertEquals(
      listOf(keyword),
      shown(listOf(keyword, match)) { UsageLineText(chunks, selected = false, marked = false) },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1152
   *
   * A file named in the row above is paler; its line number and the selected row aren't.
   */
  @Test
  fun aRepeatedFileIsPaler() {
    val grey = Islands.textSecondary
    val pale = Color(grey.red / 2, grey.green / 2, grey.blue / 2)
    val white = Islands.color("List.selectionForeground")
    fun file(repeated: Boolean, selected: Boolean) =
      shown(listOf(grey, white)) { UsageFileText("HHHHHH", "", repeated, selected) }
    assertEquals(listOf(grey), file(repeated = false, selected = false))
    assertEquals(emptyList(), file(repeated = true, selected = false))
    assertEquals(
      listOf(pale, grey),
      shown(listOf(pale, grey)) {
        UsageFileText("HHHHHH", "HHH", repeated = true, selected = false)
      },
    )
    assertEquals(true, white in file(repeated = true, selected = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1152
   *
   * A row under the mouse was darker, its match too.
   */
  @Test
  fun aRowUnderTheMouseKeepsItsColour() {
    showUi(
      100,
      24,
      {
        Box(Modifier.testTag("row").size(100.dp, 24.dp).clicksAtOnce("row", null) {}) {
          Box(Modifier.fillMaxSize().background(match))
        }
      },
    ) {
      onNodeWithTag("row").performMouseInput { moveTo(center) }
      waitForIdle()
      assertEquals(match, onRoot().captureToImage().toPixelMap()[50, 12])
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1152
   *
   * A row of Find in Files starts with its text; an empty place for an icon was before it.
   */
  @Test
  fun aRowStartsWithItsText() {
    val row = FindInFilesRow(chunks, 0, 0, 1, JsonPrimitive("a"), "src/A", "A")
    showUi(
      300,
      24,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.background(Color.Black)) {
            ResultRow(row, above = null, selected = false, onClick = {}, onDoubleClick = null)
          }
        }
      },
    ) {
      val pixels = onRoot().captureToImage().toPixelMap()
      val first =
        (0 until pixels.width).first { x ->
          (0 until pixels.height).any { pixels[x, it].isNear(keyword) }
        }
      assertEquals(true, first in 16..18, "the text starts at $first")
    }
  }
}
