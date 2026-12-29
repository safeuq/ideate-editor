package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.TooltipHover

/** What follows this child of a [CompressingRow] stands at the row's right end. */
internal val restAtTheRight = Modifier.layoutId(REST_AT_THE_RIGHT)

private const val REST_AT_THE_RIGHT = "restAtTheRight"

/**
 * The next child of this one stands in the middle of a [CompressingRow], or as near to it as the
 * others let it (`MainToolbarCenter`). It comes before [restAtTheRight].
 */
internal val nextInTheMiddle = Modifier.layoutId(NEXT_IN_THE_MIDDLE)

private const val NEXT_IN_THE_MIDDLE = "nextInTheMiddle"

/** An empty place in a [CompressingRow] that is given up before the names get illegible. */
internal val emptySlot = Modifier.layoutId(EMPTY_SLOT)

private const val EMPTY_SLOT = "emptySlot"

/** A child of a [CompressingRow] that is there only while every child has its whole width. */
internal val goesFirst = Modifier.layoutId(GOES_FIRST)

private const val GOES_FIRST = "goesFirst"

/** How many px a child of a [CompressingRow] loses with its text cut, and with none of it left. */
private class Compressible(val saved: Int, val text: Int, val leaves: Boolean) :
  ParentDataModifier {
  override fun Density.modifyParentData(parentData: Any?) = this@Compressible
}

/**
 * Lets a [CompressingRow] cut this child's [text] down to its first [letters] and an ellipsis
 * (`AbstractToolbarComboUI.getMinimumSize`, `DefaultCutStrategy.MIN_TEXT_LENGTH`).
 */
internal fun Modifier.compressible(
  measurer: TextMeasurer,
  text: String,
  style: TextStyle,
  letters: Int = 4,
  /** The widest the text is ever drawn, in px. */
  maxWidth: Int = Int.MAX_VALUE,
  /**
   * Gets shorter before the other texts do, and leaves the row when that isn't enough (D141 in
   * docs/deviations.md). One child at most.
   */
  leaves: Boolean = false,
): Modifier {
  fun width(shown: String) =
    measurer.measure(shown, style, maxLines = 1).size.width.coerceAtMost(maxWidth)
  val whole = width(text)
  val saved = (whole - width(text.take(letters) + "…")).coerceAtLeast(0)
  return then(Compressible(saved, whole, leaves))
}

/**
 * The [text] of a [CompressingRow]'s child; where it is cut, the mouse over the button ([hover])
 * shows all of it.
 */
@Composable
internal fun RowScope.CompressibleText(
  text: String,
  style: TextStyle,
  hover: TooltipHover,
  /** Whether an icon stays when there is no room for a letter and the "…" (D114). */
  hasIcon: Boolean,
  modifier: Modifier = Modifier,
  hasTooltip: Boolean = true,
) {
  var isCut by remember { mutableStateOf(false) }
  // Without room for a letter and the "…" the icon stands for the name; with no icon the letters
  // alone, as nothing at all would be drawn.
  var isTooNarrow by remember { mutableStateOf(false) }
  val measurer = rememberTextMeasurer()
  val shortest =
    remember(text, style, measurer) {
      measurer.measure(text.take(1) + "…", style, maxLines = 1).size.width
    }
  BasicText(
    text,
    // Only not drawn: a screen reader still says the name.
    Modifier.weight(1f, fill = false).then(modifier).drawWithContent {
      if (!isTooNarrow || !hasIcon) drawContent()
    },
    style = style,
    maxLines = 1,
    overflow = if (isTooNarrow) TextOverflow.Clip else TextOverflow.Ellipsis,
    onTextLayout = {
      isCut = it.hasVisualOverflow
      isTooNarrow = isCut && it.layoutInput.constraints.maxWidth < shortest
    },
  )
  HelpTooltip(
    hover,
    AnnotatedString(text),
    TooltipAlignment.BOTTOM,
    TOOLTIP_DELAY_MILLIS,
    enabled = isCut && hasTooltip,
  )
}

/** The registry's `ide.tooltip.initialDelay`. */
internal const val TOOLTIP_DELAY_MILLIS = 1200L

/**
 * A toolbar row that is short of room as IntelliJ's (`CompressingLayoutStrategy`): the children
 * with [compressible] get narrower, the widest first; the others, e.g. icon buttons, keep their
 * width. Where IntelliJ's row would run out of the window, the texts get shorter still (D114 in
 * docs/deviations.md).
 */
@Composable
internal fun CompressingRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Layout(content, modifier) { children, constraints ->
    val height = constraints.maxHeight
    var measurables = children
    fun missing() =
      (measurables.sumOf { it.maxIntrinsicWidth(height) } - constraints.maxWidth).coerceAtLeast(0)
    if (missing() > 0) measurables = measurables.filterNot { it.layoutId == GOES_FIRST }
    val cut = missing()
    val leaving = measurables.firstOrNull { (it.parentData as? Compressible)?.leaves == true }
    if (leaving != null && cut > (leaving.parentData as Compressible).saved)
      measurables = measurables - leaving
    val preferred = measurables.map {
      it.maxIntrinsicWidth(height) - if (it === leaving) cut else 0
    }
    // Not below 0: the parent data is still the old one while a child is changing.
    fun less(lost: (Compressible) -> Int) = measurables.mapIndexed { index, child ->
      val loss = (child.parentData as? Compressible)?.let(lost) ?: 0
      (preferred[index] - loss).coerceAtLeast(0)
    }
    val minimum = less { it.saved }.toMutableList()
    val widths =
      if (minimum.sum() <= constraints.maxWidth)
        compressedWidths(constraints.maxWidth, preferred, minimum)
      else {
        // First the empty slot goes, then the texts share what the rest leaves over.
        val slot = measurables.indexOfFirst { it.layoutId == EMPTY_SLOT }
        if (slot >= 0)
          minimum[slot] = (minimum[slot] - (minimum.sum() - constraints.maxWidth)).coerceAtLeast(0)
        val rest = less { it.text }.toMutableList()
        if (slot >= 0) rest[slot] = minimum[slot]
        val texts = minimum.zip(rest, Int::minus)
        rest.zip(
          compressedWidths(constraints.maxWidth - rest.sum(), texts, texts.map { 0 }),
          Int::plus,
        )
      }
    val placeables = measurables.mapIndexed { index, child ->
      child.measure(Constraints(maxWidth = widths[index], maxHeight = height))
    }
    layout(constraints.maxWidth, height) {
      val left = (constraints.maxWidth - placeables.sumOf { it.width }).coerceAtLeast(0)
      var x = 0
      placeables.forEachIndexed { index, placeable ->
        val y = Alignment.CenterVertically.align(placeable.height, height)
        val isInTheMiddle = measurables.getOrNull(index - 1)?.layoutId == NEXT_IN_THE_MIDDLE
        val middle = (constraints.maxWidth - placeable.width) / 2
        placeable.placeRelative(if (isInTheMiddle) middle.coerceIn(x, x + left) else x, y)
        x += placeable.width
        if (measurables[index].layoutId == REST_AT_THE_RIGHT) x += left
      }
    }
  }
}

/**
 * `CompressingLayoutStrategy.calculateResizableComponentWidths`: from [minimum], the narrowest
 * child grows first until [available] is used up, none beyond [preferred]. Children that can't
 * shrink have the same [minimum] and [preferred].
 */
internal fun compressedWidths(
  available: Int,
  preferred: List<Int>,
  minimum: List<Int>,
): List<Int> {
  if (available >= preferred.sum()) return preferred
  val widths = minimum.toMutableList()
  repeat((available - minimum.sum()).coerceAtLeast(0)) {
    val narrowest =
      widths.indices
        .filter { widths[it] < preferred[it] }
        .minWith(compareBy({ widths[it] }, { -preferred[it] }))
    widths[narrowest]++
  }
  return widths
}
