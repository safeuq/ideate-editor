package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.FindInFilesOpen
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.SearchSettings
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The masks and folders Find in Files keeps for the next search. */
class FindInFilesRecentsTest {
  private val fakeBackend = FakeBackend()
  private val folder = Files.createTempDirectory("find-recents").toFile()

  @AfterTest
  fun reset() {
    fakeBackend.close()
    SearchSettings.loadState(null)
    folder.deleteRecursively()
  }

  private fun ComposeUiTest.chooseDirectoryScope() {
    onNodeWithText("Directory").performClick()
    waitForIdle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * The mask's list was fixed and the folder had none. Both now begin with the one used last, and
   * closing the popup keeps them (`FindUIHelper.updateFindSettings`).
   */
  @Test
  fun theLastMaskAndFolderComeFirstNextTime() {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val text =
      object : StoredText {
        override fun read() = null

        override fun write(text: String) = Unit
      }
    val slot = OpenEditors(text, JetBrainsWorkspace(emptyList(), folder)).slot("link")
    val session = fakeBackend.session("/home/demo", savedEditors = slot)
    fakeBackend.settle()
    SearchSettings.addRecentFileMask("*.kt", listOf("*.java"))
    session.keepFindDirectory("/home/demo/a")
    session.keepFindDirectory("/home/demo/b")
    var open by mutableStateOf(true)
    showUi(
      900,
      800,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          if (open) FindInFilesPopup(FindInFilesOpen("", false), session, null, 0.dp, 800.dp) {}
        }
      },
    ) {
      onNodeWithText("*.kt").assertExists()
      chooseDirectoryScope()
      onNodeWithTag(FIND_DIRECTORY_TAG).assertTextEquals("/home/demo/b")
      // The arrow beside the field: a plain list, without a menu's check mark.
      onNodeWithTag(FIND_DIRECTORY_TAG).performTouchInput {
        click(Offset(width + 12.dp.toPx(), centerY))
      }
      onNodeWithText("/home/demo/a").performClick()
      waitForIdle()
      onNodeWithTag(FIND_DIRECTORY_TAG).assertTextEquals("/home/demo/a")
      onNodeWithTag(FIND_DIRECTORY_TAG).performTextReplacement("/home/demo/c")
      onNodeWithText("File mask", substring = true).performClick()
      onNodeWithText("*.kt").performTextReplacement("*.md")
      open = false
      waitForIdle()
      assertEquals(listOf("*.java", "*.kt", "*.md"), SearchSettings.recentFileMasks)
      assertEquals(
        listOf("/home/demo/c", "/home/demo/b", "/home/demo/a"),
        session.findDirectories(),
      )
      open = true
      waitForIdle()
      onNodeWithText("*.md").assertExists()
      chooseDirectoryScope()
      onNodeWithTag(FIND_DIRECTORY_TAG).assertTextEquals("/home/demo/c")
      // The check mark stays for the next Find in Files of this run, also another test's.
      onNodeWithText("File mask", substring = true).performClick()
      waitForIdle()
    }
  }
}
