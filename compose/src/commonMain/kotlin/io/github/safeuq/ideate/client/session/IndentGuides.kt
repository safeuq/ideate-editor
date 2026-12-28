package io.github.safeuq.ideate.client.session

/**
 * IntelliJ's indent guides, computed in the client: in split mode (263.7307.200) the backend sends
 * no `IndentGuideHighlighterModel`, so JetBrains Client's guides come from the frontend's own pass
 * (docs/split-protocol.md, "Indent guides"). A port of `IndentGuideCalculator.calculate` and
 * `IndentGuides.buildDescriptors` (platform/lang-impl, `codeInsight/daemon/impl/indentGuide`).
 *
 * Differences, all because the client has no lexer or PSI: comments are recognised from the
 * backend's syntax highlighting ([isComment]); a closing brace is `}`, `)` or `]` as the first
 * character of a line (IntelliJ asks the language's brace matcher, and `CodeBlockSupportHandler`
 * for languages like Ruby's `end`); `codeConstructStartLine`, which only feeds the "show the
 * block's start" hint, is not computed.
 */
object IndentGuides {
  /** IntelliJ's default, until the backend has sent the editor's own (`TextControlModel`). */
  const val TAB_SIZE = 4

  /** [guides] and what they were computed from. */
  class Made(
    val text: String,
    val comments: List<IntRange>,
    val tabSize: Int,
    val guides: List<IndentGuide>,
  )

  /**
   * The guides of [text], whose [comments] are in order and apart. IntelliJ's pass runs in the
   * background when the typing pauses; here a letter that leaves its line's indent and the comments
   * alone gives the very list of [previous] (issue 985). [change] made [text], if it is known.
   */
  fun after(
    previous: Made?,
    text: String,
    comments: List<IntRange>,
    change: TextChange?,
    tabSize: Int = TAB_SIZE,
  ): Made {
    val kept = previous?.takeIf { it.tabSize == tabSize && sameIndents(it, text, comments, change) }
    val guides = kept?.guides ?: compute(text, { isIn(comments, it) }, tabSize)
    return Made(text, comments, tabSize, guides)
  }

  private fun isIn(ranges: List<IntRange>, offset: Int): Boolean {
    val index = ranges.binarySearchBy(offset) { it.first }.let { if (it >= 0) it else -it - 2 }
    return index >= 0 && offset <= ranges[index].last
  }

  /** False also when finding out would take as long as computing. */
  private fun sameIndents(
    previous: Made,
    text: String,
    comments: List<IntRange>,
    change: TextChange?,
  ): Boolean {
    val before = previous.text
    val edit =
      if (text == before) TextChange(before, 0, 0, 0)
      else change?.takeIf { it.before === before } ?: return false
    val start = edit.start
    val oldEnd = start + edit.removedLength
    val newEnd = start + edit.insertedLength
    if ('\n' in before.substring(start, oldEnd) || '\n' in text.substring(start, newEnd))
      return false
    // Where a comment ends inside the changed text says nothing about the other lines.
    fun moved(old: Int, new: Int) =
      if (old < start) new == old
      else if (old > oldEnd) new == old + newEnd - oldEnd else new in start..newEnd
    val sameComments =
      comments.size == previous.comments.size &&
        comments.indices.all {
          val old = previous.comments[it]
          val new = comments[it]
          moved(old.first, new.first) && moved(old.last + 1, new.last + 1)
        }
    if (!sameComments) return false
    val lineStart = text.lastIndexOf('\n', start - 1) + 1
    fun lineIn(text: String, comments: List<IntRange>): Pair<Int, Boolean> {
      val end = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
      val indent = lineIndent(text, lineStart, end, previous.tabSize) { isIn(comments, it) }
      val first = (lineStart until end).firstOrNull { text[it] != ' ' && text[it] != '\t' }
      return indent to (first != null && text[first] in CLOSING_BRACES)
    }
    return lineIn(before, previous.comments) == lineIn(text, comments)
  }

  /** In columns; -1 for a line that is blank or a comment. */
  private inline fun lineIndent(
    text: String,
    start: Int,
    end: Int,
    tabSize: Int,
    isComment: (Int) -> Boolean,
  ): Int {
    var column = 0
    var offset = start
    while (offset < end) {
      when (text[offset]) {
        ' ' -> column++
        '\t' -> column = (column / tabSize + 1) * tabSize
        else -> break
      }
      offset++
    }
    return if (offset == end || isComment(offset)) -1 else column
  }

  fun compute(
    text: String,
    isComment: (Int) -> Boolean,
    tabSize: Int = TAB_SIZE,
  ): List<IndentGuide> {
    if (text.isEmpty()) return emptyList()
    // No list of boxed numbers and no loop over the text: this runs at every key press.
    var starts = IntArray(1024)
    var lines = 1
    var lineBreak = text.indexOf('\n')
    while (lineBreak >= 0) {
      if (lines == starts.size) starts = starts.copyOf(lines * 2)
      starts[lines++] = lineBreak + 1
      lineBreak = text.indexOf('\n', lineBreak + 1)
    }
    starts = starts.copyOf(lines)
    fun lineEnd(line: Int) = if (line + 1 < starts.size) starts[line + 1] - 1 else text.length
    fun firstNonWhitespace(line: Int): Int {
      var offset = starts[line]
      while (offset < lineEnd(line) && (text[offset] == ' ' || text[offset] == '\t')) offset++
      return offset
    }

    // Negative: the line is blank or a comment, and its indent (the absolute value) was taken from
    // the lines around it.
    val lineIndents =
      IntArray(starts.size) { lineIndent(text, starts[it], lineEnd(it), tabSize, isComment) }

    var topIndent = 0
    var line = 0
    while (line < lineIndents.size) {
      if (lineIndents[line] >= 0) {
        topIndent = lineIndents[line]
        line++
        continue
      }
      val startLine = line
      while (line < lineIndents.size && lineIndents[line] < 0) line++
      val bottomIndent = if (line < lineIndents.size) lineIndents[line] else topIndent
      var indent = minOf(topIndent, bottomIndent)
      // A blank run before a closing brace belongs to the block it closes.
      if (bottomIndent < topIndent && text.getOrNull(firstNonWhitespace(line)) in CLOSING_BRACES) {
        indent = topIndent
      }
      for (blankLine in startLine until line) lineIndents[blankLine] = -minOf(topIndent, indent)
    }

    val guides = mutableListOf<IndentGuide>()
    fun add(level: Int, start: Int, end: Int) {
      var startLine = start
      while (startLine > 0 && lineIndents[startLine] < 0) startLine--
      guides += IndentGuide(level, startLine, end)
    }
    val openLines = ArrayDeque(listOf(0))
    val openIndents = ArrayDeque(listOf(0))
    for (current in 1 until lineIndents.size) {
      val currentIndent = kotlin.math.abs(lineIndents[current])
      while (openIndents.isNotEmpty() && currentIndent <= openIndents.last()) {
        val level = openIndents.removeLast()
        val startLine = openLines.removeLast()
        // Only a block whose lines aren't all at the opening line's indent gets a guide.
        if (
          level > 0 && (startLine until current).any { level != kotlin.math.abs(lineIndents[it]) }
        ) {
          add(level, startLine, current)
        }
      }
      val previousIndent = kotlin.math.abs(lineIndents[current - 1])
      if (currentIndent - previousIndent > 1) {
        openLines.addLast(current - 1)
        openIndents.addLast(previousIndent)
      }
    }
    while (openIndents.isNotEmpty()) {
      val level = openIndents.removeLast()
      val startLine = openLines.removeLast()
      if (level > 0) add(level, startLine, lineIndents.size)
    }
    return guides
  }

  private val CLOSING_BRACES = setOf('}', ')', ']')
}
