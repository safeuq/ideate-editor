package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DocumentationFontSize
import io.github.safeuq.ideate.client.session.DocumentationOptions
import io.github.safeuq.ideate.client.session.DocumentationPage
import io.github.safeuq.ideate.client.session.QuickDocumentation
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The popup's texts, links and keys.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/677
 */
@OptIn(ExperimentalTestApi::class)
class QuickDocumentationPopupTest {
  private var shown by mutableStateOf(QuickDocumentation("/demo/Main.java"))
  private val links = mutableListOf<String>()
  private var options by mutableStateOf(DocumentationOptions())
  private var moves = 0

  private fun ComposeUiTest.show() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    setContent {
      CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
        QuickDocumentationPopup(
          shown,
          null,
          { shown = it(shown) },
          links::add,
          options,
          { options = it },
          { moves++ },
        )
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.open(html: String) {
    shown = shown.opened(DocumentationPage(html, "alpha"))
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun itSaysThatItLoadsAndThatThereIsNothing() = runComposeUiTest {
    show()
    onNodeWithText(IdeateBundle.message("documentation.fetching")).assertExists()
    open("")
    onNodeWithText(IdeateBundle.message("documentation.not.found")).assertExists()
    onNodeWithText("alpha").assertExists()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/677 */
  @Test
  fun aClickOnALinkAndTheKeysForBackAndForward() = runComposeUiTest {
    show()
    open("""<p><a href="psi_element://demo.Two">Two</a></p>""")
    onNodeWithText("Two").performFirstLinkClick()
    assertEquals(listOf("psi_element://demo.Two"), links)
    open("<p>second</p>")
    onNode(isRoot()).performKeyInput {
      withKeyDown(Key.MetaLeft) { pressKey(Key.LeftBracket) }
    }
    waitForIdle()
    onNodeWithText("Two").assertExists()
    onNode(isRoot()).performKeyInput {
      withKeyDown(Key.MetaLeft) { pressKey(Key.RightBracket) }
    }
    waitForIdle()
    onNodeWithText("second").assertExists()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * F1 once more and the first row of ⋮ move the page into the tool window.
   */
  @Test
  fun theSameKeyAndTheMenuOpenTheToolWindow() = runComposeUiTest {
    show()
    open("<p>first</p>")
    onNode(isRoot()).performKeyInput { pressKey(Key.F1) }
    waitForIdle()
    assertEquals(1, moves)
    val more = IdeateBundle.message("documentation.more")
    onNodeWithContentDescription(more).performClick()
    onNodeWithText(IdeateBundle.message("action.Documentation.ToggleShowInPopup.text"))
      .performClick()
    waitForIdle()
    assertEquals(false, options.popupFirst)
    onNodeWithContentDescription(more).performClick()
    onNodeWithText(IdeateBundle.message("action.Documentation.OpenInToolWindow.text"))
      .performClick()
    waitForIdle()
    assertEquals(2, moves)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * The popup is wide enough for the signature with its icons, and as narrow as before when the
   * font gets small again.
   */
  @Test
  fun thePopupFitsItsPageAtEveryFontSize() = runComposeUiTest {
    show()
    val code = "@Contract(mutates = \"this,io\", pure = false, value = 1)"
    val icon = """<icon src="AllIcons.Ide.External_link_arrow">"""
    fun signature() = onNodeWithText(code, substring = true).getUnclippedBoundsInRoot()
    open("<div class='definition'><pre>$code</pre></div>")
    val withoutIcons = signature()
    shown = QuickDocumentation("/A.java")
    open("<div class='definition'><pre>$code$icon$icon</pre></div>")
    val small = signature()
    assertEquals(withoutIcons.height, small.height)
    options = options.copy(fontSize = DocumentationFontSize.LARGE)
    waitForIdle()
    assertEquals(small.height.value * 16 / 13, signature().height.value, 1.5f)
    options = options.copy(fontSize = DocumentationFontSize.SMALL)
    waitForIdle()
    assertEquals(small.width, signature().width)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * Adjust Font Size… opens a slider with IntelliJ's seven sizes. The page's texts change with it,
   * the line with the location doesn't.
   */
  @Test
  fun theSliderChangesThePagesFontSize() = runComposeUiTest {
    show()
    open("<p>first</p>")
    fun height(text: String) = onNodeWithText(text).getUnclippedBoundsInRoot().height.value
    val page = height("first")
    val location = height("alpha")
    onNodeWithContentDescription(IdeateBundle.message("documentation.more")).performClick()
    val row = onNodeWithText(IdeateBundle.message("documentation.font.size"))
    val clicked = row.getUnclippedBoundsInRoot()
    row.performClick()
    waitForIdle()
    // Its middle is where the row was clicked.
    val panel = onNodeWithText(IdeateBundle.message("documentation.font.size.label"))
    val top = panel.getUnclippedBoundsInRoot()
    assertEquals(
      ((clicked.top + clicked.bottom) / 2).value,
      ((top.top + top.bottom) / 2).value,
      2f,
    )
    val slider = onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(2f, 0f..6f, 5)))
    slider.performKeyInput { pressKey(Key.DirectionRight) }
    waitForIdle()
    assertEquals(DocumentationFontSize.MEDIUM, options.fontSize)
    onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(3f, 0f..6f, 5))).performTouchInput {
      click(Offset(right - 5, centerY))
    }
    waitForIdle()
    assertEquals(DocumentationFontSize.XX_LARGE, options.fontSize)
    assertEquals(page * 24 / 13, height("first"), 1f)
    assertEquals(location, height("alpha"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * The tool window asks for the page 300 ms after the caret moved, once for several moves, and not
   * when it opens. The location is at its lower edge.
   */
  @Test
  fun theToolWindowFollowsTheCaretAfterAWhile() = runComposeUiTest {
    var caret by mutableStateOf(1)
    var asked = 0
    shown = shown.opened(DocumentationPage("<p>first</p>", "alpha"))
    mainClock.autoAdvance = false
    setContent {
      Box(Modifier.size(456.dp, 600.dp)) {
        DocumentationToolWindow(
          shown,
          null,
          caret,
          onCaretMoved = { asked++ },
          { shown = it(shown) },
          links::add,
          options,
          { options = it },
        )
      }
    }
    mainClock.advanceTimeBy(1000)
    assertEquals(0, asked)
    for (offset in 2..4) {
      caret = offset
      mainClock.advanceTimeBy(100)
    }
    assertEquals(0, asked)
    mainClock.advanceTimeBy(400)
    assertEquals(1, asked)
    val location = onNodeWithText("alpha").getUnclippedBoundsInRoot()
    assertEquals(584f, location.bottom.value, 3f)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/840
   *
   * The popup with a problem asks for the widest width of the page below it, so the table of its
   * sections is measured without a limit.
   */
  @Test
  fun aPageWithSectionsIsShownBelowAProblem() = runComposeUiTest {
    val sections =
      "<table class='sections'><tr><td class='section'>Returns:</td><td>the size</td></tr></table>"
    val page = DocumentationPage("<div class='content'>first</div>$sections", "alpha")
    shown = shown.opened(page)
    setContent {
      CompositionLocalProvider(LocalIcons provides IconProvider { ColorPainter(Color.Red) }) {
        ProblemHoverPanel(listOf(AnnotatedString("A problem")), null, {}, {}) {
          HoverDocumentation(
            shown,
            isJoint = true,
            null,
            { shown = it(shown) },
            links::add,
            options,
            { options = it },
            {},
          )
        }
      }
    }
    waitForIdle()
    val title = onNodeWithText("Returns:").getUnclippedBoundsInRoot()
    val text = onNodeWithText("the size").getUnclippedBoundsInRoot()
    assertEquals(title.top, text.top)
    assertEquals(5f, (text.left - title.right).value, 1f)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/677
   *
   * `getPreferredContentWidth`: 300 up to 200 characters, 500 from 1000, in between evenly.
   */
  @Test
  fun theWidthFollowsTheTextsLength() {
    assertEquals(
      listOf(300.dp, 300.dp, 400.dp, 500.dp, 500.dp),
      listOf(0, 200, 600, 1000, 9000).map(DocumentationLook::contentWidth),
    )
  }
}
