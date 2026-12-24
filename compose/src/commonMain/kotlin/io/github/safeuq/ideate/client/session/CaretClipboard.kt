package io.github.safeuq.ideate.client.session

/**
 * What Copy and Cut take, by caret and in the text's order, the ends exclusive: every caret's
 * selection, an empty one too, or the carets' lines with their line breaks when none has a
 * selection (`CopyAction.prepareSelectionToCopy`). Carets in one line take it once.
 */
internal fun copiedRanges(text: String, carets: List<EditorCaret>): Map<EditorCaret, IntRange> {
  val sorted = carets.sortedBy { it.offset }
  if (sorted.any { it.hasSelection })
    return sorted.associateWith { it.selectionStart until it.selectionEnd }
  return sorted
    .associateWith {
      val start = text.lastIndexOf('\n', it.offset - 1) + 1
      val lineBreak = text.indexOf('\n', it.offset)
      start until if (lineBreak < 0) text.length else lineBreak + 1
    }
    .entries
    .distinctBy { it.value.first }
    .associate { it.key to it.value }
}

/**
 * The text Copy and Cut put on the clipboard: the parts with a line break between them; a copied
 * line always ends with one (`EditorCopyPasteHelperImpl.getSelectedTextForClipboard`). A selection
 * that goes on behind the line's end has spaces there (`CaretImpl.getSelectedText`).
 */
internal fun copiedText(text: String, carets: List<EditorCaret>): String {
  val lines = carets.none { it.hasSelection }
  return copiedRanges(text, carets).entries.joinToString("\n") { (caret, range) ->
    val part = text.substring(range.first, range.last + 1)
    if (lines && !part.endsWith("\n")) part + "\n"
    else part + " ".repeat(caret.endPast - caret.startPast)
  }
}

/**
 * [text] for [count] carets, as `ClipboardTextPerCaretSplitter` splits it: a line for each, or the
 * same line for all when there is one; carets without a line get nothing. The protocol's
 * `ClipboardContent` is only text, so the backend doesn't know the places of copied parts either.
 */
internal fun pastedParts(text: String, count: Int): List<String> {
  if (count == 1) return listOf(text)
  val lines = text.split('\n')
  val single = lines.size == 1 || (lines.size == 2 && lines[1].isEmpty())
  return List(count) { if (single) lines[0] else lines.getOrElse(it) { "" } }
}
