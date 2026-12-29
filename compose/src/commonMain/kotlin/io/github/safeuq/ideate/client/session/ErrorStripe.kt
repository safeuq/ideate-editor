package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.EditorCoordinateMapper

/**
 * One painted mark on the scrollbar, in px from the track's top; [offset] is where its highlighter
 * starts in the text.
 */
data class ErrorStripeSpot(
  val top: Float,
  val bottom: Float,
  val color: Long,
  val thin: Boolean,
  val offset: Int,
)

/**
 * The marks on the editor's scrollbar, IntelliJ's error stripe (`EditorMarkupModelImpl`). Sizes in
 * dp are IntelliJ's unscaled pixels.
 */
object ErrorStripe {
  /**
   * `EditorMarkupModelImpl.statusIconSize`: the room over the track for a single status icon. The
   * scroll pane puts its status component there and the scroll bar under it
   * (`JBScrollPane.Layout`).
   */
  const val STATUS_ICON_HEIGHT = 18
  /** The same for the inspections widget: [STATUS_ICON_HEIGHT], its button's 4 and toolbar's 4. */
  const val WIDGET_HEIGHT = 26
  /**
   * `DaemonCodeAnalyzerSettings.errorStripeMarkMinHeight`: a mark's least height, a thin one's
   * width.
   */
  const val MIN_MARK_HEIGHT = 2
  /** `thinGap`: between the thin marks' column and the wide marks' one. */
  const val THIN_GAP = 2
  /** `Editor.scrollBarWidth`: a wide mark's width. */
  const val SCROLLBAR_WIDTH = 14
  /** The strip the marks are painted in, from the editor's right edge (`getThickness`). */
  const val THICKNESS = SCROLLBAR_WIDTH + THIN_GAP + MIN_MARK_HEIGHT

  /**
   * Where each highlighter with a stripe color is painted (`offsetsToYPositions`,
   * `drawErrorStripeMarkers`, lines to y by `visualLineToY`): at its first line's top, down to its
   * last line's top, at least [minMarkHeight] tall. A file shorter than the track keeps its own
   * line positions; a longer one, with the empty space below it, is scaled to the track, to whole
   * px. [highlights] are sorted by layer, lowest first. [trackTop]: the track's own top in the
   * editor, under the status icon.
   */
  // shortcut: one spot per highlighter, painted in layer order ([ErrorStripeTrack.painted]), so a
  // higher layer covers a lower one. IntelliJ merges overlapping spots first; the pixels come out
  // the same for opaque colors.
  fun spots(
    highlights: List<Highlight>,
    lineOf: (Int) -> Int,
    mapper: EditorCoordinateMapper,
    trackHeight: Float,
    minMarkHeight: Float,
    trackTop: Float = 0f,
  ): List<ErrorStripeSpot> {
    val scale = scale(mapper, trackHeight)
    fun yOf(line: Int) = trackTop + (mapper.visualLineToY(line) * scale).toInt()
    return highlights.mapNotNull { highlight ->
      val color = highlight.errorStripeColor ?: return@mapNotNull null
      // HighlightInfoModel.suppressOnErrorStripe: a problem that asks for no mark gets none.
      if (highlight.info?.suppressOnErrorStripe == true) return@mapNotNull null
      val startLine = lineOf(highlight.start)
      val endLine = lineOf(highlight.end)
      var top = yOf(startLine)
      var bottom = if (endLine == startLine) top else yOf(endLine)
      if (bottom - top < minMarkHeight) bottom = top + minMarkHeight
      // drawSpot: a short thin mark is made a little taller.
      if (highlight.thinErrorStripeMark && bottom - top < 3 * minMarkHeight) {
        top -= minMarkHeight / 2
        bottom += bottom - top - minMarkHeight / 2
      }
      ErrorStripeSpot(top, bottom, color, highlight.thinErrorStripeMark, highlight.start)
    }
  }

  /**
   * The line the stripe stands for at [y] (`getVisualLineByEvent`), the opposite of [spots]: e.g.
   * 48 lines of 20 px on a 240 px track, y 220 → line 44.
   */
  fun lineAt(y: Float, mapper: EditorCoordinateMapper, trackHeight: Float): Int {
    require(mapper.visibleLineCount > 0) { "lineAt needs at least one line" }
    return mapper
      .yToVisualLine((y / scale(mapper, trackHeight)).toInt())
      .coerceIn(0, mapper.visibleLineCount - 1)
  }

  private fun scale(mapper: EditorCoordinateMapper, trackHeight: Float): Float {
    val sourceHeight = mapper.contentHeight.toFloat()
    return if (sourceHeight < trackHeight || sourceHeight == 0f) 1f else trackHeight / sourceHeight
  }

  /**
   * The mark a click at [y] goes to (`getNearestRangeHighlighter`): of the marks that reach within
   * two [minMarkHeight] of [y], the one whose top is closest to it; null when there is none. Of
   * marks equally close, e.g. an error and a warning on one line, the one painted last wins: it is
   * the one seen. (IntelliJ takes whichever its hash set yields first.)
   */
  fun nearest(spots: List<ErrorStripeSpot>, y: Float, minMarkHeight: Float): ErrorStripeSpot? =
    near(spots, y, minMarkHeight).asReversed().minByOrNull { kotlin.math.abs(it.top - y) }

  /**
   * The marks that reach within two [minMarkHeight] of [y] (`getNearestHighlighters`), in painting
   * order: the ones the stripe's tooltip is about.
   */
  fun near(spots: List<ErrorStripeSpot>, y: Float, minMarkHeight: Float): List<ErrorStripeSpot> =
    spots.filter {
      y >= it.top - minMarkHeight * 2 && y <= it.bottom + minMarkHeight * 2
    }
}

/**
 * The marks of one editor's stripe, worked out again only when something they come from changed:
 * `EditorMarkupModelImpl` keeps the painted track too (`cachedTrack`) and paints it again when it
 * is told to. A frame of a scroll or a blinking caret changes nothing here.
 */
internal class ErrorStripeTrack {
  private data class Place(
    val visual: VisualLines,
    val mapper: EditorCoordinateMapper,
    val trackHeight: Float,
    val minMarkHeight: Float,
    val trackTop: Float,
  )

  private var place: Place? = null
  private var highlights: List<Highlight> = emptyList()
  private var searchHighlights: List<Highlight> = emptyList()

  /** All marks, lowest layer first: for the pointer. */
  var spots: List<ErrorStripeSpot> = emptyList()
    private set

  /**
   * [spots] without those another one covers fully: in a long file many lines share a pixel, e.g.
   * 5,000 warnings in 20,000 lines on a track of 800 px.
   */
  var painted: List<ErrorStripeSpot> = emptyList()
    private set

  /** [spots] and [painted] for these; the search's marks lie over the file's. */
  fun update(
    highlights: List<Highlight>,
    searchHighlights: List<Highlight>,
    visual: VisualLines,
    mapper: EditorCoordinateMapper,
    trackHeight: Float,
    minMarkHeight: Float,
    trackTop: Float,
  ): ErrorStripeTrack {
    val now = Place(visual, mapper, trackHeight, minMarkHeight, trackTop)
    if (now == place && searchHighlights === this.searchHighlights && highlights == this.highlights)
      return this
    place = now
    this.highlights = highlights
    this.searchHighlights = searchHighlights
    spots =
      ErrorStripe.spots(
        highlights.ofKind(MarkKind.STRIPE) + searchHighlights,
        visual::visualRowOf,
        mapper,
        trackHeight,
        minMarkHeight,
        trackTop,
      )
    val places = HashSet<ErrorStripeSpot>()
    painted = spots.asReversed().filter { places.add(it.copy(offset = 0)) }.asReversed()
    return this
  }
}
