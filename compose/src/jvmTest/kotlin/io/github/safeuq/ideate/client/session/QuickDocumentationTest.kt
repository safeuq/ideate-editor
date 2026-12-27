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
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.solutionFor
import java.nio.file.Files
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
  private val suggestions = mutableListOf<Pair<String, String>>()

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

  private fun session(
    hasSymbol: Boolean = true,
    slot: OpenEditors.Slot? = null,
  ): ClientSession {
    lateinit var project: RdProjectId
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/home/demo")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, PATH, 7, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", initialFile = PATH, savedEditors = slot)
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
        if (request.completionItemId.isNotEmpty()) {
          suggestions += request.completionRequestId to request.completionItemId
          return@set QuickDocSession(info("page of ${request.completionItemId}"), request.editorId)
        }
        if (!hasSymbol || request.offset == NO_SYMBOL) null
        else
          QuickDocSession(info(pageAt(request.offset)), request.editorId).apply {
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

  private fun pageAt(offset: Int) = if (offset == 8) "first" else "page at $offset"

  private fun ClientSession.shown() = state.value.quickDocumentation

  private fun ClientSession.inWindow() = state.value.documentationWindow

  private fun ClientSession.hasWindow() =
    state.value.toolWindowsState.toolWindows.any { it.id == DOCUMENTATION_WINDOW }

  /** As the screen does once the window is open. */
  private fun ClientSession.windowIsShown() {
    setBackendToolWindowsShown(setOf(DOCUMENTATION_WINDOW))
    fakeBackend.settle()
  }

  private fun ClientSession.pressF1() {
    openQuickDocumentation()
    fakeBackend.settle()
  }

  private fun lookup(selected: Int) =
    Lookup(
      PATH,
      listOf("one", "two").map { LookupItem(it, it, it, "", "", null, false, false) },
      selected,
      "",
      true,
      null,
      "list",
    )

  private fun ClientSession.showList(lookup: Lookup?) {
    fakeBackend.client { showLookup(lookup) }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/947
   *
   * With the completion list open F1 shows the selected suggestion's page without the focus. The
   * page follows the selection, F1 again gives it the focus, and it closes with the list.
   */
  @Test
  fun thePageFollowsTheSelectedSuggestion() {
    val session = session()
    session.closeQuickDocumentation()
    session.showList(lookup(0))
    session.pressF1()
    assertEquals("page of one", session.shown()?.page?.html)
    assertEquals(false, session.shown()?.isFocused)

    session.showList(lookup(1))
    // The same item in a list that changed: not asked for again.
    session.showList(lookup(1).copy(prefix = "t"))
    assertEquals("page of two", session.shown()?.page?.html)
    assertEquals(listOf("list" to "one", "list" to "two"), suggestions)
    session.pressF1()
    assertEquals(true, session.shown()?.isFocused)
    assertEquals(2, suggestions.size)

    session.showList(null)
    assertNull(session.shown())
    session.pressF1()
    assertEquals("first", session.shown()?.page?.html)
    assertEquals(true, session.shown()?.isFocused)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/947
   *
   * The tool window on screen shows the selected suggestion instead of a popup, and the symbol at
   * the caret again once the list is closed.
   */
  @Test
  fun theToolWindowFollowsTheSelectedSuggestion() {
    val session = session()
    session.moveDocumentationToWindow()
    session.windowIsShown()
    session.showList(lookup(0))
    session.showList(lookup(1))
    session.showList(lookup(1).copy(prefix = "t"))
    session.pressF1()
    assertNull(session.shown())
    assertEquals("page of two", session.inWindow()?.page?.html)
    assertEquals(listOf("list" to "one", "list" to "two"), suggestions)
    session.showList(null)
    assertEquals("first", session.inWindow()?.page?.html)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * The page moves with its history, its links go on working there, and Close Tab ends the window.
   */
  @Test
  fun thePageMovesIntoTheToolWindow() {
    val session = session()
    session.openDocumentationLink("psi_element://java.util.List")
    fakeBackend.settle()
    assertEquals(false, session.hasWindow())
    session.moveDocumentationToWindow()
    fakeBackend.settle()
    assertNull(session.shown())
    assertEquals(2, session.inWindow()?.pages?.size)
    assertEquals(true, session.hasWindow())
    assertEquals(DOCUMENTATION_WINDOW, session.state.value.toolWindowsState.showRequest?.windowId)

    session.openDocumentationLink("psi_element://java.util.Map", inWindow = true)
    fakeBackend.settle()
    assertEquals("page of psi_element://java.util.Map", session.inWindow()?.page?.html)
    session.changeDocumentationWindow { it.back().back() }
    assertEquals("first", session.inWindow()?.page?.html)
    session.closeDocumentationWindow()
    fakeBackend.settle()
    assertNull(session.inWindow())
    assertEquals(false, session.hasWindow())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * The window on screen follows the caret; F1 only gives it the focus. Where there is no symbol it
   * keeps its page.
   */
  @Test
  fun theToolWindowFollowsTheCaret() {
    val session = session()
    session.moveDocumentationToWindow()
    session.windowIsShown()
    session.pressF1()
    assertNull(session.shown())
    assertEquals(true, session.state.value.toolWindowsState.showRequest?.focus)
    assertEquals(listOf(8), offsets)

    session.moveCaret(3)
    session.updateDocumentationWindow()
    fakeBackend.settle()
    assertEquals("page at 3", session.inWindow()?.page?.html)
    session.moveCaret(NO_SYMBOL)
    session.updateDocumentationWindow()
    fakeBackend.settle()
    assertEquals("page at 3", session.inWindow()?.page?.html)
    assertEquals(listOf(8, 3, NO_SYMBOL), offsets)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * Without Auto-Update from Source F1 changes the page, and once more right away it focuses the
   * window.
   */
  @Test
  fun withoutAutoUpdateF1ChangesThePage() {
    val session = session()
    session.setDocumentationOptions(DocumentationOptions(autoUpdate = false))
    session.moveDocumentationToWindow()
    session.windowIsShown()
    session.moveCaret(3)
    session.updateDocumentationWindow()
    fakeBackend.settle()
    assertEquals("first", session.inWindow()?.page?.html)
    // Moving the page there counts as shown by F1, so the time for the second F1 has to pass.
    Thread.sleep(600)
    session.pressF1()
    assertEquals("page at 3", session.inWindow()?.page?.html)
    assertNull(session.shown())
    assertEquals(false, session.state.value.toolWindowsState.showRequest?.focus)
    session.pressF1()
    assertEquals(true, session.state.value.toolWindowsState.showRequest?.focus)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * Show Documentation Popup First is off: F1 opens the window; the choice is kept.
   */
  @Test
  fun withoutThePopupF1OpensTheToolWindow() {
    val choices = MemoryText()
    val workspace = JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
    val slot = OpenEditors(MemoryText(), workspace, choices).slot("link")
    val chosen = DocumentationOptions(onHover = false, fontSize = DocumentationFontSize.LARGE)
    slot.saveDocumentationOptions(chosen)
    assertEquals(chosen, slot.documentationOptions())
    slot.saveDocumentationOptions(DocumentationOptions(popupFirst = false))
    val session = session(slot = slot)
    assertNull(session.shown())
    assertEquals("first", session.inWindow()?.page?.html)
    session.setDocumentationOptions(DocumentationOptions())
    assertEquals(DocumentationOptions(), slot.documentationOptions())
  }

  private fun ClientSession.hover(offset: Int?) {
    hoverDocumentation(PATH, offset)
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * The mouse on a symbol asks for its page. Nothing shows where there is none, nor with Show on
   * Mouse Move off, nor over F1's popup. The page can move into the tool window.
   */
  @Test
  fun theMouseShowsThePageOfItsSymbol() {
    val session = session()
    session.hover(3)
    assertEquals("first", session.shown()?.page?.html)
    session.closeQuickDocumentation()
    session.hover(3)
    assertEquals("page at 3", session.shown()?.page?.html)
    assertEquals(true, session.shown()?.isHover)
    session.hover(NO_SYMBOL)
    assertNull(session.shown())
    session.hover(3)
    session.hover(null)
    assertNull(session.shown())

    session.setDocumentationOptions(DocumentationOptions(onHover = false))
    session.hover(3)
    assertNull(session.shown())
    assertEquals(listOf(8, 3, NO_SYMBOL, 3), offsets)

    session.setDocumentationOptions(DocumentationOptions())
    session.hover(3)
    session.moveDocumentationToWindow()
    fakeBackend.settle()
    assertNull(session.shown())
    assertEquals(false, session.inWindow()?.isHover)
    assertEquals("page at 3", session.inWindow()?.page?.html)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * The tool window on screen takes the page of the symbol under the mouse, in place of a popup.
   */
  @Test
  fun theToolWindowFollowsTheMouse() {
    val session = session()
    session.moveDocumentationToWindow()
    session.windowIsShown()
    session.hover(3)
    assertNull(session.shown())
    assertEquals("page at 3", session.inWindow()?.page?.html)
    session.setDocumentationOptions(DocumentationOptions(autoUpdate = false))
    session.hover(4)
    assertEquals("page at 4", session.shown()?.page?.html)
    assertEquals("page at 3", session.inWindow()?.page?.html)
  }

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
    const val NO_SYMBOL = 5
  }
}
