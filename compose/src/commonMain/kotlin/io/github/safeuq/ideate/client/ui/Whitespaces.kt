package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.session.Whitespaces
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The whitespace paint scale, `getWhiteSpaceScale` (EditorPainter.java:1108): the editor font size
 * over `FontPreferences.DEFAULT_FONT_SIZE`, 13.
 */
internal fun whitespaceScale(fontSize: Float): Float = fontSize / 13f

/**
 * The columns one line marks ([whitespaceMarks] with the line's own choice): none when the marks
 * are off; with no selection (`null, null`) the line's whitespace alone decides; with a selection
 * the selection setting revives hidden characters inside the selection columns.
 */
internal fun lineWhitespaceColumns(
  lineText: String,
  whitespaces: Whitespaces,
  selectionStartColumn: Int?,
  selectionEndColumn: Int?,
): List<Int> =
  when {
    !whitespaces.shown -> emptyList()
    selectionStartColumn == null || selectionEndColumn == null ->
      whitespaceMarks(lineText, whitespaces, -1, -1)
    else -> whitespaceMarks(lineText, whitespaces, selectionStartColumn, selectionEndColumn)
  }

/**
 * A feature's size at a scale, `calcFeatureSize` (EditorPainter.java:998-1000): the unscaled size
 * scaled and rounded, never below 1.
 */
internal fun featureSize(unscaled: Int, scale: Float): Int = max(1, (scale * unscaled).roundToInt())

/**
 * The columns (indexes into `lineText`) of the whitespace characters that get a mark, in order —
 * the port of `LineWhitespacePaintingStrategy.showWhitespaceAtOffset`
 * (LineWhitespacePaintingStrategy.java:48-61) over one line, as `EditorPainter` applies it
 * (`EditorPainter.java`:1025 checks the same three characters).
 *
 * The trailing edge is one past the last non-whitespace character (`CharArrayUtil.shiftBackward`
 * over the line plus 1, LineWhitespacePaintingStrategy.java:43) and the leading edge is the first
 * non-whitespace character (`CharArrayUtil.shiftForward`, :44). A line of only whitespace:
 * `shiftBackward` finds nothing and returns `minOffset - 1`, so the trailing edge is the line start
 * (0), and `shiftForward` over `[0, 0)` returns 0, so the leading edge is the line start too and
 * every character falls under the trailing setting.
 *
 * Before the leading edge the leading setting decides, at or after the trailing edge the trailing
 * setting, between them the inner setting; if that one is false the character is still shown when
 * the selection setting is true and the offset is inside the selection (`isOffsetInSelection`).
 * `selectionStart`/`selectionEnd` are columns in this line, end exclusive; `-1, -1` means the line
 * is not selected — what `EditorLine` gets when there is no selection (`EditorView.kt`:2060-2061).
 * `showAnyWhitespace` (:32-39) is only a shortcut; the result is the same without it.
 */
internal fun whitespaceMarks(
  lineText: String,
  settings: Whitespaces,
  selectionStart: Int,
  selectionEnd: Int,
): List<Int> {
  if (!settings.shown) return emptyList()
  val chars = " \t\u3000" // WHITESPACE_CHARS (LineWhitespacePaintingStrategy.java:11-12).
  // currentTrailingEdge = shiftBackward(chars, 0, len - 1) + 1 (update, :43).
  var offset = lineText.length - 1
  while (offset >= 0 && chars.indexOf(lineText[offset]) >= 0) offset--
  val trailingEdge = offset + 1
  // currentLeadingEdge = shiftForward(chars, 0, trailingEdge) (:44).
  var leadingEdge = 0
  while (leadingEdge < trailingEdge && chars.indexOf(lineText[leadingEdge]) >= 0) leadingEdge++
  val marks = ArrayList<Int>(trailingEdge)
  for (column in lineText.indices) {
    if (chars.indexOf(lineText[column]) < 0) continue
    val shown =
      if (column < leadingEdge) settings.leading
      else if (column >= trailingEdge) settings.trailing else settings.inner
    val inSelection =
      selectionStart >= 0 && selectionEnd >= 0 && column in selectionStart until selectionEnd
    if (shown || (settings.selection && inSelection)) marks.add(column)
  }
  return marks
}
