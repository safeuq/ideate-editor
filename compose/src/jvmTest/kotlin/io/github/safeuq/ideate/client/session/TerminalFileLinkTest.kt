package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.vfsModel
import io.github.safeuq.ideate.client.session.terminal.terminalFileUrl
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A terminal's `file:` link opens the backend's file (deviations D22). */
class TerminalFileLinkTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A file the backend doesn't have is "Cannot find file …", as `FileUrlHyperlinkInfo.navigate`
   * shows it, until the dialog is closed.
   */
  @Test
  fun aMissingFileIsCannotFindFile() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.vfsModel.findFile.set { _ -> null }
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    val url = "file:///home/demo/Gone.java:3:1"
    session.open(terminalFileUrl(url)!!)
    fakeBackend.settle()
    assertEquals(url, session.state.value.cannotFindFile)
    session.closeCannotFindFile()
    assertEquals(null, session.state.value.cannotFindFile)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A file the backend has opens in a tab, with no error.
   */
  @Test
  fun aFoundFileOpensInATab() {
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      protocol.answerFileOpen(project, "/home/demo/Main.java", 7, 24)
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.open(terminalFileUrl("file:///home/demo/Main.java:2:3")!!)
    fakeBackend.settle()
    assertEquals(null, session.state.value.cannotFindFile)
    assertEquals("/home/demo/Main.java", session.state.value.selectedEditor)
  }
}
