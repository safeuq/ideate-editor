package io.github.safeuq.ideate.client.session

/**
 * Gutter icon clicks and order, as JetBrains Client does them (docs/plans/gutter-icons.md).
 *
 * A click runs a backend action whose id names the highlighter and the kind of click
 * (`FrontendGutterMarkModelHandlerKt.makeGutterIconRendererActionId`), e.g.
 * `editor:LINE_MARKERS_AREA:gi=17:kd=LEFT_CLICK`.
 */
object GutterIcons {
  const val LEFT_CLICK = "LEFT_CLICK"
  const val MIDDLE_CLICK = "MIDDLE_CLICK"
  const val RIGHT_CLICK = "RIGHT_CLICK"
  const val POPUP_GROUP = "POPUP_GROUP"

  /**
   * The backend action id of [kind] (`GutterActionKind`) on the gutter mark of highlighter [id].
   */
  fun gutterActionId(kind: String, id: Long) = "editor:LINE_MARKERS_AREA:gi=$id:kd=$kind"

  /**
   * What a click on [icon] runs, as EditorGutterComponentImpl decides: a left click its left
   * action, else its popup group as a menu (`isPopupAction`, the run marker's case); a right click
   * its right action, else its popup group (`invokePopup`). Null when the icon has neither (the
   * click does nothing).
   */
  fun gutterClickAction(icon: GutterIcon, rightButton: Boolean): String? {
    val kind =
      when {
        !rightButton && icon.hasLeftAction -> LEFT_CLICK
        rightButton && icon.hasRightAction -> RIGHT_CLICK
        icon.hasPopupGroup -> POPUP_GROUP
        else -> null
      }
    return kind?.let { gutterActionId(it, icon.id) }
  }

  /**
   * What a middle click (or Alt+left click) on [icon] runs: its middle action, else nothing
   * (EditorGutterComponentImpl.invokeGutterAction, `getMiddleButtonClickAction`).
   */
  fun middleClickAction(icon: GutterIcon): String? =
    if (icon.hasMiddleAction) gutterActionId(MIDDLE_CLICK, icon.id) else null

  /**
   * Whether the pointer over [icon] is a hand, as `updateCursorAtMousePointer`: the icon navigates
   * (`GutterMarkRendererModel.isNavigatable`), or it sits in the line numbers (LINE_NUMBERS) and
   * has a click action. The run icon (a popup group only) keeps the arrow.
   */
  fun showsHand(icon: GutterIcon): Boolean =
    icon.isNavigatable || (icon.alignment == LINE_NUMBERS && icon.hasLeftAction)

  /**
   * The icon whose tooltip stays hidden after the pointer moved onto the icon [underId] (null: no
   * icon): a click on [hiddenFor] hid it (the popup it opens comes first, as IntelliJ hides
   * tooltips when a popup opens), and it stays hidden until the pointer leaves that icon.
   */
  fun tooltipHiddenAfterMove(hiddenFor: Long?, underId: Long?): Long? = hiddenFor?.takeIf {
    it == underId
  }

  /**
   * `GutterMarkWeightKt.getWeightBy`: the IntentionGroup priority of the mark's
   * `RdPopupMenuItemKind` (ErrorFix → ERROR 30, InspectionFix → INSPECTION 20, Notification →
   * NOTIFICATION 7, Intention → OTHER 0, Gutter → GUTTER -5, Other → EMPTY_ACTION -10).
   */
  fun kindWeight(kind: String): Int =
    when (kind) {
      "ErrorFix" -> 30
      "InspectionFix" -> 20
      "Notification" -> 7
      "Intention" -> 0
      "Gutter" -> -5
      else -> -10
    }

  /**
   * The icons of one line in `GutterMarkWeight` order: kind weight, then the backend priority
   * compared from its last element (`GutterMarkWeight.Companion.compareByBackend`).
   */
  // ponytail: ascending in both keys; flip if a live line with two icons shows them swapped.
  fun ordered(icons: List<GutterIcon>): List<GutterIcon> =
    icons.sortedWith(
      compareBy<GutterIcon> { it.kindWeight }
        .thenComparator { first, second ->
          compareByBackend(first.priority, second.priority)
        },
    )

  private fun compareByBackend(first: List<Long>, second: List<Long>): Int {
    val left = first.asReversed().iterator()
    val right = second.asReversed().iterator()
    while (left.hasNext() && right.hasNext()) {
      val difference = left.next().compareTo(right.next())
      if (difference != 0) return difference
    }
    return left.hasNext().compareTo(right.hasNext())
  }

  /**
   * Each icon's left edge in dp from the icons area's left, as
   * EditorGutterComponentImpl.processIconsRowForY lays out one line: LEFT icons from 2 in, one
   * after another with [gap] between; RIGHT icons from the area's right edge leftwards; CENTER
   * icons centred in what is left between them; LINE_NUMBERS icons right-aligned in the line
   * numbers column, whose right edge is [lineNumbersRight] dp from the icons area's left
   * (negative), or LEFT when no line numbers are shown (null). Two LEFT icons in a 33 dp area: 2
   * and 19.
   */
  fun iconLefts(
    alignments: List<String>,
    iconSize: Int,
    gap: Int,
    areaWidth: Int,
    lineNumbersRight: Int?,
  ): List<Int> {
    val result = IntArray(alignments.size)
    fun alignmentOf(index: Int) =
      alignments[index].let { if (it == LINE_NUMBERS && lineNumbersRight == null) LEFT else it }
    var x = 2
    var middleCount = 0
    var middleSize = 0
    for (index in alignments.indices) {
      when (alignmentOf(index)) {
        CENTER -> {
          middleCount++
          middleSize += iconSize + gap
        }
        LINE_NUMBERS -> result[index] = lineNumbersRight!! - iconSize
        RIGHT -> {}
        else -> {
          result[index] = x
          x += iconSize + gap
        }
      }
    }
    val leftSize = x
    x = areaWidth
    for (index in alignments.indices) {
      if (alignmentOf(index) != RIGHT) continue
      x -= iconSize
      result[index] = x
      x -= gap
    }
    val rightSize = areaWidth - x + 1
    if (middleCount > 0) {
      middleSize -= gap
      x = leftSize + (areaWidth - leftSize - rightSize - middleSize) / 2
      for (index in alignments.indices) {
        if (alignmentOf(index) != CENTER) continue
        result[index] = x
        x += iconSize + gap
      }
    }
    return result.toList()
  }

  /**
   * The index of the icon whose left edge in [lefts] has [x] on it, the icon only and not the gap
   * after it (`getPointInfo`: `x <= cX && cX <= x + iconWidth`); null for none.
   */
  fun iconIndexAt(lefts: List<Int>, iconSize: Int, x: Float): Int? =
    lefts.indices.firstOrNull { x >= lefts[it] && x <= lefts[it] + iconSize }

  /** What a right click (or long press) in the editor opens ([rightClickMenu]). */
  enum class RightClick {
    /** The icon's right-click action (`getRightButtonClickAction`). */
    ICON_ACTION,
    /** The icon's popup group as a menu. */
    ICON_MENU,
    /** An icon with neither: nothing, as invokePopup (its group is null). */
    NOTHING,
    /** IntelliJ's gutter menu, `EditorGutterPopupMenu` (`getPopupActionGroup`). */
    GUTTER_MENU,
    /** The editor's own menu, `EditorPopupMenu`. */
    EDITOR_MENU,
  }

  /**
   * What a right click opens, as EditorGutterComponentImpl.invokePopup: on [icon] its right action,
   * else its popup group, else nothing; elsewhere in the gutter ([inGutter]: line numbers, the
   * empty icon area, folding) the gutter menu; in the text the editor's menu.
   */
  fun rightClickMenu(icon: GutterIcon?, inGutter: Boolean): RightClick =
    when {
      icon?.hasRightAction == true -> RightClick.ICON_ACTION
      icon?.hasPopupGroup == true -> RightClick.ICON_MENU
      icon != null -> RightClick.NOTHING
      inGutter -> RightClick.GUTTER_MENU
      else -> RightClick.EDITOR_MENU
    }

  /**
   * A press on line [pressLine]'s number dragged to [currentLine]: (anchor, caret) offsets
   * selecting both lines and all between, as EditorImpl: a click selects the line with the caret at
   * the next line's start (`selectLineAtCaret`); dragging up puts the caret at the upper line's
   * start and the anchor after the press line. The last line ends at [textLength].
   */
  fun lineNumberSelection(
    pressLine: Int,
    currentLine: Int,
    lineStarts: List<Int>,
    textLength: Int,
  ): Pair<Int, Int> {
    fun startOf(line: Int) = lineStarts.getOrElse(line) { textLength }
    return if (currentLine >= pressLine) startOf(pressLine) to startOf(currentLine + 1)
    else startOf(pressLine + 1) to startOf(currentLine)
  }

  const val LEFT = "LEFT"
  const val RIGHT = "RIGHT"
  const val CENTER = "CENTER"
  const val LINE_NUMBERS = "LINE_NUMBERS"

  /**
   * The icons area's width in dp for [maxIconsOnALine] icons of [iconSize] with [gap] between them
   * (EditorGutterComponentImpl.calcIconAreaWidth): 1 + the icons and gaps + 1, at least 17
   * ([startWidth], START_ICON_AREA_WIDTH). Two 14 dp icons: 2 + 28 + 3 = 33. The first icon is
   * drawn 2 in ([iconLefts]), so the last one ends at the area's right edge, as in IntelliJ; a
   * single icon sits at 2..16 of 17, not centred. LINE_NUMBERS icons drawn in the numbers column
   * don't count.
   */
  fun iconsAreaWidth(maxIconsOnALine: Int, iconSize: Int, gap: Int, startWidth: Int = 17): Int =
    maxOf(startWidth, 2 + maxIconsOnALine * iconSize + (maxIconsOnALine - 1).coerceAtLeast(0) * gap)
}
