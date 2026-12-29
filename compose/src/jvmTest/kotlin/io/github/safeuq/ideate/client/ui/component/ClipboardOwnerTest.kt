package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ConsoleText
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.terminal.TerminalCursor
import io.github.safeuq.ideate.client.session.terminal.TerminalCursorShape
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalRun
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalScreenLine
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.EditorActions
import io.github.safeuq.ideate.client.ui.ExpressionEditor
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.TestClipboard
import io.github.safeuq.ideate.client.ui.console.ConsoleEditor
import io.github.safeuq.ideate.client.ui.terminal.TerminalActions
import io.github.safeuq.ideate.client.ui.terminal.TerminalFocus
import io.github.safeuq.ideate.client.ui.terminal.TerminalView
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whose Cut, Copy and Paste the main menu's are: never the editor's while a field has the keys. */
@OptIn(ExperimentalTestApi::class)
class ClipboardOwnerTest {
  private val focus = ClipboardFocus()
  private val clipboard = TestClipboard()
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      emptyList(),
      emptyMap(),
    )

  /** [content] over a "tree" that can have the focus and has no text. */
  private fun withMenu(content: @Composable () -> Unit, check: ComposeUiTest.() -> Unit) {
    var isFocusInWindow by mutableStateOf(false)
    showUi(
      400,
      300,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardFocus provides focus,
          LocalClipboardManager provides clipboard,
        ) {
          ForgetsClipboardOwner { isFocusInWindow }
          Column(Modifier.onFocusChanged { isFocusInWindow = it.hasFocus }) {
            Box(Modifier.size(400.dp, 200.dp)) { content() }
            Box(Modifier.testTag("tree").size(400.dp, 50.dp).focusable())
          }
        }
      },
      check,
    )
  }

  /** The Edit menu's row [id]; null: no field, so it is the editor's or the backend's. */
  private fun row(id: String): MenuItem? {
    val rows = listOf("\$Cut", "\$Copy", "\$Paste").map { MenuItem(it, id = it, onClick = {}) }
    val menu = listOf(SubMenu("Edit", rows))
    val shown = withClipboardOf(focus.owner ?: return null, menu).single() as SubMenu
    return shown.entries.filterIsInstance<MenuItem>().single { it.id == id }
  }

  /** A part of the line, so that a copy of the whole line isn't taken for it. */
  private fun MouseInjectionScope.dragOverFirstLine() {
    moveTo(Offset(12f, 8f))
    press()
    moveTo(Offset(24f, 8f))
    moveTo(Offset(36f, 8f))
    release()
  }

  private fun ComposeUiTest.choose(id: String) {
    runOnIdle { checkNotNull(row(id)).onClick() }
    waitForIdle()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1140 */
  @Test
  fun aFieldWithTheFocusCutsCopiesAndPastesItself() {
    var text by mutableStateOf("price tax")
    withMenu({ TextField(text, { text = it }, Modifier.testTag("field")) }) {
      onNodeWithTag("field").performMouseInput { doubleClick(Offset(20f, 10f)) }
      waitForIdle()
      choose("\$Copy")
      assertEquals("price", clipboard.copied?.text)
      choose("\$Cut")
      assertEquals(" tax", text)
      clipboard.copied = AnnotatedString("sum")
      choose("\$Paste")
      assertEquals("sum tax", text)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1140
   *
   * The row clicked next in the same window has the focus: the menu isn't the field's any more.
   */
  @Test
  fun aTreeWithTheFocusTakesTheMenuFromTheField() {
    withMenu({ TextField("price", {}, Modifier.testTag("field")) }) {
      onNodeWithTag("field").performMouseInput { click() }
      waitForIdle()
      assertEquals(true, row("\$Paste")?.enabled)
      onNodeWithTag("tree").performSemanticsAction(SemanticsActions.RequestFocus)
      waitForIdle()
      assertNull(focus.owner)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1140 */
  @Test
  fun aPasswordIsNotCopied() {
    withMenu({ TextField("secret", {}, Modifier.testTag("field"), secret = true) }) {
      onNodeWithTag("field").performMouseInput { doubleClick(Offset(20f, 10f)) }
      waitForIdle()
      assertEquals(false, row("\$Copy")?.enabled)
      assertEquals(false, row("\$Cut")?.enabled)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1140 */
  @Test
  fun aConsoleCopiesItsSelectionAndIsNotEdited() {
    val console =
      @Composable {
        ConsoleEditor(
          "g1",
          ConsoleText("Hello console\n", emptyList()),
          scheme,
          Modifier.size(400.dp, 200.dp).testTag("console"),
          followLink = {},
        )
      }
    withMenu(console) {
      onNodeWithTag("console").performMouseInput { dragOverFirstLine() }
      waitForIdle()
      choose("\$Copy")
      assertTrue(clipboard.copied?.text.orEmpty() in "Hello console", clipboard.copied?.text)
      assertFalse(clipboard.copied?.text.isNullOrEmpty())
      assertFalse(checkNotNull(row("\$Cut")).enabled)
      assertFalse(checkNotNull(row("\$Paste")).enabled)
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1140 */
  @Test
  fun theTerminalCopiesItsSelectionAndTakesThePaste() {
    val pasted = mutableListOf<String>()
    val line = TerminalScreenLine(listOf(TerminalRun(0, 5, "hello")), false)
    val cursor = TerminalCursor(5, 0, false, TerminalCursorShape.BLOCK, false)
    val screen = TerminalScreen(listOf(line), 20, 1, cursor, false)
    val shell =
      @Composable {
        Box(Modifier.testTag("shell")) {
          TerminalView(
            TerminalTabState("SessionId#1", "Local", screen),
            scheme,
            TerminalKeyInput({}, { _, _ -> }),
            TerminalActions({ _, _ -> }, { pasted += it }, {}, {}, {}, {}),
            TerminalFocus(),
          )
        }
      }
    withMenu(shell) {
      onNodeWithTag("shell").performMouseInput { dragOverFirstLine() }
      waitForIdle()
      choose("\$Copy")
      val copied = clipboard.copied?.text.orEmpty()
      assertTrue(copied.isNotEmpty() && copied in "hello", copied)
      choose("\$Paste")
      assertEquals(listOf(copied), pasted)
      assertFalse(checkNotNull(row("\$Cut")).enabled)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1140
   *
   * The open menu has the focus, so the session's edits go to the file again. Paste and Cut of the
   * commit message are still the message's.
   */
  @Test
  fun theCommitMessagesPasteAndCutAreItsOwnWithTheMenuOpen() {
    val sent = mutableListOf<String>()
    val message = EditorFile("commit", "price tax", emptyList(), emptyList(), editable = true)
    val actions =
      EditorActions(
        type = {},
        key = { sent += "key $it" },
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        paste = { sent += "paste $it" },
        focusEmbedded = { sent += "keys to $it" },
      )
    lateinit var focusManager: FocusManager
    val box =
      @Composable {
        focusManager = LocalFocusManager.current
        ExpressionEditor("box", message, scheme, actions, null, Modifier.testTag("box"))
      }
    withMenu(box) {
      onNodeWithTag("box").performMouseInput { click(Offset(20f, 8f)) }
      waitForIdle()
      runOnIdle { focusManager.clearFocus(force = true) }
      waitForIdle()
      assertEquals("keys to null", sent.last())
      sent.clear()
      clipboard.copied = AnnotatedString("sum")
      assertEquals(true, row("\$Paste")?.enabled)
      choose("\$Paste")
      assertEquals(listOf("keys to box", "paste sum", "keys to null"), sent)
      sent.clear()
      choose("\$Cut")
      assertEquals(listOf("keys to box", "key BACKSPACE", "keys to null"), sent)
    }
  }
}
