package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCallEditorActionRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
import com.jetbrains.rd.ide.model.RdCmdItem
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdEditorVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchCmdStart
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchEditorVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.ui.ReplaceAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** Edits in a Unified diff: line 1 is the old revision's, the others are the file's. */
class GuardedEditsTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Cursors.java"))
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
  private var refusals = 0
  private val timers = mutableListOf<() -> Unit>()
  private val session =
    EditSession(
      EditorIdentity(
        documentId,
        control,
        EditorIdentity.textEditorId(
          RdFileEditorCompositeId(documentId.fileId, "client", 1, projectId),
        ),
        projectId,
        fileId = null,
      ),
      CommandChain(),
      { request ->
        sent += request
        sent.size.toLong()
      },
      changed = {},
      outOfStep = { error(it) },
      refused = { refusals++ },
      later = { _, action -> timers += action },
      mayAsk = { mayAsk },
    )
  private var mayAsk = false

  /** Opens [text] with [carets]; the last one is the primary. */
  private fun open(text: String, vararg carets: EditorCaret) {
    val document = RdDocumentVersion(0, VersionHashes.reset(text))
    fun at(offset: Int) = DocOffsetAndVirtualModel(offset, 0, false)
    val sorted = carets.sortedBy { it.offset }
    val first = sorted.first()
    val hash =
      VersionHashes.caret(first.id.number, first.offset, first.selectionStart, first.selectionEnd)
    val state =
      RdCaretState(
        carets.last().id,
        sorted.map {
          RdCaret(it.id, at(it.offset), RdSelection(at(it.selectionStart), at(it.selectionEnd)))
        },
        document,
      )
    for ((item, version) in
      listOf(
        RdResetDocumentChange(text, documentId, document, RdDocumentVersion(-1, 0), "") to
          RdPatchDocumentVersion(document, "", documentId),
        RdCaretStateSnapshot(false, state, control) to
          RdPatchEditorVersion(RdEditorVersion(0, document.hash, hash), control),
      )) session.backendPatch(RdPatch(listOf(item), emptyList(), emptyList(), listOf(version)))
  }

  private fun caret(number: Long, offset: Int, start: Int = offset, end: Int = offset) =
    EditorCaret(RdCaretId(number == 1L, number), offset, start, end)

  private val text = "int a;\nint b = 10;\nint b = 100;\nint d;\n"
  private val fileLines = listOf(DiffChange(0, 1, 0, 1), DiffChange(2, 4, 1, 3))
  private val deleted = text.indexOf("int b = 10;") + 4
  private val below = text.indexOf("int b = 100;")

  private fun version(value: Int, text: String) =
    RdDocumentVersion(value, VersionHashes.reset(text))

  private fun openCompared(vararg carets: EditorCaret) {
    open(text, *carets)
    session.compared(version(0, text), fileLines)
  }

  /** The backend's next comparison: a new text, with carets at [offsets]. */
  private fun comparison(newText: String, vararg offsets: Int) {
    val version = version(9, newText)
    val carets = offsets.mapIndexed { index, offset ->
      val at = DocOffsetAndVirtualModel(offset, 0, false)
      RdCaret(RdCaretId(index == 0, index + 1L), at, RdSelection(at, at))
    }
    val state = RdCaretState(RdCaretId(true, 1), carets, version)
    session.backendPatch(
      RdPatch(
        listOf(
          RdResetDocumentChange(newText, documentId, version, session.confirmedVersion(), ""),
          RdCaretStateSnapshot(false, state, control),
        ),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(version, "", documentId)),
      ),
    )
  }

  private fun EditSession.confirmedVersion() = version(0, confirmedText)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * Nothing happens in a deleted line, and nothing is said, whatever changes the text.
   */
  @Test
  fun `a deleted line takes no edit`() {
    val edits =
      mapOf<String, EditSession.() -> Unit>(
        "type" to { type('x') },
        "overwrite" to
          {
            toggleInsertMode()
            type('x')
            toggleInsertMode()
          },
        "enter" to { enter() },
        "paste" to { paste("one\ntwo") },
        "cut" to { cut() },
        "backspace" to { backspace() },
        "delete" to { delete() },
        "delete line" to { deleteLine() },
        "replace" to { replace(deleted, "b", "c", deleted + 1, false) },
        "drop into it" to { drop(TextDrop(text, below, below + 3, deleted, copies = false)) },
        "drop out of it" to { drop(TextDrop(text, deleted, deleted + 1, below, copies = false)) },
      )
    openCompared(caret(1, deleted))
    val changed = edits.filterValues {
      session.it()
      session.text != text || session.caret != deleted || sent.isNotEmpty()
    }
    assertEquals(emptySet(), changed.keys)
    assertEquals(0, refusals)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * Deviation D91: the caret in the file's line types, the one in the deleted line stays. The
   * backend gets the change, as it would stop at the refused caret if it got the key.
   */
  @Test
  fun `only the carets in deleted lines are refused`() {
    openCompared(caret(1, 0), caret(2, deleted), caret(3, below))
    session.type('x')
    assertEquals(
      "xint a;\nint b = 10;\nxint b = 100;\nint d;\n",
      session.text,
    )
    assertEquals(listOf(1, deleted + 1, below + 2), session.carets.map { it.offset })
    assertEquals(2, sent.size)
    val (edit, check) = sent.map { assertIs<RdApplyPatchRequest>(it).patch }
    assertEquals(2, edit.changes.filterIsInstance<RdDocumentChange>().size)
    assertEquals(1, check.expectedItemVersions.filterIsInstance<RdPatchDocumentVersion>().size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * Until the next comparison the deleted line is where the edits before it left it.
   */
  @Test
  fun `the deleted line moves with what was typed`() {
    openCompared(caret(1, 0))
    repeat(3) { session.type('x') }
    session.moveCaret(deleted + 3)
    session.type('y')
    session.moveCaret(below + 3)
    session.type('z')
    assertEquals("xxxint a;\nint b = 10;\nzint b = 100;\nint d;\n", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * A comparison that comes before the backend has the last letter: the letter goes to the new
   * text, and the new deleted lines count, whether they come before their text or after it.
   */
  @Test
  fun `a new comparison under a letter on its way, its lines first`() =
    letterUnderComparison(linesFirst = true)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * The same with the text first.
   */
  @Test
  fun `a new comparison under a letter on its way, its text first`() =
    letterUnderComparison(linesFirst = false)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * One Undo takes back the letters of one group, and a Unified diff has no file to name it by.
   */
  @Test
  fun `typed letters are one group`() {
    openCompared(caret(1, 0))
    session.type('x')
    session.type('y')
    val groups =
      sent.filterIsInstance<RdTypeKeyRequest>().map { request ->
        checkNotNull(request.speculativePatch)
          .changes
          .filterIsInstance<RdCmdItem>()
          .firstNotNullOf { it.descriptor as? RdPatchCmdStart }
          .groupId
      }
    assertEquals(2, groups.size)
    assertNotNull(groups.first())
    assertEquals(groups.first(), groups.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * The new text came a moment before its lines, so the letters on their way were repeated in the
   * deleted line too, and the backend refused them at every caret: "rs" was lost.
   */
  @Test
  fun `letters on their way at several carets are repeated in the file's lines only`() {
    openCompared(caret(1, 0), caret(2, below))
    session.type('x')
    val compared = "int a;\nint a;\nint b = 100;\nint d;\n"
    comparison(compared, 0, 7)
    session.compared(version(9, compared), listOf(DiffChange(1, 4, 0, 3)))
    assertEquals("int a;\nxint a;\nint b = 100;\nint d;\n", session.text)
    assertEquals(listOf(0, 8), session.carets.map { it.offset })
  }

  /** "x" typed at two carets, one in a deleted line, after a new text and before its lines. */
  private fun letterBeforeTheLines() {
    openCompared(caret(1, 0), caret(2, below))
    comparison(twice, 0, 7)
    sent.clear()
    session.type('x')
    assertEquals("xint a;\nxint a;\nint b = 100;\nint d;\n", session.text, "shown at once")
    assertEquals(emptyList(), sent, "sent before the lines are known")
  }

  private val twice = "int a;\nint a;\nint b = 100;\nint d;\n"

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * The backend would refuse the letter at both carets.
   */
  @Test
  fun `a letter typed before the new text's lines waits for them`() {
    letterBeforeTheLines()
    session.compared(version(9, twice), listOf(DiffChange(1, 4, 0, 3)))
    assertEquals("int a;\nxint a;\nint b = 100;\nint d;\n", session.text)
    val changes =
      sent
        .filterIsInstance<RdApplyPatchRequest>()
        .flatMap { it.patch.changes }
        .filterIsInstance<RdDocumentChange>()
    assertEquals(listOf(7), changes.map { it.offset })
    val sentOnce = sent.size
    timers.forEach { it() }
    assertEquals(sentOnce, sent.size, "sent again by the timer")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * Typing goes on when the lines never come.
   */
  @Test
  fun `a letter is sent after a while without the lines`() {
    letterBeforeTheLines()
    timers.forEach { it() }
    assertEquals(1, sent.filterIsInstance<RdTypeKeyRequest>().size)
    session.type('y')
    assertEquals(2, sent.filterIsInstance<RdTypeKeyRequest>().size, "the next one goes at once")
    assertEquals("xyint a;\nxyint a;\nint b = 100;\nint d;\n", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * Letters the backend never confirmed are kept as the file's, to go back into it.
   */
  @Test
  fun `unconfirmed letters are kept for the file without the deleted lines`() {
    openCompared(caret(1, below + 3))
    session.type('x')
    session.type('y')
    val kept = assertNotNull(session.unconfirmed("/work/Cursors.java", "hash", "/work"))
    assertEquals("int a;\nint b = 100;\nint d;", kept.base)
    assertEquals("int a;\nintxy b = 100;\nint d;", kept.result)
    assertEquals(listOf(LostEdit("Cursors.java", 2, "xy")), kept.edits)
    assertEquals("/work", kept.project)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/796
   *
   * No place in the file is sure then: the letters are shown, not put back.
   */
  @Test
  fun `unconfirmed letters of a text without its lines are only shown`() {
    letterBeforeTheLines()
    val kept = assertNotNull(session.unconfirmed("/work/Cursors.java", "hash", "/work"))
    assertEquals(null, kept.project)
    assertEquals(listOf("x", "x"), kept.edits.map { it.text })
  }

  /** Replace All of every [found]; answers the counts that were told. */
  private fun replaceEvery(found: String, replacement: String): List<Int> {
    val counts = mutableListOf<Int>()
    val matches =
      Regex.fromLiteral(found).findAll(session.text).map { it.range to replacement }.toList()
    session.replaceAll(ReplaceAll(session.text, matches, selection = null)) { counts += it }
    return counts
  }

  /** The document changes of each command that was sent: one Undo takes back one command. */
  private fun sentCommands(): List<List<RdDocumentChange>> =
    sent
      .map { assertIs<RdApplyPatchRequest>(it).patch.changes }
      .map { it.filterIsInstance<RdDocumentChange>() }
      .filter { it.isNotEmpty() }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/824
   *
   * Deviation D101: the deleted line between two matches has none itself. Replace All was refused,
   * and the count was told all the same. The line stays deleted and doesn't get into the file.
   */
  @Test
  fun `Replace All goes around a deleted line between two matches`() {
    val compared = "int a = 0;\nint b;\nint c = 0;\n"
    open(compared, caret(1, 0))
    session.compared(version(0, compared), listOf(DiffChange(0, 1, 0, 1), DiffChange(2, 3, 1, 2)))
    assertEquals(listOf(2), replaceEvery("0;", "0L;"))
    assertEquals("int a = 0L;\nint b;\nint c = 0L;\n", session.text)
    assertEquals(listOf(2), sentCommands().map { it.size }, "changes of the one command")
    val kept = assertNotNull(session.unconfirmed("/work/Cursors.java", "hash", "/work"))
    assertEquals("int a = 0L;\nint c = 0L;", kept.result, "the file's text")
    session.moveCaret(compared.indexOf("int b") + 3)
    session.type('x')
    assertEquals("int a = 0L;\nint b;\nint c = 0L;\n", session.text, "typed in the deleted line")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/824
   *
   * Deviation D101: the match in the deleted line stays and isn't counted.
   */
  @Test
  fun `Replace All leaves the matches in deleted lines`() {
    openCompared(caret(1, 0))
    assertEquals(listOf(3), replaceEvery("int", "long"))
    assertEquals("long a;\nint b = 10;\nlong b = 100;\nlong d;\n", session.text)
    assertEquals(listOf(3), sentCommands().map { it.size }, "changes of the one command")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/824
   *
   * Nothing changes and no count is told.
   */
  @Test
  fun `Replace All with matches in deleted lines only does nothing`() {
    openCompared(caret(1, 0))
    assertEquals(emptyList(), replaceEvery("= 10;", "= 11;"))
    assertEquals(text, session.text)
    assertEquals(emptyList(), sent)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/824
   *
   * The new text came a moment before its lines: the deleted line's match is put back as soon as
   * they are known, before anything is sent.
   */
  @Test
  fun `Replace All before the new text's lines waits for them`() {
    openCompared(caret(1, 0))
    comparison(twice, 0)
    sent.clear()
    replaceEvery("int a", "long a")
    assertEquals(emptyList(), sent, "sent before the lines are known")
    session.compared(version(9, twice), listOf(DiffChange(1, 4, 0, 3)))
    assertEquals("int a;\nlong a;\nint b = 100;\nint d;\n", session.text)
    assertEquals(listOf(listOf(7)), sentCommands().map { changes -> changes.map { it.offset } })
  }

  private fun letterUnderComparison(linesFirst: Boolean) {
    val compared = "int a;\nint a = 1;\nint b = 10;\nint b = 100;\nint d;\n"
    val newLines = listOf(DiffChange(1, 2, 0, 1), DiffChange(3, 5, 1, 3))
    openCompared(caret(1, 6))
    session.type('x')
    if (linesFirst) session.compared(version(9, compared), newLines)
    comparison(compared, compared.indexOf(" = 1;"))
    if (!linesFirst) session.compared(version(9, compared), newLines)
    val typed = compared.replaceFirst("a = 1", "ax = 1")
    assertEquals(typed, session.text)
    session.moveCaret(2)
    session.type('y')
    assertEquals(typed, session.text, "typed in the line that is deleted now")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/982
   *
   * A file outside the project, where the backend asks first: the first match is in a deleted line,
   * so the one after it asks, and the deleted line stays.
   */
  @Test
  fun `Replace All outside the project leaves a deleted line at the start`() {
    openCompared(caret(1, 0))
    mayAsk = true
    val counts = replaceEvery("b =", "bee =")
    var answered = 0
    while (answered < sent.size) {
      val request = sent[answered++]
      val patch =
        (request as? RdCallEditorActionRequest)?.speculativePatch
          ?: assertIs<RdApplyPatchRequest>(request).patch
      session.response(answered.toLong(), patch)
    }
    assertEquals("int a;\nint b = 10;\nint bee = 100;\nint d;\n", session.text)
    assertEquals(listOf(1), counts)
    assertEquals(1, sent.filterIsInstance<RdCallEditorActionRequest>().size)
  }
}
