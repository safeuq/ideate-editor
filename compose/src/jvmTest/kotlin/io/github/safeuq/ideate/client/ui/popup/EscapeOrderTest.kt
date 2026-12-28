package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** One Escape does one thing, with a popup that was opened without the focus over the editor. */
@OptIn(ExperimentalTestApi::class)
class EscapeOrderTest {
  private val path = "/work/alpha/File.java"
  private val fakeBackend = FakeBackend()
  private lateinit var project: RdProjectId
  private lateinit var session: ClientSession

  private val file
    get() = session.state.value.editors.single { it.path == path }

  private val popups
    get() = session.state.value.backendPopups.map { it.id }

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun ComposeUiTest.settle() {
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  private fun ComposeUiTest.escape() {
    onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.Escape) }
    settle()
  }

  private fun ComposeUiTest.showPopup(id: Int, focused: Boolean) {
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend {
      val label = BeLabel(false).apply { text.set("Popup $id") }
      popup = it.showBackendPopup(id, project, label, null, focused = focused)
    }
    settle()
    fakeBackend.backend { popup.loaded.fire(Unit) }
    settle()
    waitUntil { id in popups }
    settle()
  }

  /** The screen with the focus in the editor of two lines. */
  private fun inEditor(test: ComposeUiTest.() -> Unit) {
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      val solution = protocol.addSolution(1, "/work/alpha")
      solution.isLoaded.set(true)
      project = solution.projectId
      composite = protocol.answerFileOpen(project, path, 1, 1)
    }
    fakeBackend.settle()
    session = fakeBackend.session("/work/alpha", initialFile = path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.sendEditorSchemes()
      val id = RdFileIdNew(1, 1, 0)
      protocol.openDocument(project, path, "text\nmore", fileId = id, withCaret = true)
      protocol.setCompositeEditor(composite, 1)
    }
    fakeBackend.settle()
    showUi(
      1200,
      900,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      session.selectEditor(path, requestFocus = true)
      settle()
      test()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1047
   *
   * The popup, then the editor's selection, as `IdeEventQueue` asks the popups before the keymap.
   */
  @Test
  fun thePopupClosesBeforeTheSelectionGoes() = inEditor {
    session.moveCaret(4, anchor = 0)
    settle()
    showPopup(7, focused = false)
    escape()
    assertEquals(emptyList(), popups)
    assertEquals(0 to 4, file.selectionStart to file.selectionEnd)
    escape()
    assertEquals(file.selectionStart, file.selectionEnd)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1047 */
  @Test
  fun thePopupClosesBeforeTheOtherCaretsGo() = inEditor {
    session.caretAction("EditorAddOrRemoveCaret", 6, false, file)
    settle()
    assertEquals(2, file.carets.size)
    showPopup(7, focused = false)
    escape()
    assertEquals(emptyList(), popups)
    assertEquals(2, file.carets.size)
    escape()
    assertEquals(1, file.carets.size)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1047 */
  @Test
  fun thePopupClosesBeforeTheCompletionList() = inEditor {
    showPopup(7, focused = false)
    session.complete()
    fakeBackend.settle()
    val item = LookupItem("one", "one", "one", "", "", null, false, false)
    fakeBackend.client {
      session.showLookup(Lookup(path, listOf(item), 0, "", true, null, "list"))
    }
    settle()
    escape()
    assertEquals(emptyList(), popups)
    assertNotNull(session.state.value.lookup)
    escape()
    assertEquals(null, session.state.value.lookup)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1047
   *
   * A popup or dialog with the keyboard that opened later has the first Escape.
   */
  @Test
  fun whatHasTheKeyboardClosesFirst() = inEditor {
    showPopup(7, focused = false)
    showPopup(8, focused = true)
    escape()
    assertEquals(1, popups.size)
    session.openFindInFiles()
    settle()
    assertNotNull(session.state.value.findInFiles)
    escape()
    assertEquals(null, session.state.value.findInFiles)
    assertEquals(1, popups.size)
    escape()
    assertEquals(emptyList(), popups)
  }
}
