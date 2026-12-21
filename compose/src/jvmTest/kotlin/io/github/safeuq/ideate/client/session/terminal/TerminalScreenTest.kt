package io.github.safeuq.ideate.client.session.terminal

import com.jediterm.core.input.KeyEvent
import com.jediterm.terminal.ArrayTerminalDataStream
import com.jediterm.terminal.CursorShape
import com.jediterm.terminal.TerminalDisplay
import com.jediterm.terminal.emulator.JediEmulator
import com.jediterm.terminal.emulator.mouse.MouseFormat
import com.jediterm.terminal.emulator.mouse.MouseMode
import com.jediterm.terminal.model.JediTerminal
import com.jediterm.terminal.model.StyleState
import com.jediterm.terminal.model.TerminalSelection
import com.jediterm.terminal.model.TerminalTextBuffer
import io.github.safeuq.ideate.client.ui.terminal.Cell
import io.github.safeuq.ideate.client.ui.terminal.terminalSelectedText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TerminalScreenTest {
  private val styleState = StyleState()
  private val buffer = TerminalTextBuffer(20, 4, styleState, TERMINAL_HISTORY_LINES)
  private val terminal =
    JediTerminal(
        object : TerminalDisplay {
          override fun setCursor(x: Int, y: Int) = Unit

          override fun setCursorShape(shape: CursorShape?) = Unit

          override fun beep() = Unit

          override fun scrollArea(top: Int, height: Int, dy: Int) = Unit

          override fun setCursorVisible(visible: Boolean) = Unit

          override fun useAlternateScreenBuffer(enabled: Boolean) = Unit

          override fun getWindowTitle() = ""

          override fun setWindowTitle(windowTitle: String) = Unit

          override fun getSelection(): TerminalSelection? = null

          override fun terminalMouseModeSet(mouseMode: MouseMode) = Unit

          override fun setMouseFormat(mouseFormat: MouseFormat) = Unit

          override fun ambiguousCharsAreDoubleWidth() = false
        },
        buffer,
        styleState,
      )
      .apply { setUrlHyperlinkFilter(TerminalOsc8HyperlinkFilter()) }

  private fun feed(text: String) {
    val emulator = JediEmulator(ArrayTerminalDataStream(text.toCharArray()), terminal)
    while (emulator.hasNext()) emulator.next()
  }

  private fun screen() =
    TerminalScreenReader(buffer)
      .read(TerminalCursor(0, 0, true, TerminalCursorShape.BLOCK, true), alternate = false)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Each wide character is a run of its own on two cells, so the text after it stays on its cells:
   * `日本ab` reads as `日` at 0, `本` at 2 and `ab` at 4.
   */
  @Test
  fun eachWideCharacterIsARunOnTwoCells() {
    feed("日本ab\r\n")
    assertEquals(
      listOf(TerminalRun(0, 2, "日"), TerminalRun(2, 2, "本"), TerminalRun(4, 2, "ab")),
      screen().lines.first().runs.filter { it.text.isNotBlank() }.map { it.copy(bold = false) },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/261
   *
   * A red word and a plain word are two runs.
   */
  @Test
  fun aRedWordAndAPlainWordAreTwoRuns() {
    feed("\u001b[31mred\u001b[0m plain\r\n")
    val runs = screen().lines.first().runs.filter { it.text.isNotBlank() }
    assertEquals(
      listOf(
        TerminalRun(0, 3, "red", foreground = TerminalPaint.Indexed(1)),
        TerminalRun(3, 6, " plain"),
      ),
      runs.map { it.copy(bold = false) },
    )
    assertEquals("red plain", screen().lines.first().text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/261
   *
   * History keeps lines that scrolled off.
   */
  @Test
  fun historyKeepsLinesThatScrolledOff() {
    feed((1..6).joinToString("\r\n") { "line$it" })
    val screen = screen()
    // 4 rows: line1 and line2 are in the history, line3 to line6 on the screen.
    assertEquals(
      listOf("line1", "line2", "line3", "line4", "line5", "line6"),
      screen.lines.map { it.text },
    )
    assertEquals(2, screen.screenTop)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/261
   *
   * Up arrow follows the program's cursor key mode.
   */
  @Test
  fun upArrowFollowsTheProgramsCursorKeyMode() {
    assertContentEquals("\u001b[A".toByteArray(), terminal.getCodeForKey(KeyEvent.VK_UP, 0))
    feed("\u001b[?1h") // the program turns on application cursor keys
    assertContentEquals("\u001bOA".toByteArray(), terminal.getCodeForKey(KeyEvent.VK_UP, 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Clear Buffer drops the history and the screen and keeps only the prompt's line, at the top, as
   * IntelliJ's `TerminalSessionInput` does for `TerminalClearBufferEvent`.
   */
  @Test
  fun clearBufferKeepsOnlyThePromptLineAtTheTop() {
    feed("one\r\ntwo\r\nthree\r\nfour\r\nfive\r\n$ ")
    clearTerminalBuffer(buffer, terminal)
    assertEquals(0, buffer.historyLinesCount)
    assertEquals(listOf("$", "", "", ""), screen().lines.map { it.text.trimEnd() })
    assertEquals(1, terminal.cursorY)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A line longer than the width wraps; JediTerm marks the row that continues on the next one, so
   * the links document has one logical line, and a link over it is drawn on both rows.
   */
  @Test
  fun aWrappedLineIsOneLineForLinks() {
    feed("see /tmp/abcdefghijklmnopq.txt\r\n$ ")
    val screen = screen()
    assertEquals(
      listOf("see /tmp/abcdefghijklmnopq.txt" to 0, "$" to 2, "" to 3),
      terminalLogicalLines(screen),
    )
    val link = TerminalHyperlink(7, 4, 30, null, null, null)
    assertEquals(
      listOf(TerminalLinkSpan(0, 4, 20, link), TerminalLinkSpan(1, 0, 10, link)),
      terminalLinkSpans(screen, listOf(link)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Lines JediTerm drops off the top of a full history are counted, so the links document's offsets
   * stay where the backend has them: 3 lines of "lineN" (5 characters and a line break).
   */
  @Test
  fun linesDroppedOffTheHistoryAreCounted() {
    val reader = TerminalScreenReader(buffer)
    feed((1..TERMINAL_HISTORY_LINES + 7).joinToString("") { "line$it\r\n" })
    val screen =
      reader.read(TerminalCursor(0, 0, true, TerminalCursorShape.BLOCK, true), alternate = false)
    assertEquals(4L, screen.discardedLines)
    assertEquals(4L * 6, screen.discardedChars)
    assertEquals("line5", screen.lines.first().text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/495
   *
   * A line JediTerm wrapped at the edge copies back as one line, with the space that fell at the
   * edge kept: the wrapped flag is on the row that continues, as JediTerm's `getSelectionText`
   * reads it.
   */
  @Test
  fun aWrappedLongLineCopiesBackAsOneLine() {
    feed("0123456789012345678 x\r\n$ ")
    assertEquals(
      "0123456789012345678 x\n$",
      terminalSelectedText(screen(), Cell(0, 0), Cell(2, 0)),
    )
  }

  private fun osc8(uri: String, text: String) = "\u001b]8;;$uri\u0007$text\u001b]8;;\u0007"

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * An OSC 8 link's text carries its target, and a web URL target is a link over that text only.
   */
  @Test
  fun anOsc8LinkIsFoundOverItsText() {
    feed("see ${osc8("https://example.com/a", "docs")} now")
    val spans = terminalOsc8Spans(screen())
    assertEquals(listOf(Triple(0, 4, 8)), spans.map { Triple(it.row, it.start, it.end) })
    assertEquals("https://example.com/a", spans.single().link.uri)
    assertTrue(spans.single().link.id < 0)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A link found for the hovered line is left out where an OSC 8 link overlaps it
   * (`isOverlappedBy`); a shown link of the backend stays.
   */
  @Test
  fun anOsc8LinkHidesAnInvisibleLinkUnderIt() {
    feed("see ${osc8("https://example.com/a", "docs")} now")
    val invisible = TerminalHyperlink(1, 5, 7, null, null, null, invisible = true)
    val apart = TerminalHyperlink(2, 9, 12, null, null, null, invisible = true)
    val shown = TerminalHyperlink(3, 4, 8, null, null, null)
    val spans = terminalShownLinkSpans(screen(), listOf(invisible, apart, shown)).getValue(0)
    assertEquals(listOf(2L, 3L), spans.map { it.link.id }.filter { it > 0 }.sorted())
    assertEquals(1, spans.count { it.link.id < 0 })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A target `UrlFilter` doesn't match over its whole length is no link, as in
   * `Osc8HyperlinksRenderer.resolve`.
   */
  @Test
  fun anOsc8TargetThatIsNoUrlIsNoLink() {
    feed("${osc8("notes.txt", "notes")} ${osc8("see https://example.com", "x")}")
    assertEquals(emptyList(), terminalOsc8Spans(screen()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A link that wraps at the edge is one link on both rows, so hovering either part hovers all.
   */
  @Test
  fun aWrappedOsc8LinkIsOneLink() {
    feed("0123456789012345${osc8("https://e.com", "abcdefgh")}")
    val spans = terminalOsc8Spans(screen())
    assertEquals(
      listOf(Triple(0, 16, 20), Triple(1, 0, 4)),
      spans.map { Triple(it.row, it.start, it.end) },
    )
    assertEquals(1, spans.map { it.link.id }.distinct().size)
  }
}
