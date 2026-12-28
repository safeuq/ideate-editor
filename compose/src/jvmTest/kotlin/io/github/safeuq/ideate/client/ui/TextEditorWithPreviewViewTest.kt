package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorTabsOptions
import io.github.safeuq.ideate.client.session.TabPlacement
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The three buttons in the tab row of a file with a preview, and what each one shows. */
@OptIn(ExperimentalTestApi::class)
class TextEditorWithPreviewViewTest {
  private val fakeBackend = FakeBackend()
  private lateinit var session: ClientSession

  @AfterTest fun close() = fakeBackend.close()

  private fun screen(path: String, width: Int, check: ComposeUiTest.() -> Unit) {
    lateinit var project: RdProjectId
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      project = protocol.addSolution(1, "/home/demo").projectId
    }
    fakeBackend.settle()
    session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    lateinit var composite: RdFileEditorCompositeId
    fakeBackend.backend { protocol ->
      protocol.sendEditorSchemes()
      composite = protocol.answerFileOpen(project, path, 6, 24)
    }
    fakeBackend.settle()
    session.open(path)
    fakeBackend.settle()
    fakeBackend.backend { protocol ->
      protocol.openDocument(project, path, TEXT, fileId = RdFileIdNew(6, 6, 0), withCaret = true)
      protocol.setCompositeEditor(composite, 24)
    }
    fakeBackend.settle()
    showUi(
      width,
      700,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(
            session.state.collectAsState().value,
            session,
            windows = ToolWindowState(),
          )
        }
      },
      check,
    )
  }

  private fun ComposeUiTest.choose(name: String) {
    onNodeWithContentDescription(name).performClick()
    waitForIdle()
    fakeBackend.settle()
    waitForIdle()
  }

  private fun ComposeUiTest.waitForPreview() =
    waitUntil(timeoutMillis = 5_000) {
      onAllNodes(hasText("Title")).fetchSemanticsNodes().isNotEmpty()
    }

  private fun ComposeUiTest.isPreviewShown() =
    onAllNodes(hasText("Title")).fetchSemanticsNodes().isNotEmpty()

  private fun ComposeUiTest.typeX() {
    onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.X) }
    waitForIdle()
    fakeBackend.settle()
  }

  private fun text() = session.state.value.editors.single().text

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A wide window shows the text on the left and the page on the right; Editor hides the page.
   */
  @Test
  fun aWideWindowShowsBoth() =
    screen("/home/demo/notes.md", width = 1200) {
      waitForPreview()
      val side = onNode(hasText("Title")).getBoundsInRoot()
      assertTrue(side.left.value > 600, "$side")
      choose("Editor and Preview")
      val below = onNode(hasText("Title")).getBoundsInRoot()
      assertTrue(below.top > side.top && below.left < side.left, "$side $below")
      choose("Editor")
      assertEquals(false, isPreviewShown())
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * With the preview alone the keys don't change the text nobody sees; back in the text they do.
   */
  @Test
  fun keysDontReachAHiddenText() =
    screen("/home/demo/notes.md", width = 1200) {
      choose("Preview")
      waitForPreview()
      typeX()
      assertEquals(TEXT, text())
      choose("Editor")
      typeX()
      assertEquals(TEXT.length + 1, text().length)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A phone starts with the text alone, and shows both one above the other.
   */
  @Test
  fun aPhoneStartsWithTheText() =
    screen("/home/demo/notes.md", width = 413) {
      assertEquals(false, isPreviewShown())
      choose("Editor and Preview")
      waitForPreview()
      val page = onNode(hasText("Title")).getBoundsInRoot()
      assertTrue(page.top.value > 300 && page.left.value < 100, "$page")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   *
   * A file without a preview has no such buttons.
   */
  @Test
  fun aPlainFileHasNoButtons() =
    screen("/home/demo/Main.java", width = 1200) {
      onNode(hasContentDescription("Editor and Preview")).assertDoesNotExist()
    }

  private companion object {
    const val TEXT = "# Title\n\nsome text\n"
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1019
   *
   * Without tabs the three buttons float over the editor's top right corner while the mouse moves,
   * and go when a key is typed.
   */
  @Test
  fun withoutTabsTheButtonsFloat() =
    screen("/home/demo/notes.md", width = 1200) {
      session.setEditorTabsOptions(EditorTabsOptions(placement = TabPlacement.NONE))
      waitForIdle()
      fakeBackend.settle()
      waitForIdle()
      onNodeWithContentDescription("Editor").assertDoesNotExist()
      mainClock.autoAdvance = false
      onAllNodes(isRoot()).onLast().performMouseInput {
        moveTo(Offset(width * 0.7f, height / 2f))
        click()
        moveBy(Offset(5f, 5f))
      }
      mainClock.advanceTimeBy(700)
      val button = onNodeWithContentDescription("Preview").getUnclippedBoundsInRoot()
      assertTrue(button.right < 1200.dp - 20.dp)
      onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.X) }
      mainClock.advanceTimeBy(1200)
      onNodeWithContentDescription("Preview").assertDoesNotExist()
      onAllNodes(isRoot()).onLast().performMouseInput { moveBy(Offset(5f, 5f)) }
      mainClock.advanceTimeBy(700)
      onNodeWithContentDescription("Editor").performClick()
      mainClock.advanceTimeBy(700)
      mainClock.autoAdvance = true
      fakeBackend.settle()
      waitForIdle()
      assertFalse(isPreviewShown())
    }
}
