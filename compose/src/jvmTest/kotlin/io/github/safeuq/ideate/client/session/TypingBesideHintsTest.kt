package io.github.safeuq.ideate.client.session

import androidx.compose.ui.unit.IntOffset
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BePopupPositionEditorContext
import com.jetbrains.rd.ide.model.ChangeReason
import com.jetbrains.rd.ide.model.DeclarativeHintActionInvokedEvent
import com.jetbrains.rd.ide.model.DeclarativeHintEvent
import com.jetbrains.rd.ide.model.DeclarativeInlayHintEventsModel
import com.jetbrains.rd.ide.model.MarkupTextControlExtension
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdMarkupModel
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchWithMetadata
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdTextModificationKind
import com.jetbrains.rd.ide.model.WizardPopupContent
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addHint
import io.github.safeuq.ideate.client.testing.addProblem
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.removeHighlighters
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Where inline hints go when text is typed at their offset (`InlayModelImpl`), and their menu. */
class TypingBesideHintsTest {
  private val fakeBackend = FakeBackend()
  private val path = "/home/demo/Main.java"
  private val text = "of(1)"
  private lateinit var session: ClientSession
  private lateinit var documentId: RdDocumentId

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** [text] open in the editor, with [hints] before the 1: each one's text and side. */
  private fun open(vararg hints: Pair<String, Boolean>) {
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 7, 24)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo", initialFile = path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.sendEditorSchemes()
      documentId =
        protocol.openDocument(
          project,
          path,
          text,
          fileId = RdFileIdNew(7, 7, 0),
          withCaret = true,
          withMarkup = true,
        )
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      hints.forEachIndexed { index, (hint, preceding) ->
        protocol.addHint(documentId, text, index + 1L, 3, hint, preceding)
      }
    }
    fakeBackend.settle()
    // Highlights are published a little later than they come (`MARKUP_DELAY_MS`).
    Thread.sleep(300)
    fakeBackend.settle()
  }

  /** The text with its hints in it, and whether the caret is drawn before those at its offset. */
  private fun shown(): Pair<String, Boolean> {
    val file = session.state.value.editors.single { it.path == path }
    val hints =
      file.highlights
        .filter { it.hint != null }
        .sortedWith(
          compareBy({ it.start }, { it.hint?.relatesToPrecedingText }),
        )
    val withHints =
      hints.foldRight(file.text) { hint, text ->
        text.replaceRange(hint.start, hint.start, "<${hint.hint?.text}>")
      }
    return withHints to (file.caret in file.typedAt)
  }

  private fun type(character: Char): Pair<String, Boolean> {
    session.type(character)
    fakeBackend.settle()
    return shown()
  }

  /** A change of the backend's, which has not heard of the typed text. */
  private fun backendAppends(added: String) {
    // The backend's text is still the first one.
    val end = text.length
    fakeBackend.backend { protocol ->
      val change =
        RdDocumentChange(
          end,
          end,
          added,
          "",
          RdTextModificationKind.NotSpecified,
          end,
          null,
          false,
          documentId,
          RdDocumentVersion(1, 0),
          RdDocumentVersion(0, 0),
          "",
        )
      protocol.documentsOperationModel.requestResponseModel.backendPatches.fire(
        RdPatchWithMetadata(
          RdPatch(listOf(change), emptyList(), emptyList(), emptyList()),
          ChangeReason.INIT,
          "",
          0,
        ),
      )
    }
    fakeBackend.settle()
  }

  /**
   * A change of the backend's while typed text is not confirmed takes that text back and types it
   * again: a highlight behind it must end where it was.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/661
   */
  @Test
  fun aBackendChangeWhileTypingLeavesTheHighlightsInPlace() {
    open("e1:" to false)
    type('x')
    assertEquals("xyof(<e1:>1)", type('y').first)
    backendAppends(";")
    assertEquals("xyof(<e1:>1);", shown().first)
  }

  /**
   * The backend keeps `e1:` before the text typed there and `: int` behind it, whatever the caret's
   * side, and sends no hint it finds in the right place: moved otherwise here, a hint would stay
   * wrong. A blank goes to the hints' other side.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun typedTextGoesBetweenTheHintsAndABlankAroundThem() {
    open("e1:" to false, ": int" to true)
    session.moveCaret(3)
    assertEquals("of(<e1:><: int>1)" to false, shown())
    assertEquals("of(<e1:>a<: int>1)" to true, type('a'))
    assertEquals("of(<e1:>ab<: int>1)" to true, type('b'))
    backendAppends(";")
    assertEquals("of(<e1:>ab<: int>1);" to true, shown())
    assertEquals("of(<e1:>ab<: int> 1);" to true, type(' '))
    session.moveCaret(3)
    assertEquals("of( <e1:>ab<: int> 1);" to true, type(' '))
    session.moveCaret(1)
    fakeBackend.settle()
    session.moveCaret(4)
    fakeBackend.settle()
    assertEquals("of( <e1:>ab<: int> 1);" to false, shown())
  }

  /**
   * All hints of one side go to the other side of a blank, together and in their order (D81).
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/681
   */
  @Test
  fun hintsOfOneSideStayTogetherAroundABlank() {
    open("a:" to false, "b:" to false)
    session.moveCaret(3)
    assertEquals("of(<a:><b:>1)", shown().first)
    assertEquals("of( <a:><b:>1)", type(' ').first)
  }

  /**
   * A finger could open a type hint's menu but not go to the type. The menu now starts with an
   * entry for the action of the part under the finger, with a line below it; it sends the event of
   * a Cmd-click. The backend still gets its own rows' numbers, and the next popup has only its
   * rows.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/682
   */
  @Test
  fun aHintsMenuStartsWithTheActionUnderTheFinger() {
    open("List" to true)
    val events = mutableListOf<DeclarativeHintEvent>()
    val selected = mutableListOf<Int>()
    val popups = mutableListOf<BeAbstractPopup>()
    fakeBackend.backend { protocol ->
      val document = protocol.documentsOperationModel.documents.getValue(documentId)
      val control = document.textControls.keys.single()
      val markup =
        document.textControls.values
          .single()
          .extensions
          .filterIsInstance<MarkupTextControlExtension>()
          .single()
          .markup
          .valueOrNull as RdMarkupModel
      val model = markup.extensions.filterIsInstance<DeclarativeInlayHintEventsModel>().single()
      model.sendEvent.advise(Lifetime.Eternal) { events += it }
      popups +=
        (1..3).map {
          protocol.showBackendListPopup(
            it,
            requireNotNull(control.projectId),
            "",
            "Disable Hints",
            "Settings",
            position = BePopupPositionEditorContext(control, BePosition.CURSOR),
          )
        }
      (popups.first().content as WizardPopupContent).selectedValueChanged.advise(Lifetime.Eternal) {
        selected += it
      }
    }
    fakeBackend.settle()
    val hint =
      requireNotNull(
        session.state.value.editors
          .single { it.path == path }
          .highlights
          .firstNotNullOf { it.hint },
      )
    fun menu(popup: Int, action: Int?): PopupList {
      session.hintMenu(hint, 1, action, IntOffset(40, 10))
      fakeBackend.settle()
      fakeBackend.backend { popups[popup].loaded.fire(Unit) }
      fakeBackend.settle()
      return session.state.value.backendPopups.last().items.single() as PopupList
    }
    val first = menu(0, action = 4)
    assertEquals(
      listOf("Go to Declaration" to null, "Disable Hints" to "", "Settings" to null),
      first.rows.map { it.text to it.header },
    )
    session.popupSelect(first, first.rows[1])
    fakeBackend.settle()
    assertEquals(listOf(0), selected)
    session.popupSelect(first, first.rows.first())
    fakeBackend.settle()
    val invoked = events.last() as DeclarativeHintActionInvokedEvent
    assertEquals(4, invoked.nodeIndex.toInt())
    // A popup nobody asked for from a hint.
    fakeBackend.backend { popups[1].loaded.fire(Unit) }
    fakeBackend.settle()
    val other = session.state.value.backendPopups.last().items.single() as PopupList
    assertEquals(listOf("Disable Hints", "Settings"), other.rows.map { it.text })
    // The part has no action, or it was a right click.
    assertEquals(listOf("Disable Hints", "Settings"), menu(2, action = null).rows.map { it.text })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/723
   *
   * A highlighter the backend made before it had the typed text comes after it: it moves by what
   * was typed since, and one made for the text as it is now stays.
   */
  @Test
  fun aHighlighterForAnOlderTextMoves() {
    open()
    type('x')
    fakeBackend.backend { it.addHint(documentId, text, 1, 3, "e1:", relatesToPrecedingText = true) }
    fakeBackend.settle()
    Thread.sleep(300)
    fakeBackend.settle()
    assertEquals("xof(<e1:>1)", shown().first)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/726
   *
   * A highlighter for a text that isn't here yet comes before it: it waits for that text, unless it
   * is removed meanwhile.
   */
  @Test
  fun aHighlighterForANewerTextWaitsForIt() {
    open()
    fakeBackend.backend {
      it.addHint(documentId, text, 1, 3, "e1:", relatesToPrecedingText = true, version = 1)
      it.addHint(documentId, text, 2, 0, "gone:", relatesToPrecedingText = true, version = 1)
      it.removeHighlighters(documentId, 2)
    }
    fakeBackend.settle()
    Thread.sleep(300)
    fakeBackend.settle()
    assertEquals("of(1)", shown().first)
    backendAppends(";")
    assertEquals("of(<e1:>1);", shown().first)
  }

  private fun problems() =
    session.state.value.editors
      .single { it.path == path }
      .highlights
      .mapNotNull { it.info?.severityId }

  private fun sendProblem(id: Long, severityId: String) {
    fakeBackend.backend { it.addProblem(documentId, text, id, severityId) }
    fakeBackend.settleAfter(session, 100)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/825
   *
   * An error comes 500 ms after the last typed letter at the earliest, a warning at once. One the
   * backend takes back meanwhile never comes.
   */
  @Test
  fun anErrorWaitsUntilTheTypingStops() {
    open()
    type('x')
    sendProblem(1, "ERROR")
    sendProblem(2, "ERROR")
    fakeBackend.backend { it.removeHighlighters(documentId, 2) }
    val lastLetter = System.nanoTime()
    type('y')
    sendProblem(3, "WARNING")
    assertTrue("WARNING" in problems())
    val deadline = lastLetter + 10_000_000_000
    while ("ERROR" !in problems() && System.nanoTime() < deadline) Thread.sleep(5)
    val waited = (System.nanoTime() - lastLetter) / 1_000_000
    assertEquals(listOf("ERROR", "WARNING"), problems().sorted())
    assertTrue(waited >= 500, "$waited ms")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/825
   *
   * An error waits while the completion list of its file is open, not for another file's.
   */
  @Test
  fun anErrorWaitsForTheCompletionList() {
    open()
    fun showList(path: String?) = fakeBackend.client {
      session.showLookup(path?.let { Lookup(it, emptyList(), 0, "", true, null) })
    }
    showList("/home/demo/Other.java")
    sendProblem(1, "ERROR")
    assertEquals(listOf("ERROR"), problems())
    showList(path)
    sendProblem(2, "ERROR")
    assertEquals(listOf("ERROR"), problems())
    showList(null)
    fakeBackend.settleAfter(session, 100)
    assertEquals(listOf("ERROR", "ERROR"), problems())
  }
}
