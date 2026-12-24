package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.EffectStyle
import com.jetbrains.rd.ide.model.FontStyle
import com.jetbrains.rd.ide.model.QuickDocElementInfo
import com.jetbrains.rd.ide.model.QuickDocSession
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RichAttributedStringModel
import com.jetbrains.rd.ide.model.RichAttributedTextModel
import com.jetbrains.rd.ide.model.quickDocHostModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * F1 asks the backend for the symbol's page, and a link in it for the next one.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/677
 */
class QuickDocumentationTest {
  private val fakeBackend = FakeBackend()
  private val offsets = mutableListOf<Int>()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun info(html: String) =
    QuickDocElementInfo(
      RichAttributedTextModel(
        listOf(
          RichAttributedStringModel(
            null,
            html,
            null,
            null,
            null,
            EffectStyle.None,
            FontStyle.Regular,
          ),
        ),
      ),
      null,
      null,
      null,
      "alpha",
      null,
    )

  private fun session(hasSymbol: Boolean = true): ClientSession {
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, PATH, 7, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", initialFile = PATH)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.openDocument(
        project,
        PATH,
        "class Main {}",
        fileId = RdFileIdNew(7, 7, 0),
        withCaret = true,
      )
      protocol.setCompositeEditor(composite, 24)
      protocol.solutionFor(project).quickDocHostModel.startQuickDocSession.set { request ->
        offsets += request.offset
        if (!hasSymbol) null
        else
          QuickDocSession(info("first"), request.editorId).apply {
            fetchInfoByLink.set { url ->
              check(!url.endsWith("gone"))
              info("page of $url")
            }
          }
      }
    }
    fakeBackend.settle()
    session.moveCaret(8)
    session.openQuickDocumentation()
    fakeBackend.settle()
    return session
  }

  private fun ClientSession.shown() = state.value.quickDocumentation

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun aLinkIsTheNextPageAndBackReturns() {
    val session = session()
    assertEquals(listOf(8), offsets)
    assertEquals("first", session.shown()?.page?.html)
    assertEquals("alpha", session.shown()?.page?.locationText)
    assertEquals(PATH, session.shown()?.path)

    session.openDocumentationLink("psi_element://java.util.List")
    fakeBackend.settle()
    assertEquals("page of psi_element://java.util.List", session.shown()?.page?.html)
    // The backend fails on this one: the shown one stays.
    session.openDocumentationLink("psi_element://gone")
    fakeBackend.settle()
    assertEquals(2, session.shown()?.pages?.size)

    session.changeDocumentation { it.back() }
    assertEquals("first", session.shown()?.page?.html)
    assertEquals(false, session.shown()?.canGoBack)
    session.changeDocumentation { it.forward() }
    assertEquals(1, session.shown()?.index)
    session.closeQuickDocumentation()
    fakeBackend.settle()
    assertNull(session.shown())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   *
   * A web address waits for the question, without the popup over it; any other kind of link does
   * nothing.
   */
  @Test
  fun aWebLinkIsAskedAboutAndOthersDoNothing() {
    val session = session()
    for (url in listOf("file:///etc/hosts", "javascript:alert(1)")) session.openDocumentationLink(
      url,
    )
    fakeBackend.settle()
    assertEquals(emptyList(), session.state.value.urlsToOpen)
    assertEquals(1, session.shown()?.pages?.size)
    session.openDocumentationLink("https://example.org")
    fakeBackend.settle()
    assertEquals(listOf("https://example.org"), session.state.value.urlsToOpen)
    assertNull(session.shown())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun withoutASymbolThePageIsEmpty() {
    assertEquals("", session(hasSymbol = false).shown()?.page?.html)
  }

  private companion object {
    const val PATH = "/home/demo/Main.java"
  }
}
