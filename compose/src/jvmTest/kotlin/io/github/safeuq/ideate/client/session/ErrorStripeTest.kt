package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.EditorCoordinateMapper
import kotlin.test.Test
import kotlin.test.assertEquals

/** Positions follow `EditorMarkupModelImpl.offsetsToYPositions` and `drawErrorStripeMarkers`. */
class ErrorStripeTest {
  private fun highlight(line: Int, color: Long?, endLine: Int = line) =
    Highlight(
      line.toLong(),
      line * 10,
      endLine * 10 + 1,
      4000,
      TextStyle(),
      errorStripeColor = color,
    )

  private fun spots(lineCount: Int, vararg highlights: Highlight) =
    ErrorStripe.spots(
      highlights.toList(),
      { it / 10 },
      EditorCoordinateMapper(20, lineCount),
      400f,
      2f,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * A short file keeps its line positions.
   */
  @Test
  fun aShortFileKeepsItsLinePositions() {
    // 10 lines of 20 px in a 400 px track: line 5 is at 100.
    assertEquals(
      listOf(ErrorStripeSpot(100f, 102f, 0xFFFF0000, false, 50)),
      spots(10, highlight(5, 0xFFFF0000)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * A long file is scaled to the track.
   */
  @Test
  fun aLongFileIsScaledToTheTrack() {
    // 40 lines of 20 px = 800 px in a 400 px track: line 20 is at 200; lines 20 to 30 end at 300.
    assertEquals(
      listOf(ErrorStripeSpot(200f, 300f, 0xFFFF0000, false, 200)),
      spots(40, highlight(20, 0xFFFF0000, endLine = 30)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/657
   *
   * Under a status icon of 18 the track is 18 lower and shorter.
   */
  @Test
  fun theTrackStartsUnderTheStatusIcon() {
    // 40 lines of 20 px = 800 px in a 400 px track: line 20 is at 200 of it.
    assertEquals(
      listOf(ErrorStripeSpot(218f, 220f, 0xFFFF0000, false, 200)),
      ErrorStripe.spots(
        listOf(highlight(20, 0xFFFF0000)),
        { it / 10 },
        EditorCoordinateMapper(20, 40),
        400f,
        2f,
        trackTop = 18f,
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * A highlighter without stripe color gets no mark.
   */
  @Test
  fun aHighlighterWithoutStripeColorGetsNoMark() {
    assertEquals(emptyList(), spots(10, highlight(5, null)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * A click goes to the nearest mark within two mark heights.
   */
  @Test
  fun aClickGoesToTheNearestMarkWithinTwoMarkHeights() {
    // Marks at 100 to 102 (line 5) and 120 to 122 (line 6).
    val marks = spots(10, highlight(5, 0xFFFF0000), highlight(6, 0xFFFFFF00))
    assertEquals(50, ErrorStripe.nearest(marks, 104f, 2f)?.offset)
    assertEquals(60, ErrorStripe.nearest(marks, 117f, 2f)?.offset)
    // 110 is more than 4 px from both.
    assertEquals(null, ErrorStripe.nearest(marks, 110f, 2f))
    // Two marks on one line: the one painted last (on top) wins.
    val onOneLine = spots(10, highlight(5, 0xFFFFFF00), highlight(5, 0xFFFF0000))
    assertEquals(0xFFFF0000, ErrorStripe.nearest(onOneLine, 101f, 2f)?.color)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Line at is the opposite of spots.
   */
  @Test
  fun lineAtIsTheOppositeOfSpots() {
    // 48 lines of 20 px on a 240 px track: scaled by 1/4, 5 px a line.
    assertEquals(44, ErrorStripe.lineAt(220f, EditorCoordinateMapper(20, 48), 240f))
    assertEquals(0, ErrorStripe.lineAt(-3f, EditorCoordinateMapper(20, 48), 240f))
    assertEquals(47, ErrorStripe.lineAt(500f, EditorCoordinateMapper(20, 48), 240f))
    // A file shorter than the track keeps its own positions: 10 lines of 20 px, y 101 → line 5.
    assertEquals(5, ErrorStripe.lineAt(101f, EditorCoordinateMapper(20, 10), 400f))
    val spot = spots(10, highlight(5, 0xFFFF0000)).single()
    assertEquals(5, ErrorStripe.lineAt(spot.top, EditorCoordinateMapper(20, 10), 400f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * A problem suppressed on the stripe gets no mark.
   */
  @Test
  fun aProblemSuppressedOnTheStripeGetsNoMark() {
    val info =
      HighlightInfo("ERROR", 400, "x", null, null, null, false, suppressOnErrorStripe = true)
    assertEquals(emptyList(), spots(10, highlight(5, 0xFFFF0000).copy(info = info)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/820
   *
   * A "never used" warning's mark has the warnings' color, though its own key has one too; without
   * a severity the key's color stays.
   */
  @Test
  fun aProblemsMarkHasItsSeveritysColor() {
    val orange = 0xFFF2BF57
    val yellow = 0xFFEBC700
    val scheme =
      EditorScheme(
        "Test",
        listOf(
          mapOf(
            "TEXT" to TextStyle(foreground = 0xFF000000, background = 0xFFFFFFFF),
            "WARNING_ATTRIBUTES" to TextStyle(errorStripeColor = orange),
            "NOT_USED_ELEMENT_ATTRIBUTES" to TextStyle(errorStripeColor = yellow),
          ),
        ),
        listOf(emptyMap()),
        emptyMap(),
      )
    fun color(info: HighlightInfo?) =
      ClientSession.RawHighlight(
          1,
          0,
          3,
          4000,
          listOf(listOf("NOT_USED_ELEMENT_ATTRIBUTES")),
          emptyList(),
          info,
          false,
          "DefaultHighlighterModel",
        )
        .toHighlight(scheme)
        .errorStripeColor
    val warning = HighlightInfo("WARNING", 400, "never used", null, null, null, false, false)
    assertEquals(orange, color(warning))
    assertEquals(yellow, color(null))
  }
}
