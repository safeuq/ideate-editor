package io.github.safeuq.ideate.client.ui.terminal

/**
 * IntelliJ's `TerminalOutputScrollingModelImpl.scrollByLines` (Line Up / Line Down): the view's new
 * top, in px, [lines] lines from the line now at the top (line n starts at [topInset] + n ×
 * [lineHeight]). Reaching the first line shows the top inset (0); reaching the last top line shows
 * the bottom ([maxTop]), so the insets are never a step of their own.
 */
internal fun terminalTopAfterLines(
  top: Float,
  lines: Int,
  topInset: Float,
  lineHeight: Float,
  maxTop: Float,
): Float {
  fun lineAt(y: Float) = ((y - topInset) / lineHeight).toInt().coerceAtLeast(0)
  val lastTopLine = lineAt(maxTop)
  val target = (lineAt(top).coerceIn(0, lastTopLine) + lines).coerceIn(0, lastTopLine)
  return when {
    target >= lastTopLine -> maxTop
    target <= 0 -> 0f
    else -> topInset + target * lineHeight
  }
}

/**
 * `scrollByPages`' page (Page Up / Page Down): the whole lines that fit in the view, at least 1.
 */
internal fun terminalPageLines(height: Float, lineHeight: Float) =
  (height / lineHeight).toInt().coerceAtLeast(1)
