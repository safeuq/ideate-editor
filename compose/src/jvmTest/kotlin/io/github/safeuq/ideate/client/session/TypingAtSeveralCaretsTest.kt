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
 * The edits of docs/plans/several-cursors.md, step 0: the same file, carets and changes as traced
 * from JetBrains Client.
 */
class TypingAtSeveralCaretsTest {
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
  private var tooMany = 0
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
      tooManyCarets = { tooMany++ },
    )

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

  private fun changes(patch: RdPatch?) =
    patch!!.changes.filterIsInstance<RdDocumentChange>().map {
      Triple(it.offset, it.oldText, it.newText)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/662
   *
   * A click takes the other carets away and moves the last one in one step, so the backend never
   * sees that one alone with its selection.
   */
  @Test
  fun aClickLeavesOneCaretInOneStep() {
    open(CURSORS, caret(1, 27, 24, 27), caret(2, 44, 41, 44))
    session.moveCaret(5)
    val change =
      sent
        .map { assertIs<RdApplyPatchRequest>(it).patch }
        .flatMap { it.changes }
        .filterIsInstance<RdCaretStateChange>()
        .single()
    val only = change.newState.carets.single()
    assertEquals(5, only.offset.offset)
    assertEquals(5, only.selection.start.offset)
    assertEquals(5, only.selection.end.offset)
    assertEquals(listOf(caret(2, 5)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/662
   *
   * A click where the last caret already is still takes the other carets away.
   */
  @Test
  fun aClickAtTheLastCaretTakesTheOthersAway() {
    open(CURSORS, caret(1, 27), caret(2, 44))
    session.moveCaret(44)
    assertEquals(1, sent.size)
    assertEquals(listOf(caret(2, 44)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — Backspace with a caret at each line's
   * end: one command, from the top down, each offset in the text the changes before it left.
   */
  @Test
  fun backspaceDeletesAtEveryCaret() {
    open(CURSORS, caret(1, 32), caret(2, 49), caret(3, 66))
    session.backspace()
    val request = assertIs<RdCallEditorActionRequest>(sent.first())
    assertEquals(
      listOf(Triple(31, ";", ""), Triple(47, ";", ""), Triple(63, " ", "")),
      changes(request.speculativePatch),
    )
    assertEquals(listOf(caret(1, 31), caret(2, 47), caret(3, 63)), session.carets)
    assertEquals(2, request.speculativePatch!!.changes.filterIsInstance<RdCmdItem>().size)
    assertEquals(63, session.caret)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — Delete takes each caret's selection.
   */
  @Test
  fun deleteTakesEverySelection() {
    open(CURSORS, caret(1, 28, 28, 30), caret(2, 45, 45, 47), caret(3, 58, 58, 64))
    session.delete()
    assertEquals(
      listOf(Triple(28, "= ", ""), Triple(43, "= ", ""), Triple(54, "three ", "")),
      changes(assertIs<RdCallEditorActionRequest>(sent.first()).speculativePatch),
    )
    assertEquals(listOf(caret(1, 28), caret(2, 43), caret(3, 54)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — a letter replaces each selection: all
   * of the first caret's changes, then all of the second's, as with Enter in the trace.
   */
  @Test
  fun aLetterReplacesEverySelection() {
    open(CURSORS, caret(1, 26, 24, 27), caret(5, 116, 114, 117))
    session.type('x')
    assertEquals(
      listOf(
        Triple(24, "one", ""),
        Triple(24, "", "x"),
        Triple(112, "one", ""),
        Triple(112, "", "x"),
      ),
      changes(assertIs<RdTypeKeyRequest>(sent.first()).speculativePatch),
    )
    assertEquals(listOf(caret(1, 25), caret(5, 113)), session.carets)
    assertEquals(CURSORS.replace("one", "x"), session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — Enter keeps each line's own indent.
   */
  @Test
  fun enterKeepsEachLinesIndent() {
    open("a\n  b\n", caret(1, 1), caret(2, 5))
    session.enter()
    assertEquals("a\n\n  b\n  \n", session.text)
    assertEquals(listOf(caret(1, 2), caret(2, 9)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — carets that meet become one, and it
   * is the primary when one of them was (`mergeOverlappingCaretsAndSelections`).
   */
  @Test
  fun caretsThatMeetBecomeOne() {
    open("abc", caret(1, 1), caret(2, 2))
    session.backspace()
    assertEquals("c", session.text)
    assertEquals(listOf(caret(1, 0)), session.carets)
    assertEquals(0, session.caret)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — a caret that has nothing to delete
   * stays, the others delete.
   */
  @Test
  fun aCaretAtTheStartStays() {
    open("abc", caret(1, 0), caret(2, 3))
    session.backspace()
    assertEquals("ab", session.text)
    assertEquals(listOf(caret(1, 0), caret(2, 2)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — in a read-only file nothing changes
   * at any caret, and it is said once.
   */
  @Test
  fun aReadOnlyFileChangesNowhere() {
    open("abc", caret(1, 1), caret(2, 3))
    writable = false
    session.type('x')
    assertEquals("abc", session.text)
    assertEquals(listOf(caret(1, 1), caret(2, 3)), session.carets)
    assertEquals(1, refusals)
    assertEquals(emptyList(), sent)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — a refused key takes back the text at
   * every caret.
   */
  @Test
  fun aRefusedLetterGoesEverywhere() {
    open("abc", caret(1, 1), caret(2, 3))
    session.type('x')
    assertEquals("axbcx", session.text)
    session.failure(1)
    assertEquals("abc", session.text)
    assertEquals(listOf(caret(1, 1), caret(2, 3)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — the rules of `CaretImpl.overlaps` and
   * `mergeOverlappingCaretsAndSelections`.
   */
  @Test
  fun selectionsThatOverlapAreJoined() {
    val (joined, primary) =
      mergedCarets(listOf(caret(1, 0, 0, 5), caret(2, 3, 3, 8)), RdCaretId(false, 2))
    assertEquals(listOf(caret(1, 0, 0, 8)), joined)
    assertEquals(RdCaretId(true, 1), primary)
    // Selections that only touch stay two.
    val touching = listOf(caret(1, 0, 0, 5), caret(2, 5, 5, 8))
    assertEquals(touching, mergedCarets(touching, RdCaretId(true, 1)).first)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — carets move in one command, and those
   * that reach the same place become one, the primary.
   */
  @Test
  fun caretsMoveTogether() {
    open("abc\nabc\n", caret(1, 1), caret(2, 2), caret(3, 5))
    session.moveCarets(listOf(caret(1, 0), caret(2, 1), caret(3, 4)))
    assertEquals(listOf(caret(1, 0), caret(2, 1), caret(3, 4)), session.carets)
    assertEquals(1, sent.size)
    session.moveCarets(listOf(caret(1, 0), caret(2, 0), caret(3, 0)))
    assertEquals(1, session.carets.size)
    assertEquals(session.carets.single().id, session.primary.id)
    assertEquals(2, sent.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — a completion item goes in at every
   * caret, over the letters typed there.
   */
  @Test
  fun aCompletionItemGoesInEverywhere() {
    open("gr\ngr\n", caret(1, 2), caret(2, 5))
    session.chooseLookupItem("gr", "greeting")
    assertEquals("greeting\ngreeting\n", session.text)
    assertEquals(listOf(caret(1, 8), caret(2, 17)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — as traced: the first press selects
   * the word, the next ones add its other places, whole words only and with the caret at the same
   * letter; the backend's caret had number 3, so the next one is 4. With none left it says so, and
   * one more press searches from the top.
   */
  @Test
  fun occurrencesAreAddedOneByOne() {
    open("one two\nbone one\none", caret(3, 14))
    fun press() = session.caretAction("SelectNextOccurrence", repeated = true)
    assertEquals(true, press())
    assertEquals(listOf(caret(3, 14, 13, 16)), session.carets)
    assertEquals(true, press())
    val third = EditorCaret(RdCaretId(true, 4), 18, 17, 20)
    assertEquals(listOf(caret(3, 14, 13, 16), third), session.carets)
    assertEquals(false, press())
    assertEquals(2, session.carets.size)
    assertEquals(true, press())
    assertEquals(EditorCaret(RdCaretId(true, 5), 1, 0, 3), session.primary)
    assertEquals(3, session.carets.size)
    session.caretAction("UnselectPreviousOccurrence")
    assertEquals(third, session.primary)
    session.caretAction("EditorEscape")
    assertEquals(listOf(caret(3, 14)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/622 — Find Next between two presses moves
   * the caret, and the next press still looks for whole words; after another action it doesn't.
   */
  @Test fun wholeWordsAreKeptAfterFindNext() = occurrenceAfterFindNext(repeated = true, found = 13)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/622 — see above. */
  @Test fun wholeWordsEndWithAnotherAction() = occurrenceAfterFindNext(repeated = false, found = 9)

  private fun occurrenceAfterFindNext(repeated: Boolean, found: Int) {
    open("one two\nbone one\none", caret(3, 1))
    session.caretAction("SelectNextOccurrence")
    session.moveCaret(3, 0)
    session.caretAction("SelectNextOccurrence", repeated = repeated)
    assertEquals(found, session.primary.selectionStart)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/622 — over 1000 carets none is added, and
   * the message comes once in ten seconds.
   */
  @Test
  fun tooManyCaretsAreTold() {
    open("a ".repeat(1001), caret(1, 0, 0, 1))
    session.caretAction("SelectAllOccurrences")
    assertEquals(1, session.carets.size)
    assertEquals(1, tooMany)
    session.selectRanges(List(1000) { it * 2..it * 2 })
    assertEquals(1000, session.carets.size)
    session.caretAction("EditorAddOrRemoveCaret", 2001)
    assertEquals(1000, session.carets.size)
    assertEquals(1, tooMany)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — a selection is found in words too.
   */
  @Test
  fun allOccurrencesAreSelected() {
    open("one two\nbone one\none", caret(1, 16, 13, 16))
    session.caretAction("SelectAllOccurrences")
    assertEquals(listOf(3, 12, 16, 20), session.carets.map { it.offset })
    assertEquals(listOf(1L, 2L, 3L, 4L), session.carets.map { it.id.number })
    assertEquals(4, session.primary.id.number)
    session.caretAction("EditorSwapSelectionBoundaries")
    assertEquals(listOf(0, 9, 13, 17), session.carets.map { it.offset })
    session.type('x')
    assertEquals("x two\nbx x\nx", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/678 — a caret at the end of every selected
   * line, but not of a line where the selection only ends. The main one is at the caret's side.
   */
  @Test
  fun everySelectedLineGetsACaret() {
    // "one" from its n, "two", "three" up to its start.
    open("one\ntwo\nthree", caret(3, 8, 1, 8))
    session.caretAction("EditorAddCaretPerSelectedLine")
    assertEquals(listOf(3, 7), session.carets.map { it.offset })
    assertEquals(false, session.carets.any { it.hasSelection })
    assertEquals(7, session.primary.offset)
    session.type(';')
    assertEquals("one;\ntwo;\nthree", session.text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/678 — with the caret at the selection's
   * start the first line's caret is the main one.
   */
  @Test
  fun theFirstLinesCaretIsTheMainOneFromTheStart() {
    open("one\ntwo\nthree", caret(3, 1, 1, 9))
    session.caretAction("EditorAddCaretPerSelectedLine")
    assertEquals(listOf(3, 7, 13), session.carets.map { it.offset })
    assertEquals(3, session.primary.offset)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/678 — carets, one with a selection. */
  @Test
  fun everyCaretsLinesGetTheirCarets() {
    open("one\ntwo\nthree\n", caret(3, 1), caret(4, 2), caret(5, 9, 5, 9))
    session.caretAction("EditorAddCaretPerSelectedLine")
    assertEquals(listOf(3, 7, 13), session.carets.map { it.offset })
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/678 — over 1000 lines: nothing changes. */
  @Test
  fun tooManySelectedLinesKeepTheSelection() {
    open("a\n".repeat(1100), caret(1, 2200, 0, 2200))
    session.caretAction("EditorAddCaretPerSelectedLine")
    assertEquals(1, session.carets.size)
    assertEquals(1, tooMany)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/585 — a click adds or removes a caret. */
  @Test
  fun aClickAddsOrRemovesACaret() {
    open("one two", caret(1, 0))
    fun click(offset: Int) = session.caretAction("EditorAddOrRemoveCaret", offset)
    click(0)
    assertEquals(listOf(caret(1, 0)), session.carets)
    click(4)
    assertEquals(listOf(1L, 2L), session.carets.map { it.id.number })
    click(0)
    assertEquals(listOf(EditorCaret(RdCaretId(true, 2), 4)), session.carets)
    click(0)
    assertEquals(3, session.primary.id.number)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — a line of the text for each caret, or
   * one line for all; carets without one get nothing.
   */
  @Test
  fun pasteSharesTheLines() {
    open("1\n2\n3\n", caret(1, 1), caret(2, 2, 2, 3), caret(3, 5))
    session.paste("a\nb")
    assertEquals("1a\nb\n3\n", session.text)
    assertEquals("EditorPaste", assertIs<RdCallEditorActionRequest>(sent.first()).actionId)
    session.paste("-\n")
    assertEquals("1a-\nb-\n3-\n", session.text)
    assertEquals(listOf("a\n"), pastedParts("a\n", 1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — Copy joins the selections, an empty
   * one too, and Cut deletes only them.
   */
  @Test
  fun cutTakesTheSelections() {
    val text = "one\ntwo\nthree\n"
    val carets = arrayOf(caret(1, 3, 0, 3), caret(2, 5), caret(3, 10, 8, 10))
    assertEquals("one\n\nth", copiedText(text, carets.toList()))
    open(text, *carets)
    session.cut()
    assertEquals("\ntwo\nree\n", session.text)
    assertEquals(listOf(caret(1, 0), caret(2, 2), caret(3, 5)), session.carets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/585 — without a selection each caret's line
   * goes, once for carets in the same line; the last one is copied with a line break.
   */
  @Test
  fun cutWithoutASelectionTakesTheLines() {
    val text = "one\ntwo\nthree\nfour"
    val carets = arrayOf(caret(1, 1), caret(2, 2), caret(3, 5), caret(4, 16))
    assertEquals("one\n\ntwo\n\nfour\n", copiedText(text, carets.toList()))
    open(text, *carets)
    session.cut()
    assertEquals("three\n", session.text)
    assertEquals(listOf(0, 6), session.carets.map { it.offset })
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/585 — a caret at the end of each match. */
  @Test
  fun theFindBarsMatchesGetCarets() {
    open("ab ab ab", caret(1, 1), caret(2, 4))
    session.selectRanges(listOf(0..1, 3..4, 6..7))
    assertEquals(listOf(2, 5, 8), session.carets.map { it.offset })
    assertEquals(listOf(1L, 2L, 3L), session.carets.map { it.id.number })
    assertEquals(listOf(0, 3, 6), session.carets.map { it.selectionStart })
    assertEquals(3, session.primary.id.number)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/610
   *
   * A rectangle's carets: the ones there are first, then new ones, the last line's the primary.
   * From the bottom up that is the topmost. A letter takes the place of the whole rectangle.
   */
  @Test
  fun aRectangleGetsCarets() {
    open("abcd\nefgh\nijkl", caret(1, 0))
    session.placeCarets(listOf(CaretPlace(13, 11), CaretPlace(8, 6), CaretPlace(3, 1)))
    assertEquals(listOf(3, 8, 13), session.carets.map { it.offset })
    assertEquals(listOf(1, 6, 11), session.carets.map { it.selectionStart })
    assertEquals(listOf(3L, 2L, 1L), session.carets.map { it.id.number })
    assertEquals(3, session.primary.id.number)
    session.type('x')
    assertEquals("axd\nexh\nixl", session.text)
    session.placeCarets(listOf(CaretPlace(0)))
    assertEquals(listOf(caret(1, 0)), session.carets)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/610 — the first 1000 lines get one. */
  @Test
  fun aRectangleHasAtMostAThousandCarets() {
    open("ab\n".repeat(1200), caret(1, 0))
    session.placeCarets(List(1200) { CaretPlace(it * 3 + 1, it * 3) })
    assertEquals(1000, session.carets.size)
    assertEquals(999 * 3 + 1, session.primary.offset)
  }

  /**
   * Gboard corrects "fgh" at the space, by its own copy of the text: three deletions, then "ggh ".
   * The caret left the word just before, so they took the file's own letters.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/823
   */
  @Test
  fun aCorrectionDeletesOnlyTheKeyboardsOwnWord() {
    fun corrected(move: EditSession.() -> Unit): String {
      val editor = OwnTextEditor("a = fgh dfghjk", {})
      editor.act { moveCaret(7) }
      editor.act(move)
      editor.act { correct("fgh", 3, "") }
      editor.act { correct("", 0, "ggh ") }
      return editor.session.text
    }
    assertEquals("a = ggh  dfghjk", corrected {})
    assertEquals("a = fgh  dfghjk", corrected { moveCaret(8) }, "only the space is typed")
    assertEquals("a = f gh dfghjk", corrected { moveCaret(5) })
    assertEquals(" a = fgh dfghjk", corrected { moveCaret(0) })
    assertEquals("a =   dfghjk", corrected { moveCaret(7, 4) }, "a selection is typed over")
    open("fgh = fgh dfg", caret(1, 3), caret(2, 13))
    session.correct("fgh", 2, "xy")
    assertEquals("fgh = fgh dfg", session.text, "one caret isn't behind the word")
    session.moveCaret(9)
    session.correct("fgh", 1, "k")
    assertEquals("fgh = fgk dfg", session.text, "an older refusal is over")
  }

  /**
   * A suggestion for "aekk" that comes after another edit or a caret move would replace what is
   * there by then.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/912
   */
  @Test
  fun aSuggestionReplacesOnlyTheWordItWasFor() {
    val shown = "a = aekk aekk"
    fun replaced(move: EditSession.() -> Unit): String {
      val editor = OwnTextEditor(shown, {})
      editor.act { moveCaret(8) }
      editor.act(move)
      editor.act { replaceWord(shown, 4, 8, "sell ") }
      return editor.session.text
    }
    assertEquals("a = sell  aekk", replaced {})
    assertEquals("a = aekkk aekk", replaced { type('k') })
    assertEquals("a = aek aekk", replaced { backspace() })
    assertEquals(shown, replaced { moveCaret(13) }, "the same word at another place")
    assertEquals(shown, replaced { moveCaret(8, 4) }, "a selection")
    val inside = OwnTextEditor("say wintr orange", {})
    inside.act { moveCaret(7) }
    inside.act { replaceWord("say wintr orange", 7, 10, "ter ") }
    assertEquals(
      "say winter orange",
      inside.session.text,
      "a part of the word, on behind the caret",
    )
    assertEquals(11, inside.session.caret)
    inside.act { replaceWord("say winter orange", 10, 11, " ") }
    assertEquals("say winter orange", inside.session.text)
    open("aekk aekk", caret(1, 4), caret(2, 9))
    session.replaceWord("aekk aekk", 0, 4, "sell ")
    assertEquals("aekk aekk", session.text, "two carets")
  }

  private companion object {
    val CURSORS =
      """
      class Cursors {
          int one = 1;
          int two = 2;
          int three = 3;

          void run() {
              System.out.println(one);
              System.out.println(two);
              System.out.println(three);
          }
      }

      """
        .trimIndent()
  }
}
