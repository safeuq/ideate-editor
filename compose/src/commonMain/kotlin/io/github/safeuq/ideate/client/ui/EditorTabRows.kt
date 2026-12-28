package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.math.max
import kotlin.math.round

/** Where [EditorTabRows] puts a tab, and whether it has a close button: that decides its slack. */
internal data class TabPlace(val isInPinnedRow: Boolean, val hasClose: Boolean = true)

/** null: dragged out of the row, so it has no part in the squeezing. */
internal fun Modifier.inTabRow(place: TabPlace?): Modifier = layoutId(place ?: Unit)

/**
 * The tabs of an editor window: the ones in the pinned row squeezed into the row's width, the
 * others in a row that scrolls with [scroll], below them when [rows] is 2
 * (`ScrollableMultiRowLayout`), or [squeezes] too (`CompressibleMultiRowLayout`). One layout for
 * all, so that a dragged tab keeps its pointer when its row comes or goes. It belongs into a
 * `horizontalScroll`, whose width it gets as the least one.
 */
@Composable
internal fun EditorTabRows(
  rows: Int,
  squeezes: Boolean,
  /** The pinned row is the lower one: the tabs are under the editor (`MultiRowLayout.getRowY`). */
  isPinnedRowBelow: Boolean,
  scroll: ScrollState,
  /** [tabSlack] of a tab that has a button, or none. */
  slack: Density.(hasClose: Boolean) -> Int,
  modifier: Modifier,
  content: @Composable () -> Unit,
) =
  Layout(content, modifier) { measurables, constraints ->
    fun squeezed(tabs: List<Measurable>): List<Placeable> {
      val natural = tabs.map { it.maxIntrinsicWidth(Constraints.Infinity) }
      if (natural.sum() <= constraints.minWidth) return tabs.map { it.measure(Constraints()) }
      val slacks = tabs.map { slack((it.layoutId as TabPlace).hasClose) }
      return tabs.zip(squeezedWidths(natural, constraints.minWidth, slacks)) { tab, width ->
        tab.measure(Constraints(maxWidth = width))
      }
    }
    val (inRow, away) = measurables.partition { it.layoutId is TabPlace }
    val (pinned, others) = inRow.partition { (it.layoutId as TabPlace).isInPinnedRow }
    val pinnedRow = squeezed(pinned)
    val otherRow =
      (if (squeezes) squeezed(others) else others.map { it.measure(Constraints()) }) +
        away.map { it.measure(Constraints()) }
    layout(
      max(constraints.minWidth, otherRow.sumOf { it.width }),
      Islands.tabRowsHeight(rows).roundToPx(),
    ) {
      val lower = Islands.tabRowsHeight(rows).roundToPx() - Islands.tabRowHeight.roundToPx()
      var left = scroll.value
      for (tab in pinnedRow) {
        tab.placeRelative(left, if (isPinnedRowBelow) lower else 0)
        left += tab.width
      }
      left = 0
      for (tab in otherRow) {
        tab.placeRelative(left, if (isPinnedRowBelow) 0 else lower)
        left += tab.width
      }
    }
  }

/** Labels overlap by this much; the row has it as room behind the last one. */
internal val tabOverlap = 1.dp

/** The next tab's label starts on the last unit of this one's, as IntelliJ's do. */
internal fun Modifier.overlapsNextTab(): Modifier = layout { measurable, constraints ->
  val overlap = tabOverlap.roundToPx()
  val label = measurable.measure(constraints.offset(horizontal = overlap))
  layout(max(label.width - overlap, 0), label.height) { label.placeRelative(0, 0) }
}

/**
 * `IslandsTabPainter.getHOffsetUnscaled`: how far a tab's shape is inside its label at each side.
 * Without Islands a tab fills its label.
 */
internal val tabShapeMargin
  get() = if (Islands.isIslands) labelMargin else 0.dp

/** `IslandsTabPainter.firstTabOffset`: the first label's distance to the row's start. */
internal val firstTabOffset
  get() = if (Islands.isIslands) 3.dp else 0.dp

/**
 * The room inside a tab in px, `CompressibleTabsRow.TabInsets`. The two to the corner are counted
 * from the tab's label, which is [tabShapeMargin] wider than its shape on each side.
 */
internal data class TabInsets(
  val cornerToText: Int,
  val iconGap: Int,
  val actionsGap: Int,
  val cornerToActions: Int,
) {
  val sum
    get() = cornerToText + iconGap + actionsGap + cornerToActions

  /** How much of it a squeezed tab gives up at most; [least] is the least inset to a corner. */
  fun slack(least: Int): Int = sum - smallest(least).sum

  private fun middle(least: Int) =
    copy(actionsGap = 0, cornerToActions = max(part(cornerToActions, .75f), least))

  private fun smallest(least: Int) =
    TabInsets(
      cornerToText = max(part(cornerToText, .33f), least),
      iconGap = part(iconGap, .5f),
      actionsGap = 0,
      cornerToActions = max(part(cornerToActions, .5f), least),
    )

  /**
   * `calculateDecreasedInsets`: [length] less in all. First the room around the pin gets smaller,
   * then all of it.
   */
  fun decreasedBy(length: Int, least: Int): TabInsets {
    val middle = middle(least)
    val smallest = smallest(least)
    val untilMiddle = sum - middle.sum
    return when {
      length <= 0 -> this
      length <= untilMiddle -> {
        val (actionsGap, cornerToActions) =
          decreaseProportionally(
            length,
            untilMiddle,
            listOf(actionsGap to middle.actionsGap, cornerToActions to middle.cornerToActions),
          )
        copy(actionsGap = actionsGap, cornerToActions = cornerToActions)
      }
      length < sum - smallest.sum -> {
        val (cornerToText, cornerToActions, iconGap) =
          decreaseProportionally(
            length - untilMiddle,
            middle.sum - smallest.sum,
            listOf(
              middle.cornerToText to smallest.cornerToText,
              middle.cornerToActions to smallest.cornerToActions,
              middle.iconGap to smallest.iconGap,
            ),
          )
        TabInsets(cornerToText, iconGap, actionsGap = 0, cornerToActions)
      }
      else -> smallest
    }
  }

  private fun part(length: Int, ratio: Float) = round(length * ratio).toInt()
}

/** `CompressibleTabsRow.decreaseProportionally`: each length with the least it may get. */
private fun decreaseProportionally(
  length: Int,
  limit: Int,
  lengths: List<Pair<Int, Int>>,
): List<Int> {
  val ratio = 1 - length / limit.toFloat()
  val result = lengths.map { (now, least) -> max((now * ratio).toInt(), least) }.toMutableList()
  // What rounding took too much goes back, one each in turn.
  repeat(lengths.sumOf { it.first } - length - result.sum()) { result[it % result.size]++ }
  return result
}

/**
 * `CompressibleTabsRow.calculateCompressibleLengths`: the widths of tabs that are [natural] wide,
 * in a row of [room]. Each gives up the same, at most its own of the [slacks]; if that isn't
 * enough, the longest ones are cut to one width.
 */
internal fun squeezedWidths(natural: List<Int>, room: Int, slacks: List<Int>): List<Int> {
  val extra = natural.sum() - room
  if (extra <= 0) return natural
  val each = extra / natural.size
  val more = extra % natural.size
  val decreased = natural.mapIndexed { index, width ->
    // A tab dragged out has no width: less than its slack.
    width - minOf(each + if (index < more) 1 else 0, slacks[index], width)
  }
  if (decreased.sum() <= room) return decreased
  // `decreaseMaxLengths`: the shortest keep theirs as long as they are under the others' share.
  val result = decreased.toMutableList()
  var left = maxOf(room, 0)
  val byWidth = decreased.indices.sortedBy { decreased[it] }
  byWidth.forEachIndexed { place, index ->
    val others = byWidth.size - place
    // Rounded up: the units left over go to the first ones.
    result[index] = minOf(decreased[index], (left + others - 1) / others)
    left -= result[index]
  }
  return result
}

/** A tab's insets; [closesOnLeft]: `ActionsPosition.LEFT`. */
internal fun Density.tabInsets(
  hasClose: Boolean,
  closesOnLeft: Boolean,
  hasIcon: Boolean,
): TabInsets {
  // Measured on JetBrains Client (row 189): icon box 8 (compact 4) in from the shape, close box 4
  // (compact 2) from its right edge; TabCloseButton's box is 2 wider on each side than its icon.
  // Compact end is 0: with 1 the tab measured 199 px wide against the client's 196 (scale 2); with
  // 0 it is 197.
  // Compact without Islands: `EditorTabs.tabInsets.compact` has 4 on the left, with them 6.
  val compactAtText = if (Islands.isIslands) 4.dp else 2.dp
  val atText =
    if (hasClose && closesOnLeft) Islands.byDensity(4.dp, 2.dp)
    else Islands.byDensity(8.dp, compactAtText)
  val atButton = if (hasClose) Islands.byDensity(2.dp, 0.dp) else Islands.byDensity(4.dp, 2.dp)
  val actionsGap =
    when {
      !hasClose -> 0.dp
      // tabContentInsets with the actions on the left: 6, 2 of it in the button's box; compact 0,
      // where the button's icon touches the file's.
      closesOnLeft -> Islands.byDensity(4.dp, 0.dp)
      // `EditorTabs.tabContentActionsRightInsets`: 2 with Islands, JBUI's default without.
      else -> Islands.byDensity(if (Islands.isIslands) 2.dp else 6.dp, 0.dp)
    }
  return TabInsets(
    cornerToText = atText.roundToPx() + labelMargin.roundToPx(),
    iconGap = if (hasIcon) 5.dp.roundToPx() else 0,
    actionsGap = actionsGap.roundToPx(),
    cornerToActions = atButton.roundToPx() + labelMargin.roundToPx() + buttonMargin(hasClose),
  )
}

/** The part of a label's insets that is outside the tab's shape with Islands. */
private val labelMargin
  get() = Islands.byDensity(4.dp, 2.dp)

/** What of [TabInsets.cornerToActions] is in Ideate's button box. */
private fun Density.buttonMargin(hasClose: Boolean): Int =
  if (hasClose) BUTTON_MARGIN.dp.roundToPx() else 0

/** From the edge of the tab's shape to where its label's insets count from. */
private fun Density.actionsMargin(hasClose: Boolean): Int =
  tabShapeMargin.roundToPx() + buttonMargin(hasClose)

/** `CORNER_TO_TEXT_INSET_MIN`, `CORNER_TO_ACTIONS_INSET_MIN`. */
private fun Density.leastInset() = LEAST_INSET.dp.roundToPx()

/** How much narrower than its content a squeezed tab gets before its name is cut. */
internal fun Density.tabSlack(hasClose: Boolean, closesOnLeft: Boolean, hasIcon: Boolean): Int =
  tabInsets(hasClose, closesOnLeft, hasIcon).slack(leastInset())

/**
 * The [close] button (or its room), the [icon] and the [name] of a tab, as wide as they are; in a
 * squeezed row the insets between them get smaller, then the name is cut. Unless the tab
 * [keepsClose], the name takes the button's room before that (`TabLabelLayout.layoutCompressible`).
 */
@Composable
internal fun EditorTabContent(
  closesOnLeft: Boolean,
  close: (@Composable () -> Unit)?,
  /** Pinned, selected or under the mouse. */
  keepsClose: Boolean,
  icon: (@Composable () -> Unit)?,
  name: @Composable () -> Unit,
  modifier: Modifier,
) =
  Layout(listOf(close ?: {}, icon ?: {}, name), modifier) { (closes, icons, names), constraints ->
    val button = closes.firstOrNull()?.measure(Constraints())
    val icon = icons.firstOrNull()
    val margins = tabShapeMargin.roundToPx() + actionsMargin(button != null)
    val iconWidth = icon?.maxIntrinsicWidth(Constraints.Infinity) ?: 0
    val nameWidth = names.single().maxIntrinsicWidth(Constraints.Infinity)
    var insets = tabInsets(button != null, closesOnLeft, icon != null)
    val natural = insets.sum - margins + (button?.width ?: 0) + iconWidth + nameWidth
    val width = minOf(natural, constraints.maxWidth)
    val isSqueezed = natural > width
    if (isSqueezed) insets = insets.decreasedBy(natural - width, leastInset())
    val room = width - insets.sum + margins
    val leastButton = if (keepsClose) buttonOf(button) else 0
    val iconRoom = minOf(squeezedIcon(iconWidth, width), max(room - leastButton, 0))
    val image = icon?.measure(if (isSqueezed) Constraints(maxWidth = iconRoom) else Constraints())
    // How much of the name doesn't fit beside the button.
    val missing = nameWidth + (image?.width ?: 0) + buttonOf(button) - room
    val givesUpClose = isSqueezed && !keepsClose && button != null && missing > 0
    val buttonRoom = if (givesUpClose) max(buttonOf(button) - missing, 0) else buttonOf(button)
    val text =
      names
        .single()
        .measure(
          if (isSqueezed) Constraints(maxWidth = max(room - buttonRoom - (image?.width ?: 0), 0))
          else Constraints(),
        )
    val children = listOfNotNull(button, image, text)
    val height =
      if (constraints.hasBoundedHeight) constraints.maxHeight else children.maxOf { it.height }
    layout(width, height) {
      fun Placeable.at(left: Int) =
        placeRelative(left, Alignment.CenterVertically.align(this.height, height))
      val atButton = insets.cornerToActions - actionsMargin(button != null)
      var left = insets.cornerToText - tabShapeMargin.roundToPx()
      if (closesOnLeft && button != null) {
        if (!givesUpClose) button.at(atButton)
        left = atButton + buttonRoom + insets.actionsGap
      }
      image?.at(left)
      left += (image?.width ?: 0) + insets.iconGap
      text.at(left)
      if (!closesOnLeft && !givesUpClose) button?.at(width - atButton - button.width)
    }
  }

private fun buttonOf(button: Placeable?) = button?.width ?: 0

/**
 * `TabLabel.createLayeredIcon`: in a tab that is very narrow the icon is cut, to a half at most.
 */
private fun Density.squeezedIcon(iconWidth: Int, tabWidth: Int): Int {
  val tooNarrow =
    MIN_WIDTH_TO_CROP_ICON.dp.roundToPx() - (tabWidth + 2 * tabShapeMargin.roundToPx())
  return if (tooNarrow > 0) max(iconWidth - tooNarrow, iconWidth / 2) else iconWidth
}

/** `TabLabel.paintFadeout`: a cut name fades out before the pin. */
internal fun Modifier.fadesOut(isCut: () -> Boolean): Modifier = drawWithContent {
  if (!isCut()) return@drawWithContent drawContent()
  drawContext.canvas.saveLayer(size.toRect(), Paint())
  drawContent()
  drawRect(
    Brush.horizontalGradient(
      listOf(Color.Black, Color.Transparent),
      startX = size.width - FADEOUT_WIDTH.dp.toPx(),
      endX = size.width,
    ),
    blendMode = BlendMode.DstIn,
  )
  drawContext.canvas.restore()
}

/** From the button's box to its icon. */
private const val BUTTON_MARGIN = 2
private const val LEAST_INSET = 4
private const val MIN_WIDTH_TO_CROP_ICON = 39

/** `ide.editor.tabs.fadeout.width`. */
private const val FADEOUT_WIDTH = 10
