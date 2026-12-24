package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ChangeReason
import com.jetbrains.rd.ide.model.RdDocumentChange
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchWithMetadata
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdTextModificationKind
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.requestResponseModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addHint
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where inline hints go when text is typed at their offset (`InlayModelImpl`). */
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

  /** The text with its hints in it, and the caret's side of those at its offset. */
  private fun shown(): Pair<String, Int?> {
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
    return withHints to file.hintsPassed[file.caret]
  }

  private fun type(character: Char): Pair<String, Int?> {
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
          RdDocumentVersion(0, 0),
          RdDocumentVersion(1, 0),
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
   * A caret at an offset with hints stands behind some of them: typed text pushes the others to the
   * right and leaves these, and stands before every hint then. A change of the backend's while the
   * text is not confirmed types it again, with the same outcome.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun typedTextPushesOnlyTheHintsBehindTheCaret() {
    open("e1:" to false, ": int" to true)
    fun moveCaret(offset: Int, hintsPassed: Int?) {
      session.hintsPassed(hintsPassed?.let { mapOf(offset to it) }.orEmpty())
      session.moveCaret(offset)
    }
    assertEquals("of(<e1:><: int>1)" to null, shown())
    // Before both, as after Left.
    moveCaret(3, 0)
    assertEquals("of(a<e1:><: int>1)" to 0, type('a'))
    assertEquals("of(ab<e1:><: int>1)" to 0, type('b'))
    backendAppends(";")
    assertEquals("of(ab<e1:><: int>1);" to 0, shown())
    // Where a caret stands by its offset alone: between the two.
    moveCaret(5, null)
    assertEquals("of(ab<e1:>c<: int>1);" to 0, type('c'))
    assertEquals("of(ab<e1:>cd<: int>1);" to 0, type('d'))
    // Behind `: int`, as after Right.
    moveCaret(7, 1)
    assertEquals("of(ab<e1:>cd<: int>e1);" to 0, type('e'))
  }
}
