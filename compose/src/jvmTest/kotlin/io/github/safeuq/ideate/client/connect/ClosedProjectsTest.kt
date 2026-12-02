package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 140: a "Project closed" message still waiting for OK does not outlive the connection. */
class ClosedProjectsTest {
  private class MemoryText(var text: String? = null) : StoredText {
    override fun read(): String? = text

    override fun write(text: String) {
      this.text = text
    }
  }

  @Test
  fun leavingDropsTheClosedProjectMessages() {
    val workspace = JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
    val controller =
      ConnectController(
        ConnectionHistory(MemoryText()),
        MemoryText(),
        MemoryText(),
        OpenEditors(MemoryText(), workspace),
        termux = null,
      )
    controller.closedProjects = listOf(closedProjectMessage("/work/beta/"))
    controller.leave()
    assertEquals(emptyList(), controller.closedProjects)
  }
}
