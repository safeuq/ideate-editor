package io.github.safeuq.ideate.client.session

import kotlinx.serialization.Serializable

/**
 * One line's text annotation (Git blame, "Annotate with Git Blame") from a backend annotation
 * provider: `LineAnnotationStateModel` / `LineAnnotationPersistenceModel` (RdGutterModel, row 155
 * group E). [color] and [background] are ARGB; [color] null means the scheme's `ANNOTATIONS_COLOR`.
 */
@Serializable
data class LineAnnotation(
  val providerId: Int,
  val line: Int,
  val text: String,
  val tooltip: String?,
  val color: Long?,
  val background: Long?,
)

/**
 * The gutter's text annotation columns, as IntelliJ's EditorGutterComponentImpl
 * (`calcAnnotationsSize`, `paintAnnotations`) and EditorGutterLayout.createNewUILayout
 * (docs/plans/gutter-icons.md, group E).
 */
object TextAnnotations {
  /** EditorGutterComponentImpl.GAP_BETWEEN_ANNOTATIONS: added to a column that uses a margin. */
  const val GAP_BETWEEN_ANNOTATIONS = 5

  /**
   * JetBrains Client's backend action for the annotation column's menu
   * (TextAnnotationActionsConstants).
   */
  const val POPUP_ACTION_ID = "getTextAnnotationPopupActions"

  /** ActionPlaces.EDITOR_ANNOTATIONS_AREA_POPUP. */
  const val POPUP_PLACE = "EditorAnnotationsAreaPopup"

  /**
   * Where the columns go, in px. [textWidths]: per provider, in [providerIds] order, its widest
   * line text. Without annotations the gutter starts with [emptyArea] (Editor.Gutter
   * .emptyAnnotationAreaWidth) and the numbers come after [gap]; with them: a [gap]
   * (`isShowGapAfterAnnotations`), each column its widest text plus [between] (`useMargin`, the
   * text drawn [between]/2 in), then [gap] before the numbers. Example, normal density, one column
   * of 100: gap 4, column 4..109, numbers from 113 (64 - 8 + 4 + 105 + 4 without it).
   */
  fun columns(textWidths: List<Float>, emptyArea: Float, gap: Float, between: Float): Columns {
    val widths = textWidths.map { if (it > 0f) it + between else 0f }
    if (widths.all { it == 0f }) return Columns(emptyList(), emptyList(), emptyArea + gap)
    val lefts = widths.runningFold(gap) { left, width -> left + width }
    return Columns(lefts.dropLast(1), widths, lefts.last() + gap)
  }

  /** Column lefts and widths (px) and where the line numbers' area starts. */
  data class Columns(val lefts: List<Float>, val widths: List<Float>, val numbersLeft: Float) {
    /** The column index under [x], or null off the columns. */
    fun columnAt(x: Float): Int? =
      lefts.indices.firstOrNull { x >= lefts[it] && x < lefts[it] + widths[it] }
  }

  /** The line of each offset in [text], for the backend's per-line offsets. */
  fun lineStarts(text: String): IntArray {
    val starts = mutableListOf(0)
    text.forEachIndexed { index, char -> if (char == '\n') starts += index + 1 }
    return starts.toIntArray()
  }

  fun lineOf(starts: IntArray, offset: Int): Int {
    val index = starts.binarySearch(offset)
    return if (index >= 0) index else -index - 2
  }
}
