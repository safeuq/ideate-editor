package io.github.safeuq.ideate.client.session

import com.intellij.diff.comparison.ByWordRt
import com.intellij.diff.comparison.CancellationChecker
import com.intellij.diff.comparison.ComparisonPolicy
import com.intellij.diff.comparison.DiffTooBigException
import com.intellij.diff.util.Side
import com.intellij.diff.util.ThreeSide

/** What an icon in a merge's gutter does ([MergeMarks.icons]). */
internal enum class MergeOperation {
  ACCEPT,
  IGNORE,
  RESOLVE,
}

/**
 * How a merge's changes look in its three texts: IntelliJ's `ThreesideMergeHighlighters` and
 * `DiffViewerHighlighters`.
 */
internal object MergeMarks {
  /** The editor paints a block's border only when the block has a background. */
  const val TRANSPARENT = 0L

  /** Above that nobody waits for the words that differ. */
  private const val MAX_WORD_COMPARISON = 50_000

  /** A change's lines in [side]; those in the result move with it. */
  fun lines(change: MergeChange, side: ThreeSide): IntRange =
    if (side == ThreeSide.BASE) change.start..<change.end
    else change.fragment.getStartLine(side)..<change.fragment.getEndLine(side)

  /** The two texts beside the result show only their own changes (`TextMergeChange.isChange`). */
  fun isShown(change: MergeChange, side: ThreeSide): Boolean =
    sideOf(side)?.let(change.type::isChange) ?: true

  fun isDone(change: MergeChange, side: ThreeSide): Boolean =
    sideOf(side)?.let { it in change.resolvedSides } ?: change.isResolved

  /** The scheme's key of a change's colour, e.g. `DIFF_CONFLICT`. */
  fun colorKey(change: MergeChange): String = "DIFF_${change.type.type.name}"

  private fun sideOf(side: ThreeSide): Side? =
    when (side) {
      ThreeSide.LEFT -> Side.LEFT
      ThreeSide.RIGHT -> Side.RIGHT
      ThreeSide.BASE -> null
    }

  /**
   * The words that differ in each change: for each side the places in its lines
   * (`DiffUtil.compareThreesideInner`). A change with lines on one side only has none.
   */
  fun words(
    state: MergeState,
    left: List<String>,
    right: List<String>,
  ): List<List<List<IntRange>>> =
    state.changes.map { change ->
      val chunks = ThreeSide.map { side ->
        val lines = lines(change, side)
        if (lines.isEmpty() || !isShown(change, side) || isDone(change, side)) null
        else
          side
            .select(left, state.lines, right)
            .subList(lines.first, lines.last + 1)
            .joinToString("\n")
      }
      wordsOf(chunks)
    }

  private fun wordsOf(chunks: List<String?>): List<List<IntRange>> {
    val found = List(3) { mutableListOf<IntRange>() }
    // The result with each other text, or the two others where the change left no line in it.
    val pairs =
      if (chunks[1] == null) listOf(0 to 2)
      else listOf(1 to 0, 1 to 2).filter { chunks[it.second] != null }
    for ((one, two) in pairs) {
      val (first, second) = (chunks[one] ?: continue) to (chunks[two] ?: continue)
      if (first.length + second.length > MAX_WORD_COMPARISON) continue
      val fragments =
        try {
          ByWordRt.compare(first, second, ComparisonPolicy.DEFAULT, CancellationChecker.EMPTY)
        } catch (_: DiffTooBigException) {
          continue
        }
      for (fragment in fragments) {
        found[one] += fragment.startOffset1..<fragment.endOffset1
        found[two] += fragment.startOffset2..<fragment.endOffset2
      }
    }
    return found
  }

  /**
   * The changes in [side], whose lines start at [starts]: the whole lines, paler where the [words]
   * that differ are marked. One that is done has only its border left, in the gutter.
   *
   * shortcut: IntelliJ's border is dotted and goes through the text too; add it to EditorView with
   * the next work there.
   */
  fun highlights(
    state: MergeState,
    side: ThreeSide,
    starts: IntArray,
    textLength: Int,
    words: List<List<List<IntRange>>>,
    scheme: EditorScheme,
  ): List<Highlight> = buildList {
    state.changes.forEachIndexed { index, change ->
      if (!isShown(change, side)) return@forEachIndexed
      val lines = lines(change, side)
      val start = starts.getOrElse(lines.first) { textLength }
      val end =
        if (lines.isEmpty()) start else starts.getOrElse(lines.last + 1) { textLength + 1 } - 1
      val key = scheme.style(listOf(listOf(colorKey(change))))
      val color = key.background
      val isDone = isDone(change, side)
      val marked =
        if (isDone) emptyList()
        else words.getOrNull(index)?.get(side.index).orEmpty().filter { start + it.last < end }
      add(
        Highlight(
          id = index.toLong(),
          start = start,
          end = end,
          layer = 0,
          style =
            TextStyle(
              background =
                when {
                  isDone -> TRANSPARENT
                  marked.isEmpty() -> color
                  else ->
                    color?.let { DiffMarks.ignoredColor(it, key.foreground, scheme.background) }
                },
            ),
          errorStripeColor = key.errorStripeColor.takeIf { !isDone },
          wholeLines = true,
          emptyBlock = lines.isEmpty(),
          gutterBackground = if (isDone) TRANSPARENT else color,
          gutterBorder = color.takeIf { isDone },
        ),
      )
      marked.forEachIndexed { at, range ->
        add(
          Highlight(
            id = (index.toLong() + 1 shl 32) + at,
            start = start + range.first,
            end = start + range.last + 1,
            layer = 1,
            style = TextStyle(background = color),
          ),
        )
      }
    }
  }

  /** The icons of [side]'s gutter: Accept and Ignore beside the result, the magic wand in it. */
  fun icons(
    state: MergeState,
    side: ThreeSide,
    starts: IntArray,
    canResolve: (index: Int) -> Boolean,
  ): List<GutterIcon> {
    val from = sideOf(side)
    return state.changes.flatMapIndexed { index, change ->
      val operations =
        when {
          from == null ->
            if (!change.isResolved && canResolve(index)) listOf(MergeOperation.RESOLVE)
            else emptyList()
          change.hasActions(from) -> listOf(MergeOperation.ACCEPT, MergeOperation.IGNORE)
          else -> emptyList()
        }
      operations.map {
        GutterIcon(
          offset = starts.getOrElse(lines(change, side).first) { starts.last() },
          iconPaths = listOf(iconPath(it, from, change)),
          id = index.toLong() * MergeOperation.entries.size + it.ordinal,
          hasLeftAction = true,
          isNavigatable = true,
        )
      }
    }
  }

  /** What the icon with this id does, and to which change. */
  fun operation(iconId: Long): Pair<MergeOperation, Int> {
    val count = MergeOperation.entries.size
    return MergeOperation.entries[(iconId % count).toInt()] to (iconId / count).toInt()
  }

  private fun iconPath(operation: MergeOperation, from: Side?, change: MergeChange): String {
    val name =
      when (operation) {
        MergeOperation.ACCEPT ->
          if (change.oneSideTaken) if (from == Side.LEFT) "arrowRightDown" else "arrowLeftDown"
          else if (from == Side.LEFT) "arrowRight" else "arrow"
        MergeOperation.IGNORE -> "remove"
        MergeOperation.RESOLVE -> "magicResolve"
      }
    return "expui/diff/$name@14x14.svg"
  }
}
