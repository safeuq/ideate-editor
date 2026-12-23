package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.terminal.CursorShape
import com.jediterm.terminal.HyperlinkStyle
import com.jediterm.terminal.TextStyle.Option
import com.jediterm.terminal.model.TerminalLine
import com.jediterm.terminal.model.TerminalTextBuffer
import com.jediterm.terminal.model.TextBufferChangesListener
import com.jediterm.terminal.util.CharUtils
import kotlinx.serialization.Serializable

/**
 * A color as the program asked for it: [Default] (no color set), a palette number from 0 to 255
 * (`\e[31m` is `Indexed(1)`), or an exact color (`\e[38;2;255;0;0m` is `Rgb(0xFFFF0000)`). The view
 * turns the first two into real colors with the editor scheme (spec 2.4), so a snapshot doesn't
 * change when the theme does.
 */
@Serializable
sealed interface TerminalPaint {
  @Serializable data object Default : TerminalPaint

  @Serializable data class Indexed(val index: Int) : TerminalPaint

  /** ARGB. */
  @Serializable data class Rgb(val argb: Long) : TerminalPaint
}

/**
 * A stretch of one line drawn with one style, starting at [column] (0-based). [text] has no NUL and
 * no double-width filler characters; [cells] is how many columns the run covers, which is larger
 * than `text.length` when it holds wide characters (e.g. 2 columns for `日`).
 */
@Serializable
data class TerminalRun(
  val column: Int,
  val cells: Int,
  val text: String,
  val foreground: TerminalPaint = TerminalPaint.Default,
  val background: TerminalPaint = TerminalPaint.Default,
  val bold: Boolean = false,
  val italic: Boolean = false,
  val underline: Boolean = false,
  val inverse: Boolean = false,
  /**
   * The OSC 8 target the run's text links to ([TerminalOsc8LinkInfo]), null outside OSC 8 links.
   */
  val linkUri: String? = null,
) {
  /** One wide character: `convert` gives each a run of its own. */
  val isWide
    get() = text.length != cells
}

/**
 * [wrapped]: JediTerm's `isWrapped`, true on a row whose line ran past the edge and continues on
 * the next row (`writeCharacters` sets it on the row the cursor leaves).
 */
@Serializable
data class TerminalScreenLine(val runs: List<TerminalRun>, val wrapped: Boolean) {
  /** The line as plain text, trailing spaces cut: `"red plain"`. */
  val text: String
    get() = fullText.trimEnd()

  /**
   * [text] with its trailing spaces. A wide character is one character on two cells (the filler is
   * dropped, as `CharBuffer.normalize` in IntelliJ's `TerminalUiUtils`), so offsets here aren't
   * columns: see [columnAt].
   */
  val fullText: String
    get() = buildString {
      var column = 0
      for (run in runs) {
        append(" ".repeat(maxOf(0, run.column - column))).append(run.text)
        column = run.column + run.cells
      }
    }

  /** The column where the character at [offset] of [fullText] starts, e.g. 4 for `a` in `日本ab`. */
  fun columnAt(offset: Int): Int {
    var column = 0
    var left = offset
    for (run in runs) {
      val gap = maxOf(0, run.column - column)
      if (left < gap) break
      left -= gap
      column = run.column
      if (left < run.text.length) return column + if (run.isWide) 0 else left
      left -= run.text.length
      column += run.cells
    }
    return column + left
  }

  /** The text of the characters that start in columns [from] until [to]. */
  fun textIn(from: Int, to: Int): String {
    val text = StringBuilder()
    var column = 0
    fun add(start: Int, part: String, wide: Boolean = false) {
      if (wide) {
        if (start in from until to) text.append(part)
      } else {
        val first = (from - start).coerceIn(0, part.length)
        text.append(part, first, (to - start).coerceIn(first, part.length))
      }
    }
    for (run in runs) {
      if (run.column > column) add(column, " ".repeat(run.column - column))
      add(run.column, run.text, run.isWide)
      column = run.column + run.cells
    }
    return text.toString()
  }
}

@Serializable
enum class TerminalCursorShape {
  BLOCK,
  UNDERLINE,
  BAR,
}

/** [column] and [row] are 0-based; [row] counts from the first screen row, not from the history. */
@Serializable
data class TerminalCursor(
  val column: Int,
  val row: Int,
  val visible: Boolean,
  val shape: TerminalCursorShape,
  val blinking: Boolean,
)

/**
 * What the terminal shows right now, copied out of JediTerm so the UI never touches its buffer:
 * [lines] are the history followed by the screen (the last [rows] lines). In the alternate buffer
 * (vim, less, top) there is no history, so [lines] is the screen only.
 */
@Serializable
data class TerminalScreen(
  val lines: List<TerminalScreenLine>,
  val columns: Int,
  val rows: Int,
  val cursor: TerminalCursor,
  val alternate: Boolean,
  /**
   * The logical lines and characters JediTerm dropped off the top of a full history since the tab
   * opened, as `TerminalDiscardedHistoryTracker` counts them; the links document's offsets start
   * there.
   */
  val discardedLines: Long = 0,
  val discardedChars: Long = 0,
) {
  /** Where the screen starts in [lines]; the cursor's row is counted from here. */
  val screenTop: Int
    get() = lines.size - rows

  companion object {
    val EMPTY =
      TerminalScreen(
        emptyList(),
        0,
        0,
        TerminalCursor(0, 0, false, TerminalCursorShape.BLOCK, false),
        false,
      )
  }
}

/** How many old lines JediTerm keeps (the plan's value; IntelliJ's own default is 5,000 too). */
internal const val TERMINAL_HISTORY_LINES = 5000

/**
 * Copies JediTerm's text buffer into [TerminalScreen]s. History lines never change once they are in
 * the history, so only the ones added since the last copy are converted. The copy starts over when
 * the history shrinks, when the width changes (JediTerm re-wraps old lines then), and while the
 * history is full (every new line pushes the oldest out, so the cached lines shift).
 */
internal class TerminalScreenReader(private val buffer: TerminalTextBuffer) {
  private var history = emptyList<TerminalScreenLine>()
  private var historyWidth = 0
  // Changed and read under the buffer's lock.
  private var discardedLines = 0L
  private var discardedChars = 0L

  init {
    // As `TerminalDiscardedHistoryTracker`. A cleared history isn't counted: the links document
    // then sees its lines change, which it sends as an update from the top.
    buffer.addChangesListener(
      object : TextBufferChangesListener {
        override fun linesDiscardedFromHistory(lines: List<TerminalLine>) {
          if (buffer.isUsingAlternateBuffer) return
          for (line in lines) {
            discardedChars += convert(line).documentText.length
            if (!line.isWrapped) {
              discardedLines++
              discardedChars++
            }
          }
        }
      },
    )
  }

  /** Call from any thread; it takes the buffer's lock. */
  fun read(cursor: TerminalCursor, alternate: Boolean): TerminalScreen {
    buffer.lock()
    try {
      val rows = buffer.height
      val screen = (0 until rows).map { convert(buffer.getLine(it)) }
      val historyLines =
        if (alternate) emptyList()
        else {
          val count = buffer.historyLinesCount
          if (
            count < history.size || buffer.width != historyWidth || count >= TERMINAL_HISTORY_LINES
          ) {
            history = emptyList()
          }
          historyWidth = buffer.width
          if (count > history.size)
            history =
              history + (history.size until count).map { convert(buffer.getLine(it - count)) }
          history
        }
      return TerminalScreen(
        historyLines + screen,
        buffer.width,
        rows,
        cursor,
        alternate,
        // The alternate screen is a document of its own with nothing dropped.
        if (alternate) 0 else discardedLines,
        if (alternate) 0 else discardedChars,
      )
    } finally {
      buffer.unlock()
    }
  }

  private fun convert(line: TerminalLine): TerminalScreenLine {
    val runs = mutableListOf<TerminalRun>()
    var column = 0
    line.forEachEntry { entry ->
      val raw = entry.text.toString()
      val style = entry.style
      fun add(chars: String, cells: Int) {
        val text = chars.replace(CharUtils.NUL_CHAR, ' ').replace(CharUtils.DWC.toString(), "")
        if (text.isNotEmpty())
          runs +=
            TerminalRun(
              column = column,
              cells = cells,
              text = text,
              foreground = style.foreground.toPaint(),
              background = style.background.toPaint(),
              bold = style.hasOption(Option.BOLD),
              italic = style.hasOption(Option.ITALIC),
              underline = style.hasOption(Option.UNDERLINED),
              inverse = style.hasOption(Option.INVERSE),
              linkUri = ((style as? HyperlinkStyle)?.linkInfo as? TerminalOsc8LinkInfo)?.uri,
            )
        column += cells
      }
      // An empty cell is NUL. A wide character is followed by a filler (DWC) and gets a run of its
      // own, so the view draws it on its two cells as `TerminalPanel.drawChars` draws one grapheme
      // at a time: text after it in the line can't drift off its cells.
      var narrow = StringBuilder()
      var index = 0
      while (index < raw.length) {
        val end = raw.offsetByCodePoints(index, 1)
        if (end < raw.length && raw[end] == CharUtils.DWC) {
          add(narrow.toString(), narrow.length)
          narrow = StringBuilder()
          add(raw.substring(index, end), 2)
          index = end + 1
        } else {
          narrow.append(raw, index, end)
          index = end
        }
      }
      add(narrow.toString(), narrow.length)
    }
    return TerminalScreenLine(runs, line.isWrapped)
  }
}

private fun com.jediterm.terminal.TerminalColor?.toPaint(): TerminalPaint =
  when {
    this == null -> TerminalPaint.Default
    isIndexed -> TerminalPaint.Indexed(colorIndex)
    else -> TerminalPaint.Rgb((toColor().rgb.toLong() and 0xFFFFFFL) or 0xFF000000L)
  }

internal fun CursorShape.toShape() =
  when (this) {
    CursorShape.BLINK_BLOCK,
    CursorShape.STEADY_BLOCK -> TerminalCursorShape.BLOCK
    CursorShape.BLINK_UNDERLINE,
    CursorShape.STEADY_UNDERLINE -> TerminalCursorShape.UNDERLINE
    CursorShape.BLINK_VERTICAL_BAR,
    CursorShape.STEADY_VERTICAL_BAR -> TerminalCursorShape.BAR
  }
