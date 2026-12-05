package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.text.style.LineHeightStyle

/**
 * The line box Swing gives a UI label: the font's ascent and descent, each rounded up to whole
 * units on its own ([ROUNDING_UP]), so each line is [height] high with its baseline [ascent] below
 * the line's top (row 171).
 *
 * Example: Inter 13 gives 13 + 4 = 17 (exact 12.594 + 3.139 = 15.733), baseline 13; Inter 12 gives
 * 12 + 3 = 15, baseline 12. Compose's own box for Inter 13 is 16. Only text that wraps uses it
 * (`uiWrappedText`); single-line text keeps Compose's box.
 *
 * ponytail: constants for the one UI font (as [EditorLineMetrics] has for JetBrains Mono); read the
 * tables if the UI font becomes a setting.
 */
internal data class UiLineBox(val ascent: Int, val descent: Int) {
  val height
    get() = ascent + descent

  companion object {
    /** Inter's `hhea` ascent 2728 and descent 680 of 2816 units per em. */
    private const val ASCENT_EM = 2728f / 2816f
    private const val DESCENT_EM = 680f / 2816f

    fun of(fontSize: Float) =
      UiLineBox(
        ascent = (ROUNDING_UP + ASCENT_EM * fontSize).toInt(),
        descent = (ROUNDING_UP + DESCENT_EM * fontSize).toInt(),
      )

    /**
     * Puts the font's own box inside [height] the way Swing does, the extra room above being
     * `ascent − exact ascent` of the extra `height − exact height`, e.g. Inter 13: (13 − 12.594) /
     * (17 − 15.733) ≈ 0.32, so the baseline lands [ascent] below the line's top.
     */
    fun lineHeightStyle(fontSize: Float): LineHeightStyle {
      val box = of(fontSize)
      val topRatio =
        (box.ascent - ASCENT_EM * fontSize) / (box.height - (ASCENT_EM + DESCENT_EM) * fontSize)
      return LineHeightStyle(
        alignment = LineHeightStyle.Alignment(topRatio),
        trim = LineHeightStyle.Trim.None,
      )
    }
  }
}
