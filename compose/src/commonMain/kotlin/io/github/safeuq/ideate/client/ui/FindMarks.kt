package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import io.github.safeuq.ideate.client.session.EditorCaret
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextEffect
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager

/** `HighlightManagerImpl.OCCURRENCE_LAYER`: just under the selection. */
private const val OCCURRENCE_LAYER = 5999

/**
 * The find bar's [matches] as `LivePreview` marks them, in `EditorLivePreviewPresentation`'s
 * attributes: every one in TEXT_SEARCH_RESULT_ATTRIBUTES, and a frame in the caret's colour around
 * the [current] one.
 *
 * shortcut: a match over several lines has a frame in each of them, IntelliJ draws one around all;
 * when that is looked for.
 */
internal fun findMarks(
  matches: List<IntRange>,
  current: Int,
  excluded: Set<IntRange>,
  scheme: EditorScheme,
): List<Highlight> {
  val found = scheme.style(listOf(listOf("TEXT_SEARCH_RESULT_ATTRIBUTES")))
  val struckOut = TextStyle(effect = TextEffect.STRIKEOUT, effectColor = scheme.foreground)
  val marks = matches.mapIndexed { index, range ->
    val isExcluded = range in excluded
    findMark(range, if (isExcluded) struckOut else found)
      // JetBrains Client marks every match but the current one at the right edge.
      .copy(errorStripeColor = found.errorStripeColor.takeIf { index != current && !isExcluded })
  }
  val frame = matches.getOrNull(current)?.let { frameAround(it, scheme.color("CARET_COLOR")) }
  return marks + listOfNotNull(frame)
}

/** A frame around each match some of which is selected, but not the [current] one's. */
internal fun findMarksInSelection(
  matches: List<IntRange>,
  current: Int,
  carets: List<EditorCaret>,
  color: Long,
): List<Highlight> {
  val selections = carets.filter { it.hasSelection }
  if (selections.isEmpty()) return emptyList()
  return matches.mapIndexedNotNull { index, range ->
    // LivePreview.isInSelection
    val isSelected = selections.any {
      it.selectionStart <= range.last && it.selectionEnd > range.first
    }
    if (isSelected && index != current) frameAround(range, color) else null
  }
}

/** `JBColor.WHITE`: white in a light theme, the lists' background in a dark one. */
@Composable
internal fun matchFrameInSelection(): Long =
  if (LafManager.currentTheme.isDark)
    Islands.color("List.background").toArgb().toLong() and 0xFFFFFFFF
  else 0xFFFFFFFF

private fun frameAround(range: IntRange, color: Long?): Highlight? = color?.let {
  findMark(range, TextStyle(effect = TextEffect.ROUNDED_BOX, effectColor = it))
}

private fun findMark(range: IntRange, style: TextStyle) =
  Highlight(-2, range.first, range.last + 1, OCCURRENCE_LAYER, style, visibleIfFolded = true)

/**
 * `EditorPainter.getInnerHighlighterAttributes`: what a collapsed [region] shows of the marks in
 * it, by layer. [highlights] are in the order they are drawn, so the last one with a colour gives
 * it.
 *
 * shortcut: `FoldRegion.areInnerHighlightersMuted` isn't sent; only a diff's own folds set it.
 */
internal fun innerStyle(region: FoldRegion, highlights: List<Highlight>): TextStyle {
  val inner =
    highlights
      .filter { it.visibleIfFolded && it.start >= region.start && it.end <= region.end }
      .map { it.style }
  val line = inner.lastOrNull {
    it.effectColor != null &&
      it.effect !in setOf(null, TextEffect.BOXED, TextEffect.ROUNDED_BOX, TextEffect.STRIKEOUT)
  }
  return TextStyle(
    foreground = inner.lastOrNull { it.foreground != null }?.foreground,
    background = inner.lastOrNull { it.background != null }?.background,
    effect = line?.effect,
    effectColor = line?.effectColor,
  )
}
