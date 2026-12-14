package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import io.github.safeuq.ideate.client.session.Whitespaces
import kotlin.test.Test
import kotlin.test.assertEquals

/** The port of LineWhitespacePaintingStrategy: which whitespace characters get a mark. */
class WhitespacesTest {

  private val shown = Whitespaces(shown = true)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/419
   *
   * Line without selection still marks.
   */
  @Test
  fun lineWithoutSelectionStillMarks() {
    // The line choice (lineWhitespaceColumns): an unselected line's whitespace marks on their
    // own — this is the case the old `selectionStart < 0 → emptyList()` branch in EditorLine's
    // remember showed nothing on.
    assertEquals(listOf(0, 1, 3), lineWhitespaceColumns("  a ", shown, null, null))
    assertEquals(emptyList(), lineWhitespaceColumns("  a ", Whitespaces(), null, null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/419
   *
   * Line with selection revives hidden inner.
   */
  @Test
  fun lineWithSelectionRevivesHiddenInner() {
    // "a b" with inner off: column 1 is hidden, but a 0..3 selection revives it; without the
    // selection nothing is marked.
    assertEquals(
      listOf(1),
      lineWhitespaceColumns("a b", shown.copy(inner = false), 0, 3),
    )
    assertEquals(emptyList(), lineWhitespaceColumns("a b", shown.copy(inner = false), null, null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/420
   *
   * Scale and feature size.
   */
  @Test
  fun scaleAndFeatureSize() {
    // getWhiteSpaceScale (EditorPainter.java:1108) and calcFeatureSize (:998-1000).
    assertEquals(1f, whitespaceScale(13f))
    assertEquals(5, featureSize(5, 12f / 13f))
    assertEquals(1, featureSize(1, 0.3f))
    assertEquals(10, featureSize(5, 2f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/421
   *
   * Leading inner trailing.
   */
  @Test
  fun leadingInnerTrailing() {
    // "  a b  ": leading edge 2, trailing edge 5 — columns 0, 1 leading; 3 inner; 5, 6 trailing.
    assertEquals(
      listOf(0, 1, 3, 5, 6),
      whitespaceMarks("  a b  ", shown, -1, -1),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/421
   *
   * Nothing when not shown.
   */
  @Test
  fun nothingWhenNotShown() {
    assertEquals(emptyList(), whitespaceMarks("  a b  ", Whitespaces(), -1, -1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/421
   *
   * Each setting hides its own.
   */
  @Test
  fun eachSettingHidesItsOwn() {
    assertEquals(
      listOf(3, 5, 6),
      whitespaceMarks("  a b  ", shown.copy(leading = false), -1, -1),
    )
    assertEquals(
      listOf(0, 1, 5, 6),
      whitespaceMarks("  a b  ", shown.copy(inner = false), -1, -1),
    )
    assertEquals(
      listOf(0, 1, 3),
      whitespaceMarks("  a b  ", shown.copy(trailing = false), -1, -1),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/421
   *
   * Selection revives hidden inner.
   */
  @Test
  fun selectionRevivesHiddenInner() {
    // showWhitespaceAtOffset (:48-61): a hidden inner character is shown when the selection
    // setting is on and the offset is inside the selection.
    assertEquals(
      listOf(0, 1, 3, 5, 6),
      whitespaceMarks("  a b  ", shown.copy(inner = false), 2, 5),
    )
    assertEquals(
      listOf(0, 1, 5, 6),
      whitespaceMarks("  a b  ", shown.copy(inner = false, selection = false), 2, 5),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/421
   *
   * Tab and ideographic space.
   */
  @Test
  fun tabAndIdeographicSpace() {
    // WHITESPACE_CHARS is " ", '\t' and '\u3000' (LineWhitespacePaintingStrategy.java:11-12).
    assertEquals(listOf(0, 2), whitespaceMarks("\ta\u3000b", shown, -1, -1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/421
   *
   * Only whitespace falls under the trailing setting.
   */
  @Test
  fun onlyWhitespaceFallsUnderTheTrailingSetting() {
    // A line of only whitespace: CharArrayUtil.shiftBackward(0, len - 1) finds no non-whitespace
    // character and returns minOffset - 1 = -1, so the trailing edge is -1 + 1 = 0;
    // shiftForward over [0, 0) returns its endOffset 0, so the leading edge is 0 too. Every
    // character is then at or after the trailing edge, so the leading setting never applies.
    assertEquals(
      listOf(0, 1, 2),
      whitespaceMarks("   ", shown.copy(leading = false), -1, -1),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/422
   *
   * Space dot centres in its cell.
   */
  @Test
  fun spaceDotCentresInItsCell() {
    // Cell 10..18 of a 21-high row: centre (14.5, 10.5), radius the scale's half at density 1.
    // IntelliJ's corner is the centre (EditorPainter.java:1029-1041, roundToPixelCenter
    // :1002-1005), so the radius is the diameter, never subtracted from the centre.
    assertEquals(Offset(14.5f, 10.5f) to 0.5f, spaceDot(10f, 18f, 21f, 1f, 1f))
    // The diameter is scale dp: density 2 doubles it, radius 1.
    assertEquals(1f, spaceDot(10f, 18f, 21f, 1f, 2f).second)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/422
   *
   * Tab line ends and stroke.
   */
  @Test
  fun tabLineEndsAndStroke() {
    // featureSize(5, 1) = 5 dp = 10 px at density 2: end max(11, 30 - 10) = 20; y = 15 - 1 - 7/2
    // = 11 (integer division); stroke max(scale * density, 1) = max(2, 1) = 2.
    assertEquals(
      Triple(Offset(10f, 11f), Offset(20f, 11f), 2f),
      tabLine(10f, 30f, 15f, 7, 1f, 2f),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/422
   *
   * Ideographic box at density two.
   */
  @Test
  fun ideographicBoxAtDensityTwo() {
    // featureSize(1, 1) = 1 dp = 2 px stroke; twoDp = 4, fourDp = 8. Top-left = (10 + 4 + 1,
    // 15 - 1 - 7 + 1) = (15, 8); size = (30 - 10 - 8 - 1, 7 - 1) = (11, 6); stroke 2.
    assertEquals(
      Triple(Offset(15f, 8f), Size(11f, 6f), 2f),
      ideographicBox(10f, 30f, 15f, 7, 1f, 2f),
    )
  }
}
