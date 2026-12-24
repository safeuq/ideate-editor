package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.InlineHint
import io.github.safeuq.ideate.client.session.SoftWraps
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.VisualLines
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorInlineHintsTest {
  private val red = 0xFFFF0000

  private fun highlight(offset: Int, hint: InlineHint) =
    Highlight(offset.toLong(), offset, offset, 0, TextStyle(red, red), hint = hint)

  private fun plain(text: String, preceding: Boolean = false) =
    InlineHint(text, InlineHint.Kind.PLAIN, relatesToPrecedingText = preceding)

  /**
   * The boxes' sizes, as measured in JetBrains Client at editor size 13 and line height 22: `e1:`
   * 20 × 14 five below the line's top, `Integer` 58 × 20.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun theBoxesHaveTheClientsSizes() {
    assertEquals(
      HintSize(24, boxLeft = 2, boxTop = 5, boxWidth = 20, boxHeight = 14, 4, baseline = 15),
      HintSize.of(plain("e1:"), 16, 12f, lineHeight = 22, lineBaseline = 16, spaceWidth = 8),
    )
    val type = InlineHint("Integer", InlineHint.Kind.DECLARATIVE, small = false)
    assertEquals(
      HintSize(58, boxLeft = 0, boxTop = 1, boxWidth = 58, boxHeight = 20, 7, baseline = 15),
      HintSize.of(type, 44, 13f, lineHeight = 22, lineBaseline = 16, spaceWidth = 8),
    )
  }

  /**
   * In a wrapped line a hint after the line stands behind the last row, and one inside the text is
   * on the row of its character only.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/602
   */
  @Test
  fun aHintAfterAWrappedLineStandsBehindItsLastRow() {
    val visual = SoftWraps("x".repeat(30), 14f, 1f, 1f).rows(intArrayOf(0), emptyList())
    val measured = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr)
    val rows =
      RowHints.byRow(
        listOf(highlight(15, plain("e1:")), highlight(3, plain("behind").copy(atLineEnd = true))),
        visual,
      ) { column, _, hint ->
        PlacedHint(column, hint, 24f, HintSize(24, 0, 0, 0, 0, 0, 0), measured.measure(""), null)
      }
    assertEquals(
      mapOf(visual.visualRowOf(15) to listOf("e1:"), visual.rowCount - 1 to listOf("behind")),
      rows.mapValues { (_, hints) -> hints.hints.map { it.hint.text } },
    )
    assertEquals(listOf(1, 3), listOf(visual.visualRowOf(15), visual.rowCount))
  }

  /**
   * With a hint in the row, a character's x is not its column times the character's width: the
   * caret, the selection and a click must all count the hints before them, each on its own side.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun everyPlaceInTheRowCountsTheHintsBeforeIt() {
    val text = "of(1, name) {\n}\n"
    val visual =
      VisualLines(intArrayOf(0, 14, 16), text.length, listOf(FoldRegion(1, 12, 15, "{...}", false)))
    val measured = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr)
    val rows =
      RowHints.byRow(
        listOf(
          highlight(3, plain("e1:")),
          highlight(10, plain(": String", preceding = true)),
          highlight(13, plain("inside the fold")),
        ),
        visual,
      ) { column, _, hint ->
        PlacedHint(column, hint, 24f, HintSize(24, 0, 0, 0, 0, 0, 0), measured.measure(""), null)
      }
    val hints = rows.getValue(0)
    assertEquals(setOf(0), rows.keys)
    assertEquals(listOf(3, 10), hints.hints.map { it.column })
    // At `1`, whose name hint belongs to it: the caret stands right before the 1.
    assertEquals(
      listOf(0f, 24f, 24f),
      listOf(hints.endShift(3), hints.caretShift(3), hints.textShift(3)),
    )
    // At the `)` behind `name`, whose type hint belongs to the name: the caret stays at the name.
    assertEquals(
      listOf(24f, 24f, 48f),
      listOf(hints.endShift(10), hints.caretShift(10), hints.textShift(10)),
    )
    // Ten wide characters: before, in and after the first hint, then after both.
    assertEquals(
      listOf(2.5f, 3f, 3f, 4f),
      listOf(25f, 30f, 53f, 64f).map { hints.columnAt(it, RowColumns(10f, null)) },
    )
    assertEquals(11f, hints.columnAt(110f + 48f, RowColumns(10f, null)))
  }

  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(emptyMap()),
      emptyMap(),
    )
  private val carets = mutableListOf<Int>()

  @Composable
  private fun Editor(text: String, hints: List<Highlight>, tag: String) {
    CompositionLocalProvider(LocalClientFonts provides testFonts) {
      EditorView(
        EditorFile("/A.java", text, hints, emptyList(), editable = true),
        scheme,
        EditorActions({}, {}, { caret, _ -> carets += caret }, {}, {}),
        Modifier.size(300.dp, 100.dp).testTag(tag),
      )
    }
  }

  /** The columns of the first line with a pixel for which [isShown] holds. */
  private fun ComposeUiTest.columns(tag: String, isShown: (Color) -> Boolean): List<Int> {
    val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
    val height = (20 * density.density).toInt()
    return (0 until pixels.width).filter { x -> (0 until height).any { isShown(pixels[x, it]) } }
  }

  private val isText = { color: Color -> color.green > 0.7f }
  private val isBox = { color: Color -> color.red > 0.4f && color.green < 0.2f }

  /**
   * The editor drew no hints. One pushes the text behind it to the right, and a click on that text
   * puts the caret where it was clicked, not as many characters further as the hint is wide.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun aClickBehindAHintFindsItsCharacter() =
    showUi(
      300,
      100,
      { Editor("of(M);\n", listOf(highlight(3, plain("first:"))), "editor") },
    ) {
      val box = columns("editor", isBox)
      assertTrue(box.isNotEmpty() && box.last() - box.first() > 20 * density.density, "$box")
      val letter = columns("editor", isText).first { it > box.last() }
      onNodeWithTag("editor").performMouseInput {
        // Right part of the M, then the middle of the hint.
        for (x in listOf(letter + 6 * density, (box.first() + box.last()) / 2f)) {
          moveTo(Offset(x, 10 * density))
          press()
          release()
          advanceEventTime(1000)
        }
      }
      waitForIdle()
      assertEquals(listOf(4, 3), carets)
    }

  /**
   * Each part of the text between hints was drawn over the whole row, so with two hints the text
   * stood there three times (seen live). The parts must be the plain text, moved apart.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun hintsMoveTheTextApartWithoutRepeatingIt() {
    val text = "aaaa(M, W, wwww);\n"
    fun textColumns(hints: List<Highlight>): List<Int> {
      var found = emptyList<Int>()
      showUi(300, 100, { Editor(text, hints, "editor") }) { found = columns("editor", isText) }
      return found
    }
    // Without a box or a colour of their own the hints only make room.
    val clear = TextStyle(0xFF000000)
    val hints = listOf(5, 8).map { highlight(it, plain("name:")).copy(style = clear) }
    val without = textColumns(emptyList())
    val with = textColumns(hints)
    // A letter's soft edge may fall on another pixel.
    assertEquals(without.size.toFloat(), with.size.toFloat(), 4f, "not drawn exactly once")
    assertTrue(with.last() > without.last() + 40, "$without $with")
  }
}
