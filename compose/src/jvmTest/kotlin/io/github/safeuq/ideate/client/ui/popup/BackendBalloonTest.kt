package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.ide.model.uiautomation.BeHintLabel
import com.jetbrains.ide.model.uiautomation.BeHtmlViewer
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.ide.model.BeBalloon
import com.jetbrains.rd.ide.model.BeHint
import com.jetbrains.rd.ide.model.BeHintDisplayFlags
import com.jetbrains.rd.ide.model.BeHintSettings
import com.jetbrains.rd.ide.model.BeHintType
import com.jetbrains.rd.ide.model.BePopupPositionContext
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.BePopupPositionEditorContext
import com.jetbrains.rd.ide.model.ColorId
import com.jetbrains.rd.ide.model.HideHintsOptions
import com.jetbrains.rd.ide.model.ThemeColorId
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showBackendBalloon
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.EnumSet
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The balloons the backend shows at a place (`UIAutomationInteractionModel.beBalloons`). */
@OptIn(ExperimentalTestApi::class)
class BackendBalloonTest {
  private val fakeBackend = FakeBackend()
  private val hidden = mutableListOf<Int>()
  private val links = mutableListOf<String>()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun show(
    id: Int,
    html: String,
    atCaret: Boolean,
    hideOnKeyOutside: Boolean = true,
  ): BeBalloon {
    lateinit var balloon: BeBalloon
    fakeBackend.backend { protocol ->
      val control =
        protocol.documentsOperationModel.documents.values.single().textControls.keys.single()
      val position: BePopupPositionContext =
        if (atCaret) BePopupPositionEditorContext(control, BePosition.TOP)
        else BePopupPositionDirectTransferContext(99, 0, 0, BePosition.TOP)
      val viewer = BeHtmlViewer(false, "")
      viewer.text.set(html)
      viewer.linkClicked.advise(Lifetime.Eternal) { links += it.url.orEmpty() }
      balloon = protocol.showBackendBalloon(id, viewer, position, hideOnKeyOutside)
      // The backend takes the balloon back once the client closed it.
      balloon.hideWithResult.advise(Lifetime.Eternal) {
        hidden += id
        protocol.uIAutomationInteractionModel.beBalloons.remove(id)
      }
    }
    fakeBackend.settle()
    return balloon
  }

  private fun withEditor(test: ComposeUiTest.(ClientSession) -> Unit) {
    fakeBackend.backend { protocol ->
      protocol.expectEditorSchemes()
      // Created now, so the client's hintCollection arrives before a hint is sent.
      protocol.uIAutomationInteractionModel
      val project = protocol.addSolution(1, "/home/demo").projectId
      protocol.openDocument(project, "/home/demo/A.java", "class A {}\n", withCaret = true)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
    fakeBackend.settle()
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ClientScreen(session.state.collectAsState().value, session)
        }
      },
    ) {
      onAllNodes(isRoot()).onFirst().performMouseInput { click(Offset(600f, 400f)) }
      waitForIdle()
      test(session)
    }
  }

  private fun ComposeUiTest.assertShown(text: String, count: Int) {
    waitForIdle()
    assertEquals(count, onAllNodesWithText(text).fetchSemanticsNodes().size, text)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/884
   *
   * "No related symbols" stands at the caret. A key in the editor closes it, but no modifier; so do
   * a press outside and its 3 seconds. The backend hears of each.
   */
  @Test
  fun aBalloonAtTheCaretGoesAsInIntelliJ() = withEditor {
    fun press(key: Key) = onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(key) }
    show(1, "No related symbols", atCaret = true)
    assertShown("No related symbols", 1)
    press(Key.ShiftLeft)
    assertShown("No related symbols", 1)
    press(Key.DirectionRight)
    fakeBackend.settle()
    assertShown("No related symbols", 0)
    assertEquals(listOf(1), hidden)

    show(2, "No related symbols", atCaret = true)
    assertShown("No related symbols", 1)
    onAllNodes(isRoot()).onFirst().performMouseInput { click(Offset(700f, 500f)) }
    waitForIdle()
    fakeBackend.settle()
    assertShown("No related symbols", 0)
    assertEquals(listOf(1, 2), hidden)

    show(3, "No related symbols", atCaret = true)
    assertShown("No related symbols", 1)
    mainClock.advanceTimeBy(3_100)
    waitForIdle()
    fakeBackend.settle()
    assertShown("No related symbols", 0)
    assertEquals(listOf(1, 2, 3), hidden)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/884
   *
   * A balloon at a place Ideate doesn't know is still shown; its link goes to the backend.
   */
  @Test
  fun aBalloonElsewhereIsShownWithItsLink() = withEditor {
    show(1, "<html><a href=\"act\">Undo</a></html>", atCaret = false)
    assertShown("Undo", 1)
    onNodeWithText("Undo").performMouseInput { click(Offset(3f, 5f)) }
    waitForIdle()
    fakeBackend.settle()
    assertEquals(listOf("act"), links)
    assertEquals(emptyList(), hidden)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1082
   *
   * "Nothing found" stands beside the Find button. The next key closes it, a modifier alone
   * doesn't, and a balloon that keys don't close stays.
   */
  @Test
  fun aKeyClosesABalloonElsewhereUnlessItSaysNo() = withEditor {
    fun press(key: Key) = onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(key) }
    show(1, "Nothing found", atCaret = false)
    show(2, "Stays", atCaret = false, hideOnKeyOutside = false)
    press(Key.AltLeft)
    assertShown("Nothing found", 1)
    press(Key.DirectionRight)
    fakeBackend.settle()
    assertShown("Nothing found", 0)
    assertShown("Stays", 1)
    assertEquals(listOf(1), hidden)
  }

  private fun showHint(id: Int, html: String, flags: EnumSet<BeHintDisplayFlags>) {
    fakeBackend.backend { protocol ->
      val control =
        protocol.documentsOperationModel.documents.values.single().textControls.keys.single()
      val label = BeHintLabel(html, ThemeColorId(ColorId.ErrorHint))
      val hint = BeHint(label, BeHintSettings(BeHintType.ERROR, flags, 0))
      hint.context.set(BePopupPositionEditorContext(control, BePosition.TOP))
      hint.onHidden.advise(Lifetime.Eternal) { hidden += id }
      // As the backend: without the client's collection the hint is lost.
      protocol.uIAutomationInteractionModel.hintCollection.valueOrNull?.hints?.set(id, hint)
    }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/964
   *
   * Type Info's "No expression found" stands at the caret. A key closes it, but no modifier; Escape
   * only that. The next hint takes its place, and the backend can take it back.
   */
  @Test
  fun aHintAtTheCaretGoesAsItsFlagsSay() = withEditor {
    fun press(key: Key) = onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(key) }
    val text = "No expression found"
    val anyKey = EnumSet.of(BeHintDisplayFlags.HideByAnyKey)
    showHint(1, "<html>$text</html>", anyKey)
    assertShown(text, 1)
    press(Key.ShiftLeft)
    assertShown(text, 1)
    press(Key.DirectionRight)
    fakeBackend.settle()
    assertShown(text, 0)
    assertEquals(listOf(1), hidden)

    showHint(2, text, EnumSet.of(BeHintDisplayFlags.HideByEscape))
    press(Key.DirectionLeft)
    assertShown(text, 1)
    press(Key.Escape)
    fakeBackend.settle()
    assertShown(text, 0)
    assertEquals(listOf(1, 2), hidden)

    showHint(3, text, EnumSet.of(BeHintDisplayFlags.HideByOtherHint))
    showHint(4, "int", anyKey)
    assertShown(text, 0)
    assertShown("int", 1)
    fakeBackend.backend { protocol ->
      val hints = checkNotNull(protocol.uIAutomationInteractionModel.hintCollection.valueOrNull)
      assertEquals(setOf(4), hints.hints.keys.toSet())
      hints.hideHints.fire(HideHintsOptions(anyKey, false))
    }
    fakeBackend.settle()
    assertShown("int", 0)
    assertEquals(listOf(1, 2, 3, 4), hidden)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1029
   *
   * A window that opens closes the hint that any key closes, and no other.
   */
  @Test
  fun aNewWindowClosesAHintAtTheCaret() = withEditor { session ->
    fun search(isOpen: Boolean) {
      fakeBackend.client {
        val search = checkNotNull(session.searchEverywhere)
        if (isOpen) search.open(SearchTab.FILES) else search.close()
      }
      waitForIdle()
      fakeBackend.settle()
      waitForIdle()
    }
    showHint(1, "stays", EnumSet.of(BeHintDisplayFlags.HideByEscape))
    assertShown("stays", 1)
    search(isOpen = true)
    assertEquals(emptyList(), hidden)
    search(isOpen = false)

    showHint(2, "goes", EnumSet.of(BeHintDisplayFlags.HideByAnyKey))
    assertShown("goes", 1)
    search(isOpen = true)
    assertEquals(listOf(2), hidden)
  }
}
