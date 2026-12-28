package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
import com.jetbrains.rd.ide.model.RdCallEditorActionRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateChange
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
import com.jetbrains.rd.ide.model.RdTextModificationKind
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.RdUndoRedoRequest
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.ui.ReplaceAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The first edit of a file outside the project waits for the user's answer, against a small backend
 * that takes a request only on the versions it has, and asks for it again otherwise.
 */
class FirstEditQuestionTest {
  private val documentId = RdDocumentIdWithFileId(RdFileIdOld("file", "Outside.java"))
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
  private val sent = mutableListOf<Pair<Long, RdRequest>>()
  private val outOfStep = mutableListOf<String>()
  private var refusals = 0
  private var mayAsk = true
  private var isWritable = true
  /** What was handed over as lost, as it was at that moment. */
  private val lost = mutableListOf<UnconfirmedFile?>()
  private val session: EditSession =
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
      { request -> (sent.size + 1L).also { sent += it to request } },
      changed = {},
      outOfStep = { outOfStep += it },
      isWritable = { isWritable },
      mayAsk = { mayAsk },
      refused = { refusals++ },
      heldEditsLost = { lost += unconfirmed() },
    )

  private fun unconfirmed() = session.unconfirmed("/library/Outside.java", null, null)

  private var text = ""
  private var document = RdDocumentVersion(0, 0)
  private var editor = RdEditorVersion(-1, 0, 0)
  private lateinit var carets: RdCaretState
  /** How many of [sent] the backend is done with. */
  private var seen = 0
  /** The text before each change of the backend's, for its Undo. */
  private val history = mutableListOf<String>()

  private fun position(at: Int) = DocOffsetAndVirtualModel(at, 0, false)

  private fun stateOf(vararg offsets: Pair<Int, Int>) =
    RdCaretState(
      RdCaretId(true, 1),
      offsets.mapIndexed { index, (start, end) ->
        RdCaret(
          RdCaretId(index == 0, index + 1L),
          position(end),
          RdSelection(position(start), position(end)),
        )
      },
      document,
    )

  /** The hash the client counts, of the first caret. */
  private fun step(state: RdCaretState) {
    carets = state
    val first = state.carets.minBy { it.offset.offset }
    editor =
      RdEditorVersion(
        editor.caretModelVersion + 1,
        document.hash,
        VersionHashes.caret(
          first.id.number,
          first.offset.offset,
          first.selection.start.offset,
          first.selection.end.offset,
        ),
      )
  }

  private fun open(content: String, vararg selections: Pair<Int, Int> = arrayOf(0 to 0)) {
    text = content
    document = RdDocumentVersion(0, VersionHashes.reset(content))
    session.backendPatch(
      RdPatch(
        listOf(RdResetDocumentChange(content, documentId, document, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(document, "", documentId)),
      ),
    )
    step(stateOf(*selections))
    session.backendPatch(
      RdPatch(
        listOf(RdCaretStateSnapshot(false, carets, control)),
        emptyList(),
        emptyList(),
        listOf(RdPatchEditorVersion(editor, control)),
      ),
    )
  }

  /** The backend puts [inserted] in the place of [removed] by itself; its carets move along. */
  private fun change(offset: Int, removed: String, inserted: String): RdPatch {
    val documentBefore = document
    val editorBefore = editor
    val before = carets
    history += text
    val after =
      RdDocumentVersion(
        document.value + 1,
        VersionHashes.change(document.hash, offset, offset, text.length, removed, inserted),
      )
    val change =
      RdDocumentChange(
        offset,
        offset,
        inserted,
        removed,
        RdTextModificationKind.NotSpecified,
        text.length,
        null,
        false,
        documentId,
        after,
        documentBefore,
        "",
      )
    text = text.replaceRange(offset, offset + removed.length, inserted)
    document = after
    fun moved(at: Int) = if (at >= offset) at + inserted.length - removed.length else at
    step(before)
    step(
      stateOf(
        *before.carets
          .map { moved(it.selection.start.offset) to moved(it.selection.end.offset) }
          .toTypedArray(),
      ),
    )
    return RdPatch(
      listOf(
        RdCaretStateSnapshot(true, before, control),
        change,
        RdCaretStateSnapshot(true, carets, control),
      ),
      emptyList(),
      listOf(
        RdPatchEditorVersion(editorBefore, control),
        RdPatchDocumentVersion(documentBefore, "", documentId),
      ),
      listOf(
        RdPatchEditorVersion(editor, control),
        RdPatchDocumentVersion(document, "", documentId),
      ),
    )
  }

  /** Sort Lines on lines in order: its selection grows to whole lines, the text stays. */
  private fun sortLines(): RdPatch {
    val editorBefore = editor
    val selection = carets.carets.single().selection
    val start = text.lastIndexOf('\n', selection.start.offset - 1) + 1
    val end = text.indexOf('\n', selection.end.offset).let { if (it < 0) text.length else it }
    val lines = text.substring(start, end).split('\n')
    assertEquals(2, lines.size)
    assertEquals(lines.sorted(), lines, "the action would change the text")
    val changes =
      List(2) {
        val before = carets
        step(stateOf(start to end))
        RdCaretStateChange(before, carets, control)
      }
    return RdPatch(
      changes,
      emptyList(),
      listOf(RdPatchEditorVersion(editorBefore, control)),
      listOf(RdPatchEditorVersion(editor, control)),
    )
  }

  private val nothing = RdPatch(emptyList(), emptyList(), emptyList(), emptyList())

  /** What the action does beside its own work when the user pressed OK, e.g. a change it makes. */
  private var action: (RdCallEditorActionRequest) -> RdPatch = { request ->
    if (request.actionId == "EditorEnter") change(text.length, "", "\n") else sortLines()
  }
  private var undo: () -> RdPatch = {
    val target = history.removeLast()
    change(0, text, target).also { history.removeLast() }
  }

  private fun RdRequest.guess() =
    when (this) {
      is RdApplyPatchRequest -> patch
      is RdTypeKeyRequest -> speculativePatch
      is RdCallEditorActionRequest -> speculativePatch
      else -> null
    }

  private fun questions() = sent.count { (_, request) ->
    request is RdCallEditorActionRequest &&
      request.actionId in setOf("EditorSortLines", "EditorEnter")
  }

  private fun retry(message: String = "not matched expected versions") {
    val (id, _) = sent[seen]
    // The backend doesn't look at what it was sent before the new retry timestamp.
    seen = sent.size
    session.retry(id, message)
  }

  /** The backend answers the next request; the question's with OK or, without [isOk], Cancel. */
  private fun answer(isOk: Boolean = true) {
    val (id, request) = sent[seen]
    val guess = request.guess()
    val expected = guess?.expectedItemVersions.orEmpty()
    if (
      expected.any {
        it is RdPatchEditorVersion && it.version != editor ||
          it is RdPatchDocumentVersion && it.version != document
      }
    )
      return retry()
    seen++
    val patch =
      when {
        request is RdUndoRedoRequest -> undo()
        request is RdCallEditorActionRequest && questions() > 0 && isQuestion(request) ->
          if (isOk) action(request) else nothing
        else -> guess?.also(::take)
      }
    session.response(id, patch)
  }

  private fun isQuestion(request: RdCallEditorActionRequest) =
    request.speculativePatch?.changes.orEmpty().none { it is RdDocumentChange }

  private fun take(patch: RdPatch) {
    for (item in patch.changes) when (item) {
      is RdDocumentChange -> {
        history += text
        text = text.replaceRange(item.offset, item.offset + item.oldText.length, item.newText)
      }
      is RdCaretStateSnapshot -> carets = item.state
      is RdCaretStateChange -> carets = item.newState
      else -> Unit
    }
    for (version in patch.updatedItemVersions) when (version) {
      is RdPatchEditorVersion -> editor = version.version
      is RdPatchDocumentVersion -> document = version.version
      else -> Unit
    }
  }

  /** Answers everything; the limit ends a session that sends the same again and again. */
  private fun answerAll(isOk: Boolean = true) {
    repeat(100) { if (seen < sent.size) answer(isOk) }
    assertEquals(sent.size, seen, "still sending")
    assertEquals(text, session.text)
    assertEquals(emptyList(), outOfStep)
  }

  /** Up to the question's action: its caret change is answered, the action isn't. */
  private fun answerUpToQuestion() {
    answer()
    assertTrue(sent[seen].second is RdCallEditorActionRequest)
  }

  /** Every letter one column wide. */
  private val columns =
    object : LineColumns {
      override fun columnOf(line: String, index: Int) = index

      override fun indexAt(line: String, column: Int) = column
    }

  private fun selections() = session.carets.map { it.selectionStart to it.selectionEnd }

  /** What the backend has been sent of the user's edits. */
  private fun changesSent() = sent.count { (_, request) ->
    request.guess()?.changes.orEmpty().any { it is RdDocumentChange }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `letters typed while the user is asked arrive in order after OK`() {
    open("a\nbb\nccc", 1 to 1)
    session.type('x')
    session.type('y')
    answerUpToQuestion()
    session.type('z')
    assertEquals("axyz\nbb\nccc", session.text)
    assertEquals(0, changesSent())
    answerAll()
    assertEquals("axyz\nbb\nccc", text)
    assertEquals(listOf(4 to 4), selections())
    assertEquals(1, questions())
    session.type('!')
    answerAll()
    assertEquals("axyz!\nbb\nccc", text)
    assertEquals(1, questions())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `Cancel leaves the text, the selection and the next question`() {
    open("a\nbb\nccc", 2 to 4)
    session.type('x')
    session.type('y')
    session.moveCaret(0)
    answerAll(isOk = false)
    assertEquals("a\nbb\nccc", text)
    assertEquals(listOf(2 to 4), selections())
    assertEquals(0, changesSent())
    session.type('z')
    answerAll()
    assertEquals("a\nz\nccc", text)
    assertEquals(2, questions())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `every edit is held until the answer`() {
    val edits =
      mapOf<String, EditSession.() -> Unit>(
        "cut" to { cut() },
        "enter" to { enter() },
        "backspace" to { backspace() },
        "delete" to { delete() },
        "paste" to { paste("new\ntext") },
        "duplicate" to { duplicateLine() },
        "delete line" to { deleteLine() },
        "suggestion" to { chooseLookupItem("b", "best") },
        "drop" to { drop(TextDrop(text, 0, 1, 5, copies = false)) },
        "correction" to { correct("b", 1, "best") },
        "replace" to { replace(0, "a", "new", 3, false) },
        "replace all" to { replaceAll(ReplaceAll(text, listOf(0 until 1 to "new"), null)) },
      )
    for ((name, edit) in edits) for (isOk in listOf(false, true)) {
      val test = FirstEditQuestionTest()
      test.open("a\nbb\nccc", 3 to 3)
      test.session.edit()
      val guess = test.session.text
      assertTrue(guess != "a\nbb\nccc", name)
      assertEquals(0, test.changesSent(), name)
      assertEquals(1, test.questions(), name)
      test.answerAll(isOk)
      assertEquals(if (isOk) guess else "a\nbb\nccc", test.text, name)
      if (!isOk) assertEquals(listOf(3 to 3), test.selections(), name)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `several carets come back after Cancel and edit after OK`() {
    for (isOk in listOf(false, true)) {
      val test = FirstEditQuestionTest()
      test.open("a\nbb\nccc", 1 to 1, 3 to 4, 6 to 6)
      test.session.type('x')
      assertEquals("ax\nbx\ncxcc", test.session.text)
      test.answerAll(isOk)
      if (isOk) assertEquals("ax\nbx\ncxcc", test.text)
      else assertEquals(listOf(1 to 1, 3 to 4, 6 to 6), test.selections())
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a suggestion of the soft keyboard is held until the answer`() {
    for (isOk in listOf(false, true)) {
      val test = FirstEditQuestionTest()
      test.open("a\nbb\nccc", 4 to 4)
      test.session.replaceWord("a\nbb\nccc", 2, 4, "best")
      assertEquals("a\nbest\nccc", test.session.text)
      assertEquals(0, test.changesSent())
      test.answerAll(isOk)
      assertEquals(if (isOk) "a\nbest\nccc" else "a\nbb\nccc", test.text)
      assertEquals(listOf(if (isOk) 6 to 6 else 4 to 4), test.selections())
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a caret behind a line's end in column mode is there again after the question`() {
    for (isOk in listOf(false, true)) {
      val test = FirstEditQuestionTest()
      test.open("aaaa\nb\ncccc", 3 to 11)
      test.session.toggleColumnMode(columns)
      val carets = test.session.carets
      assertEquals(3, carets.size)
      assertTrue(carets[1].past > 0)
      test.session.type('x')
      assertEquals("aaax\nb  x\ncccx", test.session.text)
      test.answerAll(isOk)
      if (isOk) assertEquals("aaax\nb  x\ncccx", test.text)
      else assertEquals(carets, test.session.carets)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a caret moved while the user is asked types where it was moved to`() {
    open("a\nbb\nccc", 1 to 1)
    session.type('x')
    session.moveCaret(5)
    session.type('y')
    answerAll()
    assertEquals("ax\nbby\nccc", text)
    assertEquals(listOf(6 to 6), selections())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `Undo while the user is asked takes back only what waits`() {
    open("a\nbb\nccc", 1 to 1)
    session.type('x')
    session.type('y')
    session.undo(isUndo = true)
    assertEquals("ax\nbb\nccc", session.text)
    session.undo(isUndo = true)
    session.undo(isUndo = true)
    assertEquals("a\nbb\nccc", session.text)
    assertEquals(0, sent.count { it.second is RdUndoRedoRequest })
    session.type('z')
    answerAll()
    assertEquals("az\nbb\nccc", text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a change of the backend's while the user is asked stays under what waits`() {
    for (isOk in listOf(false, true)) {
      val test = FirstEditQuestionTest()
      test.open("a\nbb\nccc", 3 to 3)
      test.session.type('x')
      test.answerUpToQuestion()
      test.session.backendPatch(test.change(0, "", "top\n"))
      assertEquals("top\na\nbxb\nccc", test.session.text)
      test.answerAll(isOk)
      assertEquals(if (isOk) "top\na\nbxb\nccc" else "top\na\nbb\nccc", test.text)
      if (!isOk) assertEquals(listOf(7 to 7), test.selections())
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a question the backend can't place is neither OK nor Cancel`() {
    open("a\nbb\nccc", 1 to 1)
    session.type('x')
    answerUpToQuestion()
    retry()
    retry()
    assertEquals("ax\nbb\nccc", session.text)
    assertEquals(0, changesSent())
    answerAll()
    assertEquals("ax\nbb\nccc", text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a question the backend never places ends and keeps the edits`() {
    open("a\nbb\nccc", 1 to 1)
    session.type('x')
    repeat(20) { if (outOfStep.isEmpty()) retry() }
    assertEquals(1, outOfStep.size)
    session.dropPending()
    assertEquals("ax\nbb\nccc", lost.single()?.result)
    assertEquals(0, changesSent())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a text changed by the question is taken back before the edits go`() {
    open("a\nbb\nccc", 1 to 1)
    action = { change(5, "ccc", "") }
    session.type('x')
    answerUpToQuestion()
    answer()
    assertEquals(1, sent.count { it.second is RdUndoRedoRequest })
    assertEquals(0, changesSent())
    answerAll()
    assertEquals("ax\nbb\nccc", text)
    assertEquals(emptyList(), lost)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `nothing is sent when Undo doesn't bring the text back`() {
    open("a\nbb\nccc", 1 to 1)
    action = { change(5, "ccc", "") }
    var undone = 0
    undo = { nothing.also { undone++ } }
    session.type('x')
    answerAll()
    assertEquals("a\nbb\n", text)
    assertEquals(0, changesSent())
    assertEquals(1, undone)
    val file = checkNotNull(lost.single())
    // The merge window shows them against the text the backend has now.
    assertEquals("a\nbb\n", file.base)
    assertEquals("ax\nbb\n", file.result)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `the edits are kept when the connection goes while the user is asked`() {
    open("a\nbb\nccc", 1 to 1)
    session.type('x')
    answerUpToQuestion()
    val file = checkNotNull(unconfirmed())
    assertEquals("a\nbb\nccc", file.base)
    assertEquals("ax\nbb\nccc", file.result)
    session.dropPending()
    assertEquals("ax\nbb\nccc", lost.single()?.result)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a file without two lines in order is asked with Enter, which is taken back`() {
    for (content in listOf("", "b\na", "one line")) for (isOk in listOf(false, true)) {
      val test = FirstEditQuestionTest()
      test.open(content)
      test.session.type('x')
      test.answerAll(isOk)
      assertEquals(if (isOk) "x$content" else content, test.text)
      assertEquals(1, test.questions())
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `a file of the project and a read-only one are not asked`() {
    open("a\nbb\nccc", 1 to 1)
    isWritable = false
    session.type('x')
    assertEquals(1, refusals)
    assertEquals(emptyList(), sent)
    isWritable = true
    mayAsk = false
    session.type('x')
    assertEquals(0, questions())
    assertEquals(1, changesSent())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `moving the caret asks nothing`() {
    open("a\nbb\nccc", 1 to 1)
    session.moveCaret(4)
    session.backspace()
    session.undo(isUndo = true)
    assertEquals(1, questions())
    assertEquals("a\nbb\nccc", session.text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/982 */
  @Test
  fun `equal lines near the caret come before other lines in order`() {
    val text = "aa\nbb\nsame\nsame"
    assertEquals(text.indexOf("same") + 1 to text.length - 1, linesInOrder(text, 0))
    assertEquals(1 to 4, linesInOrder("aa\nbb\naa", 0))
    // The second line is too short to select into: Sort Lines would take the whole file.
    assertNull(linesInOrder("a\nb", 0))
    assertNull(linesInOrder("bb\naa\n", 0))
    assertNull(linesInOrder("aa\nbb", 0) { _, _ -> false })
  }

  private fun fileNow(path: String) =
    EditorFile(path, session.text, emptyList(), emptyList(), editable = true)
      .copy(selectionStart = session.selectionStart, selectionEnd = session.selectionEnd)

  /** Drops the selected "bar" of the first file behind "one " of the second; [run] goes on. */
  private fun dropBetween(
    copies: Boolean = false,
    asks: Boolean = false,
    run: (from: FirstEditQuestionTest, into: FirstEditQuestionTest) -> Unit,
  ) {
    val from = FirstEditQuestionTest()
    val into = FirstEditQuestionTest()
    from.mayAsk = false
    into.mayAsk = asks
    from.open("foo bar baz", 4 to 7)
    into.open("one two\nx\ny", 8 to 11)
    val drop = TextDropBetween(from.fileNow("/From.java"), into.fileNow("/Into.java"), 4, copies)
    into.session.dropIn(drop) { from.session }
    run(from, into)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/849
   *
   * The text is deleted at its old place only once the backend has it at the new one, where it is
   * selected with the caret at its start. Both commands have one group, so one Undo takes both.
   */
  @Test
  fun `text dropped in another file goes in before it goes out`() = dropBetween { from, into ->
    assertEquals("one bartwo\nx\ny", into.session.text)
    assertEquals("foo bar baz", from.session.text)
    assertEquals(0, from.changesSent(), "deleted without an answer")
    into.answer()
    assertEquals(0, from.changesSent(), "deleted before the check of the insertion")
    into.answerAll()
    from.answerAll()
    assertEquals("one bartwo\nx\ny" to "foo  baz", into.text to from.text)
    assertEquals(listOf(4 to 7), into.selections())
    assertEquals(4, into.session.caret)
    // `CommandMerger.shouldFlush`: one of another group between them, or of none, makes two Undos.
    val groups =
      listOf(into, from)
        .flatMap { it.sent }
        .mapNotNull { it.second.guess() }
        .flatMap { it.changes }
        .filterIsInstance<RdCmdItem>()
        .mapNotNull { it.descriptor as? RdPatchCmdStart }
        .filter { !it.isTransparent }
        .map { it.groupId }
    assertEquals(3, groups.size, "the text, its selection and the deletion")
    assertNotNull(groups.distinct().single())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/849 */
  @Test
  fun `a copy in another file leaves the text and its selection`() =
    dropBetween(copies = true) { from, into ->
      into.answerAll()
      assertEquals("one bartwo\nx\ny", into.text)
      assertEquals(emptyList(), from.sent)
      assertEquals(listOf(4 to 7), from.selections())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/849
   *
   * The dragged text is never lost: whichever half is refused, one file still has it.
   */
  @Test
  fun `a refused half of a drop loses nothing`() {
    dropBetween { from, into ->
      into.session.failure(into.sent.first().first)
      into.seen++
      into.answerAll()
      assertEquals("one two\nx\ny", into.text)
      assertEquals(emptyList(), from.sent, "the insertion was refused")
    }
    // Answered with success, but the document didn't take it: the check after it is asked again.
    dropBetween { from, into ->
      into.session.response(1, into.sent[0].second.guess())
      repeat(2) { into.session.retry(into.sent.last().first, "not matched expected versions") }
      assertEquals(emptyList(), from.sent, "the document didn't take the insertion")
      into.session.dropPending()
      into.session.recovered(null)
      assertEquals(emptyList(), from.sent)
    }
    dropBetween { from, into ->
      into.answerAll()
      from.session.failure(from.sent.first().first)
      assertEquals("foo bar baz", from.session.text)
      assertEquals("one bartwo\nx\ny", into.text)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/849 */
  @Test
  fun `the user's Cancel for the target keeps the text at its place`() {
    for (isOk in listOf(false, true)) dropBetween(asks = true) { from, into ->
      into.answerAll(isOk)
      assertEquals(if (isOk) "one bartwo\nx\ny" else "one two\nx\ny", into.text)
      if (isOk) from.answerAll()
      assertEquals(if (isOk) "foo  baz" else "foo bar baz", from.session.text)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/849 */
  @Test
  fun `a file that cannot be written takes no drop`() {
    val from = FirstEditQuestionTest()
    val into = FirstEditQuestionTest()
    from.open("foo bar baz", 4 to 7)
    into.open("one two")
    into.isWritable = false
    into.mayAsk = false
    val drop = TextDropBetween(from.fileNow("/From.java"), into.fileNow("/Into.java"), 4, false)
    into.session.dropIn(drop) { from.session }
    assertEquals("one two", into.session.text)
    assertEquals(1, into.refusals)
    assertEquals(emptyList(), from.sent)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/849 */
  @Test
  fun `text of a read-only file is copied`() {
    val from = FirstEditQuestionTest()
    val into = FirstEditQuestionTest()
    from.open("foo bar baz", 4 to 7)
    from.isWritable = false
    into.open("one two")
    into.mayAsk = false
    val drop = TextDropBetween(from.fileNow("/From.java"), into.fileNow("/Into.java"), 4, false)
    into.session.dropIn(drop) { from.session }
    into.answerAll()
    assertEquals("one bartwo", into.text)
    assertEquals(emptyList(), from.sent)
    assertEquals(0, from.refusals)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/849
   *
   * What was typed before the answer came: the dragged text goes from where it is now, and a text
   * that is no longer the dragged one stays.
   */
  @Test
  fun `only the dragged text is deleted`() {
    dropBetween { from, into ->
      from.session.moveCaret(0)
      from.session.type('>')
      into.answerAll()
      from.answerAll()
      assertEquals(">foo  baz", from.text)
    }
    dropBetween { from, into ->
      from.session.moveCaret(5)
      from.session.type('e')
      into.answerAll()
      from.answerAll()
      assertEquals("foo bear baz", from.text)
    }
  }
}
