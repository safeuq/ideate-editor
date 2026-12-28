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
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.math.max
import kotlin.math.round

/** [EditorTabRows] puts what has this `layoutId` into the pinned tabs' squeezed row. */
internal object InPinnedRow

internal fun Modifier.inPinnedRow(isIn: Boolean): Modifier =
  if (isIn) layoutId(InPinnedRow) else this

/**
 * The tabs of an editor window: the ones [inPinnedRow] squeezed into the row's width, the others in
 * a row that scrolls with [scroll], below them when [rows] is 2 (`ScrollableMultiRowLayout`). One
 * layout for all, so that a dragged tab keeps its pointer when its row comes or goes. It belongs
 * into a `horizontalScroll`, whose width it gets as the least one.
 */
@Composable
internal fun EditorTabRows(
  rows: Int,
  scroll: ScrollState,
  /** [tabSlack] of the pinned tabs. */
  slack: Density.() -> Int,
  modifier: Modifier,
  content: @Composable () -> Unit,
) =
  Layout(content, modifier) { measurables, constraints ->
    val (pinned, others) = measurables.partition { it.layoutId == InPinnedRow }
    val natural = pinned.map { it.maxIntrinsicWidth(Constraints.Infinity) }
    val pinnedRow =
      pinned.zip(squeezedWidths(natural, constraints.minWidth, slack())) { tab, width ->
        tab.measure(Constraints(maxWidth = width))
      }
    val scrolledRow = others.map { it.measure(Constraints()) }
    layout(
      max(constraints.minWidth, scrolledRow.sumOf { it.width }),
      Islands.tabRowsHeight(rows).roundToPx(),
    ) {
      var left = scroll.value
      for (tab in pinnedRow) {
        tab.placeRelative(left, 0)
        left += tab.width
      }
      left = 0
      val top = Islands.tabRowsHeight(rows).roundToPx() - Islands.tabRowHeight.roundToPx()
      for (tab in scrolledRow) {
        tab.placeRelative(left, top)
        left += tab.width
      }
    }
  }

/**
 * The room inside a tab in px, `CompressibleTabsRow.TabInsets`. The two to the corner are counted
 * from the tab's label, which is [labelMargin] wider than its shape on each side.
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
 * in a row of [room]. Each gives up the same, at most its [slack]; if that isn't enough, the
 * longest ones are cut to one width.
 */
internal fun squeezedWidths(natural: List<Int>, room: Int, slack: Int): List<Int> {
  val extra = natural.sum() - room
  if (extra <= 0) return natural
  val each = extra / natural.size
  val more = extra % natural.size
  val decreased = natural.mapIndexed { index, width ->
    width - minOf(each + if (index < more) 1 else 0, slack)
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
  val atText =
    if (hasClose && closesOnLeft) Islands.byDensity(4.dp, 2.dp) else Islands.byDensity(8.dp, 4.dp)
  val atButton = if (hasClose) Islands.byDensity(2.dp, 0.dp) else Islands.byDensity(4.dp, 2.dp)
  val actionsGap =
    when {
      !hasClose -> 0.dp
      // tabContentInsets with the actions on the left: 6, 2 of it in the button's box; compact 0,
      // where the button's icon touches the file's.
      closesOnLeft -> Islands.byDensity(4.dp, 0.dp)
      else -> Islands.byDensity(2.dp, 0.dp)
    }
  return TabInsets(
    cornerToText = atText.roundToPx() + labelMargin.roundToPx(),
    iconGap = if (hasIcon) 5.dp.roundToPx() else 0,
    actionsGap = actionsGap.roundToPx(),
    cornerToActions = atButton.roundToPx() + actionsMargin(hasClose),
  )
}

/**
 * `IslandsTabPainter.getHOffsetUnscaled`: a label is this much wider than its shape at each side.
 */
private val labelMargin
  get() = Islands.byDensity(4.dp, 2.dp)

/** From the label's edge to where [TabInsets.cornerToActions] counts for Ideate's button box. */
private fun Density.actionsMargin(hasClose: Boolean): Int =
  labelMargin.roundToPx() + if (hasClose) BUTTON_MARGIN.dp.roundToPx() else 0

/** `CORNER_TO_TEXT_INSET_MIN`, `CORNER_TO_ACTIONS_INSET_MIN`. */
private fun Density.leastInset() = LEAST_INSET.dp.roundToPx()

/** How much narrower than its content a squeezed tab gets before its name is cut. */
internal fun Density.tabSlack(closesOnLeft: Boolean, hasIcon: Boolean): Int =
  tabInsets(hasClose = true, closesOnLeft, hasIcon).slack(leastInset())

/**
 * The [close] button (or its room), the [icon] and the [name] of a tab, as wide as they are; in a
 * squeezed row the insets between them get smaller, then the name is cut.
 */
@Composable
internal fun EditorTabContent(
  closesOnLeft: Boolean,
  close: (@Composable () -> Unit)?,
  icon: (@Composable () -> Unit)?,
  name: @Composable () -> Unit,
  modifier: Modifier,
) =
  Layout(listOf(close ?: {}, icon ?: {}, name), modifier) { (closes, icons, names), constraints ->
    val button = closes.firstOrNull()?.measure(Constraints())
    val image = icons.firstOrNull()?.measure(Constraints())
    val margins = labelMargin.roundToPx() + actionsMargin(button != null)
    val things = (button?.width ?: 0) + (image?.width ?: 0) - margins
    var insets = tabInsets(button != null, closesOnLeft, image != null)
    val natural = insets.sum + things + names.single().maxIntrinsicWidth(Constraints.Infinity)
    val isSqueezed = natural > constraints.maxWidth
    if (isSqueezed) insets = insets.decreasedBy(natural - constraints.maxWidth, leastInset())
    val text =
      names
        .single()
        .measure(
          if (isSqueezed) Constraints(maxWidth = max(constraints.maxWidth - insets.sum - things, 0))
          else Constraints(),
        )
    val children = listOfNotNull(button, image, text)
    val height =
      if (constraints.hasBoundedHeight) constraints.maxHeight else children.maxOf { it.height }
    layout(insets.sum + things + text.width, height) {
      fun Placeable.at(left: Int) =
        placeRelative(left, Alignment.CenterVertically.align(this.height, height))
      val atButton = insets.cornerToActions - actionsMargin(button != null)
      var left = insets.cornerToText - labelMargin.roundToPx()
      if (closesOnLeft && button != null) {
        button.at(atButton)
        left = atButton + button.width + insets.actionsGap
      }
      image?.at(left)
      left += (image?.width ?: 0) + insets.iconGap
      text.at(left)
      if (!closesOnLeft) button?.at(left + text.width + insets.actionsGap)
    }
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

/** `ide.editor.tabs.fadeout.width`. */
private const val FADEOUT_WIDTH = 10
