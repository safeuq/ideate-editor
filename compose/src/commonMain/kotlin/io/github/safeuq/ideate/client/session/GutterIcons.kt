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
   * The icons area's width in dp for [maxIconsOnALine] icons of [iconSize] with [gap] between them
   * (EditorGutterComponentImpl.calcIconAreaWidth): 1 + the icons and gaps + 1, at least 17
   * (START_ICON_AREA_WIDTH). Two 14 dp icons: 2 + 28 + 3 = 33.
   */
  fun iconsAreaWidth(maxIconsOnALine: Int, iconSize: Int, gap: Int): Int =
    maxOf(17, 2 + maxIconsOnALine * iconSize + (maxIconsOnALine - 1).coerceAtLeast(0) * gap)
}
