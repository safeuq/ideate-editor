package io.github.safeuq.ideate.client.ui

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
