package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.VisualLines

/**
 * The column Home moves the caret to on a logical line, as IntelliJ's `moveCaretToLineStart` does
 * (`EditorActionUtil.java`:440-488; no soft wrap and no fold before the caret here): with Smart
 * Home off (`SMART_HOME`, `EditorSettingsExternalizable.java`:99) column 0; at column 0 the smart
 * indent column ([findSmartIndentColumn], `EditorActionUtil.java`:546-554) — the first non-space
 * column of this line, of the line above, and so on up; otherwise the first non-space column of
 * this line when it is before the caret, else 0. Non-space means not `' '`, `'\t'`, `'\n'` or
 * `'\r'` ([findFirstNonSpaceOffsetInRange], `EditorActionUtil.java`:582-590).
 *
 * The column is clamped to this line's length: without virtual space the caret cannot go past the
 * end of a blank line (IntelliJ's own step, not part of `moveCaretToLineStart`).
 */
internal fun homeColumn(
  lineText: (Int) -> String,
  line: Int,
  caretColumn: Int,
  smartHome: Boolean,
): Int {
  if (!smartHome) return 0
  val text = lineText(line)
  val column =
    if (caretColumn == 0) {
      var searchLine = line
      var found = -1
      while (searchLine >= 0 && found < 0) {
        found = firstNonSpaceColumn(lineText(searchLine))
        searchLine--
      }
      if (found < 0) 0 else found
    } else {
      val firstNonSpace = firstNonSpaceColumn(text)
      if (firstNonSpace in 0 until caretColumn) firstNonSpace else 0
    }
  return minOf(column, text.length)
}

/**
 * The first column of `text` that is not `' '`, `'\t'`, `'\n'` or `'\r'`, -1 when the line has none
 * (`findFirstNonSpaceOffsetInRange`, `EditorActionUtil.java`:582-590).
 */
private fun firstNonSpaceColumn(text: String): Int {
  for (column in text.indices) {
    val character = text[column]
    if (character != ' ' && character != '\t' && character != '\n' && character != '\r')
      return column
  }
  return -1
}

/**
 * The offset End moves the caret to, as IntelliJ's `moveCaretToLineEnd(editor, isWithSelection,
 * ignoreTrailingWhitespace)` does (`EditorActionUtil.java`:604-660): `newOffset` starts at the
 * row's end and walks back over `' '` and `'\t'` only, not below the line's start (:636-645); the
 * caret goes to the row's end when there is no trailing whitespace, it is already at `newOffset`,
 * or the action does not ignore trailing whitespace, and to `newOffset` otherwise (:647-658).
 * `LineEndAction.java`:22 and `LineEndWithSelectionAction.java`:30 both pass `!(editor instanceof
 * TextComponentEditor)`, true for a real editor.
 */
internal fun endOffset(
  text: String,
  rowEnd: Int,
  lineStart: Int,
  caret: Int,
  ignoreTrailingWhitespace: Boolean = true,
): Int {
  var newOffset = rowEnd
  var index = rowEnd - 1
  while (index >= lineStart && (text[index] == ' ' || text[index] == '\t')) {
    newOffset = index
    index--
  }
  return if (newOffset == rowEnd || newOffset == caret || !ignoreTrailingWhitespace) rowEnd
  else newOffset
}

/**
 * Where Left and Right move the caret with a selection, as `MoveCaretLeftOrRightHandler.doExecute`
 * does (`MoveCaretLeftOrRightHandler.java`:32-67): with a selection and the caret inside it,
 * endpoints included (:37-48), the caret drops the selection and goes to the selection's end for
 * right and its start for left; otherwise it steps one character (:67). The step is unclamped;
 * `moveTo` clamps it to the text.
 */
internal fun leftRightTarget(
  caret: Int,
  selectionStart: Int,
  selectionEnd: Int,
  right: Boolean,
): Int {
  val low = minOf(selectionStart, selectionEnd)
  val high = maxOf(selectionStart, selectionEnd)
  if (low != high && caret in low..high) return if (right) high else low
  return if (right) caret + 1 else caret - 1
}

/**
 * The offset Up and Down start from with a selection, as `MoveCaretUpOrDownHandler.doExecute` does
 * (`MoveCaretUpOrDownHandler.java`:23-33): the caret first goes to the selection's end for down and
 * its start for up — whichever way the selection was made — and then moves one line from there;
 * without a selection it stays where it is.
 */
internal fun upDownOrigin(
  caret: Int,
  selectionStart: Int,
  selectionEnd: Int,
  down: Boolean,
): Int {
  if (selectionStart == selectionEnd) return caret
  return if (down) maxOf(selectionStart, selectionEnd) else minOf(selectionStart, selectionEnd)
}

/**
 * Where the plain Up and Down arrows go and the column they keep, exactly what EditorView's
 * `arrowWithSelection` did: from the caret's row without a selection, or from the [upDownOrigin]'s
 * row with one (its column then becomes the kept one); one row up or down via
 * [VisualLines.offsetAt], which clamps a column past the row's end to that end. On the first row up
 * the target is 0 and on the last row down `textLength`, and the kept column is the column of that
 * target, as `moveTo`'s `keepColumn = false` branch sets it
 * (`currentVisual.columnOf(currentVisual.visualRowOf(target), target)`).
 */
internal fun verticalArrowTarget(
  visual: VisualLines,
  textLength: Int,
  caret: Int,
  selectionStart: Int,
  selectionEnd: Int,
  preferredColumn: Int,
  upward: Boolean,
): Pair<Int, Int> {
  var column = preferredColumn
  val row =
    if (selectionStart == selectionEnd) visual.visualRowOf(caret)
    else {
      val origin = upDownOrigin(caret, selectionStart, selectionEnd, down = !upward)
      column = visual.columnOf(visual.visualRowOf(origin), origin)
      visual.visualRowOf(origin)
    }
  return if (upward) {
    if (row > 0) visual.offsetAt(row - 1, column) to column
    else 0 to visual.columnOf(visual.visualRowOf(0), 0)
  } else {
    if (row + 1 < visual.rowCount) visual.offsetAt(row + 1, column) to column
    else textLength to visual.columnOf(visual.visualRowOf(textLength), textLength)
  }
}
