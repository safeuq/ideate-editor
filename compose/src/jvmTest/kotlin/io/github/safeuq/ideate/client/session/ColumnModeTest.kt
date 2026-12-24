package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateChange
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdEditorVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchEditorVersion
import com.jetbrains.rd.ide.model.RdPatchItem
import com.jetbrains.rd.ide.model.RdPatchItemVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.RdTextModificationKind
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Column selection mode (docs/plans/several-cursors.md). The names in quotes are the cases of
 * IntelliJ's `EditorMultiCaretColumnModeTest` and `ToggleColumnModeActionMultiCaretTest`, whose
 * texts and results these are. Places are written `line:column`, a selection `anchor>caret`.
 */
class ColumnModeTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "a.txt"))
  private val projectId = RdProjectId("project")
  private val control =
    KernelAwareTextControlId(
      "editor",
      documentId,
      1,
      TextControlLocation.EditorTab,
      "client",
      projectId,
    )
  private val sent = mutableListOf<RdRequest>()
  private var writable = true
  private var refusals = 0
  private val session =
    EditSession(
      EditorIdentity(
        documentId,
        control,
        EditorIdentity.textEditorId(
          RdFileEditorCompositeId(documentId.fileId, "client", 1, projectId),
        ),
        projectId,
      ),
      CommandChain(),
      { request ->
        sent += request
        sent.size.toLong()
      },
      changed = {},
      outOfStep = { error(it) },
      isWritable = { writable },
      refused = { refusals++ },
      indentsWithTabs = { indentsWithTabs },
      tabSize = { tabSize },
    )
  private var indentsWithTabs = false
  private var tabSize = 4
  private val columns =
    object : LineColumns {
      override fun columnOf(line: String, index: Int) =
        line.take(index).fold(0) { column, char ->
          if (char == '\t') column + 4 - column % 4 else column + 1
        }

      override fun indexAt(line: String, column: Int) =
        line.indices.firstOrNull { columnOf(line, it) >= column }
          ?: (line.length + maxOf(0, column - columnOf(line, line.length)))
    }

  private fun open(text: String, columnMode: Boolean = true) {
    val version = RdDocumentVersion(0, VersionHashes.reset(text))
    val at = DocOffsetAndVirtualModel(0, 0, false)
    val id = RdCaretId(true, 1)
    val state = RdCaretState(id, listOf(RdCaret(id, at, RdSelection(at, at))), version)
    val reset = RdResetDocumentChange(text, documentId, version, RdDocumentVersion(-1, 0), "")
    val editor = RdEditorVersion(0, version.hash, VersionHashes.caret(1, 0, 0, 0))
    session.backendPatch(patch(reset, RdPatchDocumentVersion(version, "", documentId)))
    session.backendPatch(
      patch(RdCaretStateSnapshot(false, state, control), RdPatchEditorVersion(editor, control)),
    )
    if (columnMode) session.toggleColumnMode(columns)
  }

  private fun patch(
    change: RdPatchItem,
    version: RdPatchItemVersion,
  ) = RdPatch(listOf(change), emptyList(), emptyList(), listOf(version))

  private fun select(fromLine: Int, fromColumn: Int, toLine: Int, toColumn: Int) {
    val lines = DocumentLines.of(session.text)
    session.placeCarets(
      blockSelection(LinePlace(fromLine, fromColumn), LinePlace(toLine, toColumn), true) {
        lines.at(it, columns, virtualSpace = true)
      },
    )
  }

  private fun click(line: Int, column: Int) = select(line, column, line, column)

  private val carets
    get() =
      DocumentLines.of(session.text).let { lines ->
        session.carets.joinToString(" ") {
          val caret = lines.placeOf(TextPlace(it.offset, it.past), columns)
          val anchor = lines.placeOf(TextPlace(it.anchor, it.anchorPast), columns)
          (if (it.hasSelection) "${anchor.line}:${anchor.column}>" else "") +
            "${caret.line}:${caret.column}"
        }
      }

  private fun check(text: String, carets: String) {
    assertEquals(text, session.text)
    assertEquals(carets, this.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/660
   *
   * Tab at carets behind a line's end: up to the caret, then to the next multiple of the indent.
   */
  @Test
  fun tabFillsTheShortLinesUpToTheCaret() {
    open("0123456789\nab\n")
    select(0, 5, 2, 5)
    assertTrue(session.tabInColumns(4))
    check("01234   56789\nab      \n        ", "0:8 1:8 2:8")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/660
   *
   * A file that indents with tabs: they fill an empty line, not the end of one with text, nor the
   * text's end (`calcStringToFillVirtualSpace`).
   */
  @Test
  fun tabsFillAnEmptyLineOfAFileWithTabs() {
    indentsWithTabs = true
    open("ab\n\n")
    select(0, 6, 2, 6)
    session.type('x')
    check("ab    x\n\t  x\n      x", "0:7 1:7 2:7")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/799
   *
   * A tab counts as many columns as in the file's editor.
   */
  @Test
  fun anEmptyLineIsFilledWithTabsOfTheFilesSize() {
    indentsWithTabs = true
    tabSize = 3
    open("ab\n\n")
    select(0, 7, 1, 7)
    session.type('x')
    assertEquals("ab     x\n\t\t x\n", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/660
   *
   * A selection isn't filled up, and without a caret behind a line's end the backend's Tab is
   * right.
   */
  @Test
  fun tabOfARectangleIsTheBackends() {
    open("0123456789\nab")
    select(0, 4, 1, 6)
    assertFalse(session.tabInColumns(4))
    click(0, 5)
    assertFalse(session.tabInColumns(4))
    assertEquals("0123456789\nab", session.text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — "BlockSelection". */
  @Test
  fun everyLineGetsACaretAtTheSameColumns() {
    open("a\nbbb\nccccc")
    select(2, 4, 0, 1)
    assertEquals("0:4>0:1 1:4>1:1 2:4>2:1", carets)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — "Typing". */
  @Test
  fun aLetterFillsTheShortLinesWithSpaces() {
    open("a\nbbb\nccccc")
    select(0, 2, 2, 3)
    session.type('S')
    check("a S\nbbS\nccScc", "0:3 1:3 2:3")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * JetBrains Client's lines and rectangle, where its backend deleted the "b" of "ab" with the
   * second Backspace: here only the caret moves there.
   */
  @Test
  fun backspaceBehindALinesEndOnlyMovesTheCaret() {
    open("0123456789\n01234\nab\n0123456789")
    select(0, 4, 3, 8)
    session.backspace()
    check("012389\n0123\nab\n012389", "0:4 1:4 2:4 3:4")
    session.backspace()
    check("01289\n012\nab\n01289", "0:3 1:3 2:3 3:3")
    session.backspace()
    session.backspace()
    check("089\n0\na\n089", "0:1 1:1 2:1 3:1")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * `DeleteInColumnModeHandler`: JetBrains Client's backend joined the lines whose caret is at or
   * behind the end.
   */
  @Test
  fun deleteLeavesTheLinesApart() {
    open("0123456789\n01234\nab\n0123456789")
    select(0, 4, 3, 8)
    session.delete()
    session.delete()
    check("01239\n0123\nab\n01239", "0:4 1:4 2:4 3:4")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/660
   *
   * `DeleteToWordBoundaryHandler`: a selection behind a short line's end is one too, so only the
   * caret moves there; Ideate and the backend took it for none and deleted "ab".
   */
  @Test
  fun deleteToWordOfARectangleKeepsTheShortLine() {
    open("0123456789\nab\n0123456789")
    select(0, 4, 2, 8)
    session.deleteToWord("EditorDeleteToWordStart", toStart = true, camelWords = false)
    check("012389\nab\n012389", "0:4 1:4 2:4")
    select(0, 3, 2, 5)
    session.deleteToWord("EditorDeleteToWordEnd", toStart = false, camelWords = false)
    check("0129\nab\n0129", "0:3 1:3 2:3")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — `DeleteAction.deleteCharAtCaret`. */
  @Test
  fun deleteAtTheOnlyCaretBehindALinesEndBringsTheNextLineThere() {
    open("ab\ncd\n\nef")
    click(0, 4)
    session.delete()
    check("ab  cd\n\nef", "0:4")
    click(0, 8)
    session.delete()
    check("ab  cd\nef", "0:8")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — "CopyPasteOfShortLines". */
  @Test
  fun copyAndPasteOfShortLines() {
    open("a\nbbb\nccccc")
    select(0, 2, 2, 4)
    val copied = copiedText(session.text, session.carets)
    assertEquals("  \nb \ncc", copied)
    select(0, 0, 2, 0)
    session.paste(copied)
    check("  a\nb bbb\nccccccc", "0:2 1:2 2:2")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — "PasteOfBlockToASingleCaret". */
  @Test
  fun severalLinesPastedAtOneCaretGoBelowEachOther() {
    open("a\nbbb\nccccc")
    click(0, 2)
    session.paste("b \ncc")
    check("a b \nbbccb\nccccc", "0:4 1:4")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — the copy fills the short lines. */
  @Test
  fun cutLeavesTheCaretsAtTheColumn() {
    open("0123456789\nab\n0123456789")
    select(0, 4, 2, 6)
    session.cut()
    check("01236789\nab\n01236789", "0:4 1:4 2:4")
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — "UpDown". */
  @Test
  fun shiftUpAndDownAddCaretsAndTakeThemAway() {
    open("line1\nline2\nline3")
    click(1, 2)
    session.cloneCarets(above = false, 1, repeated = false)
    assertEquals("1:2 2:2", carets)
    session.cloneCarets(above = false, 1, repeated = true)
    assertEquals("1:2 2:2", carets)
    session.cloneCarets(above = true, 1, repeated = true)
    assertEquals("1:2", carets)
    session.cloneCarets(above = true, 1, repeated = true)
    assertEquals("0:2 1:2", carets)
    session.cloneCarets(above = false, 1, repeated = true)
    assertEquals("1:2", carets)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — "SeparatedCarets". */
  @Test
  fun separatedCaretsGrowTogetherAndApartAgain() {
    open("\n\n\n\n\n\n")
    select(2, 0, 2, 0)
    session.caretAction("EditorAddOrRemoveCaret", 4)
    session.cloneCarets(above = false, 1, repeated = false)
    assertEquals("2:0 3:0 4:0 5:0", carets)
    session.cloneCarets(above = false, 1, repeated = true)
    assertEquals("2:0 3:0 4:0 5:0 6:0", carets)
    session.cloneCarets(above = true, 1, repeated = true)
    assertEquals("2:0 3:0 4:0 5:0", carets)
    session.cloneCarets(above = true, 1, repeated = true)
    assertEquals("2:0 4:0", carets)
    session.cloneCarets(above = true, 1, repeated = true)
    assertEquals("1:0 2:0 3:0 4:0", carets)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — "PageUpDown", three rows a page. */
  @Test
  fun aPageAddsAsManyCarets() {
    open((1..7).joinToString("\n") { "line$it" })
    click(4, 4)
    session.cloneCarets(above = true, 3, repeated = false)
    assertEquals("1:4 2:4 3:4 4:4", carets)
    session.cloneCarets(above = true, 1, repeated = true)
    session.cloneCarets(above = false, 3, repeated = true)
    assertEquals("3:4 4:4", carets)
    session.cloneCarets(above = false, 3, repeated = true)
    assertEquals("4:4 5:4 6:4", carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * `ToggleColumnModeAction`: a selection becomes a rectangle and back. A caret behind a line's end
   * is at it again.
   */
  @Test
  fun theModeTurnsASelectionIntoARectangleAndBack() {
    open("abcd\ne\nijkl", columnMode = false)
    session.moveCaret(10, 1)
    session.toggleColumnMode(columns)
    assertTrue(session.columnMode)
    assertEquals("0:1>0:3 1:1>1:3 2:1>2:3", carets)
    session.toggleColumnMode(columns)
    assertFalse(session.columnMode)
    val caret = session.carets.single()
    assertEquals(listOf(1, 10), listOf(caret.selectionStart, caret.selectionEnd))
    session.toggleColumnMode(columns)
    click(1, 3)
    assertEquals(2, session.primary.past)
    session.toggleColumnMode(columns)
    assertEquals(0, session.primary.past)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * As JetBrains Client sends it: the columns behind the line's end with the caret, and the
   * selection's ends in the line. After an ordinary move there are none.
   */
  @Test
  fun theCaretsColumnsBehindTheLineAreSent() {
    open("0123456789\n01234\nab")
    select(0, 4, 2, 8)
    fun last() =
      assertIs<RdApplyPatchRequest>(sent.last())
        .patch
        .changes
        .filterIsInstance<RdCaretStateChange>()
        .single()
        .newState
        .carets
        .map {
          listOf(it.offset.offset, it.offset.virtualDelta, it.selection.start.offset) +
            listOf(it.selection.end.offset, it.selection.end.virtualDelta)
        }
    assertEquals(
      listOf(listOf(8, 0, 4, 8, 0), listOf(16, 3, 15, 16, 0), listOf(19, 6, 19, 19, 0)),
      last(),
    )
    session.moveCaret(19)
    assertEquals(listOf(listOf(19, 0, 19, 19, 0)), last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * D59 holds for several carets or one behind a line's end only: at one ordinary caret the backend
   * adds the closing bracket and has completion.
   */
  @Test
  fun oneOrdinaryCaretTypesAsAlways() {
    open("ab\ncd")
    click(0, 1)
    session.type('(')
    assertTrue(sent.any { it is RdTypeKeyRequest })
    sent.clear()
    select(0, 1, 1, 1)
    session.type('(')
    assertFalse(sent.any { it is RdTypeKeyRequest })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * The backend changes the text while a letter is on its way: both changes stay.
   */
  @Test
  fun aChangeFromTheBackendInBetweenStays() {
    open("a\nbbb")
    select(0, 2, 1, 2)
    val placed = assertIs<RdApplyPatchRequest>(sent.last()).patch
    session.response(sent.size.toLong(), placed)
    val before = session.carets
    session.type('x')
    val old = RdDocumentVersion(0, VersionHashes.reset("a\nbbb"))
    val new = RdDocumentVersion(1, VersionHashes.change(old.hash, 0, 0, 5, "", "//\n"))
    val change =
      RdDocumentChange(
        0,
        0,
        "//\n",
        "",
        RdTextModificationKind.NotSpecified,
        5,
        null,
        false,
        documentId,
        new,
        old,
        "",
      )
    val moved = before.map {
      val at = DocOffsetAndVirtualModel(it.offset + 3, it.past, false)
      val inLine = DocOffsetAndVirtualModel(it.offset + 3, 0, false)
      RdCaret(it.id, at, RdSelection(inLine, inLine))
    }
    val state = RdCaretState(session.primary.id, moved, new)
    session.backendPatch(
      RdPatch(
        listOf(change, RdCaretStateSnapshot(true, state, control)),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(new, "", documentId)),
      ),
    )
    check("//\na x\nbbxb", "1:3 2:3")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * Undo brings back a caret behind a line's end: there only while the mode is on.
   */
  @Test
  fun aCaretBehindALinesEndNeedsTheMode() {
    open("ab")
    fun undo() {
      val at = DocOffsetAndVirtualModel(2, 3, false)
      val inLine = DocOffsetAndVirtualModel(2, 0, false)
      val version = RdDocumentVersion(0, VersionHashes.reset("ab"))
      val caret = RdCaret(session.primary.id, at, RdSelection(inLine, inLine))
      val state = RdCaretState(session.primary.id, listOf(caret), version)
      session.backendPatch(
        patch(
          RdCaretStateSnapshot(true, state, control),
          RdPatchDocumentVersion(version, "", documentId),
        ),
      )
    }
    undo()
    assertEquals("0:5", carets)
    session.toggleColumnMode(columns)
    sent.indices.forEach {
      session.response(it + 1L, assertIs<RdApplyPatchRequest>(sent[it]).patch)
    }
    undo()
    assertEquals("0:2", carets)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — refused, as any typing there. */
  @Test
  fun aReadOnlyFileTakesNoEdit() {
    open("ab\ncd")
    writable = false
    select(0, 1, 1, 1)
    sent.clear()
    session.type('x')
    session.backspace()
    session.delete()
    session.paste("x\ny")
    session.cut()
    check("ab\ncd", "0:1 1:1")
    assertEquals(5, refusals)
    assertEquals(0, sent.size)
  }
}
