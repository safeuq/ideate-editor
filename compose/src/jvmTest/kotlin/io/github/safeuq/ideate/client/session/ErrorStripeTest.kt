package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.EditorCoordinateMapper
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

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
   * Bug: https://github.com/safeuq/ideate-editor/issues/1138
   *
   * The empty lines below the text have their part of the track: 35 lines and 5 empty ones of 20 px
   * on 400 px.
   */
  @Test
  fun theEmptyLinesBelowTheTextTakeTheirPartOfTheTrack() {
    val mapper = EditorCoordinateMapper(20, 35, roomBelow = 100)
    val spot =
      ErrorStripe.spots(listOf(highlight(20, 0xFFFF0000)), { it / 10 }, mapper, 400f, 2f).single()
    assertEquals(200f, spot.top)
    assertEquals(20, ErrorStripe.lineAt(200f, mapper, 400f))
    assertEquals(34, ErrorStripe.lineAt(399f, mapper, 400f))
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

  private fun ErrorStripeTrack.of(
    highlights: List<Highlight>,
    visual: VisualLines,
    search: List<Highlight> = emptyList(),
    trackHeight: Float = 400f,
    mapper: EditorCoordinateMapper = EditorCoordinateMapper(20, visual.rowCount),
  ) = update(highlights, search, visual, mapper, trackHeight, 2f, 0f)

  /** Lines of 9 characters and a line break. */
  private fun lines(count: Int) =
    VisualLines(IntArray(count) { it * 10 }, count * 10 - 1, emptyList())

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * The marks were worked out again for each frame, also when only the caret blinked.
   */
  @Test
  fun theMarksAreKeptUntilSomethingChanges() {
    val visual = lines(40)
    val mapper = EditorCoordinateMapper(20, 40)
    val track = ErrorStripeTrack()
    val marks = listOf(highlight(20, 0xFFFF0000))
    val first = track.of(marks, visual, mapper = mapper).spots
    assertSame(first, track.of(marks, visual, mapper = mapper).spots)
    assertSame(first, track.of(marks.map { it.copy() }, visual, mapper = mapper).spots)

    fun tops() = track.spots.map { it.top }
    assertEquals(listOf(200f), tops())
    track.of(marks, visual, listOf(highlight(30, 0xFF00FF00)), mapper = mapper)
    assertEquals(listOf(200f, 300f), tops())
    track.of(marks, visual, trackHeight = 200f, mapper = mapper)
    assertEquals(listOf(100f), tops())
    track.of(marks, lines(80))
    assertEquals(listOf(100f), tops())
    track.of(listOf(highlight(10, 0xFFFF0000)), lines(80))
    assertEquals(listOf(50f), tops())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/928
   *
   * Lines that share a pixel are painted once, and the picture is the one of all marks.
   */
  @Test
  fun paintedMarksGiveThePictureOfAllMarks() {
    fun picture(spots: List<ErrorStripeSpot>): Map<Pair<Int, Boolean>, Long> = buildMap {
      for (spot in spots) for (y in spot.top.toInt() until spot.bottom.toInt()) {
        put(y to spot.thin, spot.color)
      }
    }
    val random = Random(928)
    val colors = listOf(0xFFFF0000, 0xFFFFFF00, 0xFF00FF00)
    val marks =
      List(3000) {
        val line = random.nextInt(4000)
        highlight(line, colors.random(random), minOf(line + random.nextInt(3), 3999))
          .copy(thinErrorStripeMark = random.nextInt(4) == 0)
      }
    val track = ErrorStripeTrack().of(marks, lines(4000))
    assertEquals(3000, track.spots.size)
    assertTrue(track.painted.size < 2000, "${track.painted.size} painted")
    assertEquals(picture(track.spots), picture(track.painted))
  }
}
