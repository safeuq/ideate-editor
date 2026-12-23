package io.github.safeuq.ideate.client.session

/**
 * A line broken before the character at [offset]; the row it starts is moved right by [indent] px.
 */
data class SoftWrap(val offset: Int, val indent: Float)

/**
 * Which editors break long lines and how far the next rows are indented (`options/editor.xml`,
 * `EditorSettingsExternalizable`).
 *
 * @property masks the file names, e.g. `*.md; *.txt`; null when soft wraps are off
 * @property indent spaces a wrapped row starts further right than its line's text; null puts it at
 *   the left edge
 */
data class SoftWrapSettings(val masks: String? = DEFAULT_MASKS, val indent: Int? = 0) {
  /**
   * Whether the main editor of [fileName] is wrapped: always with a very long line
   * (`shouldSoftWrapsBeForced`), else as the user [toggled] it with "Soft-Wrap", else by the masks.
   */
  fun isWrapped(fileName: String, toggled: Boolean?, longestLine: Int): Boolean =
    longestLine > FORCE_LIMIT ||
      (toggled
        ?: masks.orEmpty().split(';').any { mask ->
          mask.isNotBlank() && maskRegex(mask.trim()).matches(fileName)
        })

  private fun maskRegex(mask: String) =
    Regex(
      mask
        .map {
          when (it) {
            '*' -> ".*"
            '?' -> "."
            else -> Regex.escape(it.toString())
          }
        }
        .joinToString(""),
    )

  companion object {
    /** `SOFT_WRAP_FILE_MASKS_DEFAULT`. */
    const val DEFAULT_MASKS = "*.md; *.txt; *.rst; *.adoc"
    /** The advanced setting `editor.soft.wrap.force.limit`'s default. */
    private const val FORCE_LIMIT = 100_000
  }
}

/**
 * Where a long line is broken into rows, as IntelliJ's `SoftWrapEngine.generate` does; the backend
 * never hears of it (docs/plans/soft-wraps.md). All widths are px.
 *
 * shortcut: the default break rules for every language; Python, Markdown and Groovy have their own
 * (`LanguageLineWrapPositionStrategy`), when a user misses them.
 *
 * @param visibleWidth the text area without the scroll bar, shown or not: a width that depended on
 *   what wrapping changes would wrap the text again and again
 * @param signWidth the room kept for the sign before and the sign after a break
 * @param customIndent spaces a wrapped row starts further right than its line's text
 *   (`CUSTOM_SOFT_WRAP_INDENT`); null puts it at the left edge (`USE_CUSTOM_SOFT_WRAP_INDENT` off)
 * @param hintWidths the inline hints' widths by the offset they stand before
 */
class SoftWraps(
  private val text: String,
  private val visibleWidth: Float,
  private val charWidth: Float,
  private val signWidth: Float,
  private val customIndent: Int? = 0,
  private val hintWidths: Map<Int, Float> = emptyMap(),
) {
  private val maxWidthAtWrap = visibleWidth - signWidth

  /** The breaks in [row], a whole document line (or the lines a fold joins). */
  fun of(row: VisualLines.Row): List<SoftWrap> {
    if (hintWidths.isEmpty() && row.length * charWidth <= visibleWidth) return emptyList()
    val wraps = mutableListOf<SoftWrap>()
    val lineEnd = row.end
    var pieceIndex = 0
    var offset = row.pieces.first().start
    var x = 0f
    // The break lies between these two; -1 while not known.
    var minWrap = -1
    var minWrapAtFold = false
    var maxWrap = -1
    var textStart = -1
    var textStartX = 0f
    while (offset < lineEnd) {
      while (row.pieces[pieceIndex].end <= offset) pieceIndex++
      while (row.pieces[pieceIndex].start > offset) pieceIndex--
      val fold = row.pieces[pieceIndex].region
      val end = if (fold != null) row.pieces[pieceIndex].end else afterCharacter(offset)
      if (textStart < 0 && (fold != null || !isBlank(text[offset]))) {
        textStart = offset
        textStartX = x
      }
      x +=
        if (fold != null) fold.placeholder.length * charWidth
        else (end - offset) * charWidth + hintWidth(offset)
      if (end == lineEnd) x += hintWidth(end)
      if (minWrap < 0 || x <= maxWidthAtWrap && fold != null) {
        minWrap = end
        minWrapAtFold = fold != null
      } else {
        if (x > maxWidthAtWrap && maxWrap < 0) {
          maxWrap = offset
          if (maxWrap > minWrap && fold != null) minWrap = maxWrap
        }
        if (x > visibleWidth) {
          val wrap = if (minWrap >= maxWrap) minWrap else position(minWrap, maxWrap, minWrapAtFold)
          val indent =
            wraps.lastOrNull()?.indent
              ?: (signWidth +
                if (customIndent == null) 0f
                else customIndent * charWidth + if (textStart in 0 until wrap) textStartX else 0f)
          wraps += SoftWrap(wrap, indent)
          minWrap = -1
          maxWrap = -1
          x = indent
          offset = wrap
          continue
        }
      }
      offset = end
    }
    return wraps
  }

  private fun hintWidth(offset: Int) = if (hintWidths.isEmpty()) 0f else hintWidths[offset] ?: 0f

  private fun afterCharacter(offset: Int) =
    if (
      text[offset].isHighSurrogate() &&
        offset + 1 < text.length &&
        text[offset + 1].isLowSurrogate()
    )
      offset + 2
    else offset + 1

  private fun isInsidePair(offset: Int) =
    offset in 1 until text.length &&
      text[offset].isLowSurrogate() &&
      text[offset - 1].isHighSurrogate()

  /** `calcSoftWrapOffset`: a blank close to [max], else the best sign in between, else [max]. */
  private fun position(min: Int, max: Int, preferMin: Boolean): Int {
    if (canBreakAt(max)) return max
    var candidate = max
    repeat(LOOK_BACK) {
      if (candidate < min) return@repeat
      val before = if (isInsidePair(candidate - 1)) candidate - 2 else candidate - 1
      if (canBreakAt(before)) return candidate
      candidate = before
    }
    val best = bestSign(min - 1, max)
    return when {
      best < 0 -> if (preferMin) min else max
      best < min -> min
      best > max -> max
      isInsidePair(best) -> best - 1
      else -> best
    }
  }

  /** `LineWrapPositionStrategy.canWrapLineAtOffset`: blanks and East Asian characters. */
  private fun canBreakAt(offset: Int): Boolean {
    val character = text[offset]
    return isBlank(character) || character.code >= 0x2f00 && !character.isSurrogate()
  }

  /**
   * `GenericLineWrapPositionStrategy.calculateWrapPosition` with
   * `DefaultLineWrapPositionStrategy`'s rules, for a break in ([start], [last]]; -1 when no sign is
   * there.
   */
  private fun bestSign(start: Int, last: Int): Int {
    val weights = IntArray(last - start + 1)
    for (index in last downTo start + 1) {
      val character = text[index]
      when {
        isBlank(character) || character in BREAK_AFTER -> {
          var target = index + 1
          if (character != ' ') while (target < last && text[target] == ' ') target++
          if (target <= last) weights[target - start] = SIGN_WEIGHT
          if (isBlank(character)) weights[index - start] = SIGN_WEIGHT
        }
        character in BREAK_BEFORE -> weights[index - start] = SIGN_WEIGHT
        !isWordCharacter(character) && index > start + 1 && isWordCharacter(text[index - 1]) ->
          weights[index - start] = OTHER_WEIGHT
      }
    }
    var best = -1
    for (index in weights.indices.reversed()) {
      if (weights[index] == 0) continue
      if (
        best < 0 ||
          weights[index] > weights[best] &&
            weights[index].toLong() * index > weights[best].toLong() * best
      )
        best = index
    }
    return if (best < 0) -1 else best + start
  }

  private fun isBlank(character: Char) = character == ' ' || character == '\t'

  private fun isWordCharacter(character: Char) =
    character == '_' ||
      character == '$' ||
      character in '0'..'9' ||
      character in 'a'..'z' ||
      character in 'A'..'Z'

  private companion object {
    /** `BASIC_LOOK_BACK_LENGTH`. */
    const val LOOK_BACK = 10
    /** `Rule.DEFAULT_WEIGHT` and `NON_ID_WEIGHT`. */
    const val SIGN_WEIGHT = 10
    const val OTHER_WEIGHT = 4
    const val BREAK_AFTER = ",;)"
    const val BREAK_BEFORE = "(."
  }
}
