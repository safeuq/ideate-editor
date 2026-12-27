package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BeListPopupLine
import com.jetbrains.rd.ide.model.WizardPopupContent
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LastPress
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The search field a backend's list popup shows from the start, e.g. Project's +. */
@OptIn(ExperimentalTestApi::class)
class ListSearchFieldTest {
  private val fakeBackend = FakeBackend()
  private val chosen = CopyOnWriteArrayList<String>()
  private val clipboard =
    object : ClipboardManager {
      override fun getText() = AnnotatedString("dir")

      override fun setText(annotatedString: AnnotatedString) = error("nothing is copied")
    }

  @AfterTest
  fun closeBackend() {
    LastPress.isFinger = false
    fakeBackend.close()
  }

  private fun showList(check: ComposeUiTest.() -> Unit) {
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      val rows = arrayOf("File", "Directory", "HTML File")
      popup = protocol.showBackendListPopup(9, project, "", *rows, searchHint = HINT)
      (popup.content as WizardPopupContent).step.items.forEachIndexed { index, line ->
        (line as BeListPopupLine).signal.advise(Lifetime.Eternal) { chosen += rows[index] }
      }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { popup.loaded.fire(Unit) }
    fakeBackend.settle()
    showUi(
      400,
      400,
      {
        val state by session.state.collectAsState()
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
        ) {
          BackendPopups(state.backendPopups, session)
        }
      },
      check,
    )
  }

  private fun ComposeUiTest.shows(text: String) =
    onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/843
   *
   * The field has the keyboard: what is typed leaves the rows that match, Down and Enter work on
   * them, and Escape empties the field first.
   */
  @Test
  fun typingInTheFieldFiltersTheRows() = showList {
    onNodeWithText(HINT).assertExists()
    val field = onNode(hasSetTextAction())
    field.assertIsFocused()
    // JetBrains Client: the field's part of the popup is 38 high, then the list's inset of 8.
    val popupTop = 48.dp
    assertEquals(popupTop + 46.dp, rowTop("File"))
    field.performTextInput("file")
    waitForIdle()
    assertEquals(
      listOf(true, false, true),
      listOf("File", "Directory", "HTML File").map { shows(it) },
    )
    field.performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(true, shows("Directory") && shows(HINT))
    field.performTextInput("file")
    field.performKeyInput {
      pressKey(Key.DirectionDown)
      pressKey(Key.Enter)
    }
    waitForIdle()
    fakeBackend.settle()
    assertEquals(listOf("HTML File"), chosen.toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/843
   *
   * Opened by a finger the popup has the keyboard, not the field, which would open the soft one. A
   * hardware keyboard still filters, and a tap on the field lets a soft one type there.
   */
  @Test
  fun afterATouchTheFieldWaitsForATap() {
    LastPress.isFinger = true
    showList {
      val field = onNode(hasSetTextAction())
      field.assertIsNotFocused()
      onRoot().performKeyInput { pressKey(Key.D) }
      waitForIdle()
      assertEquals(listOf(false, true), listOf("File", "Directory").map { shows(it) })
      field.performTouchInput { click() }
      field.assertIsFocused()
      field.performTextInput("x")
      waitForIdle()
      assertEquals(false, shows("Directory"))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/946
   *
   * Paste in a list with the focus is typed into its search, as `ListPopupImpl.replacePasteAction`.
   */
  @Test
  fun pasteGoesToTheSearch() {
    LastPress.isFinger = true
    KeymapManager.loadState("""<active_keymap name="${Keymap.DEFAULT_IDEA_KEYMAP}" />""")
    try {
      showList {
        onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.V) } }
        waitForIdle()
        assertEquals(listOf(false, true), listOf("File", "Directory").map { shows(it) })
      }
    } finally {
      KeymapManager.loadState(null)
    }
  }

  /** The text is in the middle of its row, which is 22 high here (compact). */
  private fun ComposeUiTest.rowTop(text: String) =
    onNodeWithText(text).getBoundsInRoot().run { (top + bottom) / 2 } - 11.dp

  private companion object {
    const val HINT = "Search file type"
  }
}
