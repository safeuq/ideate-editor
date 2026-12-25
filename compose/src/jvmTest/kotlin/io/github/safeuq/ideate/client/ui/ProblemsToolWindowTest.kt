package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DiffTab
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ProblemsToolWindowTest {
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
}
