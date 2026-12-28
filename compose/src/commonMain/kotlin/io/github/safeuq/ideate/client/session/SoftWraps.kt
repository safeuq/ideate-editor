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
 * @property consoles whether consoles are wrapped, until "Soft-Wrap" of their toolbar says
 *   otherwise
 * @property previews whether previews are, e.g. Find in Files'
 * @property indent spaces a wrapped row starts further right than its line's text; null puts it at
 *   the left edge
 */
data class SoftWrapSettings(
  val masks: String? = DEFAULT_MASKS,
  val indent: Int? = 0,
  val consoles: Boolean = false,
  val previews: Boolean = false,
) {
  /**
   * Whether an editor of [kind] with [fileName] is wrapped: always with a very long line
   * (`shouldSoftWrapsBeForced`), else as the user [toggled] it with "Soft-Wrap", else by the
   * setting of its kind; in the main editor by the masks. A diff's sides must keep their rows next
   * to each other, and an embedded field is a few lines high: both are never wrapped.
   */
  fun isWrapped(
    fileName: String,
    toggled: Boolean?,
    longestLine: Int,
    kind: EditorKind = EditorKind.MAIN_EDITOR,
  ): Boolean {
    val byDefault =
      when (kind) {
        EditorKind.MAIN_EDITOR ->
          masks.orEmpty().split(';').any { mask ->
            mask.isNotBlank() && maskRegex(mask.trim()).matches(fileName)
          }
        EditorKind.CONSOLE -> consoles
        EditorKind.PREVIEW -> previews
        EditorKind.EMBEDDED,
        EditorKind.DEFINITION,
        EditorKind.DIFF_SIDE -> return false
      }
    return longestLine > FORCE_LIMIT || toggled ?: byDefault
  }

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
 * @param previous the wraps before an edit: lines it did not change keep theirs, so that a key
 *   press in a large file wraps one line
 * @param wideWidth the width of a Chinese, Japanese or Korean character, which comes from another
 *   font; measured only for a text that has one
 * @param tabSize 0 takes a tab as one column wide
 * @param change what made [text] out of [previous]'s text, if known ([DocumentLines.of])
 */
class SoftWraps(
  private val text: String,
  private val visibleWidth: Float,
  private val charWidth: Float,
  private val signWidth: Float,
  private val customIndent: Int? = 0,
  hintWidths: Map<Int, Float> = emptyMap(),
  previous: SoftWraps? = null,
  private val wideWidth: Lazy<Float>? = null,
  change: TextChange? = null,
  private val tabSize: Int = 0,
) {
  private val maxWidthAtWrap = visibleWidth - signWidth
  // Sorted arrays: a lookup in a map for every character takes longer than the wrapping.
  private val hintOffsets = hintWidths.keys.toIntArray().also { it.sort() }
  private val hintSizes = FloatArray(hintOffsets.size) { hintWidths.getValue(hintOffsets[it]) }
  private var starts = IntArray(0)

  private fun lineEnd(line: Int) = if (line + 1 < starts.size) starts[line + 1] - 1 else text.length

  /** By the first line of a row, its breaks from the row's start; null for a row that has room. */
  private var wraps = arrayOfNulls<List<SoftWrap>>(0)

  /** By their first line, the rows with folds. */
  private val folded = HashMap<Int, VisualLines.Row>()

  /** The rows of the whole text. */
  fun rows(lineStarts: IntArray, regions: List<FoldRegion>): VisualLines {
    starts = lineStarts
    wraps = arrayOfNulls(lineStarts.size)
    folded.clear()
    val visual = VisualLines(lineStarts, text.length, regions, ::of)
    // Not kept longer: each one would keep the one before it.
    unchanged = null
    return visual
  }

  private var unchanged =
    previous
      ?.takeIf {
        it.visibleWidth == visibleWidth &&
          it.charWidth == charWidth &&
          it.signWidth == signWidth &&
          it.wideWidth === wideWidth &&
          it.tabSize == tabSize &&
          it.customIndent == customIndent
      }
      ?.let { Unchanged(it, DocumentLines.changeFrom(it.text, text, change)) }

  /** Known from the text before when only other characters were typed. */
  private val hasWide: Boolean =
    unchanged?.takeIf { !it.hadWide }?.let { hasWide(it.changed) } ?: hasWide(text.indices)

  private fun hasWide(range: IntRange) = range.any { isWide(text[it]) }

  /** The most a character takes that isn't wide: with a tab in the text its full size. */
  private val widestPlain = if (tabSize > 1 && '\t' in text) tabSize * charWidth else charWidth

  /** The width of the characters in [start, end). */
  private fun width(start: Int, end: Int): Float =
    if (hasWide && end - start == 1 && isWide(text[start])) wideWidth?.value ?: charWidth
    else (end - start) * charWidth

  /** The lines before and after the edit that made [text] out of [old]'s text. */
  private inner class Unchanged(private val old: SoftWraps, change: TextChange) {
    private val moved = text.length - old.text.length
    private val before = change.start
    private val after = text.length - change.start - change.insertedLength

    val hadWide
      get() = old.hasWide

    val changed
      get() = before until text.length - after

    /**
     * The breaks the row of [line], the text [start, end), had before the edit; null when it or its
     * folds or hints changed.
     */
    fun of(line: Int, start: Int, end: Int, row: VisualLines.Row?): List<SoftWrap>? {
      val shift =
        when {
          end <= before -> 0
          start >= text.length - after -> moved
          else -> return null
        }
      val oldLine = if (end <= before) line else line - starts.size + old.starts.size
      if (oldLine !in old.starts.indices || old.starts[oldLine] != start - shift) return null
      // Asked only when there is one: each lookup makes an object of the number.
      val oldRow = if (old.folded.isEmpty()) null else old.folded[oldLine]
      val sameText =
        if (row == null || oldRow == null)
          row == null && oldRow == null && old.lineEnd(oldLine) == end - shift
        else samePieces(row, oldRow, shift)
      return old.wraps[oldLine]?.takeIf { sameText && sameHints(start, end, shift) }
    }

    private fun samePieces(row: VisualLines.Row, oldRow: VisualLines.Row, shift: Int) =
      row.pieces.size == oldRow.pieces.size &&
        row.pieces.indices.all { index ->
          val piece = row.pieces[index]
          val oldPiece = oldRow.pieces[index]
          piece.start - shift == oldPiece.start &&
            piece.end - shift == oldPiece.end &&
            piece.region?.placeholder == oldPiece.region?.placeholder
        }

    private fun sameHints(start: Int, end: Int, shift: Int): Boolean {
      var index = firstHint(start)
      var oldIndex = old.firstHint(start - shift)
      while (index < hintOffsets.size && hintOffsets[index] <= end) {
        if (
          oldIndex == old.hintOffsets.size ||
            hintOffsets[index] - shift != old.hintOffsets[oldIndex] ||
            hintSizes[index] != old.hintSizes[oldIndex]
        )
          return false
        index++
        oldIndex++
      }
      return oldIndex == old.hintOffsets.size || old.hintOffsets[oldIndex] > end - shift
    }
  }

  /** The breaks of a whole document line, or of the lines a fold joins ([LineWraps]). */
  private fun of(line: Int, start: Int, end: Int, foldedRow: VisualLines.Row?): List<SoftWrap> {
    if (foldedRow != null) folded[line] = foldedRow
    val firstHint = firstHint(start)
    val hasHints = firstHint < hintOffsets.size && hintOffsets[firstHint] <= end
    val length = foldedRow?.length ?: (end - start)
    if (!hasHints && !hasWide && length * widestPlain <= visibleWidth) return emptyList()
    val breaks =
      unchanged?.of(line, start, end, foldedRow)
        ?: wrap(
            foldedRow ?: VisualLines.Row(line, line, listOf(VisualLines.Piece(start, end))),
            firstHint,
          )
          .map { it.copy(offset = it.offset - start) }
    wraps[line] = breaks
    return breaks
  }

  /** The index of the first hint at or after [offset]. */
  private fun firstHint(offset: Int): Int {
    var low = 0
    var high = hintOffsets.size
    while (low < high) {
      val middle = (low + high) / 2
      if (hintOffsets[middle] < offset) low = middle + 1 else high = middle
    }
    return low
  }

  private fun wrap(row: VisualLines.Row, firstHint: Int): List<SoftWrap> {
    var hint = firstHint
    /** The width of the hints at [offset]; the index only moves back after a break. */
    fun hintWidth(offset: Int): Float {
      while (hint > 0 && hintOffsets[hint - 1] >= offset) hint--
      while (hint < hintOffsets.size && hintOffsets[hint] < offset) hint++
      return if (hint < hintOffsets.size && hintOffsets[hint] == offset) hintSizes[hint] else 0f
    }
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
        else {
          val hintBefore = hintWidth(offset)
          if (text[offset] == '\t') nextTabStop(x + hintBefore, charWidth, tabSize) - x
          else width(offset, end) + hintBefore
        }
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

    /** Characters compared at once ([Unchanged]). */
    /** `Rule.DEFAULT_WEIGHT` and `NON_ID_WEIGHT`. */
    const val SIGN_WEIGHT = 10
    const val OTHER_WEIGHT = 4
    const val BREAK_AFTER = ",;)"
    const val BREAK_BEFORE = "(."
  }
}

/**
 * Characters two columns wide in Unicode's `EastAsianWidth`, and the emoji of one `Char`. A pair of
 * surrogates (most emoji) counts as two columns already.
 *
 * shortcut: letters of other scripts count as one column; measure each when a row of them is cut at
 * the right edge.
 */
internal fun isWide(character: Char): Boolean =
  character >= '\u1100' &&
    when (character) {
      in '\u1100'..'\u115f',
      in '\u2e80'..'\ua4cf',
      in '\ua960'..'\ua97f',
      in '\uac00'..'\ud7a3',
      in '\uf900'..'\ufaff',
      in '\ufe30'..'\ufe6f',
      in '\uff00'..'\uff60',
      in '\uffe0'..'\uffe6' -> true
      else -> character in WIDE_EMOJI
    }

private const val WIDE_EMOJI =
  "\u231a\u231b\u23e9\u23ea\u23eb\u23ec\u23f0\u23f3\u2614\u2615\u26a1\u26bd\u26be\u26c4\u26c5" +
    "\u26d4\u26ea\u26f2\u26f3\u26f5\u26fa\u26fd\u2705\u270a\u270b\u2728\u274c\u274e\u2753\u2754" +
    "\u2755\u2757\u2795\u2796\u2797\u27b0\u27bf\u2b1b\u2b1c\u2b50\u2b55"
