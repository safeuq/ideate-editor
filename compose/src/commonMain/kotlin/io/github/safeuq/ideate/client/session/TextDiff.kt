package io.github.safeuq.ideate.client.session

import com.intellij.diff.comparison.ByLineRt
import com.intellij.diff.comparison.ByWordRt
import com.intellij.diff.comparison.CancellationChecker
import com.intellij.diff.comparison.ComparisonPolicy
import com.intellij.diff.comparison.DiffTooBigException
import com.intellij.util.diff.DiffConfig
import com.jetbrains.rd.ide.model.DiffMarkerType

/** The path of a [TextDiff]'s tab starts with this; a backend's diff has `diff:<number>:…`. */
private const val TEXT_DIFF_PREFIX = "diff:texts:"

private const val READ_ONLY_ICON = "expui/general/locked.svg"

/**
 * `TextDiffSettingsHolder`: what is over 4 lines from a change can be folded, but isn't at first.
 */
private val DEFAULT_FOLDING = DiffFolding(contextRange = 4, isExpanded = true)

/**
 * Two texts the client compares itself, e.g. the clipboard and a value of the debugger, in a diff
 * tab like the backend's (`DiffManager.showDiff` with a `SimpleDiffRequest`). Without a toolbar,
 * and neither side can be edited (D126).
 */
internal class TextDiff(
  val path: String,
  val title: String,
  private val titles: List<String>,
  private val texts: List<String>,
) {
  /** Each side's marks; without colours, so that another colour scheme can paint them again. */
  private val marks = List(2) { mutableListOf<ClientSession.RawHighlight>() }
  private val changes = mutableListOf<DiffChange>()

  init {
    try {
      compare()
    } catch (_: DiffTooBigException) {
      // Both texts still show, without marks. IntelliJ says so in a line over them (D126).
      changes.clear()
      marks.forEach { it.clear() }
    }
  }

  private fun keyOf(side: Int) = "$path:$side"

  /** `ComparisonManagerImpl.compareLinesInner`: by line, then by word inside each change. */
  private fun compare() {
    val lines = texts.map { it.split('\n') }
    val starts = texts.map { DocumentLines.of(it).starts }
    val ranges =
      ByLineRt.compare(lines[0], lines[1], ComparisonPolicy.DEFAULT, CancellationChecker.EMPTY)
    var tooBig = 0
    for (range in ranges.iterateChanges()) {
      val change = DiffChange(range.start1, range.end1, range.start2, range.end2)
      val blocks =
        if (change.isOneSided || tooBig >= DiffConfig.MAX_BAD_LINES) null
        else
          try {
            blocksOf(change, starts)
          } catch (_: DiffTooBigException) {
            tooBig++
            null
          }
      if (blocks == null) mark(change, starts)
      else blocks.forEach { (part, words) -> mark(part, starts, words) }
    }
  }

  private val DiffChange.isOneSided
    get() = start1 == end1 || start2 == end2

  /** `createInnerWordFragments`: [change] cut where whole lines match, with each part's words. */
  private fun blocksOf(
    change: DiffChange,
    starts: List<IntArray>,
  ): List<Pair<DiffChange, List<Pair<IntRange, IntRange>>>> {
    fun chunk(side: Int, first: Int, end: Int) =
      texts[side].substring(starts[side][first], starts[side].getOrElse(end) { texts[side].length })
    val blocks =
      ByWordRt.compareAndSplit(
        chunk(0, change.start1, change.end1),
        chunk(1, change.start2, change.end2),
        ComparisonPolicy.DEFAULT,
        CancellationChecker.EMPTY,
      )
    var line1 = change.start1
    var line2 = change.start2
    return blocks.mapIndexed { index, block ->
      val isLast = index == blocks.lastIndex
      val end1 = if (isLast) change.end1 else line1 + block.newlines1
      val end2 = if (isLast) change.end2 else line2 + block.newlines2
      val part = DiffChange(line1, end1, line2, end2)
      line1 = end1
      line2 = end2
      part to
        block.fragments.map {
          (it.startOffset1..<it.endOffset1) to (it.startOffset2..<it.endOffset2)
        }
    }
  }

  /** `SimpleDiffChange.installHighlighter`: the lines of [change] and its [words] on both sides. */
  private fun mark(
    change: DiffChange,
    starts: List<IntArray>,
    words: List<Pair<IntRange, IntRange>> = emptyList(),
  ) {
    changes += change
    // DiffUtil.getDiffType
    val type =
      when {
        change.start1 == change.end1 -> DiffMarkerType.INSERTED
        change.start2 == change.end2 -> DiffMarkerType.DELETED
        else -> DiffMarkerType.MODIFIED
      }
    val sides = listOf(change.start1 to change.end1, change.start2 to change.end2)
    sides.forEachIndexed { side, (first, end) ->
      val length = texts[side].length
      val start = starts[side].getOrElse(first) { length }
      val isEmpty = first == end
      // DiffUtil.getLinesRange: without the last line's break.
      val last = if (isEmpty) start else starts[side].getOrElse(end) { length + 1 } - 1
      add(side, start, last, layer = 0, DiffMark(type, block = true, emptyRange = isEmpty))
      for (word in words) {
        val range = if (side == 0) word.first else word.second
        val from = start + range.first
        add(side, from, start + range.last + 1, layer = 1, DiffMark(wordType(word), block = false))
      }
    }
  }

  private fun wordType(word: Pair<IntRange, IntRange>) =
    when {
      word.first.isEmpty() -> DiffMarkerType.INSERTED
      word.second.isEmpty() -> DiffMarkerType.DELETED
      else -> DiffMarkerType.MODIFIED
    }

  private fun add(side: Int, start: Int, end: Int, layer: Int, mark: DiffMark) {
    marks[side] +=
      ClientSession.RawHighlight(
        id = marks[side].size.toLong(),
        start = start,
        end = end,
        layer = layer,
        keyChains = emptyList(),
        gutterIconPaths = emptyList(),
        info = null,
        thinErrorStripeMark = false,
        modelName = "TextDiff",
        diffMark = mark,
      )
  }

  /** The panes' editors with the colours of [scheme], by side key. */
  fun editors(scheme: EditorScheme?): Map<String, EditorFile> =
    texts.indices.associate { side ->
      val colours = scheme?.let { DiffMarks.toHighlights(marks[side], it) }.orEmpty()
      keyOf(side) to
        EditorFile(keyOf(side), texts[side], colours.sortedBy { it.layer }, emptyList())
    }

  fun tab() =
    DiffTab(
      sides =
        titles.mapIndexed { side, title ->
          DiffSide(title, keyOf(side), titleIcon = READ_ONLY_ICON)
        },
      changes = changes,
      folding = DEFAULT_FOLDING,
    )

  companion object {
    fun path(number: Int) = TEXT_DIFF_PREFIX + number

    /** `StringUtil.convertLineSeparators`, as a document has its text. */
    fun textOf(text: String) = text.replace("\r\n", "\n").replace('\r', '\n')
  }
}

/** Whether the tab at [path] is a [TextDiff], which only this session knows. */
internal fun isTextDiff(path: String) = path.startsWith(TEXT_DIFF_PREFIX)

/** With [diff] in a selected tab after the selected one, as `withTerminalTab` puts a terminal. */
internal fun SessionState.withTextDiff(diff: TextDiff): SessionState {
  val index =
    indexForNewTab(
      editors.map { it.path },
      selectedEditor.takeIf { !splitters.options.opensAtTheEnd },
    )
  val file = EditorFile(diff.path, "", emptyList(), emptyList(), title = diff.title)
  return copy(
    editors = editors.take(index) + file + editors.drop(index),
    diffs = diffs + (diff.path to diff.tab()),
    embeddedEditors = embeddedEditors + diff.editors(scheme),
    selectedEditor = diff.path,
  )
}

/** Without what the closed [TextDiff] at [path] showed; its tab goes with [withoutEditor]. */
internal fun SessionState.withoutTexts(path: String): SessionState {
  if (!isTextDiff(path)) return this
  val keys = diffs[path]?.sides.orEmpty().map { it.key }.toSet()
  return copy(diffs = diffs - path, embeddedEditors = embeddedEditors - keys)
}

/**
 * Without the tabs of [TextDiff]s, for what outlives the session: they are neither saved nor taken
 * over by the next one, which couldn't show their texts.
 */
internal fun SessionState.withoutTextDiffs(): SessionState =
  editors.map { it.path }.filter(::isTextDiff).fold(this, SessionState::withoutEditor)
