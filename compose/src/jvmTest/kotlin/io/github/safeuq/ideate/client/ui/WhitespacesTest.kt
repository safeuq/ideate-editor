package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.Whitespaces
import kotlin.test.Test
import kotlin.test.assertEquals

/** The port of LineWhitespacePaintingStrategy: which whitespace characters get a mark. */
class WhitespacesTest {

  private val shown = Whitespaces(shown = true)

  @Test
  fun lineWithoutSelectionStillMarks() {
    // The line choice (lineWhitespaceColumns): an unselected line's whitespace marks on their
    // own — this is the case the old `selectionStart < 0 → emptyList()` branch in EditorLine's
    // remember showed nothing on.
    assertEquals(listOf(0, 1, 3), lineWhitespaceColumns("  a ", shown, null, null))
    assertEquals(emptyList(), lineWhitespaceColumns("  a ", Whitespaces(), null, null))
  }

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

  @Test
  fun scaleAndFeatureSize() {
    // getWhiteSpaceScale (EditorPainter.java:1108) and calcFeatureSize (:998-1000).
    assertEquals(1f, whitespaceScale(13f))
    assertEquals(5, featureSize(5, 12f / 13f))
    assertEquals(1, featureSize(1, 0.3f))
    assertEquals(10, featureSize(5, 2f))
  }

  @Test
  fun leadingInnerTrailing() {
    // "  a b  ": leading edge 2, trailing edge 5 — columns 0, 1 leading; 3 inner; 5, 6 trailing.
    assertEquals(
      listOf(0, 1, 3, 5, 6),
      whitespaceMarks("  a b  ", shown, -1, -1),
    )
  }

  @Test
  fun nothingWhenNotShown() {
    assertEquals(emptyList(), whitespaceMarks("  a b  ", Whitespaces(), -1, -1))
  }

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

  @Test
  fun tabAndIdeographicSpace() {
    // WHITESPACE_CHARS is " ", '\t' and '\u3000' (LineWhitespacePaintingStrategy.java:11-12).
    assertEquals(listOf(0, 2), whitespaceMarks("\ta\u3000b", shown, -1, -1))
  }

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
}
