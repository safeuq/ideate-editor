package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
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
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.HighlightInfo
import io.github.safeuq.ideate.client.session.ProblemsOptions
import io.github.safeuq.ideate.client.session.ProblemsState
import io.github.safeuq.ideate.client.session.ProjectProblem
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

  /** Three warnings and a weak warning, which View Options hides, and one project error. */
  private fun stateWithProblems(): SessionState {
    val highlights =
      listOf(300, 300, 300, 200).mapIndexed { line, severity ->
        val info =
          HighlightInfo("PROBLEM", severity, "Problem $line", null, null, null, false, false)
        Highlight(line + 10L, line * 2, line * 2 + 1, 0, TextStyle(), info)
      }
    return SessionState(
      editors = listOf(EditorFile("/p/A.java", "a\nb\nc\nd\n", highlights, emptyList())),
      selectedEditor = "/p/A.java",
      problems =
        ProblemsState(
          problemsOptions = ProblemsOptions(hiddenSeverities = setOf(200)),
          projectErrors = listOf(ProjectProblem("1", "Broken", null, null, null, 0, 0)),
        ),
    )
  }

  private fun header(state: SessionState, grouped: Boolean, check: ComposeUiTest.() -> Unit) =
    showUi(
      500,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          val names = listOf("File", "Project Errors", "Qodana")
          val tabs = HeaderTabList(names, 0, counts = problemCounts(state, names)) {}
          HeaderTabs(tabs, isActive = true, grouped)
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1052
   *
   * File and Project Errors have the number of the problems they list after their name, 8 dp away.
   */
  @Test
  fun theTabsShowHowManyProblemsTheyList() =
    header(stateWithProblems(), grouped = false) {
      val name = onNodeWithText("File", useUnmergedTree = true).getUnclippedBoundsInRoot()
      val number = onNodeWithText("3", useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertEquals(8f, (number.left - name.right).value, 1f)
      onNodeWithText("1", useUnmergedTree = true).assertIsDisplayed()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1052
   *
   * Without problems a tab is only its name, without a 0.
   */
  @Test
  fun aTabWithoutProblemsHasNoNumber() =
    header(SessionState(), grouped = false) {
      onNodeWithText("File", useUnmergedTree = true).assertIsDisplayed()
      onAllNodesWithText("0", useUnmergedTree = true).assertCountEquals(0)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1052
   *
   * Grouped, the number is after the selected tab's name and in the list of the tabs.
   */
  @Test
  fun groupedTabsShowTheNumberToo() =
    header(stateWithProblems(), grouped = true) {
      onNodeWithText("3", useUnmergedTree = true).assertIsDisplayed()
      onNodeWithText("File", useUnmergedTree = true).performClick()
      waitForIdle()
      onNodeWithText("Project Errors  1", useUnmergedTree = true).assertExists()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1066
   *
   * File was 4 dp narrower than in IntelliJ: its label is HTML, with 14 dp on each side of the
   * name. A plain one, e.g. Qodana, has 12.
   */
  @Test
  fun aProblemsTabHasMoreRoomThanAPlainOne() {
    val insets =
      listOf(null, 0).map { count ->
        var inset = 0f
        showUi(
          300,
          100,
          {
            CompositionLocalProvider(LocalClientFonts provides testFonts) {
              HeaderTab("File", true, false, {}, null, count = count)
            }
          },
        ) {
          val name = onNodeWithText("File", useUnmergedTree = true).getUnclippedBoundsInRoot()
          inset = name.left.value
        }
        inset
      }
    assertEquals(2f, insets[1] - insets[0])
  }

  private fun toolbar(state: SessionState, tab: ProblemsTab, check: ComposeUiTest.() -> Unit) {
    val session = ClientSession(JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1"), null)
    try {
      showUi(
        600,
        300,
        {
          CompositionLocalProvider(
            LocalClientFonts provides testFonts,
            LocalIcons provides IconProvider { ColorPainter(Color.Red) },
          ) {
            ProblemsToolWindow(state, session, tab, {}, Modifier.fillMaxSize())
          }
        },
        check,
      )
    } finally {
      session.stop()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1071
   *
   * File without a file or problems had no toolbar. Its two last buttons are gray without a
   * selection, and it never has Expand All and Collapse All (`HighlightingPanel.getTreeExpander`).
   */
  @Test
  fun anEmptyFileTabKeepsItsToolbar() {
    toolbar(SessionState(), ProblemsTab.FILE) {
      onNodeWithContentDescription("View Options").assertIsEnabled()
      onNodeWithContentDescription("Show Quick-Fixes").assertIsNotEnabled()
      onNodeWithContentDescription("Open Editor Preview").assertIsNotEnabled()
      onNodeWithContentDescription("Expand All").assertDoesNotExist()
    }
    toolbar(stateWithProblems(), ProblemsTab.FILE) {
      onNodeWithContentDescription("Expand All").assertDoesNotExist()
      onNodeWithContentDescription("Collapse All").assertDoesNotExist()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1071
   *
   * With no errors there is nothing to expand, but both buttons could be pressed.
   */
  @Test
  fun emptyProjectErrorsHasNothingToExpand() =
    toolbar(SessionState(), ProblemsTab.PROJECT_ERRORS) {
      onNodeWithContentDescription("Expand All").assertIsNotEnabled()
      onNodeWithContentDescription("Collapse All").assertIsNotEnabled()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1078
   *
   * Project Errors had no Open Editor Preview. It shows the file of the selected error or file row;
   * without a file, or with one that can't be read, the button is gray and the list stays alone.
   */
  @Test
  fun projectErrorsShowThePreviewOfTheSelectedRow() {
    fun state(showPreview: Boolean) =
      SessionState(
        editors = listOf(EditorFile("/p/A.java", "a\nb\nc\n", emptyList(), emptyList())),
        scheme =
          EditorScheme(
            "Test",
            listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
            listOf(emptyMap()),
            emptyMap(),
          ),
        problems =
          ProblemsState(
            problemsOptions = ProblemsOptions(showPreview = showPreview),
            projectErrors =
              listOf(
                ProjectProblem("1", "No file", null, null, null, 0, 0),
                ProjectProblem("2", "In A", null, null, "/p/A.java", 1, 0),
                ProjectProblem("3", "In B", null, null, "/p/B.java", 1, 0),
              ),
          ),
      )
    fun ComposeUiTest.button() = onNodeWithContentDescription("Open Editor Preview")
    fun ComposeUiTest.preview() = onNodeWithTag("problemsPreview")
    toolbar(state(showPreview = true), ProblemsTab.PROJECT_ERRORS) {
      button().assertIsNotEnabled()
      preview().assertDoesNotExist()
      for (row in listOf("In A", "A.java")) {
        onNodeWithText(row, substring = true).performClick()
        button().assertIsEnabled()
        preview().assertExists()
      }
      for (row in listOf("No file", "In B")) {
        onNodeWithText(row, substring = true).performClick()
        waitForIdle()
        button().assertIsNotEnabled()
        preview().assertDoesNotExist()
      }
    }
    toolbar(state(showPreview = false), ProblemsTab.PROJECT_ERRORS) {
      onNodeWithText("In A", substring = true).performClick()
      button().assertIsEnabled()
      preview().assertDoesNotExist()
    }
  }
}
