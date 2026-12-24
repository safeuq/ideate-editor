package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.RdApplyPatchRequest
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
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchEditorVersion
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.RdTypeKeyRequest
import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Overwrite mode (`EditorEx.isInsertMode` false), with the rules of IntelliJ's
 * `EditorModificationUtilEx` and `EnterAction`.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/736
 */
class OverwriteModeTest {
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
  private var writable = true
  private var refusals = 0
  private var session = newSession()

  private fun newSession() =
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
    )

  /** Opens [text] with [carets]; the last one is the primary. */
  private fun open(text: String, vararg carets: EditorCaret) {
    session = newSession()
    sent.clear()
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

  private fun changes(patch: RdPatch?) =
    patch!!.changes.filterIsInstance<RdDocumentChange>().map {
      Triple(it.offset, it.oldText, it.newText)
    }

  private fun typeOver(text: String, characters: String, vararg carets: EditorCaret): String {
    open(text, *carets)
    session.toggleInsertMode()
    characters.forEach(session::type)
    return session.text
  }

  /** A letter takes the place of the character after the caret, and the caret goes behind it. */
  @Test
  fun aLetterReplacesTheNextCharacter() {
    assertEquals("axyd", typeOver("abcd", "xy", caret(1, 1)))
    assertEquals(3, session.caret)
    session.toggleInsertMode()
    session.type('z')
    assertEquals("axyzd", session.text)
    assertIs<RdTypeKeyRequest>(sent[sent.size - 2])
  }

  /** At the end of a line or of the text there is nothing to replace: the line break stays. */
  @Test
  fun atTheEndOfALineTheLetterIsAdded() {
    assertEquals("abx\nc", typeOver("ab\nc", "x", caret(1, 2)))
    assertEquals("ab\nyz", typeOver("ab\nc", "yz", caret(1, 3)))
    assertEquals("x", typeOver("", "x", caret(1, 0)))
  }

  /** A tab is one character, and so is an emoji, on both sides. */
  @Test
  fun aTabAndAnEmojiAreOneCharacter() {
    assertEquals("axb", typeOver("a\tb", "x", caret(1, 1)))
    assertEquals("axb", typeOver("a\uD83D\uDE00b", "x", caret(1, 1)))
    assertEquals("a\uD83D\uDE00c", typeOver("abc", "\uD83D\uDE00", caret(1, 1)))
  }

  @Test
  fun everyCaretOverwrites() {
    assertEquals("axc\ndxf", typeOver("abc\ndef", "x", caret(1, 1), caret(2, 5)))
    assertEquals(listOf(caret(1, 2), caret(2, 6)), session.carets)
  }

  /**
   * `EditorModificationUtilEx.insertStringAtCaret` deletes the selection and then still replaces
   * the character after it.
   */
  @Test
  fun aSelectionGoesWithTheCharacterAfterIt() {
    assertEquals("ax", typeOver("abcd", "x", caret(1, 3, 1, 3)))
    assertEquals("ax\nd", typeOver("abc\nd", "x", caret(1, 3, 1, 3)))
  }

  /** The backend would insert a letter it gets as a key (D87); one letter is one command. */
  @Test
  fun theFinishedChangeIsSentAsOneCommand() {
    typeOver("abcd", "x", caret(1, 1))
    val patch = assertIs<RdApplyPatchRequest>(sent.first()).patch
    assertEquals(listOf(Triple(1, "b", ""), Triple(1, "", "x")), changes(patch))
    assertEquals(2, patch.changes.filterIsInstance<RdCmdItem>().size)
  }

  @Test
  fun aReadOnlyFileStaysAsItIs() {
    writable = false
    assertEquals("ab\nc", typeOver("ab\nc", "x", caret(1, 1)))
    session.enter()
    assertEquals(1, session.caret)
    assertEquals(2, refusals)
    assertEquals(emptyList(), sent)
  }

  /** Enter goes to the next line's start; only behind the last line it makes a new one. */
  @Test
  fun enterGoesToTheNextLine() {
    open("abc\n  de", caret(1, 1))
    session.toggleInsertMode()
    session.enter()
    assertEquals("abc\n  de", session.text)
    assertEquals(4, session.caret)
    session.enter()
    assertEquals("abc\n  de\n", session.text)
    assertEquals(9, session.caret)
  }

  @Test
  fun enterDeletesTheSelection() {
    open("abcd\nef", caret(1, 3, 1, 3))
    session.toggleInsertMode()
    session.enter()
    assertEquals("ad\nef", session.text)
    assertEquals(3, session.caret)
    open("abcd", caret(1, 3, 1, 3))
    session.toggleInsertMode()
    session.enter()
    assertEquals("ad\n", session.text)
    assertEquals(3, session.caret)
  }
}
