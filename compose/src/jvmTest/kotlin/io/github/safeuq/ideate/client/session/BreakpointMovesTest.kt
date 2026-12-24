package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive

/** Breakpoints go with their code ([Breakpoints.moved]), and the backend hears where they are. */
class BreakpointMovesTest {
  private val text = "class Main {\n  int a;\n  int b;\n  int c;\n}"

  private fun breakpoint(line: Int, placement: String = "ON_LINE") =
    LineBreakpoint(
      JsonPrimitive("$line"),
      "/p/Main.java",
      line,
      enabled = true,
      temporary = false,
      placement = placement,
      typeId = "java-line",
    )

  /** The breakpoints' lines after [old] became [new] in [text]; null: removed. */
  private fun moved(
    vararg breakpoints: LineBreakpoint,
    old: String,
    new: String,
    wholeText: Boolean = false,
  ): List<Int?> {
    val offset = text.indexOf(old)
    val edit = EditSession.TextEdit(offset, old.length, new.length, wholeText = wholeText)
    val after = text.replaceRange(offset, offset + old.length, new)
    val byKey = breakpoints.withIndex().associate { "${it.index}" to it.value }
    val lines = Breakpoints.moved(byKey, text, after, listOf(edit))
    return byKey.keys.map(lines::getValue)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * A line put in or taken out above moves the breakpoint, one below doesn't.
   */
  @Test
  fun aBreakpointGoesWithItsCode() {
    assertEquals(listOf<Int?>(3), moved(breakpoint(2), old = "{\n", new = "{\n\n"))
    assertEquals(listOf<Int?>(1), moved(breakpoint(2), old = "  int a;\n", new = ""))
    assertEquals(listOf<Int?>(2), moved(breakpoint(2), old = "  int c;\n", new = ""))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * On the line itself: Enter before the code takes the breakpoint along, Enter behind or in the
   * code doesn't, and typing leaves it alone.
   */
  @Test
  fun anEditOnTheLineItself() {
    assertEquals(listOf<Int?>(3), moved(breakpoint(2), old = "  int b", new = "  \n  int b"))
    assertEquals(listOf<Int?>(2), moved(breakpoint(2), old = "b;", new = "b;\n  "))
    assertEquals(listOf<Int?>(2), moved(breakpoint(2), old = "t b;", new = "t \nb;"))
    assertEquals(listOf<Int?>(2), moved(breakpoint(2), old = "int b;", new = "long d;"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * The line deleted: the breakpoint goes too. One between two lines stays there.
   */
  @Test
  fun theLineItselfDeleted() {
    assertEquals(listOf<Int?>(null), moved(breakpoint(2), old = "  int b;\n", new = ""))
    assertEquals(
      listOf<Int?>(2),
      moved(breakpoint(2, "INTER_LINE"), old = "  int b;\n", new = ""),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * Two breakpoints on lines that were joined: the first stays.
   */
  @Test
  fun joinedLinesKeepOneBreakpoint() {
    assertEquals(
      listOf(1, null),
      moved(breakpoint(1), breakpoint(2), old = "a;\n  int", new = "a; int"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * Undo of an Enter, and a pending Enter the backend's change goes under: the edits come together.
   */
  @Test
  fun editsOneAfterAnother() {
    val withEnter = "\n$text"
    val undo = EditSession.TextEdit(0, 1, 0)
    val backendLine = EditSession.TextEdit(0, 0, 3)
    val enterAgain = EditSession.TextEdit(3, 0, 1)
    fun line(after: String, vararg edits: EditSession.TextEdit) =
      Breakpoints.moved(mapOf("b" to breakpoint(3)), withEnter, after, edits.toList())["b"]
    assertEquals(2, line(text, undo))
    assertEquals(4, line("//\n\n$text", undo, backendLine, enterAgain))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * A file read from the disk again comes as one replacement: the lines are compared.
   */
  @Test
  fun aFileChangedOnDisk() {
    val before = "  int a;\n  int b;\n  int c;"
    val after = "  // new\n  // too\n  int a;\n  int b;\n  long c;"
    assertEquals(
      listOf<Int?>(3, 4, 5),
      moved(
        breakpoint(1),
        breakpoint(2),
        breakpoint(3),
        old = before,
        new = after,
        wholeText = true,
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * The first text of a file moves nothing.
   */
  @Test
  fun theFirstTextMovesNothing() {
    val first = EditSession.TextEdit(0, 0, text.length)
    assertEquals(
      mapOf<String, Int?>("b" to 2),
      Breakpoints.moved(mapOf("b" to breakpoint(2)), "", text, listOf(first)),
    )
  }

  /**
   * An inline watch is at the end of its line: Enter there leaves it, one before it takes it along.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun anInlineWatchIsAtItsLinesEnd() {
    val before = "a;\nbb;\nc;\nd;\ne;"
    fun line(offset: Int, removed: Int, inserted: String, wholeText: Boolean = false) =
      Breakpoints.movedLineEnd(
        1,
        before,
        before.replaceRange(offset, offset + removed, inserted),
        listOf(
          EditSession.TextEdit(offset, removed, inserted.length, wholeText = wholeText),
        ),
      )
    assertEquals(1, line(6, 0, "\n"), "Enter at its end")
    assertEquals(2, line(4, 0, "\n"), "Enter in the line")
    assertEquals(2, line(0, 0, "\n"), "Enter above")
    assertEquals(0, line(2, 1, ""), "joined with the line above")
    assertEquals(1, line(3, 3, "d"), "the line's text replaced")
    assertEquals(null, line(3, 4, ""), "the line deleted")
    assertEquals(2, line(0, before.length, "x;\n$before", wholeText = true), "read again")
  }

  /**
   * The execution line is at its line's first character, not at its end: Enter in the line leaves
   * it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/741
   */
  @Test
  fun theExecutionLineIsAtItsLinesStart() {
    val before = "a;\n  bb;\nc;\n" + "d;\n".repeat(20)
    fun line(line: Int, offset: Int, removed: Int, inserted: String) =
      Breakpoints.movedLineStart(
        line,
        before,
        before.replaceRange(offset, offset + removed, inserted),
        listOf(EditSession.TextEdit(offset, removed, inserted.length)),
      )
    assertEquals(2, line(1, 0, 0, "\n"), "Enter above")
    assertEquals(2, line(1, 3, 0, "\n"), "Enter before the indent")
    assertEquals(1, line(1, 6, 0, "\n"), "Enter in the line")
    assertEquals(null, line(1, 3, 6, ""), "the line deleted")
    assertEquals(-1, line(-1, 0, 0, "\n"), "gone before")
  }

  private val sent = mutableListOf<Pair<BreakpointMoves.Move, (Boolean?) -> Unit>>()
  private var requestId = 0L
  private val moves = BreakpointMoves({ ++requestId }) { _, move, answer -> sent += move to answer }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * The backend hasn't the text yet and refuses the line: it is sent again until it is taken, and a
   * state from before doesn't bring the old line back.
   */
  @Test
  fun aRefusedLineIsSentAgain() {
    moves.moved("b", 5)
    assertFalse(moves.takesLine("b", 0))
    sent.single().second(false)
    assertEquals(listOf<Int?>(5, 5), sent.map { it.first.line })
    assertEquals(1, sent.last().first.refusals)
    assertFalse(moves.takesLine("b", 1))
    sent.last().second(true)
    assertEquals(2, sent.size)
    assertFalse(moves.takesLine("b", 0))
    assertTrue(moves.takesLine("b", 1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * What comes while a line is on its way goes as one, with the newest line; typing on the line
   * after that doesn't lose it.
   */
  @Test
  fun quickMovesGoAsOne() {
    moves.moved("b", 5)
    moves.moved("b", 6)
    moves.moved("b", 7)
    moves.moved("b", null)
    assertEquals(1, sent.size)
    sent.last().second(true)
    assertEquals(listOf<Int?>(5, 7), sent.map { it.first.line })
    assertEquals(4, sent.last().first.requestId)
    sent.last().second(true)
    moves.moved("b", null)
    assertEquals(null, sent.last().first.line)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/719
   *
   * A failed call is given up: the backend's line counts again. A removed breakpoint is not sent.
   */
  @Test
  fun aFailedOrRemovedOneIsNotSentAgain() {
    moves.moved("b", 5)
    sent.last().second(null)
    assertEquals(1, sent.size)
    assertTrue(moves.takesLine("b", 0))
    moves.moved("b", 6)
    moves.forget("b")
    sent.last().second(false)
    assertEquals(2, sent.size)
  }
}
