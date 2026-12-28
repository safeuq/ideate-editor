package io.github.safeuq.ideate.client.ui

import kotlin.math.ceil

/**
 * Java's `FontMetrics` rounding: `sun.font.FontDesignMetrics.roundingUpValue`, set to 0.95f in its
 * static initializer (JBR 25.0.4.1, javap); `getAscent()` is `(int)(roundingUpValue + ascent)`, the
 * same for the descent. Shared by [EditorLineMetrics] and [UiLineBox].
 */
internal const val ROUNDING_UP = 0.95f

/**
 * An editor line's vertical metrics in whole units, worked out as IntelliJ does
 * (`EditorView.createNewMetrics` and the overhangs after it, lines 841 to 850 in 263.7307.200, and
 * the full line height caret at 829 and 847-850).
 *
 * Example, JetBrains Mono 12 with line spacing 1.2: font height 13 + 4 = 17, [lineHeight] 21,
 * [descent] 6, [baseline] 15, [caretTop] 2, [caretHeight] 17. Size 13: 14 + 4 = 18, 22, 6, 16, 2,
 * 18. JetBrains Client measured 21 and 15 at size 12 (row 156, 2026-12-04).
 */
internal data class EditorLineMetrics(
  val lineHeight: Int,
  /** From the line's top. */
  val baseline: Int,
  /** The room under the baseline, IntelliJ's `myDescent`: the font's plus half the extra space. */
  val descent: Int,
  /** From the line's top. */
  val caretTop: Int,
  val caretHeight: Int,
) {
  companion object {

    /**
     * JetBrains Mono's `hhea` ascent 1020 and descent 300 of 1000 units per em; leading 0.
     *
     * ponytail: constants for the one editor font (as in EditorEffects.kt); read the tables if the
     * font becomes a setting.
     */
    private const val ASCENT_EM = 1.02f
    private const val DESCENT_EM = 0.30f
    const val HEIGHT_EM = ASCENT_EM + DESCENT_EM

    fun of(
      fontSize: Float,
      lineSpacing: Float,
      fullLineHeightCaret: Boolean = false,
    ): EditorLineMetrics {
      val ascent = (ROUNDING_UP + ASCENT_EM * fontSize).toInt()
      val fontDescent = (ROUNDING_UP + DESCENT_EM * fontSize).toInt()
      val fontHeight = ascent + fontDescent
      val lineHeight = ceil(fontHeight * lineSpacing).toInt()
      val descent = fontDescent + (lineHeight - fontHeight) / 2
      val topOverhang = fontHeight - lineHeight + descent - fontDescent
      val bottomOverhang = fontDescent - descent
      // IS_FULL_LINE_HEIGHT_CURSOR (EditorSettingsExternalizable.java:102): a full line height
      // caret starts at the line top, so it overhangs nothing (EditorView.java:829, 847-850).
      return EditorLineMetrics(
        lineHeight = lineHeight,
        baseline = lineHeight - descent,
        descent = descent,
        caretTop = if (fullLineHeightCaret) 0 else -topOverhang,
        caretHeight =
          if (fullLineHeightCaret) lineHeight else lineHeight + topOverhang + bottomOverhang,
      )
    }
  }
}
