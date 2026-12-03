package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Real [ClientSession]s with their real `createModels`, on a fake backend in the test's process
 * (docs/plans/protocol-replay-tests.md, phase 1).
 */
class FakeBackendTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  @Test
  fun oneSessionMakesItsModelsOnASilentBackend() {
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    assertNull(session.state.value.startFailure)
    assertNull(session.state.value.failure)
  }

  /** Row 118 part 2: before 9e3ddd1 the second session's createModels failed (row 114). */
  @Test
  fun twoProjectsOnOneConnectionBothMakeTheirModels() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.addSolution(2, "/work/beta")
    }
    fakeBackend.settle()
    val alpha = fakeBackend.session("/work/alpha")
    val beta = fakeBackend.session("/work/beta")
    fakeBackend.settle()
    for (session in listOf(alpha, beta)) {
      assertNull(session.state.value.startFailure)
      assertNull(session.state.value.failure)
      assertEquals(
        setOf("/work/alpha", "/work/beta"),
        session.state.value.openProjects.map { it.hostPath }.toSet(),
      )
    }
    assertEquals("/work/alpha", alpha.state.value.shownProject)
    assertEquals("/work/beta", beta.state.value.shownProject)
  }

  /** Row 144: the backend stopping ended every project; the shown one switched to another. */
  @Test
  fun theConnectionEndingDoesNotSwitchProjects() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.addSolution(2, "/work/beta")
    }
    fakeBackend.settle()
    val switches = CopyOnWriteArrayList<String>()
    val alpha = fakeBackend.session("/work/alpha") { switches += it }
    val beta = fakeBackend.session("/work/beta") { switches += it }
    fakeBackend.settle()
    assertEquals("/work/beta", beta.state.value.shownProject)
    fakeBackend.close()
    assertEquals(emptyList(), switches.toList())
    assertNull(alpha.state.value.failure)
    assertNull(beta.state.value.failure)
  }
}
