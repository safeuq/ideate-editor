package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.text.AnnotatedString
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DiffTab
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.HighlightInfo
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ProblemsToolWindowTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1044
   *
   * Ours are only the tabs JetBrains Client fills itself; "Inspections on File" isn't File.
   */
  @Test
  fun onlyFileAndProjectErrorsAreOurTabs() =
    assertEquals(
      listOf(ProblemsTab.FILE, ProblemsTab.FILE, ProblemsTab.PROJECT_ERRORS, null, null),
      listOf("File ", "File 8", "Project Errors 2", "Qodana", "Inspections on File 'A.java'")
        .map(ProblemsTab::of),
    )

  /**
   * A selected diff counts as no file, as in `HighlightingPanel.findSelectedFile`; its internal id
   * is not shown.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/819
   */
  @Test
  fun aDiffIsNoFileWithProblems() {
    val path = "diff:4:RdFileIdInMem"
    val state =
      SessionState(
        editors = listOf(EditorFile(path, "", emptyList(), emptyList(), title = "Commit")),
        diffs = mapOf(path to DiffTab()),
        selectedEditor = path,
      )
    val link = JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1")
    val session = ClientSession(link, initialFile = null)
    try {
      showUi(
        600,
        300,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ProblemsToolWindow(state, session, ProblemsTab.FILE, {}, Modifier.fillMaxSize())
          }
        },
      ) {
        onNodeWithText("Open file in editor to see problems").assertIsDisplayed()
      }
    } finally {
      session.stop()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/936
   *
   * Several rows can be selected, also the file's own. Copy Problem Description copies the problems
   * among them, a line each, as `copyProblemDescription`; Jump to Source goes to the topmost.
   */
  @Test
  fun copyTakesAllSelectedProblems() {
    val session = ClientSession(JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1"), null)
    val copied = mutableListOf<String>()
    val clipboard =
      object : ClipboardManager {
        override fun getText(): AnnotatedString? = null

        override fun setText(annotatedString: AnnotatedString) {
          copied += annotatedString.text
        }
      }
    val names = listOf("First", "Second", "Third")
    val highlights = names.mapIndexed { line, name ->
      val info =
        HighlightInfo("WARNING", 300, "$name is never used", null, null, null, false, false)
      Highlight(line + 10L, line * 2, line * 2 + 1, 0, TextStyle(), info)
    }
    val state =
      SessionState(
        editors = listOf(EditorFile("/p/A.java", "a\nb\nc\n", highlights, emptyList())),
        selectedEditor = "/p/A.java",
      )
    try {
      showUi(
        600,
        300,
        {
          CompositionLocalProvider(
            LocalClientFonts provides testFonts,
            LocalClipboardManager provides clipboard,
          ) {
            ProblemsToolWindow(state, session, ProblemsTab.FILE, {}, Modifier.fillMaxSize())
          }
        },
      ) {
        fun click(row: String, key: Key? = null) {
          key?.let { onRoot().performKeyInput { keyDown(it) } }
          onNodeWithText(row, substring = true).performMouseInput { click() }
          key?.let { onRoot().performKeyInput { keyUp(it) } }
          mainClock.advanceTimeBy(1_000)
          waitForIdle()
        }
        fun copyFrom(row: String): String {
          onNodeWithText(row, substring = true).performMouseInput { rightClick() }
          waitForIdle()
          onNodeWithText("Copy Problem Description").performClick()
          waitForIdle()
          return copied.removeLast()
        }
        click("A.java")
        click("Second", Key.ShiftLeft)
        assertEquals("First is never used\nSecond is never used\n", copyFrom("First"))
        click("First", if (IS_MAC) Key.MetaLeft else Key.CtrlLeft)
        click("Third", if (IS_MAC) Key.MetaLeft else Key.CtrlLeft)
        assertEquals("Second is never used\nThird is never used\n", copyFrom("Third"))
        assertEquals("First is never used", copyFrom("First"), "not a selected row: that row only")
      }
    } finally {
      session.stop()
    }
  }
}
