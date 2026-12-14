package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.testing.MemoryText
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 140: a "Project closed" message still waiting for OK does not outlive the connection. */
class ClosedProjectsTest {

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
