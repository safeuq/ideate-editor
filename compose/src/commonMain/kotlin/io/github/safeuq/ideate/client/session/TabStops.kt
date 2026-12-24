package io.github.safeuq.ideate.client.session

/**
 * Where a tab that starts at [x] ends (`EditorUtil.nextTabStop`), all from the line's left edge:
 * with a tab size of 4 a tab behind 3 characters is 1 wide and one behind 4 is 4 wide. Half a
 * character is added because the widths before the tab don't add up to a whole stop exactly.
 */
fun nextTabStop(x: Float, charWidth: Float, tabSize: Int): Float {
  if (tabSize <= 0) return x + charWidth
  val stop = tabSize * charWidth
  return (((x + charWidth / 2) / stop).toInt() + 1) * stop
}
