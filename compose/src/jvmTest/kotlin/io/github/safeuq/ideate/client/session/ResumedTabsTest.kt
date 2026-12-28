package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.Solution
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.saveTabs
import io.github.safeuq.ideate.client.testing.savedTabs
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The saved tabs survive the seconds between a project's arrival and its loading. */
class ResumedTabsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/451
   *
   * On Android's resumed connection the saved screen still shows Main.java while the new session
   * waits for the project to load, and that editor's view reports its caret line to the new
   * session. The save that followed wrote the session's tabs, none yet, over the saved ones before
   * they were read, so the project loaded with no tabs.
   */
  @Test
  fun aSaveBeforeTheProjectLoadsKeepsTheSavedTabs() {
    val path = "/home/demo/Main.java"
    val slot =
      OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
        )
        .slot("link")
    slot.saveTabs("p-demo", listOf(WorkspaceTab(path, current = true)))
    lateinit var solution: Solution
    fakeBackend.backend { protocol -> solution = protocol.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo", savedEditors = slot)
    fakeBackend.settle()
    session.caretFromTop(path, 120, top = 0, window = 0)
    Thread.sleep(ClientSession.SAVE_DELAY_MS + 500)
    fakeBackend.settle()
    assertEquals(listOf(path), slot.savedTabs("p-demo")?.map { it.path })
  }
}
