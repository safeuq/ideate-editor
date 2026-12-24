package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.BackgroundType
import com.jetbrains.rd.ide.model.DiffMarkerType
import kotlin.math.roundToLong

/**
 * A diff change mark the backend put in a diff side's markup (docs/plans/diff-viewer.md, 05:13
 * addendum): a changed block (`DiffSideBySideChangeMarkHighlighterModel`, [block] true) or a
 * changed word inside one (`DiffInnerMarkHighlighterModel`). [emptyRange]: the block has no lines
 * on this side, e.g. the left side of an insertion. [background]: a unified viewer's block
 * (`DiffLineMarkHighlighterModel.editorMode.backgroundType`, row 96 addendum); null for the
 * side-by-side marks, whose colour comes from their inner marks.
 */
data class DiffMark(
  val type: DiffMarkerType,
  val block: Boolean,
  val emptyRange: Boolean = false,
  val background: BackgroundType? = null,
  /** The gutter's fill, and whether it has lines at the block's top and bottom (`PaintMode`). */
  val gutterBackground: BackgroundType = BackgroundType.DEFAULT,
  val hasGutterBorder: Boolean = false,
)

/**
 * The change colours of `DiffDrawUtil` and `TextDiffTypeFactory.TextDiffTypeImpl`. Each type's key
 * is `DIFF_INSERTED`, `DIFF_DELETED` or `DIFF_MODIFIED`.
 */
object DiffMarks {
  /** `TextDiffTypeFactory.MIDDLE_COLOR_FACTOR`: 40 % of the colour, 60 % of the background. */
  private const val MIDDLE_COLOR_FACTOR = 0.6

  private const val USAGE_KEY = "SEARCH_RESULT_ATTRIBUTES"

  fun key(type: DiffMarkerType): String = "DIFF_${type.name}"

  /**
   * `ColorUtil.mix` (`MixedColorProducer`): each ARGB channel moves from [first] towards [second]
   * by [balance], rounded. For example `mix(0xFF294436, 0xFF1E1F22, 0.6)` is `0xFF222E2A`.
   */
  fun mix(first: Long, second: Long, balance: Double): Long {
    var result = 0L
    for (shift in listOf(24, 16, 8, 0)) {
      val from = (first shr shift) and 0xFF
      val to = (second shr shift) and 0xFF
      result = result or ((from + (balance * (to - from)).roundToLong()) shl shift)
    }
    return result
  }

  /**
   * `getIgnoredColor`: the key's foreground if the scheme sets one, else [fullColor] mixed with the
   * editor background.
   */
  fun ignoredColor(fullColor: Long, keyForeground: Long?, editorBackground: Long): Long =
    keyForeground ?: mix(fullColor, editorBackground, MIDDLE_COLOR_FACTOR)

  /**
   * A block's background: a unified block by its [background] (IGNORED the ignored colour, NONE
   * none, DEFAULT the full colour); a side-by-side block (null) the ignored colour when it has an
   * inner mark, else the full one.
   */
  fun blockColor(
    background: BackgroundType?,
    hasInnerMark: Boolean,
    fullColor: Long?,
    keyForeground: Long?,
    editorBackground: Long,
  ): Long? {
    val ignored = fullColor?.let { ignoredColor(it, keyForeground, editorBackground) }
    return when (background) {
      BackgroundType.NONE -> null
      BackgroundType.IGNORED -> ignored
      BackgroundType.DEFAULT -> fullColor
      null -> if (hasInnerMark) ignored else fullColor
    }
  }

  /**
   * Turns a document's highlights into [Highlight]s. A diff mark gets its colour here because a
   * block's colour depends on the other marks: like `DiffDrawUtil` (`ignored = innerFragments !=
   * null`), a block with an inner mark inside its range uses the ignored colour, else the full one.
   * Other highlights go through [ClientSession.RawHighlight.toHighlight] unchanged.
   */
  internal fun toHighlights(
    raw: List<ClientSession.RawHighlight>,
    scheme: EditorScheme,
  ): List<Highlight> {
    val innerMarks = raw.filter { it.diffMark?.block == false }
    return raw.map { highlight ->
      val mark = highlight.diffMark ?: return@map highlight.toHighlight(scheme)
      val keyStyle = scheme.style(listOf(listOf(key(mark.type))))
      val fullColor = keyStyle.background
      val hasInnerMark =
        mark.block &&
          !mark.emptyRange &&
          innerMarks.any { it.start >= highlight.start && it.end <= highlight.end }
      val color =
        if (mark.block)
          blockColor(
            mark.background,
            hasInnerMark,
            fullColor,
            keyStyle.foreground,
            scheme.background,
          )
        else fullColor
      Highlight(
        highlight.id,
        highlight.start,
        highlight.end,
        highlight.layer,
        TextStyle(background = color),
        errorStripeColor = keyStyle.errorStripeColor,
        wholeLines = mark.block,
        emptyBlock = mark.block && mark.emptyRange,
        gutterBackground =
          if (mark.block)
            blockColor(
              mark.gutterBackground,
              hasInnerMark,
              fullColor,
              keyStyle.foreground,
              scheme.background,
            )
          else null,
        gutterBorder = fullColor.takeIf { mark.block && mark.hasGutterBorder },
      )
    }
  }

  /** The markup source of a document's own highlights, whichever editor shows it. */
  const val DOCUMENT_SOURCE = "document"

  /** The markup source of the diff side [sideKey]: its highlights are kept as `diff:<key>:<id>`. */
  fun source(sideKey: String): String = "diff:$sideKey"

  /**
   * The side key of a highlight kept under [entryKey], e.g. `diff:kernel:ab12:57` → `kernel:ab12`.
   */
  fun sideKeyOf(entryKey: String): String? =
    entryKey.takeIf { it.startsWith("diff:") }?.substring(5)?.substringBeforeLast(':')

  /** The gutter icons of each diff side in [entries], by side key. */
  internal fun iconsBySide(
    entries: Map<String, ClientSession.RawHighlight>,
  ): Map<String, List<GutterIcon>> =
    entries.entries
      .mapNotNull { (entryKey, highlight) ->
        sideKeyOf(entryKey)?.let { side -> highlight.gutterIcon?.let { side to it } }
      }
      .groupBy({ it.first }, { it.second })
      .mapValues { (_, icons) -> GutterIcons.ordered(icons).sortedBy { it.offset } }

  /** A document's highlights for its own tab or editor: none from a diff side's markup. */
  internal fun withoutDiffSides(
    entries: Map<String, ClientSession.RawHighlight>,
  ): List<ClientSession.RawHighlight> = entries.filterKeys { sideKeyOf(it) == null }.values.toList()

  /**
   * What diff side [sideKey] shows without a file tab: its own markup and the document's, where the
   * backend's analysis puts e.g. the colours of an old revision's fields (`EditorImpl` paints
   * `getFilteredDocumentMarkupModel` and its own `getMarkupModel`).
   */
  internal fun ofSide(
    entries: Map<String, ClientSession.RawHighlight>,
    sideKey: String,
  ): List<ClientSession.RawHighlight> =
    entries
      .filterKeys { sideKeyOf(it) == sideKey || it.startsWith("$DOCUMENT_SOURCE:") }
      .values
      .toList()

  /**
   * The diff marks of each diff side in [entries], by side key: what a pane adds over its file
   * tab's own highlights. For a usage preview, its marked usages (`UsagePreviewPanel.highlight`).
   */
  internal fun marksBySide(
    entries: Map<String, ClientSession.RawHighlight>,
  ): Map<String, List<ClientSession.RawHighlight>> =
    entries.entries
      .filter { (_, highlight) ->
        highlight.diffMark != null || highlight.keyChains.any { USAGE_KEY in it }
      }
      .groupBy({ sideKeyOf(it.key) }, { it.value })
      .filterKeys { it != null }
      .mapKeys { it.key!! }
}
