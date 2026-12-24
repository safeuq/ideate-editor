package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.session.LineColumns
import kotlin.math.roundToInt

/**
 * The columns of whole document lines, without hints and wraps, a letter wide each
 * (`EditorView.offsetToLogicalPosition`). The session asks it from its own thread, so [measurer]
 * must be one without a cache.
 */
internal class MeasuredColumns(
  private val charWidth: Float,
  private val measurer: TextMeasurer,
  private val style: TextStyle,
  private val tabSize: Int,
  private val density: Density,
) : LineColumns {
  private fun of(line: String) = RowColumns.of(line, charWidth, measurer, style, tabSize, density)

  override fun columnOf(line: String, index: Int) = (of(line).x(index) / charWidth).roundToInt()

  override fun indexAt(line: String, column: Int) = of(line).at(column * charWidth).roundToInt()
}

/**
 * `CloneCaretActionHandler.OUR_ACTIONS`: after one of these ⇧↑ and ⇧↓ go on from the carets they
 * added.
 */
internal val CLONE_CARET_ACTIONS =
  setOf(
    "EditorCloneCaretAbove",
    "EditorCloneCaretBelow",
    "EditorLeftWithSelection",
    "EditorRightWithSelection",
    "EditorUpWithSelection",
    "EditorDownWithSelection",
    "EditorLineStartWithSelection",
    "EditorLineEndWithSelection",
    "EditorPageUpWithSelection",
    "EditorPageDownWithSelection",
    "EditorPreviousWordWithSelection",
    "EditorNextWordWithSelection",
  )
