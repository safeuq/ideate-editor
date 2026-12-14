package io.github.safeuq.ideate.client.connect

import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 140: a "Project closed" message still waiting for OK does not outlive the connection. */
class ClosedProjectsTest {

  @Test
  fun leavingDropsTheClosedProjectMessages() {
    val controller = testConnectController()
    controller.closedProjects = listOf(closedProjectMessage("/work/beta/"))
    controller.leave()
    assertEquals(emptyList(), controller.closedProjects)
  }
}
